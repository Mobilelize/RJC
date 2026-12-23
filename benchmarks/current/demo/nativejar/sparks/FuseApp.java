package demo.nativejar.sparks;

import dev.rjc.runtime.bridge.SharedArray;
import dev.rjc.runtime.bridge.SharedStore;
import java.util.Random;

/**
 * The move and the search of the fountain: {@code <count...>}. Three stores of the same sparks, each moved by another form every
 * step (apart: two scans; stepOut: one pass in blocks of 64; stepOutLarge: blocks of 4096), in turns; all must find the same rows,
 * then each destroys and spawns the same. µs for move and search together, best of 8 rounds after 4.
 */
public final class FuseApp {
    private FuseApp() {}

    public static void main(String[] args) {
        String[] names = {"apart", "stepOut", "stepOutLarge"};
        // -Dform=1 or 2: only that form against apart, two stores; -Dform=0: apart alone, one store.
        int only = Integer.getInteger("form", -1);
        // -Dalone=true: that form only, one store.
        boolean alone = Boolean.getBoolean("alone");
        for (String argument : args) {
            int count = Integer.parseInt(argument);
            @SuppressWarnings("unchecked")
            SharedStore<Spark, dev.rjc.runtime.bridge.SharedColumns<Spark>>[] stores = new SharedStore[3];
            @SuppressWarnings("unchecked")
            SharedArray<Integer>[] rows = new SharedArray[3];
            Random[] randoms = new Random[3];
            for (int k = 0; k < 3; k++) {
                if (only >= 0 && k != only && (k != 0 || alone)) continue;
                stores[k] = SharedStore.columns(Spark.class, count);
                rows[k] = SharedArray.of(int.class, count);
                randoms[k] = new Random(42);
                while (stores[k].size() < count) stores[k].spawn(SearchApp.spark(randoms[k]));
            }
            float time = 1 / 60f;
            int steps = Math.max(20, Math.min(2000, 30_000_000 / count));
            double[] best = {Double.MAX_VALUE, Double.MAX_VALUE, Double.MAX_VALUE};
            int[] found = new int[3];
            for (int round = 0; round < 12; round++) {
                long[] sum = new long[3];
                for (int step = 0; step < steps; step++) {
                    for (int j = 0; j < 3; j++) {
                        int k = (j + step) % 3;
                        if (only >= 0 && k != only && (k != 0 || alone)) continue;
                        var store = stores[k];
                        var into = rows[k];
                        long start = System.nanoTime();
                        if (k == 0) {
                            store.scan(all -> FuseKernels.step(all, time));
                            store.scan(all -> found[0] = FuseKernels.out(all, into));
                        } else if (k == 1) {
                            store.scan(all -> found[1] = FuseKernels.stepOut(all, time, into));
                        } else {
                            store.scan(all -> found[2] = FuseKernels.stepOutLarge(all, time, into));
                        }
                        sum[k] += System.nanoTime() - start;
                    }
                    for (int k = 1; k < 3; k++) {
                        if (only >= 0 && k != only || stores[k] == null || stores[0] == null) continue;
                        if (found[k] != found[0]) throw new AssertionError(names[k] + " found " + found[k] + ", not " + found[0]);
                        for (int j = 0; j < found[0]; j++) {
                            if (!rows[k].get(j).equals(rows[0].get(j))) throw new AssertionError(names[k] + " row " + j);
                        }
                    }
                    for (int k = 0; k < 3; k++) {
                        if (stores[k] == null) continue;
                        stores[k].destroyRows(rows[k], found[k]);
                        for (int j = 0; j < found[k]; j++) stores[k].spawn(SearchApp.spark(randoms[k]));
                    }
                }
                if (round > 3) for (int k = 0; k < 3; k++) if (stores[k] != null) best[k] = Math.min(best[k], sum[k] / 1000.0 / steps);
            }
            var line = new StringBuilder(count + " sparks:");
            for (int k = 0; k < 3; k++) if (stores[k] != null) line.append(String.format(" %s %.1f", names[k], best[k]));
            System.out.println(line + " us");
            for (int k = 0; k < 3; k++) {
                if (stores[k] == null) continue;
                stores[k].close();
                rows[k].close();
            }
        }
    }
}
