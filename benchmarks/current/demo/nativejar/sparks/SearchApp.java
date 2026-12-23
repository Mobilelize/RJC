package demo.nativejar.sparks;

import dev.rjc.runtime.bridge.SharedArray;
import dev.rjc.runtime.bridge.SharedColumns;
import dev.rjc.runtime.bridge.SharedStore;
import java.util.Random;

/**
 * The search for burnt-out sparks in its forms: {@code <count...>}. The fountain runs as in the demo (step, search, destroyRows,
 * spawn); after each step every form searches the same sparks, in turns, and must find the same rows. µs per search, the scan
 * that lends the columns included; the best of 8 rounds after 4.
 */
public final class SearchApp {
    private SearchApp() {}

    interface Search {
        int run(SharedColumns<Spark> all, SharedArray<Integer> rows);
    }

    static Spark spark(Random random) {
        int color = 0xFF0000 | random.nextInt(256) << 8 | random.nextInt(64);
        return new Spark(10, 0.1f, random.nextFloat() * 6 - 3, 6 + random.nextFloat() * 6, 0.05f + random.nextFloat() * 5, color);
    }

    public static void main(String[] args) {
        String[] names = {"plain", "branchless", "blocks16", "blocks64", "blocks256", "mask64", "mask32", "countMask64"};
        Search[] forms = {SearchKernels::plain, SearchKernels::branchless, SearchKernels::blocks16, SearchKernels::blocks64,
                SearchKernels::blocks256, SearchKernels::mask64,
                SearchKernels::mask32, SearchKernels::countMask64};
        for (String argument : args) {
            int count = Integer.parseInt(argument);
            try (var sparks = SharedStore.columns(Spark.class, count); SharedArray<Integer> rows = SharedArray.of(int.class, count);
                 SharedArray<Integer> other = SharedArray.of(int.class, count)) {
                var random = new Random(42);
                float time = 1 / 60f;
                while (sparks.size() < count) sparks.spawn(spark(random));
                int steps = Math.max(20, Math.min(2000, 30_000_000 / count));
                double[] best = new double[forms.length];
                java.util.Arrays.fill(best, Double.MAX_VALUE);
                long replaced = 0;
                int[] found = new int[1];
                for (int round = 0; round < 12; round++) {
                    long[] sum = new long[forms.length];
                    for (int step = 0; step < steps; step++) {
                        sparks.scan(all -> SearchKernels.step(all, time));
                        sparks.scan(all -> found[0] = SearchKernels.plain(all, rows));
                        for (int k = 0; k < forms.length; k++) {
                            int form = (k + step) % forms.length;
                            int[] got = new int[1];
                            long start = System.nanoTime();
                            sparks.scan(all -> got[0] = forms[form].run(all, other));
                            sum[form] += System.nanoTime() - start;
                            if (got[0] != found[0]) throw new AssertionError(names[form] + " found " + got[0] + ", not " + found[0]);
                            for (int j = 0; j < got[0]; j++) {
                                if (!other.get(j).equals(rows.get(j))) throw new AssertionError(names[form] + " row " + j);
                            }
                        }
                        sparks.destroyRows(rows, found[0]);
                        for (int j = 0; j < found[0]; j++) sparks.spawn(spark(random));
                        replaced += found[0];
                    }
                    if (round > 3) for (int k = 0; k < forms.length; k++) best[k] = Math.min(best[k], sum[k] / 1000.0 / steps);
                }
                var line = new StringBuilder(String.format("%d sparks, %.2f%% out:", count, replaced * 100.0 / (12.0 * steps) / count));
                for (int k = 0; k < forms.length; k++) line.append(String.format(" %s %.2f", names[k], best[k]));
                System.out.println(line + " us");
            }
        }
    }
}
