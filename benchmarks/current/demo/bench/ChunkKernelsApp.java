package demo.bench;

import dev.rjc.runtime.bridge.ChunkResults;
import dev.rjc.runtime.bridge.Id;
import dev.rjc.runtime.bridge.SharedStore;
import java.util.ArrayList;
import java.util.List;

/**
 * What chunk versions cost and give: {@code <count> <rowsPerChunk> <changed>}. Times a set of one element with and without
 * versions (ns per set), and a refresh of the sums after {@code changed} single elements in different chunks were set,
 * against computing every chunk (µs per refresh). Best of 500 rounds after 500 of warm-up, so that the refresh is compiled.
 */
public final class ChunkKernelsApp {
    private ChunkKernelsApp() {}

    public static void main(String[] args) {
        int count = Integer.parseInt(args[0]);
        int chunk = Integer.parseInt(args[1]);
        int changed = Integer.parseInt(args[2]);
        try (var plain = SharedStore.columns(Particle.class, count); var tracked = SharedStore.columns(Particle.class, count)) {
            tracked.trackChunks(chunk);
            var plainIds = new ArrayList<Id<Particle>>();
            var trackedIds = new ArrayList<Id<Particle>>();
            for (int index = 0; index < count; index++) {
                plainIds.add(plain.spawn(new Particle(index, 0, 0, index)));
                trackedIds.add(tracked.spawn(new Particle(index, 0, 0, index)));
            }
            double setPlain = Double.MAX_VALUE, setTracked = Double.MAX_VALUE, refresh = Double.MAX_VALUE, all = Double.MAX_VALUE, viewed = Double.MAX_VALUE;
            var reused = ChunkResults.columns(tracked, ChunkKernels::sumX);
            if (!reused.reuses()) throw new AssertionError("the work is not proven pure: run the packaged JAR");
            int chunks = (count + chunk - 1) / chunk;
            double check = 0;
            for (int round = 0; round < 1000; round++) {
                long start = System.nanoTime();
                for (int index = 0; index < count; index++) plain.set(plainIds.get(index), new Particle(round, 0, 0, index));
                double a = (System.nanoTime() - start) / (double) count;
                start = System.nanoTime();
                for (int index = 0; index < count; index++) tracked.set(trackedIds.get(index), new Particle(round, 0, 0, index));
                double b = (System.nanoTime() - start) / (double) count;
                reused.refresh();
                for (int index = 0; index < changed; index++) {
                    int row = (int) ((long) index * chunks / changed) * chunk;
                    tracked.set(tracked.idAt(row), new Particle(round + 1, 0, 0, row));
                }
                start = System.nanoTime();
                check += total(reused.refresh());
                double c = (System.nanoTime() - start) / 1000.0;
                start = System.nanoTime();
                try (var view = tracked.view()) {
                    var rows = view.columns();
                    for (int index = 0; index < chunks; index++) check += ChunkKernels.sumX(rows, index * chunk, Math.min(count, index * chunk + chunk));
                }
                double d = (System.nanoTime() - start) / 1000.0;
                start = System.nanoTime();
                try (var view = tracked.view()) {
                    check += view.columns().length();
                }
                double e = (System.nanoTime() - start) / 1000.0;
                if (round >= 500) {
                    setPlain = Math.min(setPlain, a);
                    setTracked = Math.min(setTracked, b);
                    refresh = Math.min(refresh, c);
                    all = Math.min(all, d);
                    viewed = Math.min(viewed, e);
                }
            }
            System.out.printf("%d rows, chunks of %d, %d changed: set %.1f ns plain, %.1f ns with versions; refresh %.1f us, all chunks %.1f us, a view alone %.1f us (%s)%n",
                    count, chunk, changed, setPlain, setTracked, refresh, all, viewed, check > 0 ? "ok" : "?");
        }
    }

    private static double total(List<Double> parts) {
        double total = 0;
        for (double part : parts) total += part;
        return total;
    }
}
