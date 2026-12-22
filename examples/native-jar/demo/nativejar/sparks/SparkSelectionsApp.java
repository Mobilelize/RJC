package demo.nativejar.sparks;

import dev.rjc.runtime.bridge.Id;
import dev.rjc.runtime.bridge.SharedArray;
import dev.rjc.runtime.bridge.SharedStore;
import dev.rjc.runtime.bridge.Selection;
import java.util.List;

/** Sparks on screen as rows, as bits, as a range and by a full scan: the same sparks and the same picture each time. */
public final class SparkSelectionsApp {
    private SparkSelectionsApp() {}

    public static void main(String[] args) {
        int count = 1000;
        int width = 64, height = 40;
        try (var sparks = SharedStore.columns(Spark.class, count);
             SharedArray<Integer> rows = SharedArray.of(int.class, count);
             SharedArray<Long> bits = SharedArray.of(long.class, (count + 63) / 64);
             SharedArray<Integer> pixels = SharedArray.of(int.class, width * height)) {
            // Positions that repeat: a simple generator, not Random, so that every JVM gives the same.
            long seed = 7;
            for (int index = 0; index < count; index++) {
                seed = seed * 6364136223846793005L + 1442695040888963407L;
                float x = (seed >>> 40) / (float) (1 << 24) * 20;
                float y = (seed >>> 16 & 0xFFFFFF) / (float) (1 << 24) * 10;
                sparks.spawn(new Spark(x, y, 0, 0, 1, index + 1));
            }
            float left = 5, right = 7.5f;
            var text = new StringBuilder();
            long[] sum = {0};
            int[] found = {0};

            sparks.scan(all -> {});
            try (var view = sparks.view()) {
                found[0] = SparkSelections.onScreen(view.columns(), left, right, rows);
                SparkSelections.markOnScreen(view.columns(), left, right, bits);
            }
            try (var byRows = Selection.rows(sparks, rows, found[0]);
                 var byBits = Selection.bits(sparks, bits);
                 var byJava = Selection.matching(sparks, spark -> spark.x() >= left && spark.x() < right)) {
                List<Id<Spark>> ids = byRows.ids();
                text.append(byRows.count()).append(" on screen; same ids: ").append(ids.equals(byBits.ids()) && ids.equals(byJava.ids())).append('\n');
                try (var view = sparks.view()) {
                    pixels.fill(0);
                    sum[0] = SparkSelections.drawScan(view.columns(), left, right, pixels, width, height);
                    text.append("scan ").append(sum[0]).append(' ').append(picture(pixels)).append('\n');
                    pixels.fill(0);
                    sum[0] = SparkSelections.drawRows(view.columns(), byRows.rows(), byRows.count(), left, right, pixels, width, height);
                    text.append("rows ").append(sum[0]).append(' ').append(picture(pixels)).append('\n');
                    pixels.fill(0);
                    sum[0] = SparkSelections.drawBits(view.columns(), byBits.bits(), left, right, pixels, width, height);
                    text.append("bits ").append(sum[0]).append(' ').append(picture(pixels)).append('\n');
                }
                // Destroying a spark makes them stale.
                sparks.destroy(ids.get(0));
                text.append("current after destroy: ").append(byRows.isCurrent()).append('\n');
                try {
                    byRows.rows();
                } catch (IllegalStateException stale) {
                    text.append("refused: ").append(stale.getMessage()).append('\n');
                }
            }
            try (var all = Selection.all(sparks); var view = sparks.view()) {
                pixels.fill(0);
                sum[0] = SparkSelections.drawRange(view.columns(), all.from(), all.to(), 0, 20, pixels, width, height);
                text.append("range ").append(all.count()).append(' ').append(sum[0]).append(' ').append(picture(pixels)).append('\n');
            }
            System.out.print(text);
        }
    }

    /** A number for the whole picture. */
    private static long picture(SharedArray<Integer> pixels) {
        long hash = 0;
        for (int index = 0; index < pixels.length(); index++) hash = hash * 31 + pixels.get(index);
        return hash;
    }
}
