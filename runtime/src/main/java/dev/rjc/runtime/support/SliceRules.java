package dev.rjc.runtime.support;

/**
 * The rules for Java arrays behind slice arguments, the same on both boundaries. A short array is
 * lent in place; a long one is copied, because native code holds a lent array against the
 * garbage collector for the whole call.
 *
 * <p>Not checked: that no other thread writes a lent array during the call. Rust assumes it; a
 * program that cannot promise it sets the limit to 0, and every array is then copied.
 */
public final class SliceRules {
    /** Arrays of at most this many elements are lent; 0 copies every array. */
    private static final long BORROW_LIMIT = Math.max(0, Long.getLong("rjc.native.borrowLimitElements", 4096L));

    /**
     * On the foreign-function boundary a longer array is lent too where the method is expected to end within this time (NativeSlices.Meter).
     * A program that sets the limit above gets that limit and nothing more.
     */
    public static final long LEND_NANOS = Long.getLong("rjc.native.borrowLimitElements") != null ? 0
            : 1000 * Math.max(0, Math.min(1_000_000L, Long.getLong("rjc.native.lendMicros", 100L)));

    private SliceRules() {}

    public static boolean borrows(long elements) {
        return elements <= BORROW_LIMIT;
    }

    /**
     * Rejects a slice that does not lie inside its array, with the exception and message of
     * Objects.checkFromIndexSize (Java 9).
     */
    public static void inside(int offset, int length, int arrayLength) {
        if ((offset | length | arrayLength) < 0 || length > arrayLength - offset) {
            throw new IndexOutOfBoundsException("Range [" + offset + ", " + offset + " + " + length + ") out of bounds for length "
                    + arrayLength);
        }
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
}
