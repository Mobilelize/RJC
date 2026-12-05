package dev.rjc.compiler.frontend;

import com.sun.source.tree.ExpressionTree;
import com.sun.source.tree.IdentifierTree;
import com.sun.source.tree.MemberSelectTree;
import com.sun.source.tree.MethodInvocationTree;
import com.sun.source.tree.Tree;
import java.util.function.Function;
import javax.lang.model.element.Element;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.element.Modifier;
import javax.lang.model.element.TypeElement;
import javax.lang.model.type.TypeKind;

/** Recognizes trusted runtime methods by symbol, signature, and contract version. */
public final class RuntimeOwnershipContracts {
    private static final String BUFFER = "dev.rjc.runtime.RjcOwnedBuffer";
    private static final String ANNOTATION = "dev.rjc.runtime.RjcRuntimeContract";
    private static final String READ_AND_CLOSE = "rjc.owned-buffer.read-int-and-close.v1";

    private RuntimeOwnershipContracts() {}

    /** Returns the consumed local for the modeled runtime call, or null. */
    public static IdentifierTree consumedBuffer(ExpressionTree expression, Function<Tree, Element> resolve) {
        if (!(expression instanceof MethodInvocationTree call)
                || !(resolve.apply(call) instanceof ExecutableElement method)
                || !method.getModifiers().contains(Modifier.STATIC)
                || !method.getEnclosingElement().toString().equals(BUFFER)
                || !method.getSimpleName().contentEquals("readIntAndClose")
                || method.getReturnType().getKind() != TypeKind.INT
                || method.getParameters().size() != 2
                || !method.getParameters().getFirst().asType().toString().equals(BUFFER)
                || method.getParameters().get(1).asType().getKind() != TypeKind.LONG
                || call.getArguments().size() != 2
                || !(call.getArguments().getFirst() instanceof IdentifierTree owner)) return null;
        // A Java static call may still evaluate an expression used as a qualifier.
        if (call.getMethodSelect() instanceof MemberSelectTree select
                && !(resolve.apply(select.getExpression()) instanceof TypeElement)) return null;
        boolean trusted = method.getAnnotationMirrors().stream().anyMatch(annotation ->
                annotation.getAnnotationType().toString().equals(ANNOTATION)
                        && annotation.getElementValues().values().stream().anyMatch(value -> READ_AND_CLOSE.equals(value.getValue())));
        return trusted ? owner : null;
    }
}
