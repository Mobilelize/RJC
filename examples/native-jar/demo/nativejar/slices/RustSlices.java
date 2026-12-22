package demo.nativejar.slices;

import dev.rjc.runtime.SameLength;
import dev.rjc.rust.primitive.slice.SliceF64;
import dev.rjc.rust.primitive.slice.SliceI32;
import dev.rjc.rust.primitive.slice.SliceI64;
import dev.rjc.rust.primitive.slice.SliceMutF64;
import dev.rjc.rust.primitive.slice.SliceMutI32;
import dev.rjc.rust.primitive.slice.SliceU8;

/**
 * Native methods that take Java arrays as slices. In native code a SliceI32 is a real
 * {@code &[i32]} and a SliceMutI32 a real {@code &mut [i32]} over the caller's array: a short array
 * is read and written in place, a long one through a copy.
 */
public final class RustSlices {
    private RustSlices() {}

    /** Reads the array. */
    public static long total(SliceI32 values) {
        return values.iter().fold(0L, (sum, value) -> sum * 3 + value);
    }

    /** Sorts the caller's array. */
    public static long sort(SliceMutI32 values) {
        values.sortUnstable();
        return values.first().unwrapOr(-1) * 31L + values.last().unwrapOr(-1);
    }

    /** Writes every element of the caller's array; a primitive follows the slice. */
    public static long scale(SliceMutF64 values, double factor) {
        for (int index = 0; index < values.len(); index++) {
            values.set(index, values.index(index) * factor);
        }
        return values.len();
    }

    /** Two slices of different element types around a primitive; a helper takes both. */
    public static long mixed(SliceI64 left, int shift, SliceU8 right) {
        return weigh(left, right) << shift;
    }

    private static long weigh(SliceI64 left, SliceU8 right) {
        return left.iter().fold(0L, (sum, value) -> sum + value) * 7 + right.len() + (right.contains((byte) 3) ? 1 : 0);
    }

    /** Copies one array into another; Rust panics when the lengths differ. */
    public static long copy(SliceMutI32 target, SliceI32 source) {
        target.copyFromSlice(source);
        return target.len();
    }

    /** Rust panics when the index is outside the slice. */
    public static long at(SliceF64 values, long index) {
        return (long) values.index(index);
    }

    /**
     * The slices have one length, which native code compares once where the method starts: the loop then has no bounds
     * check. Different lengths fail natively with dev.rjc.rust.Panic, as Rust's assert_eq!; on the JVM nothing is checked.
     */
    @SameLength({"weights", "values"})
    public static long weighted(SliceI32 weights, SliceI32 values) {
        long sum = 0;
        for (long i = 0; i < weights.len(); i++) sum += (long) weights.index(i) * values.index(i);
        return sum;
    }
}
