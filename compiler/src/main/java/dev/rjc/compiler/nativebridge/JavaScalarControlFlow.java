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
    /** The variables of for-each loops: over an array of arrays, one is another name for a row. */
    private final Set<Element> rows = new HashSet<>();
    private final List<Target> targets = new ArrayList<>();
    private final Function<Tree, Element> element;
    private final BiFunction<ExpressionTree, Map<Element, Local>, Expr> scalar;
    private final BiFunction<Tree, String, IllegalArgumentException> diagnostic;
    private final Type resultType;
    /** Starts the name of every local made here: a lambda's locals must not hide those of its method. */
    private final String prefix;
    /** The native type of a declared local: a primitive or a Copy Rust value, else null. */
    private final java.util.function.Function<javax.lang.model.type.TypeMirror, Type> localType;
    /** The innermost each or pair whose lambda is being lowered: return goes to where the elements are put back. */
    private Target lambda;
    private int labels;
    /** Labels of scopes no break names (a Java block, a statement's temporary): negative, apart from break targets. */
    private int blockLabels;
    /** The Java line of a tree, for the loops (the optimization report maps rustc's remarks with it); null: no lines. */
    private java.util.function.ToIntFunction<Tree> lines;

    /** Gives each loop the Java line it starts at. */
    JavaScalarControlFlow lines(java.util.function.ToIntFunction<Tree> lines) {
        this.lines = lines;
        return this;
    }

    /** Receives the instanceof expressions whose variables are assigned already: their value is true. */
    JavaScalarControlFlow matched(java.util.Set<Tree> matched) {
        this.matched = matched;
        return this;
    }

    private java.util.Set<Tree> matched = new HashSet<>();

    /**
     * Records in patterns: a native record is never null and its class is known, so {@code r instanceof P(int a, long b)}
     * is true, and a and b are read before the statement. That is Java's order for the operand that the statement
     * evaluates first, and it changes nothing for a local variable that the statement does not assign. A field may be
     * replaced by a method that the statement calls before.
     */
    private void match(ExpressionTree whole, List<Statement> output) {
        if (whole == null) return;
        var found = new java.util.ArrayList<com.sun.source.tree.InstanceOfTree>();
        new TreeScanner<Void, Void>() {
            @Override public Void visitInstanceOf(com.sun.source.tree.InstanceOfTree test, Void ignored) {
                super.visitInstanceOf(test, ignored);
                found.add(test);
                return null;
            }
            @Override public Void visitLambdaExpression(com.sun.source.tree.LambdaExpressionTree lambda, Void ignored) { return null; }
        }.scan(whole, null);
        for (var test : found) {
            ExpressionTree operand = test.getExpression();
            while (operand instanceof ParenthesizedTree grouped) operand = grouped.getExpression();
            var local = operand instanceof IdentifierTree ? names.get(element.apply(operand)) : null;
            boolean first = first(whole) == test;
            if (!first && (local == null || RustRegionSource.member(local) || assigns(whole, element.apply(operand)))) {
                throw diagnostic.apply(test, "native code reads a record for a pattern before the statement: give the record a local variable of its own");
            }
            Place place;
            if (local != null) {
                place = new Place(local);
            } else {
                var value = expression(operand);
                if (!(value.type() instanceof NativeIr.ValueRecord)) throw diagnostic.apply(test, "instanceof in native code tests a record");
                place = new Place(keep(value, output));
            }
            if (!(place.type() instanceof NativeIr.ValueRecord)) throw diagnostic.apply(test, "instanceof in native code tests a record");
            if (test.getPattern() != null) bind(test.getPattern(), place, output);
            matched.add(test);
        }
    }

    private void bind(com.sun.source.tree.PatternTree pattern, Place value, List<Statement> output) {
        switch (pattern) {
            case com.sun.source.tree.BindingPatternTree name -> {
                var local = names.get(element.apply(name.getVariable()));
                if (local == null || !local.type().equals(value.type())) throw diagnostic.apply(pattern, "a pattern variable has the type of the record or its component");
                output.add(new Store(local, new Read(value)));
            }
            case com.sun.source.tree.DeconstructionPatternTree record -> {
                if (!(value.type() instanceof NativeIr.ValueRecord layout) || layout.fields().size() != record.getNestedPatterns().size()) {
                    throw diagnostic.apply(pattern, "a record pattern in native code takes a record of primitives and records");
                }
                for (int index = 0; index < layout.fields().size(); index++) {
                    bind(record.getNestedPatterns().get(index), value.project(new NativeIr.Field(index)), output);
                }
            }
            case com.sun.source.tree.AnyPatternTree ignored -> { }
            default -> throw diagnostic.apply(pattern, "this pattern has no native form");
        }
    }

    /** The part of an expression that is evaluated before all others, down to an instanceof. */
    private static Tree first(ExpressionTree whole) {
        return switch (whole) {
            case ParenthesizedTree grouped -> first(grouped.getExpression());
            case com.sun.source.tree.BinaryTree binary -> first(binary.getLeftOperand());
            case com.sun.source.tree.ConditionalExpressionTree choice -> first(choice.getCondition());
            case AssignmentTree assignment when assignment.getVariable() instanceof IdentifierTree -> first(assignment.getExpression());
            case UnaryTree unary -> first(unary.getExpression());
            default -> whole;
        };
    }

    private boolean assigns(ExpressionTree whole, Element local) {
        boolean[] found = {false};
        new TreeScanner<Void, Void>() {
            @Override public Void visitAssignment(AssignmentTree assignment, Void ignored) {
                // The assignment that is the whole statement comes last.
                if (assignment != whole && assignment.getVariable() instanceof IdentifierTree && local.equals(element.apply(assignment.getVariable()))) found[0] = true;
                return super.visitAssignment(assignment, ignored);
            }
        }.scan(whole, null);
        return found[0];
    }

    /** Tells whether running the code may put another value in a field, or another row in the arrays of one. */
    JavaScalarControlFlow replacing(java.util.function.BiPredicate<Tree, Element> replacing) {
        this.replacing = replacing;
        return this;
    }

    private java.util.function.BiPredicate<Tree, Element> replacing = (code, field) -> true;

    /** Tells of a helper's array parameter whether the helper writes the array. */
    JavaScalarControlFlow writers(java.util.function.Predicate<javax.lang.model.element.VariableElement> writers) {
        this.writers = writers;
        return this;
    }

    private java.util.function.Predicate<javax.lang.model.element.VariableElement> writers = parameter -> false;

    private int line(Tree tree) {
        return lines == null ? 0 : lines.applyAsInt(tree);
    }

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

            // The lambda of each or pair is code in place: what it declares are locals of this function.
            @Override public Void visitMethodInvocation(com.sun.source.tree.MethodInvocationTree call, Void ignored) {
                if (!(inPlace(call) instanceof com.sun.source.tree.LambdaExpressionTree lambda)) return super.visitMethodInvocation(call, ignored);
                scan(call.getMethodSelect(), ignored);
                for (var given : call.getArguments().subList(0, call.getArguments().size() - 1)) scan(given, ignored);
                for (var parameter : lambda.getParameters()) visitVariable((VariableTree) parameter, ignored);
                return scan(lambda.getBody(), ignored);
            }

            private final Map<Element, ExpressionTree> over = new java.util.HashMap<>();

            private boolean holdsItems(ExpressionTree array) {
                while (array instanceof ParenthesizedTree grouped) array = grouped.getExpression();
                return array instanceof IdentifierTree && names.get(element.apply(array)) instanceof Local local
                        && element.apply(array).asType().getKind() == javax.lang.model.type.TypeKind.ARRAY && RustRegionSource.itemArray(local.type());
            }

            @Override public Void visitEnhancedForLoop(EnhancedForLoopTree repeat, Void ignored) {
                rows.add(element.apply(repeat.getVariable()));
                over.put(element.apply(repeat.getVariable()), repeat.getExpression());
                return super.visitEnhancedForLoop(repeat, ignored);
            }

            @Override public Void visitVariable(VariableTree declaration, Void ignored) {
                var symbol = element.apply(declaration);
                // A second name for a shared array: see the declaration statement.
                if (RustKernelEmitter.sharedArray(symbol.asType())) return null;
                var type = localType.apply(symbol.asType());
                ExpressionTree given = declaration.getInitializer();
                while (given instanceof ParenthesizedTree grouped) given = grouped.getExpression();
                if (type instanceof RustValue items && items.array() && given instanceof com.sun.source.tree.NewArrayTree) {
                    try {
                        type = expression(given).type();
                    } catch (IllegalArgumentException refused) {
                        // The declaration statement reports it.
                    }
                } else if (type instanceof RustValue item && item.owned() && (rows.contains(symbol) || given instanceof ArrayAccessTree)
                        && holdsItems(rows.contains(symbol) ? over.get(symbol) : ((ArrayAccessTree) given).getExpression())) {
                    // VecI32 v = all[i], or for (VecI32 v : all): another name for the element, which is lent to the local.
                    type = RustRegionSource.itemLent(item);
                }
                if (type instanceof OwnedArray array && (rows.contains(symbol) || given instanceof ArrayAccessTree)) {
                    // int[] row = grid[i], or for (int[] row : grid): another name for the row, which is lent to the local.
                    type = new Slice(array.element(), true, written(body, symbol, element, writers));
                } else if (type instanceof OwnedArray && given instanceof IdentifierTree | thisField(given) && names.get(element.apply(given)) instanceof Local source
                        && source.type() instanceof OwnedArray owned && !owned.fixed()) {
                    // The array of another variable, which ends there.
                    type = owned;
                } else
                // An array local has the form of the array it is given: [T; N] for a constant length, a Vec for
                // another or for one a helper made. The initializer sees the locals declared before it, as in Java.
                if (type instanceof OwnedArray && declaration.getInitializer() != null) {
                    try {
                        if (expression(declaration.getInitializer()).type() instanceof OwnedArray made) type = made;
                    } catch (IllegalArgumentException refused) {
                        // The declaration statement reports it.
                    }
                }
                if (type == null || !declaration.getModifiers().getAnnotations().isEmpty()) {
                    throw diagnostic.apply(declaration,
                            "scalar control-flow locals require unannotated primitive or Rust library value types");
                }
                if (type instanceof OwnedArray array && array.fixed()) lengths.put(symbol, given == null ? null : length(given));
                var local = new Local(prefix + "local" + locals.size(), type);
                locals.add(local);
                names.put(symbol, local);
                return null;
            }

            /** The constant length of an array that a [T; N] local holds: null before its first array, -1 when only rustc knows it. */
            private final Map<Element, Integer> lengths = new java.util.HashMap<>();

            private int length(ExpressionTree given) {
                try {
                    return expression(given) instanceof ArrayValue made ? made.length() : -1;
                } catch (IllegalArgumentException refused) {
                    return -1;
                }
            }

            /**
             * int[] a; a = new int[n]: the variable gets the form of the array it is given. One that is given arrays of
             * different lengths is a Vec, as one whose length is known only when the code runs.
             */
            @Override public Void visitAssignment(AssignmentTree assignment, Void ignored) {
                super.visitAssignment(assignment, ignored);
                if (!(assignment.getVariable() instanceof IdentifierTree target) || !lengths.containsKey(element.apply(target))) return null;
                var symbol = element.apply(target);
                var held = names.get(symbol);
                var before = lengths.get(symbol);
                ExpressionTree given = assignment.getExpression();
                Type made;
                try {
                    made = arrayVariable(given) instanceof Local source ? source.type() : expression(given).type();
                } catch (IllegalArgumentException refused) {
                    return null;     // The statement reports it.
                }
                if (made instanceof Slice row && before == null) made = new Slice(row.element(), true, written(body, symbol, element, writers));
                else if (made instanceof OwnedArray array && array.fixed()) {
                    int length = length(given);
                    if (before != null && before != length) made = new OwnedArray(array.element());
                    else lengths.put(symbol, length);
                } else if (!(made instanceof OwnedArray)) return null;
                if (!(made instanceof OwnedArray array && array.fixed())) lengths.remove(symbol);
                var local = new Local(held.name(), made);
                locals.set(locals.indexOf(held), local);
                names.put(symbol, local);
                return null;
            }
        }.scan(body, null);
        var statements = new ArrayList<Statement>();
        sequence(body, statements);
        // A block that yields nothing may end without a return statement.
        if (unit() && ScalarFlow.completes(statements)) statements.add(new Return(nothing()));
        return new Graph(new Signature(resultType, parameters.stream().map(Local::type).toList()),
                parameters, locals.stream().filter(local -> !scoped.contains(local)).toList(), statements);
    }

    /** The lambda of {@code array.each(x -> ...)} or {@code array.pair(i, j, (x, y) -> ...)}; null for any other call. */
    private com.sun.source.tree.LambdaExpressionTree inPlace(com.sun.source.tree.MethodInvocationTree call) {
        if (!RustKernelEmitter.sharedWork(element.apply(call))) return null;
        ExpressionTree work = call.getArguments().getLast();
        while (work instanceof ParenthesizedTree grouped) work = grouped.getExpression();
        if (work instanceof com.sun.source.tree.LambdaExpressionTree lambda) return lambda;
        throw diagnostic.apply(call, "each and pair take a lambda in native code: all.each(x -> ...)");
    }

    private boolean unit() {
        return resultType instanceof RustValue value && value.rust().equals("()");
    }

    /** Rust's unit value, for a return without a value. */
    private Expr nothing() {
        return new StaticCall("<()>::default", new Signature(resultType, List.of()), List.of());
    }

    /** The prelude's macro that lets two arrays change places. */
    private static final String EXCHANGE = "__rjc_swap!";

    private void sequence(List<? extends StatementTree> items, List<Statement> output) {
        for (int index = 0; index < items.size(); index++) {
            if (index + 2 < items.size() && exchange(items.subList(index, index + 3)) instanceof Statement exchanged) {
                output.add(exchanged);
                index += 2;
            } else {
                statement(items.get(index), null, output);
            }
        }
    }

    /**
     * {@code int[] t = a; a = b; b = t;} with a or b a field of the object: Rust's swap. An array cannot leave a field
     * that the method only borrows, but two can change places. The local ends here: rustc refuses a later use of it.
     */
    private Statement exchange(List<? extends StatementTree> three) {
        if (!(three.get(0) instanceof VariableTree kept) || !(three.get(1) instanceof ExpressionStatementTree second)
                || !(second.getExpression() instanceof AssignmentTree first) || !(three.get(2) instanceof ExpressionStatementTree third)
                || !(third.getExpression() instanceof AssignmentTree last)) return null;
        var a = arrayVariable(kept.getInitializer());
        var b = arrayVariable(first.getExpression());
        if (a == null || b == null || a.equals(b) || !a.type().equals(b.type()) || !(RustRegionSource.member(a) || RustRegionSource.member(b))
                || !a.equals(arrayVariable(first.getVariable())) || !b.equals(arrayVariable(last.getVariable()))
                || !(last.getExpression() instanceof IdentifierTree) || !element.apply(kept).equals(element.apply(last.getExpression()))) return null;
        refuseInLambda(three.get(1), a);
        refuseInLambda(three.get(2), b);
        var unit = new RustValue("()", "()");
        var done = new Local(prefix + "exchanged" + locals.size(), unit);
        locals.add(done);
        scoped.add(done);
        return new Scope(--blockLabels, List.of(done), List.of(new Store(done, new StaticCall(EXCHANGE,
                new Signature(unit, List.of(a.type(), b.type())), List.of(new Read(a), new Read(b)), false, StaticCall.Moves.ALL))));
    }

    /** The local or field of a Vec that an expression names; null for another expression. */
    private Local arrayVariable(ExpressionTree expression) {
        while (expression instanceof ParenthesizedTree grouped) expression = grouped.getExpression();
        return (expression instanceof IdentifierTree || thisField(expression)) && names.get(element.apply(expression)) instanceof Local local
                && local.type() instanceof OwnedArray array && !array.fixed() ? local : null;
    }

    /** A lambda runs inside another expression, which may be at work on the array that the lambda would replace. */
    private void refuseInLambda(Tree statement, Local array) {
        if (!prefix.isEmpty() && !array.name().startsWith(prefix)) {
            throw diagnostic.apply(statement, "a lambda does not put another array in a variable or a row of the method around it");
        }
    }

    /**
     * The value that a variable or an element of the type is given. A Vec moves out of the local that named it, which
     * rustc then refuses to read; a constant-length array becomes a Vec where a Vec is needed; a row is lent.
     */
    private Expr given(ExpressionTree expression, Type wanted) {
        if (wanted instanceof OwnedArray array && !array.fixed() && arrayVariable(expression) instanceof Local source) {
            if (RustRegionSource.member(source)) {
                throw diagnostic.apply(expression, "the array of a field has one name in native code: read and write its elements through the field, clone() it,"
                        + " or exchange it with another in three statements (t = a; a = b; b = t;)");
            }
            return new StaticCall("core::convert::identity", new Signature(wanted, List.of(wanted)), List.of(new Read(source)), false, StaticCall.Moves.ALL);
        }
        var value = expression(expression);
        RustKernelEmitter.requireOwnName(value, wanted, expression, diagnostic);
        if (wanted instanceof RustValue array && array.array() && !value.type().equals(wanted)) {
            throw diagnostic.apply(expression, "an array of library values is made where its variable is declared: VecI32[] all = new VecI32[n];");
        }
        if (wanted instanceof OwnedArray || wanted instanceof Slice) {
            if (wanted instanceof Slice && value instanceof Borrow row) {
                if (((Slice) wanted).mutable() && ((Read) row.array()).place().base().type() instanceof Slice lent && !lent.mutable()) {
                    throw diagnostic.apply(expression, "this row is written, and the array it belongs to is lent only to be read");
                }
                return new Borrow(row.array(), wanted);
            }
            value = vector(value, wanted);
            if (!value.type().equals(wanted)) {
                throw diagnostic.apply(expression, "this array has another form than the variable or row: a variable keeps the form of its first array,"
                        + " and a row of an array of arrays is a new array, not another row");
            }
        }
        return value;
    }

    /** A constant-length array as the Vec that is wanted; any other value as it is. */
    static Expr vector(Expr value, Type wanted) {
        return wanted instanceof OwnedArray array && !array.fixed() && !(value instanceof Read) && value.type() instanceof OwnedArray made && made.fixed()
                && made.element().equals(array.element())
                ? new StaticCall("Vec::from", new Signature(array, List.of(made)), List.of(value), false, StaticCall.Moves.ALL) : value;
    }

    /**
     * Whether the statements write an element of the array that the local names, or of a row of it that has a name,
     * themselves or through a helper.
     */
    static boolean written(List<? extends StatementTree> body, Element local, Function<Tree, Element> element,
                           java.util.function.Predicate<javax.lang.model.element.VariableElement> writers) {
        var named = new HashSet<Element>(Set.of(local));
        boolean[] found = {false};
        var scanner = new TreeScanner<Void, Void>() {
            /** Whether the expression is one of the named arrays or a row of one. */
            private boolean part(ExpressionTree expression, boolean whole) {
                while (expression instanceof ParenthesizedTree || expression instanceof ArrayAccessTree) {
                    whole |= expression instanceof ArrayAccessTree;
                    expression = expression instanceof ArrayAccessTree access ? access.getExpression() : ((ParenthesizedTree) expression).getExpression();
                }
                return whole && expression instanceof IdentifierTree && named.contains(element.apply(expression));
            }

            @Override public Void visitAssignment(AssignmentTree tree, Void ignored) {
                found[0] |= part(tree.getVariable(), false);
                return super.visitAssignment(tree, ignored);
            }

            @Override public Void visitCompoundAssignment(CompoundAssignmentTree tree, Void ignored) {
                found[0] |= part(tree.getVariable(), false);
                return super.visitCompoundAssignment(tree, ignored);
            }

            @Override public Void visitUnary(UnaryTree tree, Void ignored) {
                if (Set.of(Tree.Kind.PREFIX_INCREMENT, Tree.Kind.POSTFIX_INCREMENT, Tree.Kind.PREFIX_DECREMENT, Tree.Kind.POSTFIX_DECREMENT)
                        .contains(tree.getKind())) found[0] |= part(tree.getExpression(), false);
                return super.visitUnary(tree, ignored);
            }

            @Override public Void visitMethodInvocation(com.sun.source.tree.MethodInvocationTree call, Void ignored) {
                if (element.apply(call) instanceof javax.lang.model.element.ExecutableElement target) {
                    for (int index = 0; index < Math.min(call.getArguments().size(), target.getParameters().size()); index++) {
                        var parameter = target.getParameters().get(index);
                        if (parameter.asType().getKind() == javax.lang.model.type.TypeKind.ARRAY && part(call.getArguments().get(index), true)) {
                            found[0] |= writers.test(parameter);
                        }
                    }
                }
                return super.visitMethodInvocation(call, ignored);
            }

            // A row of a row that is written needs the writable row.
            @Override public Void visitVariable(VariableTree tree, Void ignored) {
                if (tree.getInitializer() instanceof ArrayAccessTree access && row(tree) && part(access, false)) named.add(element.apply(tree));
                return super.visitVariable(tree, ignored);
            }

            @Override public Void visitEnhancedForLoop(EnhancedForLoopTree tree, Void ignored) {
                if (row(tree.getVariable()) && part(tree.getExpression(), true)) named.add(element.apply(tree.getVariable()));
                return super.visitEnhancedForLoop(tree, ignored);
            }

            private boolean row(VariableTree tree) {
                return element.apply(tree).asType().getKind() == javax.lang.model.type.TypeKind.ARRAY;
            }
        };
        // A name is declared before its uses, so one pass finds the names of rows and what they write.
        scanner.scan(body, null);
        return found[0];
    }

    /**
     * Whether the code may run a method of the same object.
     */
    static boolean ownCall(Tree code, java.util.function.Function<Tree, Element> element) {
        boolean[] found = {false};
        new TreeScanner<Void, Void>() {
            @Override public Void visitMethodInvocation(com.sun.source.tree.MethodInvocationTree call, Void ignored) {
                if (call.getMethodSelect() instanceof IdentifierTree && element.apply(call) instanceof Element target
                        && !target.getModifiers().contains(javax.lang.model.element.Modifier.STATIC)) found[0] = true;
                return super.visitMethodInvocation(call, ignored);
            }

            @Override public Void visitMemberSelect(com.sun.source.tree.MemberSelectTree select, Void ignored) {
                if (thisField(select) && element.apply(select) instanceof javax.lang.model.element.VariableElement) return null;
                return super.visitMemberSelect(select, ignored);
            }

            @Override public Void visitIdentifier(IdentifierTree name, Void ignored) {
                if (name.getName().contentEquals("this")) found[0] = true;
                return null;
            }
        }.scan(code, null);
        return found[0];
    }

    /**
     * Refuses code that may replace the value of a field, or a row of its array, while an expression or a loop is at work on
     * it: Java takes the array of {@code data[next()]} before it calls next; native code reads the field after it.
     */
    static void requireSameArray(Local array, Element field, Tree code, java.util.function.BiPredicate<Tree, Element> replacing,
                                 BiFunction<Tree, String, IllegalArgumentException> diagnostic) {
        if (!RustRegionSource.member(array) || !(array.type() instanceof OwnedArray || array.type() instanceof RustValue value && value.owned())
                || !replacing.test(code, field)) return;
        throw diagnostic.apply(code, "a method that is called here puts another value in the field " + field.getSimpleName()
                + " while this statement uses it: call the method first and keep its result in a local");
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
            case WhileLoopTree repeat -> loop(label, List.of(), repeat.getCondition(), repeat.getStatement(), List.of(), false, output, line(repeat));
            case DoWhileLoopTree repeat -> loop(label, List.of(), repeat.getCondition(), repeat.getStatement(), List.of(), true, output, line(repeat));
            case ForLoopTree repeat -> loop(label, repeat.getInitializer(), repeat.getCondition(), repeat.getStatement(),
                    repeat.getUpdate(), false, output, line(repeat));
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
        match(switch (statement) {
            case VariableTree declaration -> declaration.getInitializer();
            case ExpressionStatementTree operation -> operation.getExpression();
            case ReturnTree ret -> ret.getExpression();
            case IfTree branch -> branch.getCondition();
            default -> null;
        }, output);
        switch (statement) {
            case BlockTree block -> {
                var declared = new ArrayList<Local>();
                for (var item : block.getStatements()) {
                    if (item instanceof VariableTree variable && names.containsKey(element.apply(variable))) declared.add(names.get(element.apply(variable)));
                }
                var body = new ArrayList<Statement>();
                sequence(block.getStatements(), body);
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
                    var local = names.get(element.apply(declaration));
                    var value = kept(given(declaration.getInitializer(), local.type()), output);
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
            case ExpressionStatementTree operation when operation.getExpression() instanceof com.sun.source.tree.MethodInvocationTree call
                    && inPlace(call) != null -> {
                if (call.getArguments().size() == 1) every(call, inPlace(call), output);
                else pair(call, inPlace(call), output);
            }
            case ExpressionStatementTree operation -> {
                if (operation.getExpression() instanceof com.sun.source.tree.MethodInvocationTree call
                        && RustKernelEmitter.sharedArray(element.apply(call), "set")) {
                    // Java evaluates the index and the value and then checks the index, as a simple array store does.
                    var array = sharedArray(((com.sun.source.tree.MemberSelectTree) call.getMethodSelect()).getExpression());
                    var index = PrimitiveSemantics.convert(expression(call.getArguments().get(0)), Primitive.I32);
                    var place = new Place(array).project(new Index(index));
                    var value = element(stored(call.getArguments().get(1)), place.type());
                    if (!place.type().equals(value.type())) throw diagnostic.apply(statement, "the value disagrees with the array's element type");
                    output.add(new WriteElement(place, null, value));
                } else {
                    effect(operation.getExpression(), statement, output);
                }
            }
            case ReturnTree ret when lambda != null -> {
                // javac allows no value here: the lambda of each gives none.
                lambda.continued = true;
                output.add(new Break(lambda.next));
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

    /** An expression that is a statement: a call or an assignment. */
    private void effect(ExpressionTree expression, Tree statement, List<Statement> output) {
        if (expression instanceof AssignmentTree write && write.getVariable() instanceof ArrayAccessTree access
                && access.getExpression() instanceof IdentifierTree array && names.get(element.apply(array)) instanceof Local items
                && items.type() instanceof RustValue form) {
            if (!RustRegionSource.itemArray(form)) throw diagnostic.apply(statement, "an array that a library function made keeps its elements");
            // The index, the value, the check of the index: Java's order.
            var index = keep(PrimitiveSemantics.convert(expression(access.getIndex()), Primitive.I32), output);
            ExpressionTree given = write.getExpression();
            while (given instanceof ParenthesizedTree grouped) given = grouped.getExpression();
            var local = given instanceof IdentifierTree || thisField(given) ? names.get(element.apply(given)) : null;
            if (local != null && RustRegionSource.member(local)) throw diagnostic.apply(given, "a value that a field holds stays with its object");
            if (local == null) local = keep(expression(given), output);
            if (!(local.type() instanceof RustValue value) || !RustRegionSource.items(value).equals(form)) {
                throw diagnostic.apply(given, "an array of library values takes a value that this method made: one that it received, or that another"
                        + " element holds, has one owner in native code");
            }
            var call = new StaticCall("__rjc_put_item", new Signature(new RustValue("()", "()"), List.of(form, Primitive.I32, value)),
                    List.of(new Read(items), new Read(index), new Read(local)), true, StaticCall.Moves.REST);
            var discarded = new Local(prefix + "discarded" + locals.size(), new RustValue("()", "()"));
            locals.add(discarded);
            output.add(new Store(discarded, call));
            return;
        }
        if (!(expression instanceof com.sun.source.tree.MethodInvocationTree call)) {
            output.add(assignment(expression, output));
            return;
        }
        // A call for its effect, such as Vec::push: the result goes to a local nothing reads.
        var value = expression(call);
        if (!(value instanceof StaticCall)) throw diagnostic.apply(statement, "expected a native call");
        var discarded = new Local(prefix + "discarded" + locals.size(), value.type());
        locals.add(discarded);
        // Dropped at the end of the statement, as Rust drops a statement's temporary
        // value: a Drain whose result is ignored releases its collection at once.
        scoped.add(discarded);
        output.add(new Scope(--blockLabels, List.of(discarded), List.of(new Store(discarded, value))));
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
        } else if (resultType instanceof OwnedArray result) {
            // An array the method made goes to the caller; one it received stays its owner's, as in returned values.
            var local = expression instanceof IdentifierTree || thisField(expression) ? names.get(element.apply(expression)) : null;
            if (local != null && RustRegionSource.member(local)) {
                throw diagnostic.apply(expression, "the array of a field stays with its object: return a clone() of it");
            }
            if (local != null && !(local.type() instanceof OwnedArray)) {
                throw diagnostic.apply(expression, "a native method returns an array that it made, not one that it received");
            }
            value = local != null ? new Read(local) : expression(expression);
            // [T; N] is copied into the Vec of the result.
            if (value.type() instanceof OwnedArray made && made.fixed() && made.element().equals(result.element())) {
                value = new StaticCall("Vec::from", new Signature(result, List.of(made)), List.of(value), false, StaticCall.Moves.ALL);
            }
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
                      List<? extends StatementTree> updates, boolean postTest, List<Statement> output, int line) {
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
        output.add(new Loop(target.exit, iteration, line));
    }

    /**
     * {@code for (T item : array)} over a local array or an array parameter (JLS 14.14.2): the array is
     * evaluated once, then per iteration the length test, the element read, the body and the index.
     */
    private void each(Name label, EnhancedForLoopTree repeat, List<Statement> output) {
        ExpressionTree source = repeat.getExpression();
        while (source instanceof ParenthesizedTree grouped) source = grouped.getExpression();
        Local array = source instanceof IdentifierTree || thisField(source) ? names.get(element.apply(source)) : null;
        boolean named = array != null;
        if (named) requireSameArray(array, element.apply(source), repeat.getStatement(), replacing, diagnostic);
        if (!named) {
            var value = expression(source);
            if (value.type() instanceof OwnedArray || value.type() instanceof Slice && value instanceof Borrow) array = keep(value, output);
        }
        boolean references = array != null && array.type() instanceof RustValue held && (held.array()
                || named && element.apply(source).asType().getKind() == javax.lang.model.type.TypeKind.ARRAY);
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
        Expr element = references ? RustRegionSource.arrayElement(array, item.type(), new Read(index))
                : new Read(new Place(array).project(new Index(new Read(index))));
        if (item.type() instanceof Slice row && row.mutable() && array.type() instanceof Slice lent && !lent.mutable()) {
            throw diagnostic.apply(repeat, "the rows of an array that this method only reads are written in the loop");
        }
        iteration.add(store(new Place(item), null, item.type() instanceof Slice ? new Borrow(element, item.type()) : element));
        if (target.continued) iteration.add(new Scope(target.next, statements));
        else iteration.addAll(statements);
        iteration.add(new Store(index, PrimitiveSemantics.binary(PrimitiveOperator.ADD, new Read(index), new Constant(1))));
        output.add(new Loop(target.exit, iteration, line(repeat)));
    }

    /**
     * {@code array.each(x -> ...)}, as the method in Java: per index a copy of the element, the body, and the copy put
     * back. The array is named by a parameter, so it and its length stay the same.
     */
    private void every(com.sun.source.tree.MethodInvocationTree call, com.sun.source.tree.LambdaExpressionTree work, List<Statement> output) {
        var array = written(call);
        var index = index(new Constant(0), output);
        var target = new Target(null, labels++, labels++, true);
        var iteration = new ArrayList<Statement>();
        iteration.add(new If(new Binary(PrimitiveOperator.LESS, new Read(index), new ArrayLength(NativeIr.Bundle.flat(List.of(array)).getFirst())),
                List.of(), List.of(new Break(target.exit))));
        onCopies(array, List.of(index), work, target, iteration);
        iteration.add(new Store(index, PrimitiveSemantics.binary(PrimitiveOperator.ADD, new Read(index), new Constant(1))));
        output.add(new Loop(target.exit, iteration, line(call)));
    }

    /** {@code array.pair(i, j, (a, b) -> ...)}, as the method in Java: both indexes, the check that they differ, two copies, the body, both put back. */
    private void pair(com.sun.source.tree.MethodInvocationTree call, com.sun.source.tree.LambdaExpressionTree work, List<Statement> output) {
        var array = written(call);
        var indexes = new ArrayList<Local>();
        for (var given : call.getArguments().subList(0, 2)) indexes.add(index(PrimitiveSemantics.convert(expression(given), Primitive.I32), output));
        var unit = new RustValue("()", "()");
        var checked = new Local(prefix + "discarded" + locals.size(), unit);
        locals.add(checked);
        output.add(new Store(checked, new StaticCall("__rjc_distinct", new Signature(unit, List.of(Primitive.I32, Primitive.I32)),
                indexes.stream().map(index -> (Expr) new Read(index)).toList(), true)));
        onCopies(array, indexes, work, new Target(null, labels++, labels++, true), output);
    }

    /** The array whose elements a call of each or pair changes. */
    private Local written(com.sun.source.tree.MethodInvocationTree call) {
        var array = sharedArray(((com.sun.source.tree.MemberSelectTree) call.getMethodSelect()).getExpression());
        if (!(NativeIr.Bundle.flat(List.of(array)).getFirst().type() instanceof Slice first) || !first.mutable()) {
            throw diagnostic.apply(call, "each and pair need a shared array that this code may write");
        }
        return array;
    }

    private Local index(Expr value, List<Statement> output) {
        var index = new Local(prefix + "local" + locals.size(), Primitive.I32);
        locals.add(index);
        output.add(new Store(index, value));
        return index;
    }

    /** The lambda's parameters as copies of the elements at the indexes, its body, and the copies put back. */
    private void onCopies(Local array, List<Local> indexes, com.sun.source.tree.LambdaExpressionTree work, Target target, List<Statement> output) {
        var items = work.getParameters().stream().map(parameter -> names.get(element.apply(parameter))).toList();
        boolean inColumns = array.type() instanceof NativeIr.Bundle;
        Type stored = array.type() instanceof NativeIr.Bundle bundle ? RustKernelEmitter.columnElement(bundle) : ((Slice) array.type()).element();
        String name = stored instanceof ValueRecord record ? record.name() : "";
        // An element that is no object cannot change, so it is not put back.
        boolean changes = items.getFirst().type() instanceof RustValue;
        // The copies live for one turn of the loop.
        var declared = new ArrayList<>(items);
        var element = new ArrayList<Statement>();
        for (int position = 0; position < items.size(); position++) {
            var arguments = columns(array, indexes.get(position));
            Expr read = inColumns ? new StaticCall("__rjc_columns_get_" + name, new Signature(stored, arguments.stream().map(Expr::type).toList()), arguments, true)
                    : new Read(new Place(array).project(new Index(new Read(indexes.get(position)))));
            element.add(store(new Place(items.get(position)), null, changes ? object(read, items.get(position).type()) : read));
        }
        var around = lambda;
        // break and continue cannot leave a lambda, so the targets outside stay out of reach through javac.
        lambda = target;
        var body = new ArrayList<Statement>();
        if (work.getBody() instanceof StatementTree block) statement(block, null, body);
        else effect((ExpressionTree) work.getBody(), work, body);
        lambda = around;
        if (target.continued) element.add(new Scope(target.next, body));
        else element.addAll(body);
        for (int position = 0; changes && position < items.size(); position++) {
            var value = element(new Read(items.get(position)), stored);
            if (inColumns) {
                var arguments = columns(array, indexes.get(position));
                arguments.add(value);
                var written = new Local(prefix + "discarded" + locals.size(), new RustValue("()", "()"));
                locals.add(written);
                declared.add(written);
                element.add(new Store(written, new StaticCall("__rjc_columns_set_" + name,
                        new Signature(written.type(), arguments.stream().map(Expr::type).toList()), arguments, true)));
            } else {
                element.add(new WriteElement(new Place(array).project(new Index(new Read(indexes.get(position)))), null, value));
            }
        }
        scoped.addAll(declared);
        output.add(new Scope(--blockLabels, declared, element));
    }

    /** The first arguments of the functions that read and write an element of columns. */
    private static List<Expr> columns(Local array, Local index) {
        var arguments = new ArrayList<Expr>();
        for (var column : NativeIr.Bundle.flat(List.of(array))) arguments.add(new Read(column));
        arguments.add(new Read(index));
        return arguments;
    }

    /** The value that set stores: an object of a Columnar class is read from its local, which the lowering of other expressions refuses. */
    private Expr stored(ExpressionTree expression) {
        while (expression instanceof ParenthesizedTree grouped) expression = grouped.getExpression();
        var local = expression instanceof IdentifierTree ? names.get(element.apply(expression)) : null;
        return local != null && local.type() instanceof RustValue value && value.owned() ? new Read(local) : expression(expression);
    }

    /**
     * An element as the object that it becomes, copied field by field as in {@link #element}: copied as a whole, the
     * object stays in memory and LLVM does not use vector instructions. A macro, because a function would take the whole struct.
     */
    static Expr object(Expr element, Type object) {
        return new StaticCall(RustKernelEmitter.COPY + ((ValueRecord) element.type()).name() + "!", new Signature(object, List.of(element.type())), List.of(element));
    }

    /**
     * An object of a Columnar class as the element that it becomes: the same struct. One that a local holds is copied
     * field by field. Copied as a whole, LLVM joined neighboring fields into one wide load after their separate stores,
     * for which the processor waits: a loop over 16 floats took 5.8 ns for each element in place of 0.1.
     */
    static Expr element(Expr value, Type element) {
        if (!(value.type() instanceof RustValue object) || !object.owned() || !(element instanceof ValueRecord record) || !object.rust().equals(record.name())) return value;
        return value instanceof Read read && read.place().projections().isEmpty() ? fields(new Place(new Local(read.place().base().name(), record)), record)
                : new StaticCall("core::convert::identity", new Signature(record, List.of(object)), List.of(value), false, StaticCall.Moves.ALL);
    }

    private static Expr fields(Place place, ValueRecord record) {
        var parts = new ArrayList<Expr>();
        for (int index = 0; index < record.fields().size(); index++) {
            var field = place.project(new Field(index));
            parts.add(record.fields().get(index) instanceof ValueRecord nested ? fields(field, nested) : new Read(field));
        }
        return new Construct(record, parts);
    }

    /** Whether a statement assigns the local itself, not an element of it. */
    private static boolean replaces(List<Statement> statements, Local local) {
        return statements.stream().anyMatch(statement -> switch (statement) {
            // An exchange puts another array in both of its variables.
            case Store store -> store.destination().equals(local) || store.value() instanceof StaticCall call && call.target().equals(EXCHANGE)
                    && call.arguments().contains(new Read(local));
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
            var place = destination(assignment.getVariable());
            if (place.type() instanceof OwnedArray) refuseInLambda(statement, place.base());
            requireSameArray(place, assignment.getVariable(), assignment.getExpression());
            return store(place, null, kept(given(assignment.getExpression(), place.type()), output));
        }
        if (statement instanceof CompoundAssignmentTree assignment) {
            requireSameArray(destination(assignment.getVariable()), assignment.getVariable(), assignment.getExpression());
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

    /** As the static form, for the array that an assignment writes an element of. */
    private void requireSameArray(Place place, ExpressionTree target, ExpressionTree value) {
        if (!place.element()) return;
        while (target instanceof ArrayAccessTree || target instanceof ParenthesizedTree) {
            target = target instanceof ArrayAccessTree access ? access.getExpression() : ((ParenthesizedTree) target).getExpression();
        }
        requireSameArray(place.base(), element.apply(target), value, replacing, diagnostic);
    }

    /** The array, or the row of an array of arrays, whose element is written. */
    private Place writtenArray(ExpressionTree expression, ExpressionTree whole) {
        while (expression instanceof ParenthesizedTree grouped) expression = grouped.getExpression();
        if (expression instanceof ArrayAccessTree access) return elementOf(writtenArray(access.getExpression(), whole), access);
        var array = expression instanceof IdentifierTree || thisField(expression) ? names.get(element.apply(expression)) : null;
        if (array == null || !(array.type() instanceof OwnedArray || array.type() instanceof Slice row && row.mutable())) {
            throw diagnostic.apply(whole, "array assignment requires fresh owned storage of primitives or records");
        }
        return new Place(array);
    }

    private Place elementOf(Place array, ArrayAccessTree access) {
        if (!(array.type() instanceof OwnedArray || array.type() instanceof Slice)) throw diagnostic.apply(access, "array assignment requires fresh owned storage of primitives or records");
        if (RustRegionSource.member(array.base())) {
            requireSameArray(array.project(new Index(new Constant(0))), access.getExpression(), access.getIndex());
        }
        return array.project(new Index(PrimitiveSemantics.convert(expression(access.getIndex()), Primitive.I32)));
    }

    private Place destination(ExpressionTree expression) {
        if (expression instanceof ParenthesizedTree grouped) return destination(grouped.getExpression());
        if (expression instanceof ArrayAccessTree access) {
            return elementOf(writtenArray(access.getExpression(), expression), access);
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
                        || local.type() instanceof OwnedArray || local.type() instanceof Slice && !RustRegionSource.parameter(local))) {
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
        // A record element of an owned array, or a row, is replaced whole.
        if (place.writableElement() && !(place.type() instanceof Primitive)) return new WriteElement(place, previous, value);
        if (!(place.type() instanceof Primitive)) {
            if (!place.type().equals(value.type())) throw new InvalidIr("a value store requires the same type");
            return new Store(place.base(), value);
        }
        var converted = PrimitiveSemantics.convert(value, (Primitive) place.type());
        return place.ownedPrimitiveElement() ? new WriteElement(place, previous, converted) : new Store(place.base(), converted);
    }
}
