package dev.rjc.runtime.support;

/**
 * Makes a view of part of one slice, for the iterators that yield parts of a slice
 * ({@code chunks}, {@code windows}, {@code split}, ...). The iterators are written once for every
 * element type: they work on positions, and the slice that made them supplies the views through
 * this interface and tests its elements through {@link java.util.function.IntPredicate}s on
 * positions. Not a Rust item.
 *
 * @param <S> the class of the view, such as {@code SliceI32} or {@code SliceMutI32}
 */
@FunctionalInterface
public interface SubSlice<S> {
    /** The view of positions {@code from} (inclusive) to {@code to} (exclusive) of the slice. */
    S range(int from, int to);

    /**
     * A Rust {@code usize} size as a Java position bound. A size past the largest Java array is
     * larger than every slice, as it is in Rust, so it becomes {@link Integer#MAX_VALUE}.
     */
    static int size(long size) {
        return Long.compareUnsigned(size, Integer.MAX_VALUE) > 0 ? Integer.MAX_VALUE : (int) size;
    }
}
