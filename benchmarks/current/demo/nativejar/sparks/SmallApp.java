package demo.nativejar.sparks;

import dev.rjc.runtime.bridge.SharedArray;
import dev.rjc.runtime.bridge.SharedStore;
import java.util.Random;

/**
 * Sparks of floats against sparks of 16-bit numbers: {@code <float|short> <count...>}, one store per process. The fountain as
 * the demo runs it (move, search, replaceRows); µs for the move and for the search, best of 8 rounds after 4. Prints how many
 * sparks went out and a sum of positions, to compare the two forms' results.
 */
public final class SmallApp {
    private SmallApp() {}

    public static void main(String[] args) {
        boolean small = args[0].equals("short");
        for (int k = 1; k < args.length; k++) {
            int count = Integer.parseInt(args[k]);
            float time = 1 / 60f;
            int steps = Math.max(20, Math.min(2000, 30_000_000 / count));
            double[] best = {Double.MAX_VALUE, Double.MAX_VALUE};
            long replaced = 0;
            double sum = 0;
            int[] found = new int[1];
            try (SharedArray<Integer> rows = SharedArray.of(int.class, count)) {
                if (small) {
                    var random = new Random(42);
                    try (var sparks = SharedStore.columns(SmallSpark.class, count)) {
                        while (sparks.size() < count) sparks.spawn(smallSpark(random));
                        for (int round = 0; round < 12; round++) {
                            long move = 0, search = 0;
                            for (int step = 0; step < steps; step++) {
                                long t0 = System.nanoTime();
                                sparks.scan(all -> SmallKernels.step(all, time));
                                long t1 = System.nanoTime();
                                sparks.scan(all -> found[0] = SmallKernels.out(all, rows));
                                long t2 = System.nanoTime();
                                sparks.replaceRows(rows, found[0], row -> smallSpark(random));
                                move += t1 - t0;
                                search += t2 - t1;
                                replaced += found[0];
                            }
                            if (round > 3) {
                                best[0] = Math.min(best[0], move / 1000.0 / steps);
                                best[1] = Math.min(best[1], search / 1000.0 / steps);
                            }
                        }
                        for (int row = 0; row < sparks.size(); row++) {
                            var spark = sparks.get(sparks.idAt(row));
                            sum += spark.x() + spark.y();
                        }
                    }
                } else {
                    var random = new Random(42);
                    try (var sparks = SharedStore.columns(Spark.class, count)) {
                        while (sparks.size() < count) sparks.spawn(SearchApp.spark(random));
                        for (int round = 0; round < 12; round++) {
                            long move = 0, search = 0;
                            for (int step = 0; step < steps; step++) {
                                long t0 = System.nanoTime();
                                sparks.scan(all -> SmallKernels.floatStep(all, time));
                                long t1 = System.nanoTime();
                                sparks.scan(all -> found[0] = SmallKernels.floatOut(all, rows));
                                long t2 = System.nanoTime();
                                sparks.replaceRows(rows, found[0], row -> SearchApp.spark(random));
                                move += t1 - t0;
                                search += t2 - t1;
                                replaced += found[0];
                            }
                            if (round > 3) {
                                best[0] = Math.min(best[0], move / 1000.0 / steps);
                                best[1] = Math.min(best[1], search / 1000.0 / steps);
                            }
                        }
                        for (int row = 0; row < sparks.size(); row++) {
                            var spark = sparks.get(sparks.idAt(row));
                            sum += spark.x() + spark.y();
                        }
                    }
                }
            }
            System.out.printf("%s %d: move %.1f search %.1f us, %d replaced, position sum per spark %.4f%n", args[0], count, best[0], best[1],
                    replaced, sum / count);
        }
    }

    static SmallSpark smallSpark(Random random) {
        int color = 0xFF0000 | random.nextInt(256) << 8 | random.nextInt(64);
        return new SmallSpark(10, 0.1f, random.nextFloat() * 6 - 3, 6 + random.nextFloat() * 6, 0.05f + random.nextFloat() * 5, color);
    }
}
