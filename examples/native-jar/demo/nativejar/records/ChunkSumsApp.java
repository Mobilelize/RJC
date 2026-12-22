package demo.nativejar.records;

import dev.rjc.runtime.bridge.ChunkResults;
import dev.rjc.runtime.bridge.Id;
import dev.rjc.runtime.bridge.SharedStore;
import java.util.ArrayList;
import java.util.List;

/**
 * Sums of chunks of a store over a few turns, in which single bodies change, bodies come and go, and all move. With the argument
 * "reuse" it prints how many chunks were computed: natively the work is proven pure and unchanged chunks are not computed again;
 * on the JVM every chunk is.
 */
public final class ChunkSumsApp {
    private ChunkSumsApp() {}

    public static void main(String[] args) {
        try (var store = SharedStore.columns(Body.class, 1000)) {
            store.trackChunks(64);
            var ids = new ArrayList<Id<Body>>();
            for (int index = 0; index < 600; index++) {
                ids.add(store.spawn(new Body(new Position(index * 0.5f, 1, 2), 1, index)));
            }
            var sums = ChunkResults.columns(store, ChunkSums::sumX);
            var text = new StringBuilder();
            text.append(total(sums.refresh())).append('\n');
            // Nothing changed.
            text.append(total(sums.refresh())).append('\n');
            // One body in one chunk.
            store.set(ids.get(130), new Body(new Position(1000, 1, 2), 1, 130));
            text.append(total(sums.refresh())).append('\n');
            // One destroyed: the last body moves into its row.
            store.destroy(ids.get(10));
            text.append(total(sums.refresh())).append('\n');
            // All move.
            store.scan(all -> ChunkSums.push(all, 2));
            text.append(total(sums.refresh())).append('\n');
            System.out.print(text);
            if (args.length == 1 && args[0].equals("reuse")) {
                System.out.println("reuses " + sums.reuses() + " computed " + sums.computed());
            }
        }
    }

    private static double total(List<Double> parts) {
        double total = 0;
        for (double part : parts) total += part;
        return total;
    }
}
