package dev.rjc.runtime;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.nio.file.Path;
import java.util.Objects;

/** A synchronous, thread-confined binding to an RJC-generated integer slice export. */
public final class NativeIntKernel implements AutoCloseable {
    private static final long INVALID = 1L << 32;
    private final Thread owner = Thread.currentThread();
    private final Arena library;
    private final MethodHandle target;

    /** Loads a trusted library built from the RJC-generated slice bridge. */
    public NativeIntKernel(Path libraryPath, String methodName) {
        Objects.requireNonNull(libraryPath, "libraryPath");
        if (!methodName.matches("[A-Za-z_][A-Za-z_0-9]*")) throw new IllegalArgumentException("invalid native kernel name");
        var scope = Arena.ofConfined();
        try {
            var symbol = SymbolLookup.libraryLookup(libraryPath.toAbsolutePath(), scope)
                    .find("__rjc_" + methodName + "_slice").orElseThrow();
            target = Linker.nativeLinker().downcallHandle(symbol,
                    FunctionDescriptor.of(ValueLayout.JAVA_LONG, ValueLayout.ADDRESS, ValueLayout.JAVA_INT));
            library = scope;
        } catch (RuntimeException | Error failure) {
            scope.close();
            throw failure;
        }
    }

    /** Includes allocation, copying, the native invocation and cleanup. */
    public int invoke(int[] input) {
        Objects.requireNonNull(input, "input");
        try (var scratch = new OwnedInts(input.length)) {
            scratch.copyFrom(input);
            return invoke(scratch);
        }
    }

    /** Borrows the private native buffer for the duration of the call. */
    public int invoke(OwnedInts input) {
        Objects.requireNonNull(input, "input");
        if (!library.scope().isAlive()) throw new IllegalStateException("native kernel is closed");
        if (owner != Thread.currentThread()) throw new WrongThreadException("native kernel is confined to its owner");
        input.checkAccess();
        try {
            long result = (long) target.invokeExact(input.data, input.length);
            if (result == INVALID) throw new IllegalStateException("native kernel rejected the slice");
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

        public void copyFrom(int[] input) {
            Objects.requireNonNull(input, "input");
            if (input.length != length) throw new IllegalArgumentException("array length does not match the buffer");
            MemorySegment.copy(MemorySegment.ofArray(input), 0, data, 0, data.byteSize());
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
