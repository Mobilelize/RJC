package demo.nativejar.sparks;

import dev.rjc.runtime.bridge.SharedArray;
import dev.rjc.runtime.bridge.SharedColumns;
import dev.rjc.runtime.bridge.SharedColumnsView;

/** The native loops over all sparks. */
public final class Sparks {
    private Sparks() {}

    public static void step(SharedColumns<Spark> all, float time) {
        all.each(spark -> spark.step(time));
    }

    /**
     * Writes the rows of the sparks that went out, in order, and gives back how many. Few go out in a step, so each block of
     * 64 sparks is first turned into a mask, a loop without writes that LLVM vectorizes; then only the set bits are visited.
     * 1.8 times as fast as testing each spark and writing its row (docs/BENCHMARK-RESULTS.md).
     */
    public static int out(SharedColumns<Spark> all, SharedArray<Integer> rows) {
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

    /** {@link #draw} for sparks that other threads read at the same time. */
    public static void drawSeen(SharedColumnsView<Spark> all, SharedArray<Integer> pixels, int width, int height) {
        pixels.fill(0);
        float scale = width / 20f;
        for (int i = 0; i < all.length(); i++) {
            Spark spark = all.get(i);
            int column = (int) (spark.x() * scale);
            int row = height - 1 - (int) (spark.y() * scale);
            if (column >= 0 && column < width && row >= 0 && row < height) pixels.set(row * width + column, spark.color());
        }
    }

    /** Counts the sparks above each meter of height. */
    public static void count(SharedColumnsView<Spark> all, SharedArray<Integer> above) {
        above.fill(0);
        for (int i = 0; i < all.length(); i++) {
            int meters = (int) all.get(i).y();
            if (meters >= 0 && meters < above.length()) above.set(meters, above.get(meters) + 1);
        }
    }

    /** Draws a dot for each spark. The picture shows 0 to 20 meters from left to right, from the floor up. */
    public static void draw(SharedColumns<Spark> all, SharedArray<Integer> pixels, int width, int height) {
        pixels.fill(0);
        float scale = width / 20f;
        for (int i = 0; i < all.length(); i++) {
            Spark spark = all.get(i);
            int column = (int) (spark.x() * scale);
            int row = height - 1 - (int) (spark.y() * scale);
            if (column >= 0 && column < width && row >= 0 && row < height) pixels.set(row * width + column, spark.color());
        }
    }
}
