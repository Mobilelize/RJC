package dev.rjc.compiler.nativebridge;

import com.sun.source.tree.AssignmentTree;
import com.sun.source.tree.BinaryTree;
import com.sun.source.tree.BlockTree;
import com.sun.source.tree.BreakTree;
import com.sun.source.tree.ConditionalExpressionTree;
import com.sun.source.tree.ContinueTree;
import com.sun.source.tree.ExpressionStatementTree;
import com.sun.source.tree.ExpressionTree;
import com.sun.source.tree.IdentifierTree;
import com.sun.source.tree.IfTree;
import com.sun.source.tree.LambdaExpressionTree;
import com.sun.source.tree.MethodInvocationTree;
import com.sun.source.tree.MethodTree;
import com.sun.source.tree.ParenthesizedTree;
import com.sun.source.tree.ReturnTree;
import com.sun.source.tree.StatementTree;
import com.sun.source.tree.ThrowTree;
import com.sun.source.tree.Tree;
import com.sun.source.tree.UnaryTree;
import com.sun.source.tree.VariableTree;
import com.sun.source.tree.WhileLoopTree;
import com.sun.source.util.TreeScanner;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import javax.lang.model.element.Element;
import javax.lang.model.element.ElementKind;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.element.VariableElement;
import javax.lang.model.type.TypeMirror;

/**
 * Which variables, parameters and results of the program may be null: those that some value reaches which may be, such as
 * {@code map.get(key)} or {@code null} itself. They are an Option in Rust (RjcBox), all others the bare value, which costs nothing.
 * A value is null only where one of these can give it: what this does not know is refused where it is lowered.
 */
final class NullFlow {
    /**
     * A native method. gives: whether a call has a result that may be null; boxes: whether values of a type can be; fixed: its
     * parameters and result are part of what Java calls, and stay as they are.
     */
    record Source(MethodTree method, ExecutableElement symbol, Function<Tree, Element> element, Function<Tree, TypeMirror> types,
                  Predicate<MethodInvocationTree> gives, Predicate<TypeMirror> boxes, boolean fixed) {}

    private Supplier<List<Source>> sources = List::of;
    private Set<Element> nullable;
    private Set<Element> fixed = Set.of();
    /** The String arrays, and the methods that give one, of which an element may be null. */
    private final Set<Element> holes = new HashSet<>();

    /** The uses of a variable that a test for null comes before, with the value that it got instead of null, or null for none. */
    private final Map<Tree, ExpressionTree> tested = new java.util.IdentityHashMap<>();

    void sources(Supplier<List<Source>> sources) { this.sources = sources; }

    /** Whether a variable or the result of a method may be null. */
    boolean contains(Element element) {
        if (nullable == null) {
            nullable = new HashSet<>();
            find(sources.get());
        }
        return nullable.contains(element);
    }

    /** Whether a parameter or a result must not be null, because Java calls the method. */
    boolean fixed(Element element) { return !contains(element) && fixed.contains(element); }

    /** Whether a value may be null, after the tests before it. */
    boolean value(ExpressionTree value, Function<Tree, Element> element, Function<Tree, TypeMirror> types, Predicate<MethodInvocationTree> gives) {
        return value(value, element, types, gives, true);
    }

    /** Whether a value has the form of one that may be null: a variable keeps it after a test. */
    boolean boxed(ExpressionTree value, Function<Tree, Element> element, Function<Tree, TypeMirror> types, Predicate<MethodInvocationTree> gives) {
        return value(value, element, types, gives, false);
    }

    private boolean value(ExpressionTree value, Function<Tree, Element> element, Function<Tree, TypeMirror> types, Predicate<MethodInvocationTree> gives, boolean tests) {
        if (value.getKind() == Tree.Kind.NULL_LITERAL) return true;
        return switch (value) {
            case ParenthesizedTree grouped -> value(grouped.getExpression(), element, types, gives, tests);
            case IdentifierTree name -> contains(element.apply(name)) && (!tests || !tested.containsKey(name)
                    || tested.get(name) != null && value(tested.get(name), element, types, gives, tests));
            case ConditionalExpressionTree choice -> types.apply(choice) instanceof TypeMirror type && !type.getKind().isPrimitive()
                    && (value(choice.getTrueExpression(), element, types, gives, tests) || value(choice.getFalseExpression(), element, types, gives, tests));
            case com.sun.source.tree.ArrayAccessTree access -> texts(types.apply(access.getExpression())) && holed(access.getExpression(), element, types);
            case AssignmentTree write -> value(write.getVariable(), element, types, gives, tests);
            case MethodInvocationTree call -> contains(element.apply(call)) || gives.test(call);
            default -> false;
        };
    }

    private static boolean texts(TypeMirror type) { return type != null && type.toString().equals("java.lang.String[]"); }

    /** Whether some element of a String[] may be null. */
    private boolean holed(ExpressionTree array, Function<Tree, Element> element, Function<Tree, TypeMirror> types) {
        return switch (array) {
            case ParenthesizedTree grouped -> holed(grouped.getExpression(), element, types);
            case com.sun.source.tree.NewArrayTree made -> made.getInitializers() == null
                    || made.getInitializers().stream().anyMatch(value -> value(value, element, types, ignored -> true));
            case ConditionalExpressionTree choice -> holed(choice.getTrueExpression(), element, types) || holed(choice.getFalseExpression(), element, types);
            // split and the others of the JDK give no null.
            case MethodInvocationTree call -> holes.contains(element.apply(call)) || array.toString().endsWith(".clone()");
            default -> element.apply(array) instanceof Element variable && (variable.getKind() == ElementKind.FIELD || holes.contains(variable));
        };
    }

    private void find(List<Source> all) {
        fixed = new HashSet<>();
        var known = new HashSet<Element>();
        for (var source : all) {
            known.add(source.symbol);
            if (!source.fixed) continue;
            fixed.add(source.symbol);
            fixed.addAll(source.symbol.getParameters());
        }
        for (var source : all) new Tests(source.element).scan(source.method.getBody(), null);
        for (int before = -1; before < nullable.size() + holes.size(); ) {
            before = nullable.size() + holes.size();
            for (var source : all) new Values(source, known).scan(source.method.getBody(), null);
        }
    }

    /**
     * {@code a == null ? b : a}, {@code a != null && a.x()}, {@code if (a == null) return b;} and {@code if (a == null) a = b;}: where such
     * a test has been passed, and nothing after it assigns the variable, the variable is not null.
     */
    private final class Tests extends TreeScanner<Void, Void> {
        private final Function<Tree, Element> element;

        Tests(Function<Tree, Element> element) { this.element = element; }

        /** The variables that are not null when the condition has the outcome. */
        private void variables(ExpressionTree condition, boolean outcome, Set<Element> found) {
            switch (condition) {
                case ParenthesizedTree grouped -> variables(grouped.getExpression(), outcome, found);
                case UnaryTree not when not.getKind() == Tree.Kind.LOGICAL_COMPLEMENT -> variables(not.getExpression(), !outcome, found);
                case BinaryTree both when both.getKind() == (outcome ? Tree.Kind.CONDITIONAL_AND : Tree.Kind.CONDITIONAL_OR) -> {
                    variables(both.getLeftOperand(), outcome, found);
                    variables(both.getRightOperand(), outcome, found);
                }
                case BinaryTree test when test.getKind() == (outcome ? Tree.Kind.NOT_EQUAL_TO : Tree.Kind.EQUAL_TO) -> {
                    var other = test.getLeftOperand().getKind() == Tree.Kind.NULL_LITERAL ? test.getRightOperand()
                            : test.getRightOperand().getKind() == Tree.Kind.NULL_LITERAL ? test.getLeftOperand() : null;
                    if (other instanceof IdentifierTree name && element.apply(name) instanceof VariableElement variable && variable.getKind() != ElementKind.FIELD) found.add(variable);
                }
                default -> { }
            }
        }

        private void after(ExpressionTree condition, boolean outcome, List<? extends Tree> region) {
            var found = new HashSet<Element>();
            variables(condition, outcome, found);
            for (var variable : found) mark(variable, null, region);
        }

        private void mark(Element variable, ExpressionTree instead, List<? extends Tree> region) {
            var uses = new java.util.ArrayList<Tree>();
            boolean[] assigned = {false};
            new TreeScanner<Void, Void>() {
                @Override public Void visitIdentifier(IdentifierTree name, Void ignored) {
                    if (variable.equals(element.apply(name))) uses.add(name);
                    return null;
                }

                @Override public Void visitAssignment(AssignmentTree write, Void ignored) {
                    assigned[0] |= variable.equals(element.apply(write.getVariable()));
                    return super.visitAssignment(write, ignored);
                }
            }.scan(region, null);
            // One value for each use is enough: two tests in a row say the same.
            if (!assigned[0]) for (var use : uses) if (!tested.containsKey(use) || instead == null) tested.put(use, instead);
        }

        @Override public Void visitConditionalExpression(ConditionalExpressionTree choice, Void ignored) {
            after(choice.getCondition(), true, List.of(choice.getTrueExpression()));
            after(choice.getCondition(), false, List.of(choice.getFalseExpression()));
            return super.visitConditionalExpression(choice, ignored);
        }

        @Override public Void visitBinary(BinaryTree both, Void ignored) {
            if (both.getKind() == Tree.Kind.CONDITIONAL_AND) after(both.getLeftOperand(), true, List.of(both.getRightOperand()));
            if (both.getKind() == Tree.Kind.CONDITIONAL_OR) after(both.getLeftOperand(), false, List.of(both.getRightOperand()));
            return super.visitBinary(both, ignored);
        }

        @Override public Void visitIf(IfTree choice, Void ignored) {
            after(choice.getCondition(), true, List.of(choice.getThenStatement()));
            if (choice.getElseStatement() != null) after(choice.getCondition(), false, List.of(choice.getElseStatement()));
            return super.visitIf(choice, ignored);
        }

        @Override public Void visitWhileLoop(WhileLoopTree loop, Void ignored) {
            after(loop.getCondition(), true, List.of(loop.getStatement()));
            return super.visitWhileLoop(loop, ignored);
        }

        @Override public Void visitBlock(BlockTree block, Void ignored) {
            var statements = block.getStatements();
            for (int index = 0; index + 1 < statements.size(); index++) {
                if (!(statements.get(index) instanceof IfTree choice) || choice.getElseStatement() != null) continue;
                var rest = statements.subList(index + 1, statements.size());
                StatementTree then = choice.getThenStatement();
                while (then instanceof BlockTree inner && inner.getStatements().size() == 1) then = inner.getStatements().getFirst();
                StatementTree last = then instanceof BlockTree inner && !inner.getStatements().isEmpty() ? inner.getStatements().getLast() : then;
                if (last instanceof ReturnTree || last instanceof ThrowTree || last instanceof ContinueTree || last instanceof BreakTree) {
                    after(choice.getCondition(), false, rest);
                } else if (then instanceof ExpressionStatementTree only && only.getExpression() instanceof AssignmentTree write && write.getVariable() instanceof IdentifierTree name) {
                    var found = new HashSet<Element>();
                    variables(choice.getCondition(), false, found);
                    if (found.contains(element.apply(name))) mark(element.apply(name), write.getExpression(), rest);
                }
            }
            return super.visitBlock(block, ignored);
        }
    }

    private final class Values extends TreeScanner<Void, Void> {
        private final Source source;
        private final Set<Element> known;
        private int lambdas;

        Values(Source source, Set<Element> known) {
            this.source = source;
            this.known = known;
        }

        private void given(Element variable, ExpressionTree value, TypeMirror type) {
            if (variable != null && texts(type)) {
                if (holed(value, source.element, source.types)) holes.add(variable);
                return;
            }
            if (variable != null && !fixed.contains(variable) && source.boxes.test(type) && value(value, source.element, source.types, source.gives)) nullable.add(variable);
        }

        @Override public Void visitVariable(VariableTree declaration, Void ignored) {
            if (declaration.getInitializer() != null && source.element.apply(declaration) instanceof VariableElement variable) {
                given(variable, declaration.getInitializer(), variable.asType());
            }
            return super.visitVariable(declaration, ignored);
        }

        @Override public Void visitEnhancedForLoop(com.sun.source.tree.EnhancedForLoopTree repeat, Void ignored) {
            if (texts(source.types.apply(repeat.getExpression())) && holed(repeat.getExpression(), source.element, source.types)) {
                nullable.add(source.element.apply(repeat.getVariable()));
            }
            return super.visitEnhancedForLoop(repeat, ignored);
        }

        @Override public Void visitAssignment(AssignmentTree write, Void ignored) {
            if (write.getVariable() instanceof com.sun.source.tree.ArrayAccessTree access && texts(source.types.apply(access.getExpression()))
                    && value(write.getExpression(), source.element, source.types, source.gives)) holes.add(source.element.apply(access.getExpression()));
            if (write.getVariable() instanceof IdentifierTree name && source.element.apply(name) instanceof VariableElement variable
                    && variable.getKind() != ElementKind.FIELD) given(variable, write.getExpression(), variable.asType());
            return super.visitAssignment(write, ignored);
        }

        @Override public Void visitLambdaExpression(LambdaExpressionTree lambda, Void ignored) {
            lambdas++;
            super.visitLambdaExpression(lambda, ignored);
            lambdas--;
            return null;
        }

        @Override public Void visitReturn(ReturnTree result, Void ignored) {
            if (lambdas == 0 && result.getExpression() != null) given(source.symbol, result.getExpression(), source.symbol.getReturnType());
            return super.visitReturn(result, ignored);
        }

        @Override public Void visitMethodInvocation(MethodInvocationTree call, Void ignored) {
            if (source.element.apply(call) instanceof ExecutableElement target) {
                if (known.contains(target) && !target.isVarArgs()) {
                    for (int index = 0; index < call.getArguments().size(); index++) {
                        var parameter = target.getParameters().get(index);
                        given(parameter, call.getArguments().get(index), parameter.asType());
                    }
                }
                // map.compute(key, (k, old) -> ...): old is null for a new key.
                if (target.getSimpleName().contentEquals("compute") && call.getArguments().size() == 2 && target.getEnclosingElement().toString().startsWith("java.util.")
                        && call.getArguments().get(1) instanceof LambdaExpressionTree lambda && lambda.getParameters().size() == 2) {
                    nullable.add(source.element.apply(lambda.getParameters().get(1)));
                }
            }
            return super.visitMethodInvocation(call, ignored);
        }
    }
}
