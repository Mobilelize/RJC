package demo.bench;

import dev.rjc.rust.alloc.vec.VecF64;
import dev.rjc.rust.alloc.vec.VecI32;
import dev.rjc.rust.alloc.vec.VecI64;
import dev.rjc.rust.primitive.slice.SliceF64;
import dev.rjc.rust.primitive.slice.SliceI32;
import dev.rjc.rust.primitive.slice.SliceI64;
import dev.rjc.rust.primitive.slice.SliceMutI32;

/**
 * The measured kernels. Packaged natively this class is Rust; run on a plain JVM the same source
 * runs with the library's JVM bodies. KernelsApp times both against ordinary Java arrays.
 */
public final class Kernels {
    private Kernels() {}

    /** Arithmetic only: no library, no memory. */
    public static long mix(int steps) {
        long state = 0x9E3779B97F4A7C15L;
        for (int index = 0; index < steps; index++) {
            state = state ^ (state >>> 29);
            state = state * 0xBF58476D1CE4E5B9L;
            state = state + index;
        }
        return state;
    }

    /** A call that does almost nothing: its time is the cost of entering native code. */
    public static long small(long a, long b) {
        return (a ^ (b << 7)) + 3;
    }

    /** Rust's sum, which checks every addition for overflow. */
    public static long sumChecked(int count, int rounds) {
        VecI64 values = new VecI64();
        for (int index = 0; index < count; index++) {
            values.push((index * 31L) ^ 5L);
        }
        SliceI64 view = values.asSlice();
        long total = 0;
        for (int round = 0; round < rounds; round++) {
            total = total * 31 + view.iter().sum() + round;
        }
        return total;
    }

    /** The same sum with Java's +, which wraps and is not checked. */
    public static long sumWrapping(int count, int rounds) {
        VecI64 values = new VecI64();
        for (int index = 0; index < count; index++) {
            values.push((index * 31L) ^ 5L);
        }
        SliceI64 view = values.asSlice();
        long total = 0;
        for (int round = 0; round < rounds; round++) {
            total = total * 31 + view.iter().fold(0L, (sum, value) -> sum + value) + round;
        }
        return total;
    }

    /** Fills a vector with pseudo-random integers and sorts it. */
    public static long sort(int count, int rounds) {
        long total = 0;
        int state = 12345;
        for (int round = 0; round < rounds; round++) {
            VecI32 values = new VecI32();
            for (int index = 0; index < count; index++) {
                state = state * 1103515245 + 12345;
                values.push(state >>> 8);
            }
            SliceMutI32 view = values.asMutSlice();
            view.sortUnstable();
            total = total + view.first().unwrapOr(0) + view.last().unwrapOr(0);
        }
        return total;
    }

    /** A closure over f64 items. */
    public static long scale(int count, int rounds) {
        VecF64 values = new VecF64();
        for (int index = 0; index < count; index++) {
            values.push(index * 0.25);
        }
        SliceF64 view = values.asSlice();
        double total = 0.0;
        for (int round = 0; round < rounds; round++) {
            total = total + view.iter().fold(0.0, (sum, value) -> sum + value * 1.5);
        }
        return (long) total;
    }

    /** A Java array as a slice: the caller's data crosses the boundary. */
    public static long sumSlice(SliceI32 values) {
        return values.iter().fold(0L, (sum, value) -> sum + value);
    }

    /** Sorts the caller's array in place. */
    public static long sortSlice(SliceMutI32 values) {
        values.sortUnstable();
        return values.len();
    }
}
