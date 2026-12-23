package demo.nativejar.sparks;

import dev.rjc.runtime.bridge.SharedArray;
import dev.rjc.runtime.bridge.SharedColumns;

/** The move and the search of the fountain on sparks of 16-bit numbers; measured against Spark by SmallApp. */
public final class SmallKernels {
    private SmallKernels() {}

    public static void step(SharedColumns<SmallSpark> all, float time) {
        all.each(spark -> spark.step(time));
    }

    public static int out(SharedColumns<SmallSpark> all, SharedArray<Integer> rows) {
        int found = 0;
        int n = all.length();
        for (int start = 0; start < n; start += 64) {
            int end = Math.min(n, start + 64);
            long mask = 0;
            for (int i = start; i < end; i++) mask |= (all.get(i).out() ? 1L : 0L) << (i - start);
            for (; mask != 0; mask &= mask - 1) {
                rows.set(found, start + Long.numberOfTrailingZeros(mask));
                found++;
            }
        }
        return found;
    }

    public static void floatStep(SharedColumns<Spark> all, float time) {
        all.each(spark -> spark.step(time));
    }

    /** Sparks.out, written here as out above, so that both are compiled alike. */
    public static int floatOut(SharedColumns<Spark> all, SharedArray<Integer> rows) {
        int found = 0;
        int n = all.length();
        for (int start = 0; start < n; start += 64) {
            int end = Math.min(n, start + 64);
            long mask = 0;
            for (int i = start; i < end; i++) mask |= (all.get(i).out() ? 1L : 0L) << (i - start);
            for (; mask != 0; mask &= mask - 1) {
                rows.set(found, start + Long.numberOfTrailingZeros(mask));
                found++;
            }
        }
        return found;
    }
}
