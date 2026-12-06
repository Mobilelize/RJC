package dev.rjc.runtime;

import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemoryLayout;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/** The supported Java-to-C calls and their native carriers. */
public enum NativeSignature {
    TWO_INTS("rjc_", "", AbiType.INT, AbiType.INT, AbiType.INT),
    READ_ONLY_INTS("__rjc_", "_slice", AbiType.LONG, AbiType.CONST_INT_POINTER, AbiType.INT),
    OWNED_INT_ARRAY("__rjc_", "_owned_array", AbiType.LONG, AbiType.INT);

    public static final long INVALID_SLICE = 1L << 32;
    public static final long RETRY_ARRAY_ON_JVM = (1L << 32) + 1;
    // Bound the additional native memory per in-flight allocation to four MiB.
    public static final int MAX_NATIVE_ARRAY_LENGTH = 1 << 20;
    public static final int MAX_NATIVE_ARRAY_BYTES = MAX_NATIVE_ARRAY_LENGTH * Integer.BYTES;

    private final String prefix;
    private final String suffix;
    private final AbiType result;
    private final List<AbiType> arguments;
    private final FunctionDescriptor descriptor;

    NativeSignature(String prefix, String suffix, AbiType result, AbiType... arguments) {
        this.prefix = prefix;
        this.suffix = suffix;
        this.result = result;
        this.arguments = List.of(arguments);
        descriptor = FunctionDescriptor.of(result.layout,
                this.arguments.stream().map(type -> type.layout).toArray(MemoryLayout[]::new));
    }

    public String symbol(String method) {
        return prefix + method + suffix;
    }

    public String rustDeclaration(String method, String... names) {
        if (names.length != arguments.size()) throw new IllegalArgumentException("wrong native argument count");
        return "fn " + symbol(method) + "(" + IntStream.range(0, names.length)
                .mapToObj(index -> names[index] + ": " + arguments.get(index).rustType)
                .collect(Collectors.joining(", ")) + ") -> " + result.rustType;
    }

    public MethodHandle bind(SymbolLookup symbols, String method) {
        long stamp = PackagedNative.startProfile();
        String name = symbol(method);
        var address = symbols.find(name).orElseThrow(() -> new IllegalStateException("missing native export " + name));
        stamp = PackagedNative.elapsed("symbol-lookup", stamp);
        var linker = Linker.nativeLinker();
        stamp = PackagedNative.elapsed("native-linker", stamp);
        var handle = linker.downcallHandle(address, descriptor);
        PackagedNative.elapsed("downcall-handle", stamp);
        return handle;
    }

    private enum AbiType {
        INT(ValueLayout.JAVA_INT, "i32"),
        LONG(ValueLayout.JAVA_LONG, "i64"),
        CONST_INT_POINTER(ValueLayout.ADDRESS, "*const i32");

        final MemoryLayout layout;
        final String rustType;
        AbiType(MemoryLayout layout, String rustType) {
            this.layout = layout;
            this.rustType = rustType;
        }
    }
}
