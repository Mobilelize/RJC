package dev.rjc.runtime.bridge;

import dev.rjc.runtime.Guarantee;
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
    OWNED_INT_ARRAY("__rjc_", "_owned_array", AbiType.RESULT, AbiType.INT),
    SCALAR("__rjc_", "_scalar", AbiType.LONG),
    CHECKED_SCALAR("__rjc_", "_checked_scalar", AbiType.LONG);

    public static final long INVALID_SLICE = 1L << 32;
    /** Status field of the native result structure. A fault status carries its operands in the value field. */
    public static final long STATUS_OK = 0;
    public static final long STATUS_DIVIDE_BY_ZERO = 1;
    /** Value: array length in the high 32 bits, index in the low 32 bits. */
    public static final long STATUS_INDEX_OUT_OF_BOUNDS = 2;
    /**
     * Version of the contract between generated bindings, this runtime and the generated library:
     * export names, signatures, the result structure and the status codes. Change it with any of them.
     */
    public static final long ABI_VERSION = 6;
    public static final String ABI_VERSION_EXPORT = "rjc_abi_version";
    /** Optional export of a baseline library: the processor level of the machine it runs on. */
    public static final String CPU_LEVEL_EXPORT = "rjc_cpu_level";
    /** Value: the requested array length. */
    public static final long STATUS_NEGATIVE_ARRAY_SIZE = 3;
    /** Value: the requested payload bytes, or -1 when the element count itself overflowed. */
    public static final long STATUS_OUT_OF_MEMORY = 4;
    /** A Rust library function panicked. The value is unused: the panic message is not carried. */
    public static final long STATUS_PANIC = 5;
    /** An exact operation overflowed. The value says which: 0 int, 1 long, 2 and 3 the absolute value of their minimum. */
    public static final long STATUS_OVERFLOW = 6;
    /**
     * A bad index into a java.lang.String. Value: the index in the low 32 bits, the length in UTF-16 units in bits 32 to 62,
     * and in bit 63 whether every character of the text is Latin-1 (the JVM's message may depend on it).
     */
    public static final long STATUS_STRING_INDEX_OUT_OF_BOUNDS = 7;
    /**
     * A bad range of {@code String.substring}. The only status with more in it: its low 8 bits are 8, bit 8 says the call had one
     * argument, and the high 32 bits hold the length in UTF-16 units. Value: the begin in the low 32 bits, the end in the high 32.
     */
    public static final long STATUS_STRING_RANGE_OUT_OF_BOUNDS = 8;
    /**
     * A {@code throw} of the program. The low 8 bits of the status are 9, bits 8 to 15 the position of the exception in
     * {@link Thrown}, bit 16 whether it has a message, the high 32 bits the length of the message in UTF-16 units. Value: the
     * address of the message, which the thread keeps until its next throw in native code; the binding reads it at once. The
     * message of {@link Thrown#PANIC} is UTF-8, and its length in bytes.
     */
    public static final long STATUS_THROWN = 9;
    /** A Java method that native code called threw. The exception itself waits on the JVM side: {@code JavaCalls}, or the JNI function. */
    public static final long STATUS_JAVA = 10;
    public static final MemoryLayout RESULT_LAYOUT = MemoryLayout.structLayout(ValueLayout.JAVA_LONG, ValueLayout.JAVA_LONG);
    // Each carrier uses two JVM slots. A checked downcall can also use two native address
    // carriers for the callee and the return buffer.
    public static final int MAX_SCALAR_PARAMETERS = 125;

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
        if (this == SCALAR || this == CHECKED_SCALAR) {
            throw new IllegalArgumentException("primitive scalar binding requires its arity");
        }
        return bind(symbols, method, descriptor);
    }

    public MethodHandle bindScalar(SymbolLookup symbols, String method, int arity) {
        if (arity < 0 || arity > MAX_SCALAR_PARAMETERS) throw new IllegalArgumentException("unsupported scalar arity");
        MemoryLayout resultLayout = switch (this) {
            case SCALAR -> ValueLayout.JAVA_LONG;
            case CHECKED_SCALAR -> RESULT_LAYOUT;
            default -> throw new IllegalArgumentException("expected a primitive scalar ABI");
        };
        var parameters = new MemoryLayout[arity];
        java.util.Arrays.fill(parameters, ValueLayout.JAVA_LONG);
        return bind(symbols, method, FunctionDescriptor.of(resultLayout, parameters));
    }

    /**
     * Binds an export of primitives as a critical call: the JVM makes no thread transition, so a
     * garbage collection waits until it returns. Only for an export with a proof of
     * {@link Guarantee.Profile#NATIVE_CRITICAL}.
     */
    public MethodHandle bindCritical(SymbolLookup symbols, String method, int arity) {
        FunctionDescriptor function;
        if (this == TWO_INTS) {
            function = descriptor;
        } else if (this == SCALAR && arity >= 0 && arity <= MAX_SCALAR_PARAMETERS) {
            var parameters = new MemoryLayout[arity];
            java.util.Arrays.fill(parameters, ValueLayout.JAVA_LONG);
            function = FunctionDescriptor.of(ValueLayout.JAVA_LONG, parameters);
        } else {
            throw new IllegalArgumentException("a critical call takes primitives and cannot fail");
        }
        String name = symbol(method);
        var address = symbols.find(name).orElseThrow(() -> new IllegalStateException("missing native export " + name));
        return Linker.nativeLinker().downcallHandle(address, function, Linker.Option.critical(false));
    }

    /**
     * Binds a function whose parameters are primitives ('V', one long) and slices ('S', an address
     * and an element count), in the order of the shape. With borrow the call is critical and may
     * receive memory of the Java heap; it then holds off every safepoint until it returns.
     */
    public MethodHandle bindSlices(SymbolLookup symbols, String method, String shape, boolean borrow) {
        MemoryLayout resultLayout = switch (this) {
            case SCALAR -> ValueLayout.JAVA_LONG;
            case CHECKED_SCALAR -> RESULT_LAYOUT;
            default -> throw new IllegalArgumentException("expected a primitive scalar ABI");
        };
        var parameters = new java.util.ArrayList<MemoryLayout>();
        for (char kind : shape.toCharArray()) {
            if (kind == 'S') parameters.add(ValueLayout.ADDRESS);
            else if (kind != 'V') throw new IllegalArgumentException("unknown parameter kind " + kind);
            parameters.add(ValueLayout.JAVA_LONG);
        }
        if (parameters.size() > MAX_SCALAR_PARAMETERS) throw new IllegalArgumentException("too many native parameters");
        String name = symbol(method);
        var address = symbols.find(name).orElseThrow(() -> new IllegalStateException("missing native export " + name));
        var function = FunctionDescriptor.of(resultLayout, parameters.toArray(MemoryLayout[]::new));
        return borrow ? Linker.nativeLinker().downcallHandle(address, function, Linker.Option.critical(true))
                : Linker.nativeLinker().downcallHandle(address, function);
    }

    private MethodHandle bind(SymbolLookup symbols, String method, FunctionDescriptor function) {
        long stamp = PackagedNative.startProfile();
        String name = symbol(method);
        var address = symbols.find(name).orElseThrow(() -> new IllegalStateException("missing native export " + name));
        stamp = PackagedNative.elapsed("symbol-lookup", stamp);
        var linker = Linker.nativeLinker();
        stamp = PackagedNative.elapsed("native-linker", stamp);
        var handle = linker.downcallHandle(address, function);
        PackagedNative.elapsed("downcall-handle", stamp);
        return handle;
    }

    private enum AbiType {
        INT(ValueLayout.JAVA_INT, "i32"),
        LONG(ValueLayout.JAVA_LONG, "i64"),
        RESULT(MemoryLayout.structLayout(ValueLayout.JAVA_LONG, ValueLayout.JAVA_LONG), "RjcResult"),
        CONST_INT_POINTER(ValueLayout.ADDRESS, "*const i32");

        final MemoryLayout layout;
        final String rustType;
        AbiType(MemoryLayout layout, String rustType) {
            this.layout = layout;
            this.rustType = rustType;
        }
    }
}
