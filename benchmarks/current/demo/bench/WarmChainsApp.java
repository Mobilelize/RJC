package demo.bench;

import dev.rjc.rust.core.option.Option;
import dev.rjc.rust.primitive.slice.SliceI32;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.function.LongSupplier;

/**
 * The chains of IteratorKernels on the JVM, in one process and each called 25,000 times before anything is timed: HotSpot
 * then has compiled each chain as a whole. IteratorKernelsApp warms up by time, so its long inputs measure a loop compiled
 * apart from its chain. {@code <count>} prints name, count, ns for each number (the median of 9 rounds) and a hash.
 */
public final class WarmChainsApp {
    private WarmChainsApp() {}

    private static Option<Long> tripled(int value) {
        return (value & 1) == 0 ? Option.some(value * 3L) : Option.none();
    }

    public static void main(String[] args) {
        int count = Integer.parseInt(args[0]);
        int[] a = new int[count];
        int[] b = new int[count];
        int state = 1;
        for (int index = 0; index < count; index++) {
            state = state * 1103515245 + 12345;
            a[index] = state >>> 12;
            b[index] = state >>> 9;
        }
        var values = SliceI32.of(a);
        var others = SliceI32.of(b);
        var works = new LinkedHashMap<String, LongSupplier>();
        works.put("squares", () -> IteratorKernels.squares(values));
        works.put("count", () -> IteratorKernels.count(values));
        works.put("evens", () -> IteratorKernels.evens(values));
        works.put("dot", () -> IteratorKernels.dot(values, others));
        works.put("max", () -> IteratorKernels.max(values));
        works.put("chained", () -> IteratorKernels.chained(values));
        works.put("nested", () -> IteratorKernels.nested(count));
        works.put("collected", () -> IteratorKernels.collected(values));
        works.put("windows", () -> IteratorKernels.windows(values));
        works.put("chunks", () -> IteratorKernels.chunks(values));
        works.put("enumerate", () -> values.iter().enumerate().map(pair -> pair._0() ^ pair._1()).fold(0L, (total, value) -> total + value));
        works.put("filterMap", () -> values.iter().filterMap(WarmChainsApp::tripled).fold(0L, (total, value) -> total + value));
        works.put("forEach", () -> {
            long[] total = new long[1];
            values.iter().forEach(value -> total[0] += value);
            return total[0];
        });
        long hash = 0;
        for (var work : works.values()) {
            for (int call = 0; call < 25_000; call++) hash += work.getAsLong();
        }
        int calls = Math.max(1, 5_000_000 / count);
        for (var work : works.entrySet()) {
            double[] rounds = new double[9];
            for (int round = 0; round < rounds.length; round++) {
                long start = System.nanoTime();
                for (int call = 0; call < calls; call++) hash += work.getValue().getAsLong();
                rounds[round] = (System.nanoTime() - start) / ((double) calls * count);
            }
            Arrays.sort(rounds);
            System.out.println(work.getKey() + " " + count + " " + String.format(Locale.ROOT, "%.3f", rounds[4]) + " " + hash);
        }
    }
}
