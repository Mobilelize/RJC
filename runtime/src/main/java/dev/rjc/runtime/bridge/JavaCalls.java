package dev.rjc.runtime.bridge;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemoryLayout;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.Arrays;

/**
 * Native code calls a {@code @Jvm} method, on Java 22 and later. For each such method the generated binding class has a
 * static method {@code java_n} that native code calls through a function pointer: the address of two words for what does
 * not fit in the result, then every argument as 64 bits, a String as the address and the length of its UTF-8.
 *
 * <p>An exception must not leave a function that native code called: the JVM would end the process. {@code java_n}
 * catches it, {@link #threw} keeps it, native code returns the status {@link NativeSignature#STATUS_JAVA}, and the call
 * that entered native code throws the same object.
 */
public final class JavaCalls {
    private static final MemorySegment MEMORY = MemorySegment.NULL.reinterpret(Long.MAX_VALUE);
    private static final ThreadLocal<Throwable> THROWN = new ThreadLocal<>();
    /** Used when the thread's own place could not be written, because no memory was left. */
    private static volatile Throwable last;
    private static final int KEPT = 1 << 16;
    /** The UTF-8 of the last String that a method gave to native code on this thread, which copies it at once. */
    private static final ThreadLocal<MemorySegment> TEXT = new ThreadLocal<>();

    private JavaCalls() {}

    /** Gives the library the function pointer of {@code name}, the index-th method that it calls. */
    public static void bind(SymbolLookup library, MethodHandles.Lookup binding, int index, String name, int words) {
        try {
            var parameters = new Class<?>[words + 1];
            Arrays.fill(parameters, long.class);
            var layouts = new MemoryLayout[words + 1];
            Arrays.fill(layouts, ValueLayout.JAVA_LONG);
            var method = binding.findStatic(binding.lookupClass(), name, MethodType.methodType(long.class, parameters));
            var linker = Linker.nativeLinker();
            // The library stays loaded until the JVM ends, and so does what it may call.
            var pointer = linker.upcallStub(method, FunctionDescriptor.of(ValueLayout.JAVA_LONG, layouts), Arena.global());
            long bound = (long) linker.downcallHandle(library.find("rjc_java_bind").orElseThrow(),
                    FunctionDescriptor.of(ValueLayout.JAVA_LONG, ValueLayout.JAVA_LONG, ValueLayout.ADDRESS)).invokeExact((long) index, pointer);
            if (bound != index) throw new IllegalStateException("the RJC library does not call " + name);
        } catch (RuntimeException | Error failure) {
            throw failure;
        } catch (Throwable failure) {
            throw new IllegalStateException("native code cannot call " + name, failure);
        }
    }

    /** A String argument from native code. */
    public static String text(long address, long length) {
        if (length == 0) return "";
        byte[] bytes = new byte[Math.toIntExact(length)];
        MemorySegment.copy(MEMORY, ValueLayout.JAVA_BYTE, address, bytes, 0, bytes.length);
        return new String(bytes, java.nio.charset.StandardCharsets.UTF_8);
    }

    /** A String result for native code: its length in UTF-8, and its address in the second word at {@code out}. */
    public static long give(long out, String text, String method) {
        byte[] bytes = NativeText.given(text, method);
        var memory = TEXT.get();
        // The memory of a long text is given up when a short one follows.
        if (memory == null || memory.byteSize() < bytes.length || memory.byteSize() > KEPT && bytes.length <= KEPT) {
            memory = Arena.ofAuto().allocate(Math.max(256, bytes.length), 8);
            TEXT.set(memory);
        }
        MemorySegment.copy(bytes, 0, memory, ValueLayout.JAVA_BYTE, 0, bytes.length);
        MEMORY.set(ValueLayout.JAVA_LONG, out + Long.BYTES, memory.address());
        return bytes.length;
    }

    /** Keeps what a method threw and says so in the first word at {@code out}. */
    public static long threw(long out, Throwable thrown) {
        MEMORY.set(ValueLayout.JAVA_LONG, out, 1);
        try {
            THROWN.set(thrown);
        } catch (Throwable noMemory) {
            last = thrown;
        }
        return 0;
    }

    /** What the Java method threw that ended the native call. Native code ends a call itself when the stack has no room for Java. */
    static Throwable taken() {
        var thrown = THROWN.get();
        if (thrown != null) {
            THROWN.remove();
            return thrown;
        }
        thrown = last;
        last = null;
        return thrown != null ? thrown : new StackOverflowError();
    }

    /** Throws any exception as it is: a method that native code calls may declare a checked one, and so does the native method. */
    @SuppressWarnings("unchecked")
    public static <E extends Throwable> RuntimeException unchecked(Throwable thrown) throws E {
        throw (E) thrown;
    }
}
