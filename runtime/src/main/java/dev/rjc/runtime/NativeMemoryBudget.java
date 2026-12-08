package dev.rjc.runtime;

/** Admission accounting for compiler-placed native array payloads. */
public final class NativeMemoryBudget {
    private static final class Configured {
        static final NativeMemoryBudget INSTANCE = new NativeMemoryBudget(
                Long.parseLong(System.getProperty("rjc.native.memoryBudgetBytes", "67108864")));
    }

    private final long limit;
    private long inUse;
    private long peak;
    private long admitted;
    private long rejected;

    NativeMemoryBudget(long limit) {
        if (limit < 0) throw new IllegalArgumentException("native memory budget must be nonnegative");
        this.limit = limit;
    }

    static NativeMemoryBudget configured() {
        return Configured.INSTANCE;
    }

    synchronized boolean reserve(long bytes) {
        if (bytes > limit - inUse) {
            rejected++;
            return false;
        }
        inUse += bytes;
        peak = Math.max(peak, inUse);
        admitted++;
        return true;
    }

    synchronized void release(long bytes) {
        inUse -= bytes;
    }

    /**
     * Admits the payload of a native array of {@code size} elements and returns its bytes, which the
     * caller gives to {@link #releaseArray} after the call. A negative size throws as Java does. A
     * payload over the budget throws OutOfMemoryError; the authored Java allocation is never used
     * instead. Both boundaries of a native JAR use this.
     */
    public static long admitArray(int size, int elementBytes) {
        if (elementBytes < 1) throw new IllegalArgumentException("invalid native element size");
        if (size < 0) throw new NegativeArraySizeException(Integer.toString(size));
        long bytes = (long) size * elementBytes;
        var budget = configured();
        if (!budget.reserve(bytes)) {
            throw new OutOfMemoryError("RJC native memory budget exceeded: " + bytes + " bytes requested, limit "
                    + budget.read().limitBytes() + " (rjc.native.memoryBudgetBytes)");
        }
        return bytes;
    }

    public static void releaseArray(long bytes) {
        configured().release(bytes);
    }

    public record Snapshot(long limitBytes, long inUseBytes, long peakBytes, long admittedCalls, long rejectedCalls) {}

    /** Returns requested payload bytes, excluding allocator overhead and other native memory. */
    public static Snapshot snapshot() {
        return configured().read();
    }

    synchronized Snapshot read() {
        return new Snapshot(limit, inUse, peak, admitted, rejected);
    }
}
