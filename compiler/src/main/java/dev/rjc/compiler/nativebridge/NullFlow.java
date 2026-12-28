package dev.rjc.compiler.nativebridge;

import com.sun.source.tree.AssignmentTree;
import com.sun.source.tree.ConditionalExpressionTree;
import com.sun.source.tree.ExpressionTree;
import com.sun.source.tree.IdentifierTree;
import com.sun.source.tree.LambdaExpressionTree;
import com.sun.source.tree.MethodInvocationTree;
import com.sun.source.tree.MethodTree;
import com.sun.source.tree.ParenthesizedTree;
import com.sun.source.tree.ReturnTree;
import com.sun.source.tree.Tree;
import com.sun.source.tree.VariableTree;
import com.sun.source.util.TreeScanner;
import java.util.HashSet;
import java.util.List;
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

    boolean value(ExpressionTree value, Function<Tree, Element> element, Function<Tree, TypeMirror> types, Predicate<MethodInvocationTree> gives) {
        if (value.getKind() == Tree.Kind.NULL_LITERAL) return true;
        return switch (value) {
            case ParenthesizedTree grouped -> value(grouped.getExpression(), element, types, gives);
            case IdentifierTree name -> contains(element.apply(name));
            case ConditionalExpressionTree choice -> types.apply(choice) instanceof TypeMirror type && !type.getKind().isPrimitive()
                    && (value(choice.getTrueExpression(), element, types, gives) || value(choice.getFalseExpression(), element, types, gives));
            case AssignmentTree write -> value(write.getVariable(), element, types, gives);
            case MethodInvocationTree call -> contains(element.apply(call)) || gives.test(call);
            default -> false;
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
        for (int before = -1; before < nullable.size(); ) {
            before = nullable.size();
            for (var source : all) new Values(source, known).scan(source.method.getBody(), null);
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
            if (variable != null && !fixed.contains(variable) && source.boxes.test(type) && value(value, source.element, source.types, source.gives)) nullable.add(variable);
        }

        @Override public Void visitVariable(VariableTree declaration, Void ignored) {
            if (declaration.getInitializer() != null && source.element.apply(declaration) instanceof VariableElement variable) {
                given(variable, declaration.getInitializer(), variable.asType());
            }
            return super.visitVariable(declaration, ignored);
        }

        @Override public Void visitAssignment(AssignmentTree write, Void ignored) {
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
