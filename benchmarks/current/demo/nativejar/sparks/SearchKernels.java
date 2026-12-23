package demo.nativejar.sparks;

import dev.rjc.runtime.bridge.SharedArray;
import dev.rjc.runtime.bridge.SharedColumns;

/** Forms of the search for burnt-out sparks (Sparks.out), measured by SearchApp. Each writes the same rows. */
public final class SearchKernels {
    private SearchKernels() {}

    public static void step(SharedColumns<Spark> all, float time) {
        all.each(spark -> spark.step(time));
    }

    /** The demo's form: test each spark, write its row when it is out. */
    public static int plain(SharedColumns<Spark> all, SharedArray<Integer> rows) {
        int found = 0;
        for (int i = 0; i < all.length(); i++) {
            if (all.get(i).out()) {
                rows.set(found, i);
                found++;
            }
        }
        return found;
    }

    /** Without a branch: the row is written every time, the count moves on only for a spark that is out. */
    public static int branchless(SharedColumns<Spark> all, SharedArray<Integer> rows) {
        int found = 0;
        int last = rows.length() - 1;
        for (int i = 0; i < all.length(); i++) {
            rows.set(Math.min(found, last), i);
            found += all.get(i).out() ? 1 : 0;
        }
        return found;
    }

    /** Counts the sparks that are out in each block of 16 first, a loop without writes; only blocks with one are searched. */
    public static int blocks16(SharedColumns<Spark> all, SharedArray<Integer> rows) {
        return blocks(all, rows, 16);
    }

    public static int blocks64(SharedColumns<Spark> all, SharedArray<Integer> rows) {
        return blocks(all, rows, 64);
    }

    public static int blocks256(SharedColumns<Spark> all, SharedArray<Integer> rows) {
        return blocks(all, rows, 256);
    }

    /** A mask of the sparks that are out in each block of 64, a loop without writes; then only its set bits are visited. */
    public static int mask64(SharedColumns<Spark> all, SharedArray<Integer> rows) {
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

    /** As mask64 with an int per block of 32: lanes of 32 bits, so eight to a vector instead of two. */
    public static int mask32(SharedColumns<Spark> all, SharedArray<Integer> rows) {
        int found = 0;
        int n = all.length();
        for (int start = 0; start < n; start += 32) {
            int end = Math.min(n, start + 32);
            int mask = 0;
            for (int i = start; i < end; i++) mask |= (all.get(i).out() ? 1 : 0) << (i - start);
            for (; mask != 0; mask &= mask - 1) {
                rows.set(found, start + Integer.numberOfTrailingZeros(mask));
                found++;
            }
        }
        return found;
    }

    /** As mask64, but a block's mask is only made when a count of its sparks that are out, in ints, is not 0. */
    public static int countMask64(SharedColumns<Spark> all, SharedArray<Integer> rows) {
        int found = 0;
        int n = all.length();
        for (int start = 0; start < n; start += 64) {
            int end = Math.min(n, start + 64);
            int any = 0;
            for (int i = start; i < end; i++) any += all.get(i).out() ? 1 : 0;
            if (any == 0) continue;
            long mask = 0;
            for (int i = start; i < end; i++) mask |= (all.get(i).out() ? 1L : 0L) << (i - start);
            for (; mask != 0; mask &= mask - 1) {
                rows.set(found, start + Long.numberOfTrailingZeros(mask));
                found++;
            }
        }
        return found;
    }

    private static int blocks(SharedColumns<Spark> all, SharedArray<Integer> rows, int size) {
        int found = 0;
        int n = all.length();
        for (int start = 0; start < n; start += size) {
            int end = Math.min(n, start + size);
            int any = 0;
            for (int i = start; i < end; i++) any += all.get(i).out() ? 1 : 0;
            if (any == 0) continue;
            for (int i = start; i < end; i++) {
                if (all.get(i).out()) {
                    rows.set(found, i);
                    found++;
                }
            }
        }
        return found;
    }
}
