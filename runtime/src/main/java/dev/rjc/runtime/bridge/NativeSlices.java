package dev.rjc.runtime.bridge;

import dev.rjc.runtime.support.SliceRules;
import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SegmentAllocator;

/**
 * How the Java arrays behind slice arguments reach native code. A short array is lent in place: the
 * native function reads and writes the Java array itself, in a critical call. A critical call
 * holds off every safepoint of the JVM until it returns, so a long array is copied to native
 * memory instead and the call is an ordinary one.
 *
 * <p>Not checked: that no other thread writes a lent array during the call. Rust assumes it; a
 * method that cannot promise it sets the limit to 0, and every array is then copied.
 */
public final class NativeSlices {
    /** A thread keeps its copy buffer up to this size; a larger copy has its own memory for one call. */
    private static final long RETAINED_BYTES = 1L << 24;
    private static final ThreadLocal<Buffer> BUFFER = new ThreadLocal<>();

    /** The copy buffer of a thread, of which the calls that are running use the first bytes: native code may call Java, and that native code. */
    private static final class Buffer {
        private MemorySegment memory;
        private long used;
    }

    private NativeSlices() {}

    /** The rule of {@link SliceRules}, for bindings generated before it existed. */
    public static boolean borrows(long elements) {
        return SliceRules.borrows(elements);
    }

    public static void exclusive(Object first, int firstOffset, int firstLength, Object second, int secondOffset, int secondLength) {
        SliceRules.exclusive(first, firstOffset, firstLength, second, secondOffset, secondLength);
    }

    /** Native memory of at least the given size for one call, until it is closed. A call inside it has other memory. */
    public static Scratch scratch(long bytes) {
        if (bytes > RETAINED_BYTES) {
            var arena = Arena.ofConfined();
            return new Scratch(arena, null, arena.allocate(bytes, 64), 0);
        }
        var buffer = BUFFER.get();
        if (buffer == null) BUFFER.set(buffer = new Buffer());
        long start = buffer.used;
        if (buffer.memory == null || buffer.memory.byteSize() - start < bytes) {
            if (start != 0) {
                var arena = Arena.ofConfined();
                return new Scratch(arena, null, arena.allocate(bytes, 64), 0);
            }
            // Freed by the garbage collector after the thread is gone or the buffer is replaced.
            buffer.memory = Arena.ofAuto().allocate(Math.max(4096, Long.highestOneBit(bytes - 1) << 1), 64);
        }
        buffer.used = start + ((bytes + 7) & -8L);
        return new Scratch(null, buffer, buffer.memory, start);
    }

    /** Hands out consecutive parts of its memory, aligned to eight bytes. The memory is not cleared. */
    public static final class Scratch implements SegmentAllocator, AutoCloseable {
        private final Arena arena;
        private final Buffer buffer;
        private final MemorySegment memory;
        private final long first;
        private long used;

        private Scratch(Arena arena, Buffer buffer, MemorySegment memory, long first) {
            this.arena = arena;
            this.buffer = buffer;
            this.memory = memory;
            this.first = first;
            this.used = first;
        }

        @Override
        public MemorySegment allocate(long byteSize, long byteAlignment) {
            if (byteAlignment > 8) throw new IllegalArgumentException("unsupported alignment " + byteAlignment);
            long start = used;
            used = start + ((byteSize + 7) & -8L);
            return memory.asSlice(start, byteSize);
        }

        /** A native copy of the source. */
        public MemorySegment copy(MemorySegment source) {
            return allocate(source.byteSize(), 8).copyFrom(source);
        }

        @Override
        public void close() {
            if (arena != null) arena.close();
            else buffer.used = first;
        }
    }
}
