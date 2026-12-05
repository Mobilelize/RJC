package dev.rjc.compiler.frontend;

import com.sun.source.tree.CaseTree;
import com.sun.source.tree.CompilationUnitTree;
import com.sun.source.tree.ExpressionStatementTree;
import com.sun.source.tree.LambdaExpressionTree;
import com.sun.source.tree.MemberReferenceTree;
import com.sun.source.tree.MethodInvocationTree;
import com.sun.source.tree.MethodTree;
import com.sun.source.tree.NewClassTree;
import com.sun.source.tree.SwitchTree;
import com.sun.source.tree.Tree;
import com.sun.source.util.JavacTask;
import com.sun.source.util.TreePath;
import com.sun.source.util.TreePathScanner;
import com.sun.source.util.Trees;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.element.Element;
import javax.lang.model.element.Modifier;
import javax.lang.model.element.TypeElement;
import javax.lang.model.type.DeclaredType;
import javax.lang.model.type.IntersectionType;
import javax.lang.model.type.TypeKind;
import javax.lang.model.type.TypeMirror;
import javax.lang.model.util.ElementFilter;
import javax.tools.Diagnostic;

/** Checks direct result discards after javac has resolved calls and target types. */
public final class ResultUseCheck {
    private static final String ANNOTATION = "dev.rjc.runtime.RjcMustUse";

    private ResultUseCheck() {}

    public static void check(JavacTask task, Iterable<? extends CompilationUnitTree> units) {
        Trees trees = Trees.instance(task);
        var elements = task.getElements();
        for (CompilationUnitTree unit : units) {
            new TreePathScanner<Void, Void>() {
                @Override
                public Void visitMethod(MethodTree method, Void unused) {
                    var symbol = trees.getElement(getCurrentPath());
                    if (symbol instanceof ExecutableElement executable && executable.getReturnType().getKind() == TypeKind.VOID
                            && mustUse(executable)) {
                        error(method, "@RjcMustUse requires a value-returning method");
                    }
                    return super.visitMethod(method, unused);
                }

                @Override
                public Void visitMethodInvocation(MethodInvocationTree call, Void unused) {
                    TreePath path = getCurrentPath();
                    if (isDiscarded(call, path)) checkDiscard(call, path, trees.getTypeMirror(path));
                    return super.visitMethodInvocation(call, unused);
                }

                @Override
                public Void visitNewClass(NewClassTree allocation, Void unused) {
                    TreePath path = getCurrentPath();
                    if (isDiscarded(allocation, path)) checkDiscard(allocation, path, trees.getTypeMirror(path));
                    return super.visitNewClass(allocation, unused);
                }

                private boolean isDiscarded(Tree expression, TreePath path) {
                    TreePath parent = path.getParentPath();
                    return parent.getLeaf() instanceof ExpressionStatementTree
                            || parent.getLeaf() instanceof CaseTree rule && rule.getBody() == expression
                                    && parent.getParentPath().getLeaf() instanceof SwitchTree
                            || parent.getLeaf() instanceof LambdaExpressionTree && hasVoidDescriptor(trees.getTypeMirror(parent));
                }

                @Override
                public Void visitMemberReference(MemberReferenceTree reference, Void unused) {
                    TreePath path = getCurrentPath();
                    if (hasVoidDescriptor(trees.getTypeMirror(path))
                            && trees.getElement(path) instanceof ExecutableElement implementation) {
                        TypeMirror result = reference.getMode() == MemberReferenceTree.ReferenceMode.NEW
                                ? trees.getTypeMirror(new TreePath(path, reference.getQualifierExpression()))
                                : implementation.getReturnType();
                        checkDiscard(reference, path, result);
                    }
                    return super.visitMemberReference(reference, unused);
                }

                private void checkDiscard(Tree site, TreePath path, TypeMirror result) {
                    if (result instanceof DeclaredType type && mustUse(type.asElement())) {
                        error(site, "discarded @RjcMustUse result of type " + type.asElement());
                    } else if (result != null && result.getKind() != TypeKind.VOID
                            && trees.getElement(path) instanceof ExecutableElement method && mustUse(method)) {
                        error(site, "discarded @RjcMustUse result from " + method.getEnclosingElement() + "." + method);
                    }
                }

                private boolean hasVoidDescriptor(TypeMirror target) {
                    if (target instanceof IntersectionType intersection) {
                        return intersection.getBounds().stream().anyMatch(this::hasVoidDescriptor);
                    }
                    // After javac accepts a lambda/reference, every abstract instance
                    // method with a void return belongs to its void descriptor.
                    // Object's public void methods are final and cannot be redeclared.
                    return target instanceof DeclaredType declared
                            && declared.asElement() instanceof TypeElement type
                            && ElementFilter.methodsIn(elements.getAllMembers(type)).stream()
                                    .anyMatch(method -> method.getModifiers().contains(Modifier.ABSTRACT)
                                            && method.getReturnType().getKind() == TypeKind.VOID);
                }

                private void error(Tree site, String message) {
                    trees.printMessage(Diagnostic.Kind.ERROR, message, site, unit);
                }
            }.scan(unit, null);
        }
    }

    private static boolean mustUse(Element declaration) {
        return declaration.getAnnotationMirrors().stream().anyMatch(annotation ->
                annotation.getAnnotationType().asElement() instanceof TypeElement type
                        && type.getQualifiedName().contentEquals(ANNOTATION));
    }
}
