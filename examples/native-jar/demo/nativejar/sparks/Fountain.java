package demo.nativejar.sparks;

import dev.rjc.runtime.bridge.SharedArray;
import dev.rjc.runtime.bridge.SharedColumns;
import dev.rjc.runtime.bridge.SharedStore;
import java.util.Random;

/** Keeps a number of sparks alive: Java decides who comes and goes, native code moves them all. */
final class Fountain implements AutoCloseable {
    final SharedStore<Spark, SharedColumns<Spark>> sparks;
    private final SharedArray<Integer> rows;
    private final Random random = new Random(42);
    private final int threads;

    Fountain(int count, int threads) {
        sparks = SharedStore.columns(Spark.class, count);
        rows = SharedArray.of(int.class, count);
        this.threads = threads;
        while (sparks.size() < count) sparks.spawn(spark(random));
    }

    /** A new spark at the mouth of the fountain, which lives for up to 5 seconds. */
    static Spark spark(Random random) {
        int color = 0xFF0000 | random.nextInt(256) << 8 | random.nextInt(64);
        return new Spark(10, 0.1f, random.nextFloat() * 6 - 3, 6 + random.nextFloat() * 6, 0.05f + random.nextFloat() * 5, color);
    }

    /** One step in time. Gives back how many sparks were replaced. */
    int step(float time) {
        if (threads == 1) sparks.scan(all -> Sparks.step(all, time));
        else sparks.parallel(threads, part -> Sparks.step(part, time));
        int[] out = new int[1];
        sparks.scan(all -> out[0] = Sparks.out(all, rows));
        // Each new spark takes the row of one that went out: no other spark moves (D-2026-12-22-15).
        sparks.replaceRows(rows, out[0], row -> spark(random));
        return out[0];
    }

    @Override
    public void close() {
        sparks.close();
        rows.close();
    }
}
