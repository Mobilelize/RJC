package dev.rjc.compiler.nativebridge;

import com.sun.source.tree.ArrayAccessTree;
import com.sun.source.tree.AssignmentTree;
import com.sun.source.tree.BlockTree;
import com.sun.source.tree.BreakTree;
import com.sun.source.tree.CompoundAssignmentTree;
import com.sun.source.tree.ContinueTree;
import com.sun.source.tree.DoWhileLoopTree;
import com.sun.source.tree.EmptyStatementTree;
import com.sun.source.tree.EnhancedForLoopTree;
import com.sun.source.tree.ExpressionStatementTree;
import com.sun.source.tree.ExpressionTree;
import com.sun.source.tree.ForLoopTree;
import com.sun.source.tree.IdentifierTree;
import com.sun.source.tree.IfTree;
import com.sun.source.tree.LabeledStatementTree;
import com.sun.source.tree.ParenthesizedTree;
import com.sun.source.tree.ReturnTree;
import com.sun.source.tree.StatementTree;
import com.sun.source.tree.Tree;
import com.sun.source.tree.UnaryTree;
import com.sun.source.tree.VariableTree;
import com.sun.source.tree.WhileLoopTree;
import com.sun.source.util.TreeScanner;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Function;
import javax.lang.model.element.Element;
import javax.lang.model.element.Name;
import static dev.rjc.compiler.nativebridge.NativeIr.*;
import static dev.rjc.compiler.nativebridge.ScalarFlow.*;

/**
 * Lowers javac-attributed local statements in source order. Javac has already checked definite
 * assignment and reachability.
 */
final class JavaScalarControlFlow {
    /** An enclosing Java statement that break or continue can name. Loops have a continue scope. */
    private static final class Target {
        final Name name;
        final int exit;
        final int next;
        final boolean loop;
        boolean continued;

        Target(Name name, int exit, int next, boolean loop) {
            this.name = name;
            this.exit = exit;
            this.next = next;
            this.loop = loop;
        }
    }

    private final Map<Element, Local> names;
    private final List<Local> locals = new ArrayList<>();
    /** Locals that a nested Java block declares: the Rust block declares them, not the function. */
    private final Set<Local> scoped = new HashSet<>();
    private final List<Target> targets = new ArrayList<>();
    private final Function<Tree, Element> element;
    private final BiFunction<ExpressionTree, Map<Element, Local>, Expr> scalar;
    private final BiFunction<Tree, String, IllegalArgumentException> diagnostic;
    private final Type resultType;
    /** Starts the name of every local made here: a lambda's locals must not hide those of its method. */
    private final String prefix;
    /** The native type of a declared local: a primitive or a Copy Rust value, else null. */
    private final java.util.function.Function<javax.lang.model.type.TypeMirror, Type> localType;
    private int labels;
    /** Labels of scopes no break names (a Java block, a statement's temporary): negative, apart from break targets. */
    private int blockLabels;

    JavaScalarControlFlow(Map<Element, Local> parameters, Function<Tree, Element> element,
                          BiFunction<ExpressionTree, Map<Element, Local>, Expr> scalar,
                          BiFunction<Tree, String, IllegalArgumentException> diagnostic, Primitive resultType,
                          java.util.function.Function<javax.lang.model.type.TypeMirror, Type> localType) {
        this(parameters, element, scalar, diagnostic, resultType, localType, "");
    }

    /** For the block of a lambda: any result type, and a prefix for its locals. */
    JavaScalarControlFlow(Map<Element, Local> parameters, Function<Tree, Element> element,
                          BiFunction<ExpressionTree, Map<Element, Local>, Expr> scalar,
                          BiFunction<Tree, String, IllegalArgumentException> diagnostic, Type resultType,
                          java.util.function.Function<javax.lang.model.type.TypeMirror, Type> localType, String prefix) {
        this.prefix = prefix;
        this.localType = localType;
        names = new LinkedHashMap<>(parameters);
        this.element = element;
        this.scalar = scalar;
        this.diagnostic = diagnostic;
        this.resultType = resultType;
    }

    /** {@code this.name}: a field of the native object that the method belongs to. */
    static boolean thisField(Tree expression) {
        return expression instanceof com.sun.source.tree.MemberSelectTree select
                && select.getExpression() instanceof IdentifierTree self && self.getName().contentEquals("this");
    }

    Graph lower(BlockTree body) {
        return lower(body.getStatements());
    }

    Graph lower(List<? extends StatementTree> body) {
        var parameters = NativeIr.Bundle.flat(names.values());
        new TreeScanner<Void, Void>() {
            // A lambda's parameters are parameters of a Rust closure, not locals of this function.
            @Override public Void visitLambdaExpression(com.sun.source.tree.LambdaExpressionTree lambda, Void ignored) {
                return null;
            }

            @Override public Void visitVariable(VariableTree declaration, Void ignored) {
                var symbol = element.apply(declaration);
                // A second name for a shared array: see the declaration statement.
                if (RustKernelEmitter.sharedArray(symbol.asType())) return null;
                var type = localType.apply(symbol.asType());
                if (type == null || !declaration.getModifiers().getAnnotations().isEmpty()) {
                    throw diagnostic.apply(declaration,
                            "scalar control-flow locals require unannotated primitive or Rust library value types");
                }
                var local = new Local(prefix + "local" + locals.size(), type);
                locals.add(local);
                names.put(symbol, local);
                return null;
            }
        }.scan(body, null);
        var statements = new ArrayList<Statement>();
        for (var item : body) statement(item, null, statements);
        // A block that yields nothing may end without a return statement.
        if (unit() && ScalarFlow.completes(statements)) statements.add(new Return(nothing()));
        return new Graph(new Signature(resultType, parameters.stream().map(Local::type).toList()),
                parameters, locals.stream().filter(local -> !scoped.contains(local)).toList(), statements);
    }

    private boolean unit() {
        return resultType instanceof RustValue value && value.rust().equals("()");
    }

    /** Rust's unit value, for a return without a value. */
    private Expr nothing() {
        return new StaticCall("<()>::default", new Signature(resultType, List.of()), List.of());
    }

    private List<Statement> nested(StatementTree statement) {
        var output = new ArrayList<Statement>();
        statement(statement, null, output);
        return output;
    }

    private void statement(StatementTree statement, Name label, List<Statement> output) {
        switch (statement) {
            case LabeledStatementTree labeled -> {
                if (label != null) throw diagnostic.apply(statement, "unsupported primitive control-flow statement");
                statement(labeled.getStatement(), labeled.getLabel(), output);
            }
            case WhileLoopTree repeat -> loop(label, List.of(), repeat.getCondition(), repeat.getStatement(), List.of(), false, output);
            case DoWhileLoopTree repeat -> loop(label, List.of(), repeat.getCondition(), repeat.getStatement(), List.of(), true, output);
            case ForLoopTree repeat -> loop(label, repeat.getInitializer(), repeat.getCondition(), repeat.getStatement(),
                    repeat.getUpdate(), false, output);
            case EnhancedForLoopTree repeat -> each(label, repeat, output);
            default -> {
                if (label == null) {
                    simple(statement, output);
                } else {
                    var target = new Target(label, labels++, -1, false);
                    targets.add(target);
                    var body = new ArrayList<Statement>();
                    simple(statement, body);
                    targets.removeLast();
                    output.add(new Scope(target.exit, body));
                }
            }
        }
    }

    private void simple(StatementTree statement, List<Statement> output) {
        switch (statement) {
            case BlockTree block -> {
                var declared = new ArrayList<Local>();
                for (var item : block.getStatements()) {
                    if (item instanceof VariableTree variable && names.containsKey(element.apply(variable))) declared.add(names.get(element.apply(variable)));
                }
                var body = new ArrayList<Statement>();
                for (var item : block.getStatements()) statement(item, null, body);
                // A declaration may have given its local the type of a reborrowed iterator.
                declared.replaceAll(local -> locals.stream().filter(now -> now.name().equals(local.name())).findFirst().orElse(local));
                scoped.addAll(declared);
                output.add(new Scope(--blockLabels, declared, body));
            }
            case EmptyStatementTree ignored -> { }
            case VariableTree declaration when RustKernelEmitter.sharedArray(element.apply(declaration).asType()) -> {
                if (declaration.getInitializer() == null) throw diagnostic.apply(statement, "a local shared array names one that the method received");
                names.put(element.apply(declaration), sharedArray(declaration.getInitializer()));
            }
            case VariableTree declaration -> {
                if (declaration.getInitializer() != null) {
                    var value = kept(expression(declaration.getInitializer()), output);
                    var local = names.get(element.apply(declaration));
                    if (value instanceof StaticCall call && RustIntrinsic.chained(call.target())) {
                        throw diagnostic.apply(statement, RustKernelEmitter.LENT_RECEIVER);
                    }
                    // Java's type does not tell an iterator from a reborrow of one (byRef): the value does.
                    if (value.type() instanceof RustValue given && !given.equals(local.type()) && (given.reborrows(local.type()) || given.lentFrom(local.type()))) {
                        var reborrow = new Local(local.name(), given);
                        locals.set(locals.indexOf(local), reborrow);
                        names.put(element.apply(declaration), reborrow);
                        local = reborrow;
                    }
                    output.add(store(new Place(local), null, value));
                }
            }
            case ExpressionStatementTree operation -> {
                if (operation.getExpression() instanceof com.sun.source.tree.MethodInvocationTree call
                        && RustKernelEmitter.sharedArray(element.apply(call), "set")) {
                    // Java evaluates the index and the value and then checks the index, as a simple array store does.
                    var array = sharedArray(((com.sun.source.tree.MemberSelectTree) call.getMethodSelect()).getExpression());
                    var index = PrimitiveSemantics.convert(expression(call.getArguments().get(0)), Primitive.I32);
                    var place = new Place(array).project(new Index(index));
                    var value = expression(call.getArguments().get(1));
                    if (!place.type().equals(value.type())) throw diagnostic.apply(statement, "the value disagrees with the array's element type");
                    output.add(new WriteElement(place, null, value));
                } else if (operation.getExpression() instanceof com.sun.source.tree.MethodInvocationTree call) {
                    // A call for its effect, such as Vec::push: the result goes to a local nothing reads.
                    var value = expression(call);
                    if (!(value instanceof StaticCall)) throw diagnostic.apply(statement, "expected a native call");
                    var discarded = new Local(prefix + "discarded" + locals.size(), value.type());
                    locals.add(discarded);
                    // Dropped at the end of the statement, as Rust drops a statement's temporary
                    // value: a Drain whose result is ignored releases its collection at once.
                    scoped.add(discarded);
                    output.add(new Scope(--blockLabels, List.of(discarded), List.of(new Store(discarded, value))));
                } else {
                    output.add(assignment(operation.getExpression(), output));
                }
            }
            case ReturnTree ret -> {
                if (ret.getExpression() == null) {
                    if (!unit()) throw diagnostic.apply(statement, "this return needs a value");
                    output.add(new Return(nothing()));
                    break;
                }
                returned(ret.getExpression(), output);
            }
            case IfTree branch -> {
                var condition = expression(branch.getCondition());
                if (condition instanceof Constant constant && constant.value() instanceof Boolean known) {
                    if (known) statement(branch.getThenStatement(), null, output);
                    else if (branch.getElseStatement() != null) statement(branch.getElseStatement(), null, output);
                } else {
                    output.add(new If(condition, nested(branch.getThenStatement()),
                            branch.getElseStatement() == null ? List.of() : nested(branch.getElseStatement())));
                }
            }
            case BreakTree stop -> output.add(new Break(target(stop, stop.getLabel(), false).exit));
            case ContinueTree again -> {
                var target = target(again, again.getLabel(), true);
                target.continued = true;
                output.add(new Break(target.next));
            }
            default -> throw diagnostic.apply(statement, "unsupported primitive control-flow statement");
        }
    }

    /** {@code return expression;}. An owned local is given away, as Rust's function or closure gives it. */
    private void returned(ExpressionTree expression, List<Statement> output) {
        while (expression instanceof ParenthesizedTree grouped) expression = grouped.getExpression();
        Expr value;
        if (resultType instanceof RustValue owned && owned.owned() && resultType != RustRegionSource.TEXT_RESULT) {     // RustString has an equal type
            if (expression instanceof com.sun.source.tree.ConditionalExpressionTree choice) {
                // Only the chosen value is given away: return c ? a : b is an if with two returns.
                var chosen = new ArrayList<Statement>();
                var other = new ArrayList<Statement>();
                returned(choice.getTrueExpression(), chosen);
                returned(choice.getFalseExpression(), other);
                output.add(new If(expression(choice.getCondition()), chosen, other));
                return;
            }
            var local = expression instanceof IdentifierTree || thisField(expression) ? names.get(element.apply(expression)) : null;
            if (local != null && (RustRegionSource.member(local) || local.type() instanceof RustValue held && held.access() == RustValue.Access.REBORROW)) {
                throw diagnostic.apply(expression, "a method gives back a value that it made, not one that it received or that its object holds: "
                        + "the owner still has that one");
            }
            value = local == null || !local.type().equals(resultType) ? expression(expression)
                    : new StaticCall("core::convert::identity", new Signature(resultType, List.of(resultType)), List.of(new Read(local)),
                            false, StaticCall.Moves.ALL);
        } else {
            value = expression(expression);
        }
        if (resultType instanceof Primitive primitive && value.type() instanceof Primitive) {
            value = PrimitiveSemantics.convert(value, primitive);
        } else if (resultType == RustRegionSource.TEXT_RESULT) {
            var owned = RustRegionSource.ownText(value);
            if (owned == null) throw diagnostic.apply(expression, "a native method that returns a String returns a string");
            value = owned;
        }
        if (!resultType.equals(value.type())) throw diagnostic.apply(expression, "the returned value disagrees with the result type");
        output.add(new Return(value));
    }

    private Target target(StatementTree statement, Name label, boolean loopOnly) {
        for (var target : targets.reversed()) {
            if (label == null ? target.loop : label.contentEquals(target.name == null ? "" : target.name)) {
                if (loopOnly && !target.loop) break;
                return target;
            }
        }
        throw diagnostic.apply(statement, "unsupported primitive control-flow statement");
    }

    /** Evaluation order: initializers, then per iteration the test, the body and the updates. A post-test loop runs the body first. */
    private void loop(Name label, List<? extends StatementTree> initializers, ExpressionTree condition, StatementTree body,
                      List<? extends StatementTree> updates, boolean postTest, List<Statement> output) {
        for (var initializer : initializers) statement(initializer, null, output);
        var target = new Target(label, labels++, labels++, true);
        var iteration = new ArrayList<Statement>();
        if (!postTest) test(condition, target.exit, iteration);
        targets.add(target);
        var statements = nested(body);
        targets.removeLast();
        if (target.continued) iteration.add(new Scope(target.next, statements));
        else iteration.addAll(statements);
        for (var update : updates) statement(update, null, iteration);
        if (postTest) test(condition, target.exit, iteration);
        output.add(new Loop(target.exit, iteration));
    }

    /**
     * {@code for (T item : array)} over a local array or an array parameter (JLS 14.14.2): the array is
     * evaluated once, then per iteration the length test, the element read, the body and the index.
     */
    private void each(Name label, EnhancedForLoopTree repeat, List<Statement> output) {
        ExpressionTree source = repeat.getExpression();
        while (source instanceof ParenthesizedTree grouped) source = grouped.getExpression();
        Local array = source instanceof IdentifierTree ? names.get(element.apply(source)) : null;
        boolean named = array != null;
        if (!named) {
            var value = expression(source);
            if (value.type() instanceof OwnedArray) array = keep(value, output);
        }
        boolean references = array != null && array.type() instanceof RustValue held && held.array();
        if (array == null || !(references || array.type() instanceof OwnedArray || array.type() instanceof Slice slice && slice.stableStorage())) {
            throw diagnostic.apply(repeat, "a native for-each loop goes over an array");
        }
        var index = new Local(prefix + "local" + locals.size(), Primitive.I32);
        locals.add(index);
        output.add(new Store(index, new Constant(0)));
        var target = new Target(label, labels++, labels++, true);
        targets.add(target);
        var statements = nested(repeat.getStatement());
        targets.removeLast();
        if (named && replaces(statements, array)) {
            throw diagnostic.apply(repeat, "the body of a native for-each loop does not assign another array to the one it goes over");
        }
        var iteration = new ArrayList<Statement>();
        iteration.add(new If(new Binary(PrimitiveOperator.LESS, new Read(index), references ? RustRegionSource.arrayLength(array) : new ArrayLength(array)),
                List.of(), List.of(new Break(target.exit))));
        var item = names.get(element.apply(repeat.getVariable()));
        iteration.add(store(new Place(item), null, references ? RustRegionSource.arrayElement(array, item.type(), new Read(index))
                : new Read(new Place(array).project(new Index(new Read(index))))));
        if (target.continued) iteration.add(new Scope(target.next, statements));
        else iteration.addAll(statements);
        iteration.add(new Store(index, PrimitiveSemantics.binary(PrimitiveOperator.ADD, new Read(index), new Constant(1))));
        output.add(new Loop(target.exit, iteration));
    }

    /** Whether a statement assigns the local itself, not an element of it. */
    private static boolean replaces(List<Statement> statements, Local local) {
        return statements.stream().anyMatch(statement -> switch (statement) {
            case Store store -> store.destination().equals(local);
            case If branch -> replaces(branch.onTrue(), local) || replaces(branch.onFalse(), local);
            case Loop loop -> replaces(loop.body(), local);
            case Scope scope -> replaces(scope.body(), local);
            default -> false;
        });
    }

    /** A local of its own for an array that has no name in the Java source. */
    private Local keep(Expr array, List<Statement> output) {
        var local = new Local(prefix + "local" + locals.size(), array.type());
        locals.add(local);
        output.add(new Store(local, array));
        return local;
    }

    /** A slice of an array without a name, as {@code SliceI32.of(a, b)}: the array gets a local, which outlives the slice's. */
    private Expr kept(Expr value, List<Statement> output) {
        return value instanceof Borrow borrow && !(borrow.array() instanceof Read)
                ? new Borrow(new Read(keep(borrow.array(), output)), borrow.type()) : value;
    }

    private void test(ExpressionTree condition, int exit, List<Statement> output) {
        if (condition == null) return;
        var value = expression(condition);
        if (value instanceof Constant constant && constant.value() instanceof Boolean known) {
            if (!known) output.add(new Break(exit));
        } else {
            output.add(new If(value, List.of(), List.of(new Break(exit))));
        }
    }

    private Statement assignment(ExpressionTree statement, List<Statement> output) {
        if (statement instanceof AssignmentTree assignment) {
            return store(destination(assignment.getVariable()), null, kept(expression(assignment.getExpression()), output));
        }
        if (statement instanceof CompoundAssignmentTree assignment) {
            return update(destination(assignment.getVariable()), PrimitiveOperator.fromAssignment(assignment.getKind()),
                    expression(assignment.getExpression()));
        }
        if (statement instanceof UnaryTree unary) {
            var operator = switch (unary.getKind()) {
                case PREFIX_INCREMENT, POSTFIX_INCREMENT -> PrimitiveOperator.ADD;
                case PREFIX_DECREMENT, POSTFIX_DECREMENT -> PrimitiveOperator.SUBTRACT;
                default -> null;
            };
            if (operator != null) {
                return update(destination(unary.getExpression()), operator, new Constant(1));
            }
        }
        throw diagnostic.apply(statement, "expected a primitive local assignment or increment");
    }

    private Place destination(ExpressionTree expression) {
        if (expression instanceof ParenthesizedTree grouped) return destination(grouped.getExpression());
        if (expression instanceof ArrayAccessTree access) {
            var array = names.get(element.apply(access.getExpression()));
            if (!(access.getExpression() instanceof IdentifierTree) || array == null
                    || !(array.type() instanceof OwnedArray owned) || !(owned.element() instanceof Primitive)) {
                throw diagnostic.apply(expression, "array assignment requires fresh owned primitive storage");
            }
            return new Place(array).project(new Index(PrimitiveSemantics.convert(expression(access.getIndex()), Primitive.I32)));
        }
        var local = names.get(element.apply(expression));
        // other.field of a native object: the lowering of the expression names the place.
        // The field's element names this object's field in names, so the form decides, not the lookup.
        if (expression instanceof com.sun.source.tree.MemberSelectTree && !thisField(expression)
                && expression(expression) instanceof Read read && read.place().projections().isEmpty()
                && read.place().base().name().contains(".")) {
            return read.place();
        }
        if (!(expression instanceof IdentifierTree || thisField(expression)) || local == null
                || !(local.type() instanceof Primitive || local.type() instanceof RustValue || local.type() instanceof ValueRecord
                        || local.type() instanceof OwnedArray array && array.fixed())) {
            throw diagnostic.apply(expression, "assignment target must be a primitive or Rust value local or an owned array element");
        }
        return new Place(local);
    }

    /** The shared array that an expression names. */
    private Local sharedArray(ExpressionTree expression) {
        if (expression(expression) instanceof Read read && read.place().projections().isEmpty() && (read.type() instanceof Slice || read.type() instanceof NativeIr.Bundle)) {
            return read.place().base();
        }
        throw diagnostic.apply(expression, "a shared array is used through the parameter that received it");
    }

    private Expr expression(ExpressionTree expression) { return scalar.apply(expression, names); }

    private Statement update(Place place, PrimitiveOperator operator, Expr rhs) {
        var previous = place.ownedPrimitiveElement() ? new Local("previous", place.type()) : null;
        var left = previous == null ? new Read(place) : new Read(previous);
        return store(place, previous, PrimitiveSemantics.binary(operator, left, rhs));
    }

    private Statement store(Place place, Local previous, Expr value) {
        if (place.type() instanceof RustValue || place.type() instanceof ValueRecord || place.type() instanceof OwnedArray) {
            if (!place.type().equals(value.type())) throw new InvalidIr("a value store requires the same type");
            return new Store(place.base(), value);
        }
        var converted = PrimitiveSemantics.convert(value, (Primitive) place.type());
        return place.ownedPrimitiveElement() ? new WriteElement(place, previous, converted) : new Store(place.base(), converted);
    }
}
