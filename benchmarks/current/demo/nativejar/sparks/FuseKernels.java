package demo.nativejar.sparks;

import dev.rjc.runtime.bridge.SharedArray;
import dev.rjc.runtime.bridge.SharedColumns;

/** The move and the search of the fountain, apart (as the demo) and in one pass; measured by FuseApp. */
public final class FuseKernels {
    private FuseKernels() {}

    public static void step(SharedColumns<Spark> all, float time) {
        all.each(spark -> spark.step(time));
    }

    public static int out(SharedColumns<Spark> all, SharedArray<Integer> rows) {
        return Sparks.out(all, rows);
    }

    /** Moves each block of 64 sparks with each, then makes the block's mask while its lives are still in the cache. */
    public static int stepOut(SharedColumns<Spark> all, float time, SharedArray<Integer> rows) {
        int found = 0;
        int n = all.length();
        for (int start = 0; start < n; start += 64) {
            int end = Math.min(n, start + 64);
            for (int i = start; i < end; i++) {
                Spark spark = all.get(i);
                spark.step(time);
                all.set(i, spark);
            }
            long mask = 0;
            for (int i = start; i < end; i++) mask |= (all.get(i).out() ? 1L : 0L) << (i - start);
            for (; mask != 0; mask &= mask - 1) {
                rows.set(found, start + Long.numberOfTrailingZeros(mask));
                found++;
            }
        }
        return found;
    }

    /** As stepOut, with blocks of 4096 sparks, each searched by masks of 64. */
    public static int stepOutLarge(SharedColumns<Spark> all, float time, SharedArray<Integer> rows) {
        int found = 0;
        int n = all.length();
        for (int block = 0; block < n; block += 4096) {
            int blockEnd = Math.min(n, block + 4096);
            for (int i = block; i < blockEnd; i++) {
                Spark spark = all.get(i);
                spark.step(time);
                all.set(i, spark);
            }
            for (int start = block; start < blockEnd; start += 64) {
                int end = Math.min(blockEnd, start + 64);
                long mask = 0;
                for (int i = start; i < end; i++) mask |= (all.get(i).out() ? 1L : 0L) << (i - start);
                for (; mask != 0; mask &= mask - 1) {
                    rows.set(found, start + Long.numberOfTrailingZeros(mask));
                    found++;
                }
            }
        }
        return found;
    }
}
