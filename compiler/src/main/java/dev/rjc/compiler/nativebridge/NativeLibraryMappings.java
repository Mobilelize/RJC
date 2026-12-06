package dev.rjc.compiler.nativebridge;

import com.sun.source.util.Trees;
import java.util.EnumMap;
import java.util.Map;
import javax.lang.model.element.Element;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.element.Modifier;
import javax.lang.model.util.Elements;

/** Resolved bindings for the trusted Java surface of the current Rust library slice. */
final class NativeLibraryMappings {
    enum Access { OWNED, MUTABLE_RECEIVER, SHARED_RECEIVER }

    private final Map<VectorOperation, ExecutableElement> vector;

    NativeLibraryMappings(Elements elements, Trees trees) {
        var symbols = new EnumMap<VectorOperation, ExecutableElement>(VectorOperation.class);
        var declaration = elements.getTypeElement(VectorOperation.JAVA_OWNER);
        // Only the runtime already placed on the restricted javac classpath is a trust root.
        if (declaration != null && trees.getPath(declaration) == null) {
            for (var member : declaration.getEnclosedElements()) {
                if (!(member instanceof ExecutableElement method) || method.getModifiers().contains(Modifier.STATIC)) continue;
                for (var operation : VectorOperation.values()) {
                    if (method.getSimpleName().contentEquals(operation.javaName)
                            && method.getReturnType().getKind() == operation.result
                            && method.getParameters().stream().map(p -> p.asType().getKind()).toList().equals(operation.parameters)) {
                        symbols.put(operation, method);
                    }
                }
            }
        }
        vector = Map.copyOf(symbols);
    }

    boolean matches(VectorOperation operation, Element symbol, Access expectedAccess) {
        var expected = vector.get(operation);
        return operation.access == expectedAccess && expected != null && expected.equals(symbol);
    }
}
