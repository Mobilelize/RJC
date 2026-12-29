package dev.rjc.compiler.nativebridge;

import com.sun.source.tree.AssignmentTree;
import com.sun.source.tree.CompoundAssignmentTree;
import com.sun.source.tree.ExpressionTree;
import com.sun.source.tree.IdentifierTree;
import com.sun.source.tree.MemberSelectTree;
import com.sun.source.tree.MethodInvocationTree;
import com.sun.source.tree.MethodTree;
import com.sun.source.tree.NewClassTree;
import com.sun.source.tree.UnaryTree;
import com.sun.source.util.TreePath;
import com.sun.source.util.TreePathScanner;
import com.sun.source.util.Trees;
import java.util.Set;
import javax.lang.model.element.Element;
import javax.lang.model.element.ElementKind;
import javax.lang.model.element.TypeElement;
import javax.lang.model.type.ArrayType;
import javax.lang.model.type.DeclaredType;
import javax.lang.model.type.TypeMirror;

/**
 * The constructor through which every value of a record goes, when the record writes it itself. Native code runs it as a static method
 * (JavaForms). A record that native code gives to Java is made again there, by the same constructor: that is the same value only when
 * the constructor looks at the components and leaves them as they are.
 */
final class RecordConstructors {
    static final String CHANGES = " has a constructor that may change its components, or do more than look at them. Java runs it again for a record that comes from native code,"
            + " so that it could have another value: change the components before new, or keep the method private";

    private RecordConstructors() {}

    /** Classes whose methods only compute, for the values that a component can have. */
    private static final Set<String> PURE = Set.of("java.lang.String", "java.lang.Math", "java.lang.StrictMath", "java.util.Objects", "java.lang.Integer", "java.lang.Long",
            "java.lang.Short", "java.lang.Byte", "java.lang.Character", "java.lang.Boolean", "java.lang.Float", "java.lang.Double");

    /** The constructor with the components as its parameters, if the record writes it; else null. */
    static MethodTree own(Trees trees, TypeElement record) {
        for (var member : record.getEnclosedElements()) {
            if (member.getKind() != ElementKind.CONSTRUCTOR || !(member instanceof javax.lang.model.element.ExecutableElement constructor)) continue;
            var parameters = constructor.getParameters();
            var components = record.getRecordComponents();
            boolean all = parameters.size() == components.size();
            for (int index = 0; all && index < components.size(); index++) all = parameters.get(index).asType().toString().equals(components.get(index).asType().toString());
            // javac writes one without a place in the source.
            if (all && trees.getTree(constructor) instanceof MethodTree tree && tree.getBody() != null && written(trees, constructor, tree)) return tree;
        }
        return null;
    }

    /** Whether the record, or one in it, writes its constructor: Java would run it on memory that nothing has filled yet. */
    static boolean within(Trees trees, TypeMirror type) {
        return type instanceof DeclaredType declared && declared.asElement() instanceof TypeElement element && element.getKind() == ElementKind.RECORD && trees.getTree(element) != null
                && (own(trees, element) != null || element.getRecordComponents().stream().anyMatch(component -> !component.asType().equals(type) && within(trees, component.asType())));
    }

    private static boolean written(Trees trees, Element constructor, MethodTree tree) {
        var unit = trees.getPath(constructor).getCompilationUnit();
        return trees.getSourcePositions().getEndPosition(unit, tree.getBody()) > trees.getSourcePositions().getStartPosition(unit, tree.getBody());
    }

    /** The first record in the type whose constructor may give another value when it runs again on the components; null if there is none. */
    static TypeElement changing(Trees trees, TypeMirror type) {
        if (type instanceof ArrayType array) return changing(trees, array.getComponentType());
        if (!(type instanceof DeclaredType declared) || !(declared.asElement() instanceof TypeElement element)) return null;
        if (element.getKind() == ElementKind.INTERFACE) {
            for (var permitted : element.getPermittedSubclasses()) if (changing(trees, permitted) instanceof TypeElement found) return found;
            return null;
        }
        if (element.getKind() != ElementKind.RECORD || trees.getTree(element) == null) return null;
        var own = own(trees, element);
        if (own != null && !looks(trees, element, own)) return element;
        for (var component : element.getRecordComponents()) {
            if (!component.asType().equals(type) && changing(trees, component.asType()) instanceof TypeElement found) return found;
        }
        return null;
    }

    /** Whether the constructor only looks at its parameters and gives each component the parameter of its name. */
    private static boolean looks(Trees trees, TypeElement record, MethodTree constructor) {
        boolean[] only = {true};
        new TreePathScanner<Void, Void>() {
            private Element element(ExpressionTree part) { return trees.getElement(new TreePath(getCurrentPath(), part)); }

            private void changed(ExpressionTree target) {
                while (target instanceof com.sun.source.tree.ParenthesizedTree grouped) target = grouped.getExpression();
                // A local variable of the constructor may change.
                if (!(target instanceof IdentifierTree name) || element(name) == null || element(name).getKind() != ElementKind.LOCAL_VARIABLE) only[0] = false;
            }

            @Override public Void visitAssignment(AssignmentTree write, Void ignored) {
                boolean kept = write.getVariable() instanceof MemberSelectTree field && field.getExpression().toString().equals("this")
                        && write.getExpression() instanceof IdentifierTree given && given.getName().equals(field.getIdentifier())
                        && (element(given) == null || element(given).getKind() == ElementKind.PARAMETER);
                if (!kept) changed(write.getVariable());
                return super.visitAssignment(write, ignored);
            }

            @Override public Void visitCompoundAssignment(CompoundAssignmentTree write, Void ignored) {
                changed(write.getVariable());
                return super.visitCompoundAssignment(write, ignored);
            }

            @Override public Void visitUnary(UnaryTree unary, Void ignored) {
                if (Set.of(com.sun.source.tree.Tree.Kind.PREFIX_INCREMENT, com.sun.source.tree.Tree.Kind.PREFIX_DECREMENT, com.sun.source.tree.Tree.Kind.POSTFIX_INCREMENT,
                        com.sun.source.tree.Tree.Kind.POSTFIX_DECREMENT).contains(unary.getKind())) changed(unary.getExpression());
                return super.visitUnary(unary, ignored);
            }

            @Override public Void visitMethodInvocation(MethodInvocationTree call, Void ignored) {
                var target = trees.getElement(getCurrentPath());
                boolean start = call.getMethodSelect().toString().equals("super");
                var owner = target == null ? null : target.getEnclosingElement();
                boolean component = owner instanceof TypeElement type && type.getKind() == ElementKind.RECORD && ((javax.lang.model.element.ExecutableElement) target).getParameters().isEmpty()
                        && type.getRecordComponents().stream().anyMatch(one -> one.getAccessor().equals(target));
                if (!start && !component && (owner == null || !PURE.contains(owner.toString()))) only[0] = false;
                return super.visitMethodInvocation(call, ignored);
            }

            @Override public Void visitNewClass(NewClassTree creation, Void ignored) {
                // An exception; what else is made here is not worth a proof.
                if (!(getCurrentPath().getParentPath().getLeaf() instanceof com.sun.source.tree.ThrowTree)) only[0] = false;
                return super.visitNewClass(creation, ignored);
            }
        }.scan(new TreePath(trees.getPath(record), constructor), null);
        return only[0];
    }
}
