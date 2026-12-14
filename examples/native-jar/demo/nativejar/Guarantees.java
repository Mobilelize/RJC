package demo.nativejar;

import static dev.rjc.runtime.Guarantee.Property.*;

import dev.rjc.runtime.Guarantee;
import dev.rjc.rust.alloc.vec.VecI32;
import dev.rjc.rust.primitive.SliceI32;
import dev.rjc.rust.primitive.SliceMutI32;

/** Properties that the compiler proves about the native code of each method, or the build fails. */
@Guarantee({NO_IO, NO_LOCKING, NO_BLOCKING})
public final class Guarantees {
    private Guarantees() {}

    /** Short enough to be called without the JVM's thread transition. */
    @Guarantee(profile = Guarantee.Profile.NATIVE_CRITICAL)
    public static int mix(int a, int b) {
        return (a * 31 ^ b >>> 3) + (a > b ? a : b);
    }

    @Guarantee(profile = Guarantee.Profile.NATIVE_CRITICAL)
    public static double blend(double from, double to, float part) {
        return half(from + (to - from) * part);
    }

    private static double half(double value) {
        return value * 0.5;
    }

    /** A loop over a slice allocates nothing, and the iterator needs no index check. */
    @Guarantee({NO_ALLOCATION, NO_FREE, NO_RECURSION, NO_EXCEPTIONS, NO_INDIRECT_CALLS})
    public static long total(SliceI32 values) {
        return values.iter().fold(0L, (sum, value) -> sum + value);
    }

    /** A checked index may throw, which NO_ALLOCATION permits: only the failing path makes an exception. */
    @Guarantee({NO_ALLOCATION, NO_ATOMICS})
    public static int exchange(SliceMutI32 values, long from, long to) {
        values.swap(from, to);
        return values.index(to);
    }

    /** Examined, not required: the report in the JAR says what holds. */
    @Guarantee(mode = Guarantee.Mode.INFER)
    public static long collected(int count) {
        VecI32 values = new VecI32();
        for (int index = 0; index < count; index++) values.push(index * index);
        return values.asSlice().iter().fold(0L, (sum, value) -> sum + value);
    }
}
