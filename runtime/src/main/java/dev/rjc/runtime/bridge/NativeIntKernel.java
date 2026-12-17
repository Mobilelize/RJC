package dev.rjc.runtime.bridge;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.nio.file.Path;
import java.util.Objects;

/** A synchronous, thread-confined binding to an RJC-generated integer slice export. */
public final class NativeIntKernel implements AutoCloseable {
    private final Thread owner = Thread.currentThread();
    private final Arena library;
    private final MethodHandle target;

    /** Loads a trusted library built from the RJC-generated slice bridge. */
    public NativeIntKernel(Path libraryPath, String methodName) {
        Objects.requireNonNull(libraryPath, "libraryPath");
        if (!methodName.matches("[A-Za-z_][A-Za-z_0-9]*")) throw new IllegalArgumentException("invalid native kernel name");
        var scope = Arena.ofConfined();
        try {
            var symbols = SymbolLookup.libraryLookup(libraryPath.toAbsolutePath(), scope);
            target = NativeSignature.READ_ONLY_INTS.bind(symbols, methodName);
            library = scope;
        } catch (RuntimeException | Error failure) {
            scope.close();
            throw failure;
        }
    }

    /** Includes allocation, copying, the native invocation and cleanup. */
    public int invoke(int[] input) {
        Objects.requireNonNull(input, "input");
        checkAccess();
        return invokeCopied(target, input);
    }

    /** Uses bulk copying. The caller keeps the input unchanged throughout the call. */
    public int invokeBulk(int[] stableInput) {
        Objects.requireNonNull(stableInput, "stableInput");
        checkAccess();
        return invokeScratch(target, stableInput, true);
    }

    /** Borrows the private native buffer for the duration of the call. */
    public int invoke(OwnedInts input) {
        Objects.requireNonNull(input, "input");
        checkAccess();
        input.checkAccess();
        return invokeSlice(target, input.data, input.length);
    }

    private void checkAccess() {
        if (!library.scope().isAlive()) throw new IllegalStateException("native kernel is closed");
        if (owner != Thread.currentThread()) throw new WrongThreadException("native kernel is confined to its owner");
    }

    /** Calls a checked read-only slice export with a scratch copy of the Java array. */
    public static int invokeCopied(MethodHandle target, int[] input) {
        return invokeScratch(target, input, false);
    }

    private static int invokeScratch(MethodHandle target, int[] input, boolean bulk) {
        int length = input.length;
        if (length == 0) return invokeSlice(target, MemorySegment.NULL, 0);
        try (var scratch = Arena.ofConfined()) {
            var data = scratch.allocate(ValueLayout.JAVA_INT, length);
            if (bulk) {
                copyStableInput(input, data);
            } else {
                copyElements(input, data);
            }
            return invokeSlice(target, data, length);
        }
    }

    private static void copyStableInput(int[] input, MemorySegment data) {
        MemorySegment.copy(MemorySegment.ofArray(input), 0, data, 0, data.byteSize());
    }

    private static void copyElements(int[] input, MemorySegment data) {
        for (int index = 0; index < input.length; index++) {
            data.setAtIndex(ValueLayout.JAVA_INT, index, input[index]);
        }
    }

    private static int invokeSlice(MethodHandle target, MemorySegment data, int length) {
        try {
            long result = (long) target.invokeExact(data, length);
            if (result == NativeSignature.INVALID_SLICE) throw new IllegalStateException("native kernel rejected the slice");
            return Math.toIntExact(result);
        } catch (RuntimeException | Error failure) {
            throw failure;
        } catch (Throwable failure) {
            throw new IllegalStateException("native kernel invocation failed", failure);
        }
    }

    @Override public void close() { library.close(); }

    /** Owns initialized native-endian storage without exposing its address or segment. */
    public static final class OwnedInts implements AutoCloseable {
        private final Arena arena;
        private final MemorySegment data;
        private final int length;

        public OwnedInts(int length) {
            if (length < 0) throw new IllegalArgumentException("negative length");
            var scope = Arena.ofConfined();
            try {
                data = scope.allocate(ValueLayout.JAVA_INT, length);
                arena = scope;
                this.length = length;
            } catch (RuntimeException | Error failure) {
                scope.close();
                throw failure;
            }
        }

        /** Copies a source array that stays unchanged during the copy. */
        public void copyFrom(int[] input) {
            checkLength(input);
            copyStableInput(input, data);
        }

        /** Copies into reusable storage using ordered Java int reads. */
        public void copyElementsFrom(int[] input) {
            checkLength(input);
            checkAccess();
            copyElements(input, data);
        }

        private void checkLength(int[] input) {
            Objects.requireNonNull(input, "input");
            if (input.length != length) throw new IllegalArgumentException("array length does not match the buffer");
        }

        public int get(int index) { return data.getAtIndex(ValueLayout.JAVA_INT, index); }
        public void set(int index, int value) { data.setAtIndex(ValueLayout.JAVA_INT, index, value); }

        private void checkAccess() {
            if (!data.scope().isAlive()) throw new IllegalStateException("native buffer is closed");
            if (!data.isAccessibleBy(Thread.currentThread())) throw new WrongThreadException("native buffer is confined to its owner");
        }

        @Override public void close() { arena.close(); }
    }
}
