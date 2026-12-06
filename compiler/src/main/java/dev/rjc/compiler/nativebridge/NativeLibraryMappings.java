package dev.rjc.compiler.nativebridge;

import com.sun.source.util.Trees;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import javax.lang.model.element.Element;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.element.Modifier;
import javax.lang.model.type.TypeKind;
import javax.lang.model.util.Elements;

/** Resolved bindings for the trusted Java surface of the current Rust library slice. */
final class NativeLibraryMappings {
    enum Access { OWNED, MUTABLE_RECEIVER, SHARED_RECEIVER }

    enum VectorOperation {
        CREATE("<init>", TypeKind.VOID, List.of(), "new", Access.OWNED),
        PUSH("push", TypeKind.VOID, List.of(TypeKind.INT), "push", Access.MUTABLE_RECEIVER),
        GET("get", TypeKind.INT, List.of(TypeKind.INT), "get", Access.SHARED_RECEIVER);

        final String javaName;
        final TypeKind result;
        final List<TypeKind> parameters;
        final String rustName;
        final Access access;

        VectorOperation(String javaName, TypeKind result, List<TypeKind> parameters, String rustName, Access access) {
            this.javaName = javaName;
            this.result = result;
            this.parameters = parameters;
            this.rustName = rustName;
            this.access = access;
        }
    }

    static final String VECTOR_ELEMENT_TYPE = "i32";
    private final Map<VectorOperation, ExecutableElement> vector;

    NativeLibraryMappings(Elements elements, Trees trees) {
        var symbols = new EnumMap<VectorOperation, ExecutableElement>(VectorOperation.class);
        var declaration = elements.getTypeElement("dev.rjc.runtime.RjcIntVector");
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
