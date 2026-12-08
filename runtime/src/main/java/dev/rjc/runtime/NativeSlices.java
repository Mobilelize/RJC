package dev.rjc.runtime;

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
    /** Arrays of at most this many elements are lent; 0 copies every array. */
    private static final long BORROW_LIMIT = Math.max(0, Long.getLong("rjc.native.borrowLimitElements", 4096L));
    /** A thread keeps its copy buffer up to this size; a larger copy has its own memory for one call. */
    private static final long RETAINED_BYTES = 1L << 24;
    private static final ThreadLocal<MemorySegment> BUFFER = new ThreadLocal<>();

    private NativeSlices() {}

    public static boolean borrows(long elements) {
        return elements <= BORROW_LIMIT;
    }

    /**
     * Rejects two slices of one array that share an element, when native code may write one of
     * them: Rust requires that nothing else refers to memory it may write.
     */
    public static void exclusive(Object first, int firstOffset, int firstLength, Object second, int secondOffset, int secondLength) {
        if (first == second && firstLength > 0 && secondLength > 0
                && firstOffset < (long) secondOffset + secondLength && secondOffset < (long) firstOffset + firstLength) {
            throw new IllegalArgumentException("a slice that native code may write overlaps another slice argument");
        }
    }

    /** Native memory of at least the given size for one call. Native code never calls Java, so calls do not nest. */
    public static Scratch scratch(long bytes) {
        if (bytes > RETAINED_BYTES) {
            var arena = Arena.ofConfined();
            return new Scratch(arena, arena.allocate(bytes, 64));
        }
        var buffer = BUFFER.get();
        if (buffer == null || buffer.byteSize() < bytes) {
            // Freed by the garbage collector after the thread is gone or the buffer is replaced.
            buffer = Arena.ofAuto().allocate(Math.max(4096, Long.highestOneBit(bytes - 1) << 1), 64);
            BUFFER.set(buffer);
        }
        return new Scratch(null, buffer);
    }

    /** Hands out consecutive parts of its memory, aligned to eight bytes. The memory is not cleared. */
    public static final class Scratch implements SegmentAllocator, AutoCloseable {
        private final Arena arena;
        private final MemorySegment memory;
        private long used;

        private Scratch(Arena arena, MemorySegment memory) {
            this.arena = arena;
            this.memory = memory;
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
        }
    }
}
