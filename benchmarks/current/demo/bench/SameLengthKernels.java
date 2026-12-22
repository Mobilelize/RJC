package demo.bench;

import dev.rjc.runtime.SameLength;
import dev.rjc.rust.primitive.slice.SliceI32;
import dev.rjc.rust.primitive.slice.SliceMutI32;

/** The same loops with and without {@code @SameLength}: each index into the second and third slice is checked, or not. */
public final class SameLengthKernels {
    private SameLengthKernels() {}

    // The counters are long, as the lengths are: an int counter can wrap past Integer.MAX_VALUE, so the check on the
    // first slice has to stay, and LLVM does not vectorize a loop that may leave early. The *Int forms show that.

    @SameLength({"a", "b"})
    public static long dot(SliceI32 a, SliceI32 b) {
        long sum = 0;
        for (long i = 0; i < a.len(); i++) sum += (long) a.index(i) * b.index(i);
        return sum;
    }

    public static long dotChecked(SliceI32 a, SliceI32 b) {
        long sum = 0;
        for (long i = 0; i < a.len(); i++) sum += (long) a.index(i) * b.index(i);
        return sum;
    }

    @SameLength({"a", "b", "out"})
    public static void add(SliceI32 a, SliceI32 b, SliceMutI32 out) {
        for (long i = 0; i < a.len(); i++) out.set(i, a.index(i) + b.index(i));
    }

    public static void addChecked(SliceI32 a, SliceI32 b, SliceMutI32 out) {
        for (long i = 0; i < a.len(); i++) out.set(i, a.index(i) + b.index(i));
    }

    @SameLength({"a", "b"})
    public static long dotInt(SliceI32 a, SliceI32 b) {
        long sum = 0;
        for (int i = 0; i < a.len(); i++) sum += (long) a.index(i) * b.index(i);
        return sum;
    }
}
