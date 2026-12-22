package demo.bench;

import demo.nativejar.sparks.Spark;
import demo.nativejar.sparks.SparkSelections;
import dev.rjc.runtime.bridge.SharedArray;
import dev.rjc.runtime.bridge.SharedStore;
import dev.rjc.runtime.bridge.Selection;

/**
 * Selections against a full scan on the spark fixture: {@code <sparks> <passes>}. Sparks at random places; a window that holds
 * 1, 10, 50 or 100 percent of them is drawn {@code passes} times. A full scan tests every spark in each pass; a selection is
 * found once, natively, as rows or as bits, checked by Selection, and each pass draws only those. µs per frame, the building
 * of the selection included; the best of 500 frames after 500 to warm up, the forms timed in turns. Every form must give the same
 * sum, else it stops.
 */
public final class SelectionKernelsApp {
    private SelectionKernelsApp() {}

    public static void main(String[] args) {
        int count = Integer.parseInt(args[0]);
        int passes = Integer.parseInt(args[1]);
        int width = 256, height = 64;
        try (var sparks = SharedStore.columns(Spark.class, count);
             SharedArray<Integer> rows = SharedArray.of(int.class, count);
             SharedArray<Long> bits = SharedArray.of(long.class, (count + 63) / 64);
             SharedArray<Integer> pixels = SharedArray.of(int.class, width * height)) {
            long seed = 11;
            for (int index = 0; index < count; index++) {
                seed = seed * 6364136223846793005L + 1442695040888963407L;
                float x = (seed >>> 40) / (float) (1 << 24) * 20;
                float y = (seed >>> 16 & 0xFFFFFF) / (float) (1 << 24) * 10;
                sparks.spawn(new Spark(x, y, 0, 0, 1, index + 1));
            }
            for (int percent : new int[] {1, 10, 50, 100}) {
                float left = 0, right = 20 * percent / 100f;
                double scan = Double.MAX_VALUE, byRows = Double.MAX_VALUE, byBits = Double.MAX_VALUE, check = Double.MAX_VALUE, range = Double.MAX_VALUE;
                int selected = 0;
                for (int frame = 0; frame < 1000; frame++) {
                    try (var view = sparks.view()) {
                        var all = view.columns();
                        long start = System.nanoTime();
                        long a = 0;
                        for (int pass = 0; pass < passes; pass++) a += SparkSelections.drawScan(all, left, right, pixels, width, height);
                        double tScan = (System.nanoTime() - start) / 1000.0;

                        start = System.nanoTime();
                        int found = SparkSelections.onScreen(all, left, right, rows);
                        long checkStart = System.nanoTime();
                        long b = 0;
                        try (var seen = Selection.rows(sparks, rows, found)) {
                            long checked = System.nanoTime();
                            for (int pass = 0; pass < passes; pass++) {
                                b += SparkSelections.drawRows(all, seen.rows(), seen.count(), left, right, pixels, width, height);
                            }
                            check = Math.min(check, (checked - checkStart) / 1000.0);
                        }
                        double tRows = (System.nanoTime() - start) / 1000.0;

                        start = System.nanoTime();
                        SparkSelections.markOnScreen(all, left, right, bits);
                        long c = 0;
                        try (var seen = Selection.bits(sparks, bits)) {
                            for (int pass = 0; pass < passes; pass++) {
                                c += SparkSelections.drawBits(all, seen.bits(), left, right, pixels, width, height);
                            }
                        }
                        double tBits = (System.nanoTime() - start) / 1000.0;

                        double tRange = Double.NaN;
                        if (percent == 100) {
                            start = System.nanoTime();
                            long d = 0;
                            try (var seen = Selection.all(sparks)) {
                                for (int pass = 0; pass < passes; pass++) {
                                    d += SparkSelections.drawRange(all, seen.from(), seen.to(), left, right, pixels, width, height);
                                }
                            }
                            tRange = (System.nanoTime() - start) / 1000.0;
                            if (d != a) throw new AssertionError("range " + d + " against " + a);
                        }
                        if (a != b || a != c) throw new AssertionError(a + " " + b + " " + c);
                        selected = found;
                        if (frame >= 500) {
                            scan = Math.min(scan, tScan);
                            byRows = Math.min(byRows, tRows);
                            byBits = Math.min(byBits, tBits);
                            if (percent == 100) range = Math.min(range, tRange);
                        }
                    }
                }
                System.out.printf("%d sparks, %d passes, %3d%% (%d) selected: scan %.1f us, rows %.1f us (check %.1f), bits %.1f us%s%n",
                        count, passes, percent, selected, scan, byRows, check, byBits, percent == 100 ? String.format(", range %.1f us", range) : "");
            }
        }
    }
}
