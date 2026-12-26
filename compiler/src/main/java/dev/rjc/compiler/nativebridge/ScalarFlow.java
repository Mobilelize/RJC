package dev.rjc.compiler.nativebridge;

import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import static dev.rjc.compiler.nativebridge.NativeIr.*;

/**
 * Structured statements for scalar Java bodies. Java source control flow is reducible, so the
 * tree keeps its loops and exits and the renderer emits the matching Rust constructs. Checked
 * expressions exit through the region's Rust Result.
 */
final class ScalarFlow {
    private ScalarFlow() {}

    sealed interface Statement permits Store, WriteElement, If, Switch, Loop, Scope, Break, Return, Throw {}

    @IrOperation(kind = "statement",
            invariant = "Stores a matching primitive, value record, Rust value or fresh fixed array in an attributed local; "
                    + "a Vec only when it is fresh or moved out of its local, and a row of an array as a borrow of it, "
                    + "so that rustc refuses every use of a second name of an array",
            checks = {
            "NativeSemanticCoverageTest#lowersPrimitiveStatementsToCheckedBlocksAndRejectsUnverifiedEffects",
            "NativeSemanticCoverageTest#arraysOfAnyLengthAreFreshVecsThatHelpersGiveAway"})
    record Store(Local destination, Expr value) implements Statement {
        Store {
            if (!destination.type().equals(value.type())
                    || !(destination.type() instanceof Primitive || destination.type() instanceof RustValue
                            || destination.type() instanceof ValueRecord
                            || destination.type() instanceof Slice && value instanceof NativeIr.Borrow
                            || destination.type() instanceof OwnedArray array && (array.fixed() || !(value instanceof NativeIr.Read)))) {
                throw new InvalidIr("scalar store requires a matching primitive, record or Rust value local");
            }
        }
    }

    /** The optional previous-value local is scoped to evaluation of the compound assignment. */
    @IrOperation(kind = "statement",
            invariant = "Checks an element of owned or writable shared storage before a compound right operand and after a simple one",
            checks = {
            "SharedArrayTest#nativeCodeReadsAndWritesSharedRecordsInPlace",
            "NativeSemanticCoverageTest#checksOwnedArrayReadsAndPreservesStoreEvaluationOrder"})
    record WriteElement(Place target, Local previous, Expr value) implements Statement {
        WriteElement {
            if (!target.writableElement() || !target.type().equals(value.type()) || target.row() && value instanceof NativeIr.Read
                    || previous != null && !previous.type().equals(target.type())) {
                throw new InvalidIr("element write requires a matching element in owned or writable storage");
            }
        }
    }

    @IrOperation(kind = "statement",
            invariant = "A boolean selects one statement list or exits on a checked fault",
            checks = {
            "NativeSemanticCoverageTest#lowersPrimitiveStatementsToCheckedBlocksAndRejectsUnverifiedEffects"})
    record If(Expr condition, List<Statement> onTrue, List<Statement> onFalse) implements Statement {
        If {
            if (condition.type() != Primitive.BOOL) throw new InvalidIr("branch requires boolean");
            onTrue = List.copyOf(onTrue);
            onFalse = List.copyOf(onFalse);
        }
    }

    /**
     * Runs the body of the first case whose value the selector has, else {@code otherwise}. A body ends the statement:
     * Java's fall through is made of scopes around it (JavaScalarControlFlow.choose).
     */
    @IrOperation(kind = "statement",
            invariant = "Runs one body: that of the first case that has the selector's value, or the other one; no body runs into the next",
            checks = {
            "NativeSemanticCoverageTest#aSwitchIsAMatchWhoseBodiesFallThroughByScopes"})
    record Switch(Local selector, List<Case> cases, List<Statement> otherwise) implements Statement {
        /** values: constants of the selector's type, for a Rust pattern; test: a condition for values that have none. One of them is null. */
        record Case(List<Expr> values, Expr test, List<Statement> body) {
            Case {
                body = List.copyOf(body);
                if ((values == null) == (test == null)) throw new InvalidIr("a case has values or a test");
                if (test != null && test.type() != Primitive.BOOL) throw new InvalidIr("a case's test requires boolean");
            }
        }

        Switch {
            cases = List.copyOf(cases);
            otherwise = List.copyOf(otherwise);
            for (var one : cases) {
                if (one.values() != null && !one.values().stream().allMatch(value -> value.type().equals(selector.type())
                        && (value instanceof NativeIr.Constant || value instanceof NativeIr.Text))) {
                    throw new InvalidIr("a case requires constants of the selector's type");
                }
            }
        }

        List<List<Statement>> bodies() {
            var all = new java.util.ArrayList<List<Statement>>();
            cases.forEach(one -> all.add(one.body()));
            all.add(otherwise);
            return all;
        }
    }

    /** Repeats until a {@link Break} names this label or the body returns. */
    @IrOperation(kind = "statement",
            invariant = "Repeats its body until a break names its unique label or the body returns",
            checks = {
            "NativeSemanticCoverageTest#lowersPrimitiveStatementsToCheckedBlocksAndRejectsUnverifiedEffects"})
    record Loop(int label, List<Statement> body, int line) implements Statement {
        Loop { body = List.copyOf(body); }

        /** A loop without a Java line: line 0. */
        Loop(int label, List<Statement> body) {
            this(label, body, 0);
        }
    }

    /**
     * A block that a {@link Break} with this label leaves early. Java continue targets a scope
     * around the loop body. A Java block is a scope too, and the locals it declares are declared
     * in it: Rust drops a value at the end of the block that declares it, so a value that borrows
     * (a Drain) releases its borrow there, as the same Rust program would.
     */
    @IrOperation(kind = "statement",
            invariant = "A uniquely labeled block that a break leaves early, declaring the locals of its Java block; "
                    + "Java continue targets the scope around a loop body",
            checks = {
            "NativeSemanticCoverageTest#lowersPrimitiveStatementsToCheckedBlocksAndRejectsUnverifiedEffects",
            "NativeSemanticCoverageTest#declaresTheLocalsOfAJavaBlockInItsRustBlock"})
    record Scope(int label, List<Local> locals, List<Statement> body) implements Statement {
        Scope { locals = List.copyOf(locals); body = List.copyOf(body); }

        Scope(int label, List<Statement> body) { this(label, List.of(), body); }
    }

    @IrOperation(kind = "statement",
            invariant = "Names an enclosing loop or scope",
            checks = {
            "NativeSemanticCoverageTest#lowersPrimitiveStatementsToCheckedBlocksAndRejectsUnverifiedEffects"})
    record Break(int label) implements Statement {}

    @IrOperation(kind = "statement",
            invariant = "The value matches the declared function result and uses the region's checked return when required",
            checks = {
            "NativeSemanticCoverageTest#lowersPrimitiveStatementsToCheckedBlocksAndRejectsUnverifiedEffects",
            "NativeSemanticCoverageTest#promotesPrimitivesAndPropagatesArithmeticFailureThroughTypedCalls"})
    record Return(Expr value) implements Statement {}

    /** message: the parts of the text, joined as Java's + joins them; null for an exception without a message. */
    @IrOperation(kind = "statement",
            invariant = "Ends the method, and those that called it, with a fault that the boundary turns into this exception; "
                    + "the parts of its message are texts, integers, chars and booleans, evaluated in order",
            checks = {
            "NativeSemanticCoverageTest#aThrowIsAFaultWithItsMessage"})
    record Throw(dev.rjc.runtime.bridge.Thrown kind, List<Expr> message) implements Statement {
        Throw {
            message = message == null ? null : List.copyOf(message);
            if (message != null && !message.stream().allMatch(part -> said(part.type()))) {
                throw new InvalidIr("a part of a message requires a text, an integer, a char or a boolean");
            }
        }

        /** Whether Rust writes a value of the type as Java does. A float or a double has another text in Java. */
        static boolean said(Type type) {
            return type.equals(NativeIr.Text.TYPE) || type instanceof Primitive && type != Primitive.F32 && type != Primitive.F64;
        }
    }

    record Graph(Signature signature, List<Local> parameters, List<Local> locals, List<Statement> body)
            implements ScalarBody {
        Graph {
            parameters = List.copyOf(parameters);
            locals = List.copyOf(locals);
            body = List.copyOf(body);
            if (!signature.parameters().equals(parameters.stream().map(Local::type).toList())) {
                throw new InvalidIr("parameter locals must match the signature");
            }
            var known = new HashSet<>(parameters);
            known.addAll(locals);
            validate(body, known, signature.result(), new HashSet<>(), new HashSet<>());
            if (completes(body)) {
                throw new InvalidIr("scalar path reaches the end without returning a result");
            }
        }

        @Override public boolean mayFail() { return ScalarFlow.mayFail(body); }

        /** Locals and parameters that a statement writes, in first-write order. */
        Set<Local> assigned() {
            var result = new LinkedHashSet<Local>();
            collectAssigned(body, result);
            return result;
        }

        /** Labels that a break names. */
        Set<Integer> breakTargets() {
            var result = new HashSet<Integer>();
            collectBreaks(body, result);
            return result;
        }
    }

    /**
     * A known local, or a field of a native object behind one ({@code other.f1} behind {@code other},
     * {@code this.f0.f2} behind {@code this.f0}; {@code field1} in a Columnar class), which the lowering names for {@code other.field}.
     */
    private static boolean known(Local local, Set<Local> known) {
        if (known.contains(local)) return true;
        int dot = local.name().lastIndexOf('.');
        if (dot < 0 || !local.name().substring(dot + 1).matches("f(ield)?\\d+")) return false;
        String holder = local.name().substring(0, dot);
        return holder.equals("this") || known.stream().anyMatch(other -> other.name().equals(holder));
    }

    private static void validate(List<Statement> statements, Set<Local> known, Type result,
                                 Set<Integer> enclosing, Set<Integer> declared) {
        for (var statement : statements) {
            switch (statement) {
                case Store store -> {
                    if (!known(store.destination(), known)) throw new InvalidIr("store to an unknown scalar local");
                }
                case WriteElement write -> {
                    if (!known(write.target().base(), known)) throw new InvalidIr("store to an unknown scalar local");
                }
                case If branch -> {
                    validate(branch.onTrue(), known, result, enclosing, declared);
                    validate(branch.onFalse(), known, result, enclosing, declared);
                }
                case Switch choice -> {
                    if (!known(choice.selector(), known)) throw new InvalidIr("switch on an unknown local");
                    choice.bodies().forEach(body -> validate(body, known, result, enclosing, declared));
                }
                case Loop loop -> labeled(loop.label(), loop.body(), known, result, enclosing, declared);
                case Scope scope -> {
                    var inside = new HashSet<>(known);
                    for (var local : scope.locals()) {
                        if (!inside.add(local)) throw new InvalidIr("a scope declares a local that is already declared");
                    }
                    labeled(scope.label(), scope.body(), inside, result, enclosing, declared);
                }
                case Break exit -> {
                    if (!enclosing.contains(exit.label())) throw new InvalidIr("break leaves no enclosing loop or scope");
                }
                case Return output -> {
                    if (!output.value().type().equals(result)) throw new InvalidIr("return must match the scalar signature");
                }
                case Throw ignored -> { }
            }
        }
    }

    private static void labeled(int label, List<Statement> body, Set<Local> known, Type result,
                                Set<Integer> enclosing, Set<Integer> declared) {
        if (!declared.add(label)) throw new InvalidIr("duplicate control-flow label");
        enclosing.add(label);
        validate(body, known, result, enclosing, declared);
        enclosing.remove(label);
    }

    /** Whether control can continue after the list. A false answer is exact for return, break and loops without an exit. */
    static boolean completes(List<Statement> statements) {
        for (var statement : statements) {
            boolean completes = switch (statement) {
                case Store ignored -> true;
                case WriteElement ignored -> true;
                case If branch -> completes(branch.onTrue()) || completes(branch.onFalse());
                case Switch choice -> choice.bodies().stream().anyMatch(ScalarFlow::completes);
                case Loop loop -> breaks(loop.body(), loop.label());
                case Scope scope -> completes(scope.body()) || breaks(scope.body(), scope.label());
                case Break ignored -> false;
                case Return ignored -> false;
                case Throw ignored -> false;
            };
            if (!completes) return false;
        }
        return true;
    }

    private static boolean breaks(List<Statement> statements, int label) {
        var targets = new HashSet<Integer>();
        collectBreaks(statements, targets);
        return targets.contains(label);
    }

    private static void collectBreaks(List<Statement> statements, Set<Integer> targets) {
        for (var statement : statements) {
            switch (statement) {
                case If branch -> {
                    collectBreaks(branch.onTrue(), targets);
                    collectBreaks(branch.onFalse(), targets);
                }
                case Switch choice -> choice.bodies().forEach(body -> collectBreaks(body, targets));
                case Loop loop -> collectBreaks(loop.body(), targets);
                case Scope scope -> collectBreaks(scope.body(), targets);
                case Break exit -> targets.add(exit.label());
                case Store ignored -> { }
                case WriteElement ignored -> { }
                case Return ignored -> { }
                case Throw ignored -> { }
            }
        }
    }

    private static void collectAssigned(List<Statement> statements, Set<Local> assigned) {
        for (var statement : statements) {
            switch (statement) {
                case Store store -> assigned.add(store.destination());
                case WriteElement write -> assigned.add(write.target().base());
                case If branch -> {
                    collectAssigned(branch.onTrue(), assigned);
                    collectAssigned(branch.onFalse(), assigned);
                }
                case Switch choice -> choice.bodies().forEach(body -> collectAssigned(body, assigned));
                case Loop loop -> collectAssigned(loop.body(), assigned);
                case Scope scope -> collectAssigned(scope.body(), assigned);
                case Break ignored -> { }
                case Return ignored -> { }
                case Throw ignored -> { }
            }
        }
    }

    static boolean mayFail(List<Statement> statements) {
        return statements.stream().anyMatch(statement -> switch (statement) {
            case Store store -> ScalarRegion.mayFail(store.value());
            case WriteElement ignored -> true;
            case If branch -> ScalarRegion.mayFail(branch.condition()) || mayFail(branch.onTrue()) || mayFail(branch.onFalse());
            case Switch choice -> choice.cases().stream().anyMatch(one -> one.test() != null && ScalarRegion.mayFail(one.test()))
                    || choice.bodies().stream().anyMatch(ScalarFlow::mayFail);
            case Loop loop -> mayFail(loop.body());
            case Scope scope -> mayFail(scope.body());
            case Break ignored -> false;
            case Throw ignored -> true;
            case Return output -> ScalarRegion.mayFail(output.value());
        });
    }
}
