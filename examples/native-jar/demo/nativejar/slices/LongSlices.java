package demo.nativejar.slices;

import dev.rjc.rust.primitive.slice.SliceI32;
import dev.rjc.rust.primitive.slice.SliceMutI32;

/** Methods over arrays long enough that the binding decides at each call whether to copy or to lend them. */
public final class LongSlices {
    private LongSlices() {}

    /** Reads one slice and writes another: both are lent or both are copied. */
    public static long add(SliceI32 from, SliceMutI32 to, int factor) {
        long total = 0;
        for (int index = 0; index < to.len(); index++) {
            int value = to.index(index) + from.index(index) * factor;
            to.set(index, value);
            total = total * 31 + value;
        }
        return total;
    }

    /** Named as functions of the boundary itself are: any ordinary name must do. */
    public static long time(SliceI32 values) {
        return values.len() * 3 + values.index(0);
    }

    public static int built(int value) {
        return value + 1;
    }

    public static int style(int value) {
        return value * 2;
    }

    /** Writes until it divides by zero at this place: Java sees what was written before. */
    public static int until(SliceMutI32 values, int stop) {
        int last = 0;
        for (int index = 0; index < values.len(); index++) {
            last = 1000 / (stop - index);
            values.set(index, last);
        }
        return last;
    }
}
