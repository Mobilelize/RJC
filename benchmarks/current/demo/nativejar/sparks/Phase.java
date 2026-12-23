package demo.nativejar.sparks;
import dev.rjc.runtime.bridge.*;
import java.util.Random;
/** The parts of one step of the fountain: {@code <threads> <count...>}. With -Dreplace=true, "destroy" is replaceRows and "spawn" is 0. */
public final class Phase {
    public static void main(String[] a) {
        int threads = Integer.parseInt(a[0]); boolean single = Boolean.getBoolean("single"); boolean replace = Boolean.getBoolean("replace");
        for (int k = 1; k < a.length; k++) {
            int count = Integer.parseInt(a[k]);
            var s = SharedStore.columns(Spark.class, count); var rows = SharedArray.of(int.class, count); var r = new Random(42); float t = 1 / 60f;
            while (s.size() < count) s.spawn(Fountain.spark(r));
            int steps = Math.max(20, Math.min(2000, 30_000_000 / count)); double[] best = {1e18, 1e18, 1e18, 1e18}; int[] out = new int[1]; long n = 0;
            for (int round = 0; round < 12; round++) {
                long[] sum = new long[4];
                for (int i = 0; i < steps; i++) {
                    long t0 = System.nanoTime();
                    if (threads == 1) s.scan(all -> Sparks.step(all, t)); else s.parallel(threads, p -> Sparks.step(p, t));
                    long t1 = System.nanoTime();
                    s.scan(all -> out[0] = Sparks.out(all, rows));
                    long t2 = System.nanoTime();
                    if (replace) s.replaceRows(rows, out[0], row -> Fountain.spark(r));
                    else if (single) for (int j = out[0] - 1; j >= 0; j--) s.destroy(s.idAt(rows.get(j))); else s.destroyRows(rows, out[0]);
                    long t3 = System.nanoTime();
                    if (!replace) for (int j = 0; j < out[0]; j++) s.spawn(Fountain.spark(r));
                    long t4 = System.nanoTime(); n += out[0];
                    sum[0] += t1 - t0; sum[1] += t2 - t1; sum[2] += t3 - t2; sum[3] += t4 - t3;
                }
                if (round > 3) for (int p = 0; p < 4; p++) best[p] = Math.min(best[p], sum[p] / 1000.0 / steps);
            }
            System.out.printf("threads %d, %d: step %.1f out %.1f destroy %.1f spawn %.1f us, %.0f replaced%n", threads, count, best[0], best[1], best[2], best[3], n / 12.0 / steps);
        }
    }
}
