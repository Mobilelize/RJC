package dev.rjc.compiler.frontend;

import com.sun.source.tree.ExpressionTree;
import com.sun.source.tree.IdentifierTree;
import com.sun.source.tree.MemberSelectTree;
import com.sun.source.tree.MethodInvocationTree;
import com.sun.source.tree.Tree;
import com.sun.source.util.Trees;
import dev.rjc.runtime.RjcBuffer;
import dev.rjc.runtime.RjcOwnedBuffer;
import dev.rjc.runtime.RjcRuntimeContract;
import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import javax.lang.model.element.Element;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.element.Modifier;
import javax.lang.model.element.TypeElement;
import javax.lang.model.util.Elements;
import javax.tools.JavaFileManager;
import javax.tools.JavaFileObject;
import javax.tools.StandardLocation;

/** Effect summaries for the exact runtime classes shipped with the compiler. */
public final class RuntimeOwnershipContracts {
    private enum Effect { CONSUME_OWNER, CLOSE_OWNER, CLOSE_VIEW }

    private record Contract(Class<?> owner, String name, String result, List<String> parameters, String version,
                            Effect effect) {
        boolean matches(ExecutableElement method) {
            return method.getSimpleName().contentEquals(name)
                    && method.getModifiers().contains(Modifier.PUBLIC)
                    && method.getModifiers().contains(Modifier.STATIC) == (effect == Effect.CONSUME_OWNER)
                    && method.getReturnType().toString().equals(result)
                    && method.getParameters().stream().map(p -> p.asType().toString()).toList().equals(parameters)
                    && method.getAnnotationMirrors().stream().anyMatch(annotation ->
                            annotation.getAnnotationType().toString().equals(RjcRuntimeContract.class.getCanonicalName())
                                    && annotation.getElementValues().values().stream()
                                            .anyMatch(value -> version.equals(value.getValue())));
        }
    }

    private static final List<Contract> CONTRACTS = List.of(
            new Contract(RjcOwnedBuffer.class, "readIntAndClose", "int",
                    List.of(RjcOwnedBuffer.class.getCanonicalName(), "long"),
                    "rjc.owned-buffer.read-int-and-close.v1", Effect.CONSUME_OWNER),
            new Contract(RjcOwnedBuffer.class, "close", "void", List.of(),
                    "rjc.owned-buffer.close.valid.v1", Effect.CLOSE_OWNER),
            new Contract(RjcOwnedBuffer.View.class, "close", "void", List.of(),
                    "rjc.owned-buffer-view.close.valid.v1", Effect.CLOSE_VIEW));

    private final Map<Element, Effect> effects;

    private RuntimeOwnershipContracts(Map<Element, Effect> effects) {
        this.effects = Map.copyOf(effects);
    }

    public static RuntimeOwnershipContracts resolve(Elements elements, Trees trees, JavaFileManager files) throws IOException {
        var effects = new HashMap<Element, Effect>();
        var trustedClasses = new HashMap<Class<?>, TypeElement>();
        // Owner and view operations delegate to both of these backing classes.
        for (var runtime : List.of(RjcOwnedBuffer.class, RjcOwnedBuffer.View.class, RjcBuffer.class, RjcBuffer.View.class)) {
            var type = elements.getTypeElement(runtime.getCanonicalName());
            if (type == null || trees.getPath(type) != null || !matchesRuntimeBytes(files, runtime)) {
                return new RuntimeOwnershipContracts(Map.of());
            }
            trustedClasses.put(runtime, type);
        }
        for (var contract : CONTRACTS) {
            var type = trustedClasses.get(contract.owner());
            for (var member : type.getEnclosedElements()) {
                if (member instanceof ExecutableElement method && contract.matches(method)) {
                    effects.put(method, contract.effect());
                }
            }
        }
        return new RuntimeOwnershipContracts(effects);
    }

    private static boolean matchesRuntimeBytes(JavaFileManager files, Class<?> owner) throws IOException {
        var resolved = files.getJavaFileForInput(StandardLocation.CLASS_PATH, owner.getName(), JavaFileObject.Kind.CLASS);
        if (resolved == null) return false;
        try (var expected = owner.getResourceAsStream("/" + owner.getName().replace('.', '/') + ".class");
             var actual = resolved.openInputStream()) {
            if (expected == null) return false;
            var bytecode = expected.readAllBytes();
            return java.util.Arrays.equals(bytecode, actual.readNBytes(bytecode.length + 1));
        }
    }

    /** Returns the consumed local for the modeled runtime call, or null. */
    public IdentifierTree consumedBuffer(ExpressionTree expression, Function<Tree, Element> resolve) {
        if (!(expression instanceof MethodInvocationTree call)
                || !(resolve.apply(call) instanceof ExecutableElement method)
                || effects.get(method) != Effect.CONSUME_OWNER
                || call.getArguments().size() != 2
                || !(call.getArguments().getFirst() instanceof IdentifierTree owner)) return null;
        // A Java static call may still evaluate an expression used as a qualifier.
        if (call.getMethodSelect() instanceof MemberSelectTree select
                && !(resolve.apply(select.getExpression()) instanceof TypeElement)) return null;
        return owner;
    }

    /** The caller must prove thread confinement and the absence of outstanding child borrows. */
    boolean closesWithoutThrowWhenValid(Element method) {
        if (method == null) return false;
        var effect = effects.get(method);
        return effect == Effect.CLOSE_OWNER || effect == Effect.CLOSE_VIEW;
    }
}
