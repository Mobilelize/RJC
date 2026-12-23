package demo.nativejar.sparks;

import dev.rjc.runtime.bridge.SharedArray;
import dev.rjc.runtime.bridge.SharedStore;
import java.util.Random;

/** DrawKernels.draw alone: {@code <count...>}, a picture of 1000x600, µs per drawing, best of 8 rounds after 4; and a checksum. */
public final class DrawApp {
    private DrawApp() {}

    public static void main(String[] args) {
        for (String argument : args) {
            int count = Integer.parseInt(argument);
            var random = new Random(42);
            try (var sparks = SharedStore.columns(Spark.class, count); SharedArray<Integer> pixels = SharedArray.of(int.class, 1000 * 600)) {
                while (sparks.size() < count) sparks.spawn(SearchApp.spark(random));
                for (int step = 0; step < 60; step++) sparks.scan(all -> DrawKernels.step(all, 1 / 60f));
                int rounds = Math.max(20, Math.min(2000, 20_000_000 / count));
                double best = Double.MAX_VALUE;
                for (int round = 0; round < 12; round++) {
                    long start = System.nanoTime();
                    for (int i = 0; i < rounds; i++) sparks.scan(all -> DrawKernels.draw(all, pixels, 1000, 600));
                    if (round > 3) best = Math.min(best, (System.nanoTime() - start) / 1000.0 / rounds);
                }
                long sum = 0;
                for (int i = 0; i < 1000 * 600; i += 7) sum += pixels.get(i);
                System.out.printf("draw %d: %.1f us, checksum %d%n", count, best, sum);
            }
        }
    }
}
