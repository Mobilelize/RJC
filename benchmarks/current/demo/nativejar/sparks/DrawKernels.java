package demo.nativejar.sparks;

import dev.rjc.runtime.bridge.SharedArray;
import dev.rjc.runtime.bridge.SharedColumns;
import dev.rjc.runtime.bridge.SharedColumnsView;

/** The loops of {@link Sparks}, the copy that a drawing in the background needs, and the same drawing from that copy. */
public final class DrawKernels {
    private DrawKernels() {}

    public static void step(SharedColumns<Spark> all, float time) {
        all.each(spark -> spark.step(time));
    }

    public static int out(SharedColumns<Spark> all, SharedArray<Integer> rows) {
        int found = 0;
        for (int i = 0; i < all.length(); i++) {
            if (all.get(i).out()) {
                rows.set(found, i);
                found++;
            }
        }
        return found;
    }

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

    public static void copy(SharedColumns<Spark> all, SharedColumns<Dot> dots) {
        for (int i = 0; i < all.length(); i++) {
            Spark spark = all.get(i);
            dots.set(i, new Dot(spark.x(), spark.y(), spark.color()));
        }
    }

    public static void drawDots(SharedColumns<Dot> all, SharedArray<Integer> pixels, int width, int height) {
        pixels.fill(0);
        float scale = width / 20f;
        for (int i = 0; i < all.length(); i++) {
            Dot dot = all.get(i);
            int column = (int) (dot.x() * scale);
            int row = height - 1 - (int) (dot.y() * scale);
            if (column >= 0 && column < width && row >= 0 && row < height) pixels.set(row * width + column, dot.color());
        }
    }

    /**
     * The drawing of a view: a square of the world {@code size} units wide from ({@code left}, {@code bottom}), as wide as the
     * picture. Sparks outside it are left out.
     */
    public static void drawView(SharedColumns<Spark> all, SharedArray<Integer> pixels, int width, int height, float left, float bottom, float size) {
        pixels.fill(0);
        float scale = width / size;
        for (int i = 0; i < all.length(); i++) {
            Spark spark = all.get(i);
            int column = (int) ((spark.x() - left) * scale);
            int row = height - 1 - (int) ((spark.y() - bottom) * scale);
            if (column >= 0 && column < width && row >= 0 && row < height) pixels.set(row * width + column, spark.color());
        }
    }

    /** Copies only the sparks that {@link #drawView} would draw, in order; gives back how many. */
    public static int copySeen(SharedColumns<Spark> all, SharedColumns<Dot> dots, int width, int height, float left, float bottom, float size) {
        float scale = width / size;
        int found = 0;
        for (int i = 0; i < all.length(); i++) {
            Spark spark = all.get(i);
            int column = (int) ((spark.x() - left) * scale);
            int row = height - 1 - (int) ((spark.y() - bottom) * scale);
            if (column >= 0 && column < width && row >= 0 && row < height) {
                dots.set(found, new Dot(spark.x(), spark.y(), spark.color()));
                found++;
            }
        }
        return found;
    }

    /**
     * The same set as {@link #copySeen}, tested in floats: a column (int) v is in [0, width) exactly when v is in (-1, width). Every
     * spark is written at the next place, and only one in the view moves the place on: no branch, and a copy of each spark's 12 bytes.
     */
    public static int copySeenFlat(SharedColumns<Spark> all, SharedColumns<Dot> dots, int width, int height, float left, float bottom, float size) {
        float scale = width / size;
        int found = 0;
        for (int i = 0; i < all.length(); i++) {
            Spark spark = all.get(i);
            float column = (spark.x() - left) * scale;
            float row = (spark.y() - bottom) * scale;
            dots.set(found, new Dot(spark.x(), spark.y(), spark.color()));
            found += column > -1 & column < width & row > -1 & row < height ? 1 : 0;
        }
        return found;
    }

    /** {@link #drawView} of the first {@code count} copies. */
    public static void drawDotsView(SharedColumns<Dot> all, int count, SharedArray<Integer> pixels, int width, int height, float left, float bottom,
                                    float size) {
        pixels.fill(0);
        float scale = width / size;
        for (int i = 0; i < count; i++) {
            Dot dot = all.get(i);
            int column = (int) ((dot.x() - left) * scale);
            int row = height - 1 - (int) ((dot.y() - bottom) * scale);
            if (column >= 0 && column < width && row >= 0 && row < height) pixels.set(row * width + column, dot.color());
        }
    }

    /** Reads the whole picture once, as a program that shows it does. */
    public static int show(SharedArray<Integer> pixels) {
        int all = 0;
        for (int i = 0; i < pixels.length(); i++) all = (all ^ pixels.get(i)) + (all << 1 & 0xFFFFFF);
        return all;
    }
}
