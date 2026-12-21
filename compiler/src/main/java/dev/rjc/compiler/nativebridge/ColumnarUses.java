package dev.rjc.compiler.nativebridge;

import com.sun.source.tree.*;
import com.sun.source.util.TreeScanner;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Predicate;
import javax.lang.model.element.Element;
import javax.lang.model.element.ElementKind;
import javax.lang.model.element.Modifier;
import javax.lang.model.element.TypeElement;
import javax.lang.model.type.ArrayType;
import javax.lang.model.type.DeclaredType;
import javax.lang.model.type.TypeKind;
import javax.lang.model.type.TypeMirror;
import javax.lang.model.type.WildcardType;

/**
 * Checks what native code does with objects of a Columnar class. In Java a local holds a reference to the
 * object, in Rust the object itself. The two agree as long as one object has one name, so this names the
 * uses for which that holds and refuses every other one, also one that the lowering would accept:
 *
 * <ul>
 * <li>a local is given a new object or a copy of an element ({@code new}, {@code get}), or is a parameter of {@code each} or {@code pair};
 * <li>a method is called on such a local, on {@code this} or on a {@code new} or {@code get} itself, and a field of the object is used;
 * <li>such a local, a new object or a copy is an argument of a method of a Columnar class, where the parameter is its one name. Two
 *     locals are two objects, so a call is given no object twice, as Rust requires of exclusive references;
 * <li>{@code set} puts the object of a local, a new one or a copy of an element into shared memory, which copies it.
 * </ul>
 */
final class ColumnarUses extends TreeScanner<Void, Void> {
    private static final String RULE = ": in native code an object of a @Columnar class stays in one local, which receives it from new, get, each or pair;"
            + " its methods are called there, and set puts it back";

    private final Function<Tree, Element> element;
    private final Function<Tree, TypeMirror> type;
    private final Predicate<TypeMirror> columnar;
    private final Predicate<TypeMirror> record;
    private final BiFunction<Tree, String, UnsupportedJava> unsupported;
    private final Set<Tree> allowed = Collections.newSetFromMap(new IdentityHashMap<>());
    /** Inside a lambda that becomes a Rust closure. */
    private boolean closure;

    ColumnarUses(Function<Tree, Element> element, Function<Tree, TypeMirror> type, Predicate<TypeMirror> columnar,
                 Predicate<TypeMirror> record, BiFunction<Tree, String, UnsupportedJava> unsupported) {
        this.element = element;
        this.type = type;
        this.columnar = columnar;
        this.record = record;
        this.unsupported = unsupported;
    }

    /** Whether a value of the type is or may hold such an object. Shared memory holds elements, which are no objects. */
    private boolean mentions(TypeMirror mirror) {
        if (mirror == null) return false;
        if (columnar.test(mirror)) return true;
        return switch (mirror) {
            case ArrayType array -> mentions(array.getComponentType());
            case WildcardType any -> mentions(any.getExtendsBound()) || mentions(any.getSuperBound());
            case DeclaredType declared -> !RustKernelEmitter.sharedArray(mirror) && !RustKernelEmitter.sharedIds(mirror) && declared.getTypeArguments().stream().anyMatch(this::mentions);
            default -> false;
        };
    }

    private static ExpressionTree plain(ExpressionTree expression) {
        while (expression instanceof ParenthesizedTree grouped) expression = grouped.getExpression();
        return expression;
    }

    private void allow(ExpressionTree expression) {
        allowed.add(expression);
        while (expression instanceof ParenthesizedTree grouped) allowed.add(expression = grouped.getExpression());
    }

    private static boolean self(ExpressionTree expression) {
        return expression instanceof IdentifierTree name && name.getName().contentEquals("this");
    }

    private boolean local(ExpressionTree expression) {
        return !closure && expression instanceof IdentifierTree && element.apply(expression) instanceof Element symbol
                && (symbol.getKind() == ElementKind.LOCAL_VARIABLE || symbol.getKind() == ElementKind.PARAMETER);
    }

    /** An object that nothing else names: a new one or a copy of an element. */
    private boolean fresh(ExpressionTree expression) {
        return !closure && (expression instanceof NewClassTree
                || expression instanceof MethodInvocationTree call && shared(element.apply(call), "get"));
    }

    private static boolean shared(Element method, String name) {
        return method != null && method.getKind() == ElementKind.METHOD && method.getSimpleName().contentEquals(name)
                && method.getEnclosingElement() instanceof TypeElement owner && RustKernelEmitter.sharedArray(owner.asType());
    }

    @Override public Void scan(Tree tree, Void ignored) {
        if (tree instanceof ExpressionTree expression && !(tree instanceof AnnotationTree) && !allowed.contains(tree)
                && !(element.apply(tree) instanceof TypeElement) && mentions(type.apply(tree))) {
            throw unsupported.apply(expression, "'" + expression + "' is not a use of a @Columnar object that has a native form" + RULE);
        }
        return super.scan(tree, ignored);
    }

    @Override public Void visitMethod(MethodTree method, Void ignored) {
        var symbol = element.apply(method);
        // A method on the JVM has ordinary Java objects.
        if (RustKernelEmitter.annotated(symbol, RustKernelEmitter.JVM)) return null;
        if (method.getReturnType() != null && mentions(type.apply(method.getReturnType()))) {
            throw unsupported.apply(method, "a native method returns no object of a @Columnar class" + RULE);
        }
        if (columnar.test(symbol.getEnclosingElement().asType()) && !symbol.getModifiers().contains(Modifier.STATIC)) {
            for (var parameter : method.getParameters()) {
                var given = element.apply(parameter).asType();
                if (!given.getKind().isPrimitive() && !record.test(given)) {
                    throw unsupported.apply(parameter, "a method of a @Columnar class takes primitives, records of primitives and @Columnar objects:"
                            + " it sees its own object and its arguments, and no other element");
                }
                if (columnar.test(given)) allowed.add(parameter);
            }
        }
        return super.visitMethod(method, ignored);
    }

    @Override public Void visitVariable(VariableTree variable, Void ignored) {
        var symbol = element.apply(variable);
        if (mentions(symbol.asType()) && !allowed.contains(variable)) {
            if (symbol.getKind() != ElementKind.LOCAL_VARIABLE || !columnar.test(symbol.asType()) || closure) {
                throw unsupported.apply(variable, "'" + variable.getName() + "' cannot hold an object of a @Columnar class" + RULE);
            }
            if (variable.getInitializer() != null) received(variable.getInitializer());
        }
        return super.visitVariable(variable, ignored);
    }

    private void received(ExpressionTree value) {
        if (!fresh(plain(value))) throw unsupported.apply(value, "'" + value + "' would give a @Columnar object a second name" + RULE);
        allow(value);
    }

    @Override public Void visitAssignment(AssignmentTree assignment, Void ignored) {
        if (columnar.test(type.apply(assignment.getVariable())) && local(plain(assignment.getVariable()))) {
            // Java would leave the caller's object, or the element, as it is. In Rust the new object would replace it.
            if (element.apply(plain(assignment.getVariable())).getKind() == ElementKind.PARAMETER) {
                throw unsupported.apply(assignment, "'" + assignment.getVariable() + "' is a parameter, which keeps the @Columnar object that it received");
            }
            allow(assignment.getVariable());
            received(assignment.getExpression());
        }
        return super.visitAssignment(assignment, ignored);
    }

    /** The assignment itself has the type of its variable; as a statement nothing uses that value. */
    @Override public Void visitExpressionStatement(ExpressionStatementTree statement, Void ignored) {
        if (plain(statement.getExpression()) instanceof AssignmentTree) allow(statement.getExpression());
        return super.visitExpressionStatement(statement, ignored);
    }

    @Override public Void visitMemberSelect(MemberSelectTree select, Void ignored) {
        var holder = plain(select.getExpression());
        var member = element.apply(select);
        if (self(holder) || member != null && (local(holder) || member.getKind() == ElementKind.METHOD && fresh(holder))) allow(select.getExpression());
        return super.visitMemberSelect(select, ignored);
    }

    @Override public Void visitMethodInvocation(MethodInvocationTree call, Void ignored) {
        var method = element.apply(call);
        if (shared(method, "set") && call.getArguments().size() == 2) {
            var value = plain(call.getArguments().get(1));
            if (local(value) || fresh(value)) allow(call.getArguments().get(1));
        }
        if (method != null && method.getKind() == ElementKind.METHOD && !method.getModifiers().contains(Modifier.STATIC)
                && columnar.test(method.getEnclosingElement().asType())) passed(call);
        if (!closure && RustKernelEmitter.sharedWork(method) && plain(call.getArguments().getLast()) instanceof LambdaExpressionTree lambda) {
            // Code in place, not a closure. Its parameters are the copies that each or pair puts back.
            scan(call.getMethodSelect(), ignored);
            for (var given : call.getArguments().subList(0, call.getArguments().size() - 1)) scan(given, ignored);
            if (lambda.getBody() instanceof ExpressionTree body && plain(body) instanceof AssignmentTree) allow(body);
            return scan(lambda.getBody(), ignored);
        }
        return super.visitMethodInvocation(call, ignored);
    }

    /** The objects among the arguments of a method of a Columnar class: each has another name than the receiver and the others. */
    private void passed(MethodInvocationTree call) {
        var given = new java.util.HashSet<Element>();
        if (call.getMethodSelect() instanceof MemberSelectTree select && local(plain(select.getExpression()))) given.add(element.apply(plain(select.getExpression())));
        for (var argument : call.getArguments()) {
            if (!columnar.test(type.apply(argument))) continue;
            var value = plain(argument);
            if (local(value) && !given.add(element.apply(value))) {
                throw unsupported.apply(argument, "'" + value + "' would be two objects of one call: a @Columnar object is passed once, and not to its own method");
            }
            if (local(value) || fresh(value)) allow(argument);
        }
    }

    @Override public Void visitLambdaExpression(LambdaExpressionTree lambda, Void ignored) {
        boolean around = closure;
        closure = true;
        super.visitLambdaExpression(lambda, ignored);
        closure = around;
        return null;
    }
}
