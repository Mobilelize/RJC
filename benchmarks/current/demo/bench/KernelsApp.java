package demo.bench;

import java.util.Arrays;
import java.util.Locale;
import java.util.function.LongSupplier;

/**
 * Times Kernels and the same work on ordinary Java arrays. Run it twice: on a plain JVM (Kernels
 * runs its JVM bodies) and from the packaged native JAR (Kernels is Rust). The "java" rows are JIT
 * compiled Java in both runs and are the baseline.
 */
public final class KernelsApp {
    private static final int COUNT = 100_000;
    private static final int ROUNDS = 100;
    private static final int SORT_ROUNDS = 5;
    private static final int STEPS = 20_000_000;
    private static final int CALLS = 5_000_000;

    private KernelsApp() {}

    public static void main(String[] args) {
        report("mix java", STEPS, () -> javaMix(STEPS));
        report("mix rjc", STEPS, () -> Kernels.mix(STEPS));
        report("small java", CALLS, () -> { long sum = 0; for (int i = 0; i < CALLS; i++) sum += javaSmall(i, sum); return sum; });
        report("small rjc", CALLS, () -> { long sum = 0; for (int i = 0; i < CALLS; i++) sum += Kernels.small(i, sum); return sum; });
        long elements = (long) COUNT * ROUNDS;
        report("sum java", elements, () -> javaSum(COUNT, ROUNDS));
        report("sum rjc-checked", elements, () -> Kernels.sumChecked(COUNT, ROUNDS));
        report("sum rjc-wrapping", elements, () -> Kernels.sumWrapping(COUNT, ROUNDS));
        long sorted = (long) COUNT * SORT_ROUNDS;
        report("sort java", sorted, () -> javaSort(COUNT, SORT_ROUNDS));
        report("sort rjc", sorted, () -> Kernels.sort(COUNT, SORT_ROUNDS));
        report("scale java", elements, () -> javaScale(COUNT, ROUNDS));
        report("scale rjc", elements, () -> Kernels.scale(COUNT, ROUNDS));
        // The caller's arrays as slices: lent in place up to 4,096 elements, copied above.
        for (int length : new int[] {16, 4096, 65536}) {
            int[] values = new int[length];
            for (int index = 0; index < length; index++) values[index] = index * 31 ^ 5;
            int calls = 40_000_000 / length;
            long units = (long) calls * length;
            var slice = new dev.rjc.rust.primitive.slice.SliceI32(values, 0, length);
            report("slice sum java " + length, units, () -> { long total = 0; for (int call = 0; call < calls; call++) total = total * 31 + javaSumInts(values); return total; });
            report("slice sum rjc " + length, units, () -> { long total = 0; for (int call = 0; call < calls; call++) total = total * 31 + Kernels.sumSlice(slice); return total; });
        }
        for (int length : new int[] {16, 4096, 65536}) {
            int[] source = new int[length];
            int state = 12345;
            for (int index = 0; index < length; index++) { state = state * 1103515245 + 12345; source[index] = state >>> 8; }
            int[] work = new int[length];
            int calls = 2_000_000 / length;
            long units = (long) calls * length;
            var slice = new dev.rjc.rust.primitive.slice.SliceMutI32(work, 0, length);
            report("slice sort java " + length, units, () -> { long total = 0; for (int call = 0; call < calls; call++) {
                System.arraycopy(source, 0, work, 0, length); Arrays.sort(work); total += work[length / 2]; } return total; });
            report("slice sort rjc " + length, units, () -> { long total = 0; for (int call = 0; call < calls; call++) {
                System.arraycopy(source, 0, work, 0, length); Kernels.sortSlice(slice); total += work[length / 2]; } return total; });
        }
    }

    /** Warm-up runs, then the best and the median of nine timed runs, per unit of work. */
    private static void report(String name, long units, LongSupplier body) {
        long checksum = 0;
        for (int warm = 0; warm < 6; warm++) checksum = body.getAsLong();
        long[] times = new long[9];
        for (int run = 0; run < times.length; run++) {
            long start = System.nanoTime();
            long result = body.getAsLong();
            times[run] = System.nanoTime() - start;
            if (result != checksum) throw new AssertionError(name + " is not deterministic");
        }
        Arrays.sort(times);
        System.out.printf(Locale.ROOT, "%-18s best %8.3f  median %8.3f ns/unit  checksum %d%n",
                name, (double) times[0] / units, (double) times[times.length / 2] / units, checksum);
    }

    private static long javaMix(int steps) {
        long state = 0x9E3779B97F4A7C15L;
        for (int index = 0; index < steps; index++) {
            state = state ^ (state >>> 29);
            state = state * 0xBF58476D1CE4E5B9L;
            state = state + index;
        }
        return state;
    }

    private static long javaSumInts(int[] values) {
        long sum = 0;
        for (int value : values) sum += value;
        return sum;
    }

    private static long javaSmall(long a, long b) {
        return (a ^ (b << 7)) + 3;
    }

    private static long javaSum(int count, int rounds) {
        long[] values = new long[count];
        for (int index = 0; index < count; index++) values[index] = (index * 31L) ^ 5L;
        long total = 0;
        for (int round = 0; round < rounds; round++) {
            long sum = 0;
            for (long value : values) sum += value;
            total = total * 31 + sum + round;
        }
        return total;
    }

    private static long javaSort(int count, int rounds) {
        long total = 0;
        int state = 12345;
        for (int round = 0; round < rounds; round++) {
            int[] values = new int[count];
            for (int index = 0; index < count; index++) {
                state = state * 1103515245 + 12345;
                values[index] = state >>> 8;
            }
            Arrays.sort(values);
            total = total + values[0] + values[count - 1];
        }
        return total;
    }

    private static long javaScale(int count, int rounds) {
        double[] values = new double[count];
        for (int index = 0; index < count; index++) values[index] = index * 0.25;
        double total = 0.0;
        for (int round = 0; round < rounds; round++) {
            double sum = 0.0;
            for (double value : values) sum = sum + value * 1.5;
            total = total + sum;
        }
        return (long) total;
    }
}
