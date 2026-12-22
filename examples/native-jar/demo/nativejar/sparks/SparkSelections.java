package demo.nativejar.sparks;

import dev.rjc.runtime.bridge.SharedArray;
import dev.rjc.runtime.bridge.SharedColumnsView;
import dev.rjc.runtime.bridge.SharedView;

/** Finding the sparks between two x positions once, as rows or bits, and drawing only those; and the same by a full scan. */
public final class SparkSelections {
    private SparkSelections() {}

    /** Writes the rows of the sparks from left up to right, in order, and gives back how many. */
    public static int onScreen(SharedColumnsView<Spark> all, float left, float right, SharedArray<Integer> rows) {
        int found = 0;
        for (int i = 0; i < all.length(); i++) {
            Spark spark = all.get(i);
            float x = spark.x();
            if (x >= left && x < right) {
                rows.set(found, i);
                found++;
            }
        }
        return found;
    }

    /** Sets the bit of each spark from left up to right: row i is bit i % 64 of word i / 64. */
    public static void markOnScreen(SharedColumnsView<Spark> all, float left, float right, SharedArray<Long> bits) {
        bits.fill(0L);
        for (int i = 0; i < all.length(); i++) {
            Spark spark = all.get(i);
            float x = spark.x();
            if (x >= left && x < right) bits.set(i >>> 6, bits.get(i >>> 6) | 1L << i);
        }
    }

    /** Draws the sparks from left up to right, testing every spark, and gives back a sum of what was drawn. */
    public static long drawScan(SharedColumnsView<Spark> all, float left, float right, SharedArray<Integer> pixels, int width, int height) {
        long sum = 0;
        for (int i = 0; i < all.length(); i++) {
            Spark spark = all.get(i);
            float x = spark.x();
            if (x >= left && x < right) sum += draw(x, spark.y(), spark.color(), left, right, pixels, width, height);
        }
        return sum;
    }

    /** The same for the selected rows only. */
    public static long drawRows(SharedColumnsView<Spark> all, SharedView<Integer> rows, int count, float left, float right,
                                SharedArray<Integer> pixels, int width, int height) {
        long sum = 0;
        for (int k = 0; k < count; k++) {
            Spark spark = all.get(rows.get(k));
            sum += draw(spark.x(), spark.y(), spark.color(), left, right, pixels, width, height);
        }
        return sum;
    }

    /** The same for the rows whose bits are set. */
    public static long drawBits(SharedColumnsView<Spark> all, SharedView<Long> bits, float left, float right,
                                SharedArray<Integer> pixels, int width, int height) {
        long sum = 0;
        for (int word = 0; word < bits.length(); word++) {
            for (long value = bits.get(word); value != 0; value &= value - 1) {
                Spark spark = all.get(word * 64 + Long.numberOfTrailingZeros(value));
                sum += draw(spark.x(), spark.y(), spark.color(), left, right, pixels, width, height);
            }
        }
        return sum;
    }

    /** The same for a range of rows. */
    public static long drawRange(SharedColumnsView<Spark> all, int from, int to, float left, float right,
                                 SharedArray<Integer> pixels, int width, int height) {
        long sum = 0;
        for (int i = from; i < to; i++) {
            Spark spark = all.get(i);
            sum += draw(spark.x(), spark.y(), spark.color(), left, right, pixels, width, height);
        }
        return sum;
    }

    /** A dot for the spark in a picture of the window; gives back its pixel. */
    private static int draw(float x, float y, int color, float left, float right, SharedArray<Integer> pixels, int width, int height) {
        int column = (int) ((x - left) / (right - left) * width);
        int row = height - 1 - (int) (y * 4);
        if (column < 0 || column >= width || row < 0 || row >= height) return 0;
        pixels.set(row * width + column, color);
        return row * width + column;
    }
}
