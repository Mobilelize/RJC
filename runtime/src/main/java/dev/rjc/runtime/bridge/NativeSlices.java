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
    private static final ThreadLocal<MemorySegment> BUFFER = new ThreadLocal<>();

    private NativeSlices() {}

    /** The rule of {@link SliceRules}, for bindings generated before it existed. */
    public static boolean borrows(long elements) {
        return SliceRules.borrows(elements);
    }

    /**
     * One for each native method with slices: whether its long arrays are lent (D-2026-12-24-02). An array, as a field for each
     * would grow the initializer of a binding class with thousands of methods past the 64 KB that Java allows.
     */
    public static Meter[] meters(int count) {
        var meters = new Meter[count];
        for (int index = 0; index < count; index++) meters[index] = new Meter(SliceRules.LEND_NANOS);
        return meters;
    }

    /**
     * What a method took for each element, so that a long array is lent only where the call is expected to be short: a garbage
     * collection waits for a call that was lent an array. It waits for the copying of one too, so a call that takes no longer
     * than the copy is lent its array whatever the budget says. The first long call copies and is measured. The fields are read and
     * written by several threads without order; a lost value only makes a copy or a loan more, never another result.
     */
    public static final class Meter {
        private final long budget;
        /** Nanoseconds for each element: a slower call counts at once, a faster one by half. */
        private float rate = Float.POSITIVE_INFINITY;
        /** Nanoseconds for each element that the last copy took. */
        private float copying;
        /** The most elements of a measured call. A method can take more than twice as long for twice as many, so no loan goes far beyond it. */
        private long largest;

        Meter(long budget) {
            this.budget = budget;
        }

        public boolean lends(long elements) {
            return budget > 0 && elements <= 2 * largest && (rate * elements <= budget || rate <= copying);
        }

        public void copied(long elements, long nanos) {
            copying = (float) nanos / elements;
        }

        public void took(long elements, long nanos) {
            float now = (float) nanos / elements;
            float before = rate;
            rate = now >= before || before == Float.POSITIVE_INFINITY ? now : (before + now) / 2;
            if (elements > largest) largest = elements;
        }
    }

    public static void exclusive(Object first, int firstOffset, int firstLength, Object second, int secondOffset, int secondLength) {
        SliceRules.exclusive(first, firstOffset, firstLength, second, secondOffset, secondLength);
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
