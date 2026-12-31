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
        /** Whether a break without a label leaves it: a loop or a switch. */
        final boolean broken;
        boolean continued;

        Target(Name name, int exit, int next, boolean loop) { this(name, exit, next, loop, loop); }

        Target(Name name, int exit, int next, boolean loop, boolean broken) {
            this.broken = broken;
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

    /**
     * Receives the expressions that a statement evaluates before itself, with what stands for them in it: true for an
     * instanceof whose variables are assigned, the local that holds the value of a switch.
     */
    JavaScalarControlFlow matched(java.util.Map<Tree, Expr> matched, Function<Tree, javax.lang.model.type.TypeMirror> types) {
        this.matched = matched;
        this.types = types;
        return this;
    }

    /** Which String variables are Rust Strings of their own, not views (TextJoins). */
    JavaScalarControlFlow texts(java.util.function.Predicate<Element> ownsText) {
        this.ownsText = ownsText;
        return this;
    }

    private java.util.function.Predicate<Element> ownsText = ignored -> false;

    /** What the elements of a Java collection are in native code. */
    JavaScalarControlFlow elements(Function<javax.lang.model.type.TypeMirror, Type> elements) {
        this.elements = elements;
        return this;
    }

    private Function<javax.lang.model.type.TypeMirror, Type> elements = ignored -> null;

    /** Values that may be null: see NullFlow. */
    interface Boxes {
        /** The box that a variable is, null for one that is never null. */
        Type variable(Element variable);
        boolean may(ExpressionTree value);
        /** The value as this box, or as one of its own type when box is null. */
        Expr boxed(ExpressionTree value, RustValue box, Map<Element, Local> names);
        Expr shown(ExpressionTree part, Map<Element, Local> names);
    }

    private Boxes boxes;
    /** The map of each loop over entrySet(), by the variable of the loop. */
    private Map<Element, Local> loops = new java.util.HashMap<>();

    JavaScalarControlFlow boxes(Boxes boxes, Map<Element, Local> loops) {
        this.boxes = boxes;
        this.loops = loops;
        return this;
    }

    private boolean mayBeNull(ExpressionTree value) { return boxes != null && boxes.may(value); }

    private Expr boxed(ExpressionTree value, Type box) {
        effects(value);
        return boxes.boxed(value, (RustValue) box, names);
    }

    private static final String NULL_KEPT = "null has no form here in native code yet: test for null first, and give another value";

    private java.util.Map<Tree, Expr> matched = new java.util.HashMap<>();
    private Function<Tree, javax.lang.model.type.TypeMirror> types;

    /** The value of a switch expression goes to this local, by a yield that then leaves the scope of the switch. */
    private record Yielded(Local value, Type type, int exit) {}

    private final List<Yielded> yields = new ArrayList<>();

    /** What a statement evaluates before itself: see match and hoist. */
    private void before(ExpressionTree whole, List<Statement> output) {
        if (whole == null) return;
        hoist(whole, output);
        match(whole, output);
    }

    /**
     * Switch expressions: each gets a local for its value, and its cases run before the statement. That is Java's order
     * when the statement evaluates the switch first, and when all it reads before are locals that the switch leaves alone.
     */
    private void hoist(ExpressionTree whole, List<Statement> output) {
        var found = new ArrayList<com.sun.source.tree.SwitchExpressionTree>();
        new TreeScanner<Void, Void>() {
            @Override public Void visitSwitchExpression(com.sun.source.tree.SwitchExpressionTree choice, Void ignored) {
                found.add(choice);
                return null;
            }
            @Override public Void visitLambdaExpression(com.sun.source.tree.LambdaExpressionTree lambda, Void ignored) { return null; }
        }.scan(whole, null);
        for (var choice : found) {
            boolean ordered = target(whole) == null ? leads(whole, choice) : leads(given(whole), choice)
                    && (first(whole) == choice || unaffected(target(whole), choice, whole instanceof CompoundAssignmentTree));
            if (!ordered) {
                throw diagnostic.apply(choice, "native code evaluates a switch before the statement it is in: give its value a local variable of its own");
            }
            var type = localType.apply(types.apply(choice));
            if (type == null || type instanceof OwnedArray || type instanceof Slice || type instanceof RustValue value && value.access() != RustValue.Access.COPY) {
                throw diagnostic.apply(choice, "a switch expression in native code yields a primitive, a String, a record or a library value that is copied");
            }
            var value = new Local(prefix + "local" + locals.size(), type);
            locals.add(value);
            var result = new Yielded(value, type, labels++);
            choose(choice.getExpression(), choice.getCases(), null, result, output);
            matched.put(choice, new Read(value));
        }
    }

    /** Whether an expression evaluates the switch first, or after nothing but values that the switch leaves alone. */
    private boolean leads(ExpressionTree whole, com.sun.source.tree.SwitchExpressionTree choice) {
        return whole == choice || switch (whole) {
            case ParenthesizedTree grouped -> leads(grouped.getExpression(), choice);
            case UnaryTree unary -> leads(unary.getExpression(), choice);
            case com.sun.source.tree.TypeCastTree cast -> leads(cast.getExpression(), choice);
            case com.sun.source.tree.ConditionalExpressionTree branch -> leads(branch.getCondition(), choice);
            case com.sun.source.tree.BinaryTree binary -> leads(binary.getLeftOperand(), choice)
                    || !Set.of(Tree.Kind.CONDITIONAL_AND, Tree.Kind.CONDITIONAL_OR).contains(binary.getKind())
                            && plain(binary.getLeftOperand(), choice) && leads(binary.getRightOperand(), choice);
            default -> false;
        };
    }

    private static ExpressionTree target(ExpressionTree whole) {
        return whole instanceof AssignmentTree assignment ? assignment.getVariable() : whole instanceof CompoundAssignmentTree update ? update.getVariable() : null;
    }

    private static ExpressionTree given(ExpressionTree whole) {
        return whole instanceof AssignmentTree assignment ? assignment.getExpression() : ((CompoundAssignmentTree) whole).getExpression();
    }

    /** Whether what an assignment reads of its target before the value is the same after the switch: x += ..., a[i + 1] = ... */
    private boolean unaffected(ExpressionTree target, com.sun.source.tree.SwitchExpressionTree choice, boolean update) {
        while (target instanceof ParenthesizedTree grouped) target = grouped.getExpression();
        // a[i] += value checks the index before the value is evaluated.
        if (target instanceof ArrayAccessTree access) return !update && plain(access.getExpression(), choice) && plain(access.getIndex(), choice);
        return plain(target, choice);
    }

    private boolean plain(ExpressionTree part, Tree code) {
        return switch (part) {
            case ParenthesizedTree grouped -> plain(grouped.getExpression(), code);
            case com.sun.source.tree.LiteralTree ignored -> true;
            case com.sun.source.tree.BinaryTree binary -> Set.of(Tree.Kind.PLUS, Tree.Kind.MINUS, Tree.Kind.MULTIPLY).contains(binary.getKind())
                    && plain(binary.getLeftOperand(), code) && plain(binary.getRightOperand(), code);
            default -> (part instanceof IdentifierTree || thisField(part)) && names.get(element.apply(part)) instanceof Local local
                    && !assigns(code, element.apply(part)) && !(RustRegionSource.member(local) && ownCall(code, element));
        };
    }

    /** A switch statement (result null) or expression. label is that of the statement, for break. */
    private void choose(ExpressionTree on, List<? extends com.sun.source.tree.CaseTree> cases, Name label, Yielded result, List<Statement> output) {
        before(on, output);
        var selector = keep(kept(expression(on), output), output);
        int exit = result == null ? labels++ : result.exit();
        var target = new Target(label, exit, -1, false, result == null);
        if (result == null) targets.add(target);
        else yields.add(result);
        var declared = new ArrayList<Local>();
        for (var one : cases) {
            if (one.getStatements() == null) continue;
            for (var item : one.getStatements()) {
                if (item instanceof VariableTree variable && names.containsKey(element.apply(variable))) declared.add(names.get(element.apply(variable)));
            }
        }
        var body = selector.type() instanceof NativeIr.ValueRecord ? patterns(selector, cases, exit) : constants(selector, cases, result != null, exit);
        if (result == null) targets.removeLast();
        else yields.removeLast();
        declared.replaceAll(local -> locals.stream().filter(now -> now.name().equals(local.name())).findFirst().orElse(local));
        scoped.addAll(declared);
        output.add(new Scope(exit, declared, body));
    }

    /** The statements of one case; the value of an arrow case is a yield. */
    private List<Statement> body(com.sun.source.tree.CaseTree one) {
        var body = new ArrayList<Statement>();
        if (one.getStatements() != null) sequence(one.getStatements(), body);
        else if (one.getBody() instanceof ExpressionTree value) yielded(value, body);
        else statement((StatementTree) one.getBody(), null, body);
        return body;
    }

    private void yielded(ExpressionTree value, List<Statement> output) {
        before(value, output);
        var result = yields.getLast();
        output.add(store(new Place(result.value()), null, kept(given(value, result.type()), output)));
        output.add(new Break(result.exit()));
    }

    private static boolean nothing(ExpressionTree label) {
        while (label instanceof ParenthesizedTree grouped) label = grouped.getExpression();
        return label.getKind() == Tree.Kind.NULL_LITERAL;
    }

    private List<Statement> constants(Local selector, List<? extends com.sun.source.tree.CaseTree> cases, boolean expression, int exit) {
        boolean constant = selector.type() instanceof RustValue value && value.access() == RustValue.Access.COPY;
        if (!(selector.type() instanceof Primitive) && !constant) throw diagnostic.apply(cases.getFirst(), "a switch in native code is on an integer, a char, a String, a library enum or a record");
        record Group(List<Expr> values, boolean otherwise, List<Statement> body, boolean arrow) {}
        var groups = new ArrayList<Group>();
        var values = new ArrayList<Expr>();
        boolean otherwise = false, any = false;
        for (int at = 0; at < cases.size(); at++) {
            var one = cases.get(at);
            for (var label : one.getLabels()) {
                switch (label) {
                    case com.sun.source.tree.DefaultCaseLabelTree ignored -> otherwise = true;
                    case com.sun.source.tree.ConstantCaseLabelTree given -> {
                        if (nothing(given.getConstantExpression())) continue;          // a native value is never null
                        var value = expression(given.getConstantExpression());
                        if (selector.type() instanceof Primitive primitive) value = label(value, primitive);
                        if (!(selector.type() instanceof Primitive && value.type() instanceof Primitive) && !value.type().equals(selector.type())) throw diagnostic.apply(label, "a case label has the type of the switch");
                        values.add(value);
                    }
                    default -> throw diagnostic.apply(label, "a pattern in a native switch takes a record apart");
                }
            }
            any |= otherwise;
            // case 1: case 2: ... is one case with two values.
            if (one.getStatements() != null && one.getStatements().isEmpty() && at + 1 < cases.size()) continue;
            groups.add(new Group(List.copyOf(values), otherwise, body(one), one.getStatements() == null));
            values.clear();
            otherwise = false;
        }
        // A switch expression without default names every constant of its enum: the last case needs no test.
        if (expression && !any && !groups.isEmpty()) {
            var last = groups.removeLast();
            groups.add(new Group(last.values(), true, last.body(), last.arrow()));
        }
        boolean falls = false;
        for (int at = 0; at + 1 < groups.size(); at++) falls |= !groups.get(at).arrow() && ScalarFlow.completes(groups.get(at).body());
        var choices = new ArrayList<ScalarFlow.Switch.Case>();
        List<Statement> other = List.of();
        var entries = new ArrayList<Integer>();
        for (var group : groups) {
            entries.add(falls ? labels++ : -1);
            List<Statement> chosen = falls ? List.of(new Break(entries.getLast())) : group.body();
            if (group.otherwise()) other = chosen;
            else if (!group.values().isEmpty()) choices.add(choice(selector, group.values(), chosen));
        }
        if (falls && groups.stream().noneMatch(Group::otherwise)) other = List.of(new Break(exit));
        List<Statement> all = List.of(new ScalarFlow.Switch(selector, choices, other));
        if (!falls) return all;
        // 'b: { 'a: { match x { 1 => break 'a, 2 => break 'b } } body of 1 } body of 2: each body runs into the next.
        for (int at = 0; at < groups.size(); at++) {
            var around = new ArrayList<Statement>(List.of(new Scope(entries.get(at), all)));
            around.addAll(groups.get(at).body());
            all = around;
        }
        return all;
    }

    /** case 98 of a char, case 'a' of an int: the constant in the type of the switch, which javac has checked it fits. */
    private static Expr label(Expr value, Primitive type) {
        if (!(value instanceof Constant constant)) return value;
        if (!(constant.value() instanceof Number || constant.value() instanceof Character)) return value;
        int number = constant.value() instanceof Character character ? character : ((Number) constant.value()).intValue();
        return switch (type) {
            case I8 -> new Constant(type, (byte) number);
            case I16 -> new Constant(type, (short) number);
            case U16 -> new Constant(type, (char) number);
            case I32 -> new Constant(type, number);
            default -> value;
        };
    }

    private static ScalarFlow.Switch.Case choice(Local selector, List<Expr> values, List<Statement> body) {
        if (values.stream().allMatch(value -> value instanceof Constant || value instanceof NativeIr.Text)) return new ScalarFlow.Switch.Case(values, null, body);
        Expr test = null;
        for (var value : values) {
            Expr same = selector.type() instanceof Primitive ? PrimitiveSemantics.binary(PrimitiveOperator.EQUAL, new Read(selector), value)
                    : new StaticCall("__rjc_same", new Signature(Primitive.BOOL, List.of(selector.type(), selector.type())), List.of(new Read(selector), value));
            test = test == null ? same : new Binary(PrimitiveOperator.CONDITIONAL_OR, test, same);
        }
        return new ScalarFlow.Switch.Case(null, test, body);
    }

    /** case P(int a, long b) when a > b: a record always has its type, so only the guards choose. */
    private List<Statement> patterns(Local selector, List<? extends com.sun.source.tree.CaseTree> cases, int exit) {
        var output = new ArrayList<Statement>();
        for (var one : cases) {
            boolean taken = false;
            for (var label : one.getLabels()) {
                switch (label) {
                    case com.sun.source.tree.DefaultCaseLabelTree ignored -> taken = true;
                    case com.sun.source.tree.PatternCaseLabelTree given -> {
                        bind(given.getPattern(), new Place(selector), output);
                        taken = true;
                    }
                    case com.sun.source.tree.ConstantCaseLabelTree given when nothing(given.getConstantExpression()) -> { }
                    default -> throw diagnostic.apply(label, "a switch on a record has patterns");
                }
            }
            if (!taken) continue;
            if (one.getGuard() != null) before(one.getGuard(), output);
            var guard = one.getGuard() == null ? new Constant(Primitive.BOOL, true) : expression(one.getGuard());
            var body = body(one);
            if (one.getStatements() != null && one != cases.getLast() && ScalarFlow.completes(body)) {
                throw diagnostic.apply(one, "a case with a pattern ends with break, yield or return in native code");
            }
            if (guard instanceof Constant fixed && Boolean.TRUE.equals(fixed.value())) {
                output.addAll(body);
                return output;
            }
            if (ScalarFlow.completes(body)) body.add(new Break(exit));
            output.add(new If(guard, body, List.of()));
        }
        return output;
    }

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
            // The statements of its cases do this for themselves.
            @Override public Void visitSwitchExpression(com.sun.source.tree.SwitchExpressionTree choice, Void ignored) { return null; }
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
            matched.put(test, new Constant(Primitive.BOOL, true));
        }
    }

    private void bind(com.sun.source.tree.PatternTree pattern, Place value, List<Statement> output) {
        switch (pattern) {
            case com.sun.source.tree.BindingPatternTree name when name.getVariable().getName().isEmpty() -> { }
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

    /** The part of an expression that is evaluated before all others, down to an instanceof or a switch. */
    private static Tree first(ExpressionTree whole) {
        return switch (whole) {
            case ParenthesizedTree grouped -> first(grouped.getExpression());
            case com.sun.source.tree.BinaryTree binary -> first(binary.getLeftOperand());
            case com.sun.source.tree.ConditionalExpressionTree choice -> first(choice.getCondition());
            case AssignmentTree assignment when assignment.getVariable() instanceof IdentifierTree -> first(assignment.getExpression());
            case AssignmentTree assignment when thisField(assignment.getVariable()) -> first(assignment.getExpression());
            case UnaryTree unary -> first(unary.getExpression());
            case com.sun.source.tree.TypeCastTree cast -> first(cast.getExpression());
            default -> whole;
        };
    }

    private boolean assigns(Tree whole, Element local) {
        boolean[] found = {false};
        new TreeScanner<Void, Void>() {
            private void target(ExpressionTree written) {
                while (written instanceof ParenthesizedTree grouped) written = grouped.getExpression();
                if ((written instanceof IdentifierTree || thisField(written)) && local.equals(element.apply(written))) found[0] = true;
            }

            @Override public Void visitCompoundAssignment(CompoundAssignmentTree update, Void ignored) {
                target(update.getVariable());
                return super.visitCompoundAssignment(update, ignored);
            }

            @Override public Void visitUnary(UnaryTree unary, Void ignored) {
                if (Set.of(Tree.Kind.PREFIX_INCREMENT, Tree.Kind.PREFIX_DECREMENT, Tree.Kind.POSTFIX_INCREMENT, Tree.Kind.POSTFIX_DECREMENT).contains(unary.getKind())) {
                    target(unary.getExpression());
                }
                return super.visitUnary(unary, ignored);
            }

            @Override public Void visitAssignment(AssignmentTree assignment, Void ignored) {
                // The assignment that is the whole statement comes last.
                if (assignment != whole) target(assignment.getVariable());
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
        names = ConstantTables.copy(parameters);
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
        // A String parameter that is assigned a new text is a copy, which the method owns.
        var copies = new ArrayList<Statement>();
        names.replaceAll((symbol, parameter) -> {
            if (!parameter.type().equals(Text.TYPE) || !ownsText.test(symbol)) return parameter;
            var own = new Local(prefix + "local" + locals.size(), RustRegionSource.TEXT_RESULT);
            locals.add(own);
            copies.add(new Store(own, RustRegionSource.copyText(new Read(parameter))));
            return own;
        });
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
                        && element.apply(array).asType().getKind() == javax.lang.model.type.TypeKind.ARRAY && RustRegionSource.itemArray(local.type()) && !JavaTexts.array(local.type());
            }

            @Override public Void visitEnhancedForLoop(EnhancedForLoopTree repeat, Void ignored) {
                rows.add(element.apply(repeat.getVariable()));
                over.put(element.apply(repeat.getVariable()), repeat.getExpression());
                return super.visitEnhancedForLoop(repeat, ignored);
            }

            @Override public Void visitTry(com.sun.source.tree.TryTree attempt, Void ignored) {
                if (!attempt.getResources().isEmpty()) {
                    throw diagnostic.apply(attempt, "a try with resources has no form in native code: Rust closes a value at the end of its block; for another order call drop in a finally");
                }
                return super.visitTry(attempt, ignored);
            }

            @Override public Void visitCatch(com.sun.source.tree.CatchTree handler, Void ignored) {
                var caught = new Local(prefix + "caught" + locals.size(), RustRegionSource.CAUGHT);
                locals.add(caught);
                scoped.add(caught);         // The handler declares it.
                names.put(element.apply(handler.getParameter()), caught);
                return scan(handler.getBlock(), ignored);
            }

            @Override public Void visitVariable(VariableTree declaration, Void ignored) {
                // The variables of a pattern or of a case in the initializer.
                scan(declaration.getInitializer(), ignored);
                if (declaration.getName().isEmpty()) return null;       // var _
                var symbol = element.apply(declaration);
                // A second name for a shared array: see the declaration statement.
                if (RustKernelEmitter.sharedArray(symbol.asType())) return null;
                var box = boxes == null ? null : boxes.variable(symbol);
                var type = box != null ? box : ownsText.test(symbol) ? RustRegionSource.TEXT_RESULT : localType.apply(symbol.asType());
                if (rows.contains(symbol) && types != null && JavaCollections.view(over.get(symbol), types) instanceof JavaCollections.View view && view.owner().equals("EntrySet")) type = JavaCollections.AT;
                // An iterator over a map, a set or a queue is another one than that of a list: the value says which.
                if (type instanceof RustValue cursor && cursor.rust().startsWith("RjcCursor<") && declaration.getInitializer() != null) {
                    try {
                        type = expression(declaration.getInitializer()).type();
                    } catch (IllegalArgumentException refused) {
                        // The declaration statement reports it.
                    }
                }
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
                    var declared = symbol.asType();
                    if (type == null && declared instanceof javax.lang.model.type.DeclaredType collection && collection.asElement() instanceof javax.lang.model.element.TypeElement named
                            && JavaCollections.owner(named.getQualifiedName().toString()) != null) {
                        throw diagnostic.apply(declaration, "the elements of a Java collection in native code are numbers, booleans, chars, Strings and records so far, and " + declared + " has others");
                    }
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
        watch(body);
        var statements = copies;
        sequence(body, statements);
        // A block that yields nothing may end without a return statement.
        if (unit() && ScalarFlow.completes(statements)) statements.add(new Return(nothing()));
        return new Graph(new Signature(resultType, parameters.stream().map(Local::type).toList()),
                parameters, locals.stream().filter(local -> !scoped.contains(local)).toList(), statements, written);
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
        if (JavaCollections.boxed(wanted)) return boxed(expression, wanted);
        if (!(wanted instanceof Primitive) && (TextJoins.bare(expression).getKind() == Tree.Kind.NULL_LITERAL || mayBeNull(expression))) throw diagnostic.apply(expression, NULL_KEPT);
        if (wanted instanceof OwnedArray array && !array.fixed() && arrayVariable(expression) instanceof Local source) {
            if (RustRegionSource.member(source)) {
                throw diagnostic.apply(expression, "the array of a field has one name in native code: read and write its elements through the field, clone() it,"
                        + " or exchange it with another in three statements (t = a; a = b; b = t;)");
            }
            return new StaticCall("core::convert::identity", new Signature(wanted, List.of(wanted)), List.of(new Read(source)), false, StaticCall.Moves.ALL);
        }
        var value = expression(expression);
        if (wanted.equals(RustRegionSource.TEXT_RESULT) && value.type().equals(Text.TYPE)) return RustRegionSource.copyText(value);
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
        before(switch (statement) {
            case VariableTree declaration -> declaration.getInitializer();
            case ExpressionStatementTree operation -> operation.getExpression();
            case ReturnTree ret -> ret.getExpression();
            case IfTree branch -> branch.getCondition();
            case com.sun.source.tree.ThrowTree thrown when message(thrown) != null -> message(thrown);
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
            case com.sun.source.tree.SwitchTree choice -> choose(choice.getExpression(), choice.getCases(), null, null, output);
            case com.sun.source.tree.ThrowTree again when named(bare(again.getExpression())) instanceof Local caught && caught(caught) -> output.add(new ScalarFlow.Rethrow(caught));
            case com.sun.source.tree.ThrowTree thrown -> output.add(thrown(thrown));
            case com.sun.source.tree.TryTree attempt -> attempt(attempt, output);
            case com.sun.source.tree.YieldTree result -> yielded(result.getValue(), output);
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
                    forget(declaration, output);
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

    private static final String THROWN = java.util.Arrays.stream(dev.rjc.runtime.bridge.Thrown.values()).filter(kind -> kind != dev.rjc.runtime.bridge.Thrown.PANIC).map(kind -> kind.type().getSimpleName())
            .collect(java.util.stream.Collectors.joining(", "));

    static boolean caught(Local local) {
        return local.type().equals(RustRegionSource.CAUGHT);
    }

    private static final int OUT_OF_MEMORY = 1 << 30;
    private static final List<Class<?>> ABOVE = List.of(Throwable.class, Exception.class, Error.class, VirtualMachineError.class, LinkageError.class, OutOfMemoryError.class);

    /** The classes that a catch takes, as __rjc_fault_class numbers them. */
    private int classes(VariableTree parameter) {
        var given = parameter.getType() instanceof com.sun.source.tree.UnionTypeTree union ? union.getTypeAlternatives() : List.of(parameter.getType());
        int classes = 0;
        for (var one : given) {
            String name = String.valueOf(types.apply(one));
            var type = java.util.stream.Stream.concat(ABOVE.stream(), java.util.Arrays.stream(dev.rjc.runtime.bridge.Thrown.values()).map(dev.rjc.runtime.bridge.Thrown::type))
                    .filter(known -> known.getName().equals(name)).findFirst()
                    .orElseThrow(() -> diagnostic.apply(one, "native code never throws " + name + ": it catches " + THROWN + ", OutOfMemoryError, dev.rjc.rust.Panic, dev.rjc.rust.RustException"
                            + " and the classes above them"));
            for (var kind : dev.rjc.runtime.bridge.Thrown.values()) if (type.isAssignableFrom(kind.type())) classes |= 1 << kind.ordinal();
            if (type.isAssignableFrom(OutOfMemoryError.class)) classes |= OUT_OF_MEMORY;
        }
        return classes;
    }

    private void attempt(com.sun.source.tree.TryTree attempt, List<Statement> output) {
        if (attempt.getFinallyBlock() == null) {
            guarded(attempt, output);
            return;
        }
        int before = locals.size();
        var body = new ArrayList<Statement>();
        if (attempt.getCatches().isEmpty()) simple(attempt.getBlock(), body);
        else guarded(attempt, body);
        var own = own(before);
        output.add(new ScalarFlow.Try(own, body, List.of(), nested(attempt.getFinallyBlock())));
    }

    private void guarded(com.sun.source.tree.TryTree attempt, List<Statement> output) {
        int before = locals.size();
        var body = nested(attempt.getBlock());
        var own = own(before);
        var catches = new ArrayList<ScalarFlow.Try.Catch>();
        for (var handler : attempt.getCatches()) {
            catches.add(new ScalarFlow.Try.Catch(classes(handler.getParameter()), names.get(element.apply(handler.getParameter())), nested(handler.getBlock())));
        }
        output.add(new ScalarFlow.Try(own, body, catches, null));
    }

    /** The locals that the lowering of a body added and that no block of it declares: the closure declares them, since views of them end in it. */
    private List<Local> own(int before) {
        var own = locals.subList(before, locals.size()).stream().filter(local -> !scoped.contains(local)).toList();
        scoped.addAll(own);
        return own;
    }

    /** The message of {@code throw new X(message)}; null when there is none, or when the statement has another form. */
    private static ExpressionTree message(com.sun.source.tree.ThrowTree statement) {
        return bare(statement.getExpression()) instanceof com.sun.source.tree.NewClassTree made && made.getArguments().size() == 1
                ? made.getArguments().getFirst() : null;
    }

    private static ExpressionTree bare(ExpressionTree expression) {
        while (expression instanceof ParenthesizedTree grouped) expression = grouped.getExpression();
        return expression;
    }

    private Statement thrown(com.sun.source.tree.ThrowTree statement) {
        if (!(bare(statement.getExpression()) instanceof com.sun.source.tree.NewClassTree made) || made.getClassBody() != null) {
            throw diagnostic.apply(statement, "native code throws an exception that it makes in the same statement: throw new IllegalStateException(\"...\");");
        }
        var type = types.apply(made).toString();
        // A Panic is Rust's own: its message is the text that Rust gave it.
        var kind = java.util.Arrays.stream(dev.rjc.runtime.bridge.Thrown.values()).filter(one -> one != dev.rjc.runtime.bridge.Thrown.PANIC && one.type().getName().equals(type)).findFirst()
                .orElseThrow(() -> diagnostic.apply(statement, "native code cannot throw " + type + ": it throws " + THROWN + ". Throw another exception in a @Jvm method"));
        if (made.getArguments().isEmpty()) return new Throw(kind, null);
        if (made.getArguments().size() != 1 || !text(made.getArguments().getFirst())) {
            throw diagnostic.apply(statement, "an exception of native code has a String as its message, or nothing: no cause and no number");
        }
        // A float or a double becomes a text first: Rust writes it in another form than Java.
        return new Throw(kind, parts(made.getArguments().getFirst()).stream().map(part -> Throw.said(part.type()) ? part : TextJoins.join(List.of(part))).toList());
    }

    private boolean text(ExpressionTree expression) {
        return types.apply(expression) instanceof javax.lang.model.type.TypeMirror type && type.toString().equals("java.lang.String");
    }

    static final String NEW_TEXT = "a lambda in native code gives back a String that something else holds, not a new one: give a RustString (RustString.from(...))";

    /** The parts of a text that + joins. */
    private List<Expr> parts(ExpressionTree expression) {
        return TextJoins.parts(expression, part -> {
            effects(part);
            return boxes != null ? boxes.shown(part, names) : expression(part);
        }, this::named, types, diagnostic);
    }

    private Local named(ExpressionTree expression) {
        return expression instanceof IdentifierTree || thisField(expression) ? names.get(element.apply(expression)) : null;
    }

    /** An expression that is a statement: a call or an assignment. */
    private void effect(ExpressionTree expression, Tree statement, List<Statement> output) {
        change(expression, statement, output);
        if (assigns(expression)) forget(assigned(expression), output);
    }

    /** The locals beside the String variables that a loop reads by index (RjcSeen in rust/java_text.rs). */
    private final Map<Element, Local> seen = new java.util.HashMap<>();

    /**
     * for (int i = 0; i < text.length(); i++) text.charAt(i): a Rust text is found byte by byte, so each such variable gets a
     * local that knows the place of the last character. It starts again wherever the variable gets another text ({@link #forget}).
     */
    private void watch(List<? extends StatementTree> body) {
        new TreeScanner<Void, Void>() {
            private int loops;

            private Void inside(Runnable scan) {
                loops++;
                scan.run();
                loops--;
                return null;
            }

            @Override public Void visitForLoop(ForLoopTree loop, Void ignored) { return inside(() -> super.visitForLoop(loop, null)); }
            @Override public Void visitWhileLoop(WhileLoopTree loop, Void ignored) { return inside(() -> super.visitWhileLoop(loop, null)); }
            @Override public Void visitDoWhileLoop(DoWhileLoopTree loop, Void ignored) { return inside(() -> super.visitDoWhileLoop(loop, null)); }
            @Override public Void visitEnhancedForLoop(EnhancedForLoopTree loop, Void ignored) { return inside(() -> super.visitEnhancedForLoop(loop, null)); }
            // It may run on another thread, and has a function of its own.
            @Override public Void visitLambdaExpression(com.sun.source.tree.LambdaExpressionTree lambda, Void ignored) { return null; }

            @Override public Void visitMethodInvocation(com.sun.source.tree.MethodInvocationTree call, Void ignored) {
                if (loops > 0 && call.getMethodSelect() instanceof com.sun.source.tree.MemberSelectTree select && select.getExpression() instanceof IdentifierTree name
                        && JavaTexts.place(select.getIdentifier().toString(), call.getArguments().size()) != null && TextJoins.text(element.apply(name).asType())
                        && names.get(element.apply(name)) instanceof Local text && (text.type().equals(Text.TYPE) || text.type().equals(RustRegionSource.TEXT_RESULT))) {
                    var place = seen.computeIfAbsent(element.apply(name), symbol -> {
                        var local = new Local(prefix + "local" + locals.size(), JavaTexts.SEEN);
                        locals.add(local);
                        return local;
                    });
                    matched.put(name, new Read(place));
                }
                return super.visitMethodInvocation(call, ignored);
            }
        }.scan(body, null);
    }

    /** The variable has another text now. */
    private void forget(Tree variable, List<Statement> output) {
        while (variable instanceof ParenthesizedTree grouped) variable = grouped.getExpression();
        var place = variable instanceof IdentifierTree || variable instanceof VariableTree ? seen.get(element.apply(variable)) : null;
        if (place != null) output.add(new Store(place, new StaticCall("RjcSeen::default", new Signature(JavaTexts.SEEN, List.of()), List.of())));
    }

    /** The body of a loop over elements, whose variable has the next one. */
    private List<Statement> each(EnhancedForLoopTree repeat) {
        var statements = new ArrayList<Statement>();
        forget(repeat.getVariable(), statements);
        statements.addAll(nested(repeat.getStatement()));
        return statements;
    }

    private void change(ExpressionTree expression, Tree statement, List<Statement> output) {
        if (assigns(expression) && assigned(expression) instanceof ArrayAccessTree access && names.get(element.apply(access.getExpression())) instanceof Local texts && JavaTexts.array(texts.type())) {
            // The index, the value, the check of the index: Java's order.
            var index = keep(PrimitiveSemantics.convert(expression(access.getIndex()), Primitive.I32), output);
            var box = JavaCollections.box(RustRegionSource.TEXT_RESULT);
            Expr value;
            if (expression instanceof AssignmentTree write) {
                value = boxed(write.getExpression(), box);
            } else {
                var before = new StaticCall("__rjc_texts_box", new Signature(box, List.of(texts.type(), Primitive.I32)), List.of(new Read(texts), new Read(index)), true);
                var all = new ArrayList<Expr>(List.of(RustRegionSource.textOf(new StaticCall("__rjc_shown", new Signature(RustRegionSource.TEXT_RESULT, List.of(box)), List.of(before), false, StaticCall.Moves.ALL))));
                all.addAll(parts(((CompoundAssignmentTree) expression).getExpression()));
                value = new StaticCall("__rjc_box", new Signature(box, List.of(RustRegionSource.TEXT_RESULT)), List.of(RustRegionSource.ownText(TextJoins.join(all))), false, StaticCall.Moves.ALL);
            }
            var given = keep(value, output);
            output.add(discarded(new StaticCall("__rjc_texts_put", new Signature(TextJoins.NOTHING, List.of(texts.type(), Primitive.I32, box)),
                    List.of(new Read(texts), new Read(index), new Read(given)), true, StaticCall.Moves.REST)));
            return;
        }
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
        var value = mayBeNull(call) ? boxed(call, null) : expression(call);
        // The String that nothing reads is dropped as it is.
        if (RustRegionSource.unnamedText(value) instanceof Expr text) value = text;
        // Objects.requireNonNull(name) of a value that is never null does nothing.
        if (value instanceof Read read && read.place().projections().stream().allMatch(NativeIr.Field.class::isInstance)) return;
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
        if (JavaCollections.boxed(resultType)) {
            output.add(new Return(boxed(expression, resultType)));
            return;
        }
        if (!(resultType instanceof Primitive) && mayBeNull(expression)) throw diagnostic.apply(expression, NULL_KEPT);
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
            if (resultType.equals(Text.TYPE) && RustRegionSource.unnamedText(value) != null) throw diagnostic.apply(expression, NEW_TEXT);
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
            if (label == null ? loopOnly ? target.loop : target.broken : label.contentEquals(target.name == null ? "" : target.name)) {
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
        // for (T item : map.get(key)) by a variable: Java's exception when it is null.
        if (array != null && JavaCollections.boxed(array.type())) array = null;
        boolean named = array != null;
        var view = types == null ? null : JavaCollections.view(source, types);
        if (view != null) {
            ExpressionTree map = view.map();
            while (map instanceof ParenthesizedTree grouped) map = grouped.getExpression();
            array = map instanceof IdentifierTree || thisField(map) ? names.get(element.apply(map)) : null;
            if (array != null && JavaCollections.boxed(array.type())) array = null;
            named = array != null;
            if (!named || JavaShared.is(array.type())) {
                array = keep(expression(map), output);
                named = false;
            }
            walk(label, repeat, array, named, view.owner(), output);
            return;
        }
        if (named) requireSameArray(array, element.apply(source), repeat.getStatement(), replacing, diagnostic);
        if (!named) {
            var value = expression(source);
            if (value.type() instanceof OwnedArray || value.type() instanceof Slice && value instanceof Borrow) array = keep(value, output);
        }
        // The collection may get another name in the loop, or none: the loop keeps its own.
        if (named && JavaShared.is(array.type())) {
            array = keep(new Read(array), output);
            named = false;
        }
        if (!named && array == null) {
            var value = expression(source);
            if (JavaCollections.kind(value.type()) != null || JavaTexts.array(value.type())) array = keep(value, output);
        }
        if (array != null && "RjcList".equals(JavaCollections.kind(array.type()))) {
            list(label, repeat, array, named, output);
            return;
        }
        if (array != null && JavaCollections.kind(array.type()) != null) {
            walk(label, repeat, array, named, "", output);
            return;
        }
        boolean references = array != null && array.type() instanceof RustValue held && (held.array() || JavaTexts.array(held)
                || named && element.apply(source).asType().getKind() == javax.lang.model.type.TypeKind.ARRAY);
        if (array == null || !(references || array.type() instanceof OwnedArray || array.type() instanceof Slice slice && slice.stableStorage())) {
            throw diagnostic.apply(repeat, "a native for-each loop goes over an array");
        }
        var index = new Local(prefix + "local" + locals.size(), Primitive.I32);
        locals.add(index);
        output.add(new Store(index, new Constant(0)));
        var target = new Target(label, labels++, labels++, true);
        targets.add(target);
        var statements = each(repeat);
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
     * {@code for (T item : list)} over a Java list, as its iterator does it: the loop ends where the index is the size, and a
     * list that the body changed ends it with a ConcurrentModificationException.
     */
    private void list(Name label, EnhancedForLoopTree repeat, Local list, boolean named, List<Statement> output) {
        var changes = keep(JavaCollections.call("RjcList::changes", Primitive.I32, List.of(new Read(list)), false, StaticCall.Moves.NONE), output);
        var index = keep(new Constant(0), output);
        var target = new Target(label, labels++, labels++, true);
        targets.add(target);
        var statements = each(repeat);
        targets.removeLast();
        if (named && replaces(statements, list)) {
            throw diagnostic.apply(repeat, "the body of a native for-each loop does not assign another list to the one it goes over");
        }
        var iteration = new ArrayList<Statement>();
        iteration.add(new If(new Binary(PrimitiveOperator.EQUAL, new Read(index),
                JavaCollections.call("RjcList::size", Primitive.I32, List.of(new Read(list)), false, StaticCall.Moves.NONE)), List.of(new Break(target.exit)), List.of()));
        var item = names.get(element.apply(repeat.getVariable()));
        var held = elements.apply(types.apply(repeat.getExpression()));
        Expr value = JavaCollections.call("RjcList::step", held, List.of(new Read(list), new Read(index), new Read(changes)), true, StaticCall.Moves.NONE);
        element(item, value, iteration);
        iteration.add(new Store(index, PrimitiveSemantics.binary(PrimitiveOperator.ADD, new Read(index), new Constant(1))));
        if (target.continued) iteration.add(new Scope(target.next, statements));
        else iteration.addAll(statements);
        output.add(new Loop(target.exit, iteration, line(repeat)));
    }

    /** The variable of a loop over a collection gets the next element. */
    private void element(Local item, Expr value, List<Statement> iteration) {
        if (item.type() instanceof Primitive primitive) value = PrimitiveSemantics.convert(value, primitive);
        // A String of the collection is copied, and the variable is a view of the copy.
        if (value.type().equals(RustRegionSource.TEXT_RESULT) && item.type().equals(Text.TYPE)) value = RustRegionSource.textOf(new Read(keep(value, iteration)));
        if (JavaCollections.boxed(item.type())) value = new StaticCall("__rjc_box", new Signature(item.type(), List.of(value.type())), List.of(value), false, StaticCall.Moves.ALL);
        iteration.add(new Store(item, value));
    }

    /**
     * {@code for (T item : collection)} over a map's view, a set or a queue, as its iterator does it: the place after the element is
     * known before the body runs, and a collection that the body changed ends the loop with a ConcurrentModificationException.
     */
    private void walk(Name label, EnhancedForLoopTree repeat, Local on, boolean named, String view, List<Statement> output) {
        String kind = JavaCollections.kind(on.type()) + "::";
        var variable = element.apply(repeat.getVariable());
        java.util.function.BiFunction<String, List<Expr>, StaticCall> call = (name, given) -> {
            var arguments = new ArrayList<Expr>(List.of(new Read(on)));
            arguments.addAll(given);
            Type result = name.equals("changes") ? Primitive.I32 : name.equals("more") ? Primitive.BOOL : name.startsWith("step") ? view.equals("EntrySet") ? JavaCollections.AT
                    : elements.apply(types.apply(repeat.getExpression())) : Primitive.I64;
            return JavaCollections.call(kind + name, result, arguments, name.startsWith("step"), StaticCall.Moves.NONE);
        };
        var changes = keep(call.apply("changes", List.of()), output);
        var place = keep(call.apply("start", List.of()), output);
        if (view.equals("EntrySet")) {
            loops.put(variable, on);
        }
        var target = new Target(label, labels++, labels++, true);
        targets.add(target);
        var statements = each(repeat);
        targets.removeLast();
        if (named && replaces(statements, on)) {
            throw diagnostic.apply(repeat, "the body of a native for-each loop does not assign another collection to the one it goes over");
        }
        var iteration = new ArrayList<Statement>();
        iteration.add(new If(call.apply("more", List.of(new Read(place))), List.of(), List.of(new Break(target.exit))));
        String step = switch (view) {
            case "EntrySet" -> "step_entry";
            case "Values" -> "step_value";
            default -> kind.equals("RjcMap::") ? "step_key" : "step";
        };
        element(names.get(variable), call.apply(step, List.of(new Read(place), new Read(changes))), iteration);
        iteration.add(new Store(place, call.apply("after", List.of(new Read(place)))));
        if (target.continued) iteration.add(new Scope(target.next, statements));
        else iteration.addAll(statements);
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
            case ScalarFlow.Switch choice -> choice.bodies().stream().anyMatch(body -> replaces(body, local));
            case Loop loop -> replaces(loop.body(), local);
            case Scope scope -> replaces(scope.body(), local);
            case ScalarFlow.Try attempt -> replaces(attempt.body(), local) || attempt.after().stream().anyMatch(body -> replaces(body, local));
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

    /**
     * A slice of an array without a name, as {@code SliceI32.of(a, b)}, or the text of a String without one, as
     * {@code Str.toUppercase(s).asStr()}: the array or String gets a local, which outlives that of the slice or text.
     */
    private Expr kept(Expr value, List<Statement> output) {
        var text = RustRegionSource.unnamedText(value);
        if (text != null) return RustRegionSource.textOf(new Read(keep(text, output)));
        return value instanceof Borrow borrow && !(borrow.array() instanceof Read)
                ? new Borrow(new Read(keep(borrow.array(), output)), borrow.type()) : value;
    }

    private Statement discarded(StaticCall call) {
        var discarded = new Local(prefix + "discarded" + locals.size(), call.type());
        locals.add(discarded);
        return new Store(discarded, call);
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
            if (TextJoins.joins(TextJoins.bare(assignment.getExpression()), types) && place.type().equals(RustRegionSource.TEXT_RESULT)) {
                // s = s + x: the String of s grows where it is.
                var parts = parts(assignment.getExpression());
                if (parts.getFirst().equals(RustRegionSource.textOf(new Read(place))) && TextJoins.append(place.base(), parts.subList(1, parts.size())) instanceof StaticCall append) {
                    return discarded(append);
                }
            }
            return store(place, null, kept(given(assignment.getExpression(), place.type()), output));
        }
        if (statement instanceof CompoundAssignmentTree assignment && text(assignment)) {
            var place = destination(assignment.getVariable());
            if (JavaCollections.boxed(place.type()) && ((RustValue) place.type()).rust().equals("RjcBox<String>")) {
                // A String that may be null, and then adds the text null.
                var all = new ArrayList<Expr>(List.of(new StaticCall("__rjc_box_view", new Signature(new RustValue("RjcBox<&str>", "None"), List.of(place.type())), List.of(new Read(place)))));
                all.addAll(parts(assignment.getExpression()));
                return store(place, null, new StaticCall("__rjc_box", new Signature(place.type(), List.of(RustRegionSource.TEXT_RESULT)), List.of(RustRegionSource.ownText(TextJoins.join(all))), false, StaticCall.Moves.ALL));
            }
            if (!place.type().equals(RustRegionSource.TEXT_RESULT)) throw diagnostic.apply(statement, "native code joins a text to a String variable of the method");
            var parts = parts(assignment.getExpression());
            if (parts.isEmpty()) return discarded(new StaticCall("core::convert::identity", new Signature(TextJoins.NOTHING, List.of()), List.of()));
            var append = TextJoins.append(place.base(), parts);
            if (append != null) return discarded(append);
            var all = new ArrayList<Expr>(List.of(RustRegionSource.textOf(new Read(place))));
            all.addAll(parts);
            return new Store(place.base(), RustRegionSource.copyText(TextJoins.join(all)));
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

    private Expr expression(ExpressionTree expression) {
        effects(expression);
        return scalar.apply(expression, names);
    }

    /** The locals that an expression stores to. */
    private final Set<Local> written = new java.util.LinkedHashSet<>();

    /** Assignments and steps that are a value: each stands for its stores and its value where the expression has it. */
    private void effects(ExpressionTree whole) {
        new TreeScanner<Void, Void>() {
            @Override public Void visitAssignment(AssignmentTree tree, Void ignored) { return effect(tree); }

            @Override public Void visitCompoundAssignment(CompoundAssignmentTree tree, Void ignored) { return effect(tree); }

            @Override public Void visitUnary(UnaryTree tree, Void ignored) { return assigns(tree) ? effect(tree) : super.visitUnary(tree, ignored); }

            // The values in it are lowered where it assigns them.
            private Void effect(ExpressionTree tree) {
                if (!matched.containsKey(tree)) matched.put(tree, effectOf(tree));
                return null;
            }

            @Override public Void visitSwitchExpression(com.sun.source.tree.SwitchExpressionTree choice, Void ignored) { return null; }
            @Override public Void visitLambdaExpression(com.sun.source.tree.LambdaExpressionTree lambda, Void ignored) { return null; }
        }.scan(whole, null);
    }

    static boolean assigns(ExpressionTree tree) {
        return tree instanceof AssignmentTree || tree instanceof CompoundAssignmentTree || tree instanceof UnaryTree
                && Set.of(Tree.Kind.PREFIX_INCREMENT, Tree.Kind.PREFIX_DECREMENT, Tree.Kind.POSTFIX_INCREMENT, Tree.Kind.POSTFIX_DECREMENT).contains(tree.getKind());
    }

    private static ExpressionTree assigned(ExpressionTree tree) {
        return switch (tree) {
            case AssignmentTree assignment -> assignment.getVariable();
            case CompoundAssignmentTree assignment -> assignment.getVariable();
            default -> ((UnaryTree) tree).getExpression();
        };
    }

    private Expr effectOf(ExpressionTree tree) {
        ExpressionTree target = assigned(tree);
        var stores = new ArrayList<Statement>();
        var place = destination(target);
        if (!(place.type() instanceof Primitive || place.type() instanceof ValueRecord || place.type() instanceof RustValue value && value.access() == RustValue.Access.COPY)) {
            throw diagnostic.apply(tree, "the value of this assignment has one owner in native code: assign it in a statement of its own, and use the variable after it");
        }
        boolean after = tree.getKind() == Tree.Kind.POSTFIX_INCREMENT || tree.getKind() == Tree.Kind.POSTFIX_DECREMENT;
        written.add(place.base());
        if (place.projections().isEmpty()) {
            Local previous = null;
            if (after) stores.add(new Store(previous = temporary(place.type()), new Read(place)));
            stores.add(assignment(tree, stores));
            forget(target, stores);
            return new NativeIr.Effect(stores, new Read(previous != null ? new Place(previous) : place));
        }
        requireSameArray(place, target, tree instanceof UnaryTree ? target : tree instanceof AssignmentTree assignment ? assignment.getExpression() : ((CompoundAssignmentTree) tree).getExpression());
        // The array, its index, the value, the check of the index: Java's order. The index is evaluated once.
        if (place.projections().size() != 1 || !(place.projections().getFirst() instanceof Index index)) {
            throw diagnostic.apply(tree, "native code assigns an element of an array of arrays in a statement of its own");
        }
        var at = temporary(Primitive.I32);
        stores.add(new Store(at, index.index()));
        var element = new Place(place.base()).project(new Index(new Read(at)));
        Expr value = tree instanceof AssignmentTree assignment ? given(assignment.getExpression(), element.type()) : null;
        if (value == null) {
            if (!(element.type() instanceof Primitive primitive)) throw diagnostic.apply(tree, "expected a primitive local assignment or increment");
            var operator = tree instanceof CompoundAssignmentTree ? PrimitiveOperator.fromAssignment(tree.getKind())
                    : tree.getKind() == Tree.Kind.PREFIX_INCREMENT || tree.getKind() == Tree.Kind.POSTFIX_INCREMENT ? PrimitiveOperator.ADD : PrimitiveOperator.SUBTRACT;
            Expr before = new Read(element);
            if (after) {
                var previous = temporary(primitive);
                stores.add(new Store(previous, before));
                stores.add(new WriteElement(element, null, PrimitiveSemantics.convert(PrimitiveSemantics.binary(operator, new Read(previous), new Constant(1)), primitive)));
                return new NativeIr.Effect(stores, new Read(previous));
            }
            value = PrimitiveSemantics.binary(operator, before, tree instanceof CompoundAssignmentTree update ? expression(update.getExpression()) : new Constant(1));
        }
        if (element.type() instanceof Primitive primitive) value = PrimitiveSemantics.convert(value, primitive);
        var result = temporary(element.type());
        stores.add(new Store(result, value));
        stores.add(new WriteElement(element, null, new Read(result)));
        return new NativeIr.Effect(stores, new Read(result));
    }

    private Local temporary(Type type) {
        var local = new Local(prefix + "local" + locals.size(), type);
        locals.add(local);
        written.add(local);
        return local;
    }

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
