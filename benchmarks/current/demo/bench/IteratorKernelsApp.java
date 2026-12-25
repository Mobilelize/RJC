package demo.bench;

import dev.rjc.rust.primitive.slice.SliceI32;
import java.util.ArrayList;
import java.util.Collections;
import java.util.function.LongSupplier;
import java.util.stream.IntStream;

/** Times IteratorKernels, {@code chain} or {@code loop}, or the same work on arrays ({@code java}, {@code stream}): kernel, count, ns per number, result. */
public final class IteratorKernelsApp {
    private IteratorKernelsApp() {}

    static long squares(int[] values) {
        long total = 0;
        for (int index = 0; index < values.length; index++) total += (long) values[index] * values[index];
        return total;
    }

    static long count(int[] values) {
        long count = 0;
        for (int index = 0; index < values.length; index++) if ((values[index] & 3) == 0) count++;
        return count;
    }

    static long evens(int[] values) {
        long total = 0;
        for (int index = 0; index < values.length; index++) if ((values[index] & 1) == 0) total += values[index] * 3L;
        return total;
    }

    static long dot(int[] values, int[] others) {
        long total = 0;
        int length = Math.min(values.length, others.length);
        for (int index = 0; index < length; index++) total += (long) values[index] * others[index];
        return total;
    }

    static long max(int[] values) {
        int most = Integer.MIN_VALUE;
        for (int index = 0; index < values.length; index++) most = Math.max(most, values[index]);
        return values.length == 0 ? -1 : most;
    }

    static long position(int[] values, int wanted) {
        for (int index = 0; index < values.length; index++) if (values[index] == wanted) return index;
        return -1;
    }

    static long chained(int[] values) {
        long total = 0;
        for (int index = 0; index < values.length; index++) total += values[index] ^ 5;
        for (int index = 10; index < values.length; index++) total += values[index] ^ 5;
        return total;
    }

    static long nested(int count) {
        long total = 7;
        for (int group = 0; group < count / 8; group++) {
            for (int place = 0; place < 8; place++) total = total * 31 + (group ^ place);
        }
        return total;
    }

    static long collected(int[] values) {
        int[] made = new int[values.length];
        for (int index = 0; index < values.length; index++) made[index] = values[index] * 3 + 1;
        return made[made.length - 1] + made.length;
    }

    static long windows(int[] values) {
        long total = 0;
        for (int index = 1; index < values.length; index++) total += Math.abs((long) (values[index] - values[index - 1]));
        return total;
    }

    static long chunks(int[] values) {
        long most = Long.MIN_VALUE;
        for (int start = 0; start < values.length; start += 16) {
            long total = 0;
            int end = Math.min(start + 16, values.length);
            for (int index = start; index < end; index++) total += values[index];
            most = Math.max(most, total);
        }
        return values.length == 0 ? -1 : most;
    }

    /** Only the kernels whose name contains this: the second argument. */
    private static String only = "";

    /** The median round after the warm-up; a round of a small count makes many calls. */
    private static void time(String name, int count, LongSupplier work) {
        if (!name.contains(only)) return;
        int calls = Math.max(1, 1_000_000 / count);
        long result = 0;
        long warm = System.nanoTime() + 200_000_000L;
        for (int round = 0; round < 3 || System.nanoTime() < warm; round++) {
            for (int call = 0; call < calls; call++) result = work.getAsLong();
        }
        ArrayList<Double> rounds = new ArrayList<>();
        long until = System.nanoTime() + 100_000_000L;
        while (rounds.size() < 5 || System.nanoTime() < until) {
            long start = System.nanoTime();
            for (int call = 0; call < calls; call++) result = work.getAsLong();
            rounds.add((System.nanoTime() - start) / ((double) calls * count));
        }
        Collections.sort(rounds);
        System.out.println(name + " " + count + " " + String.format(java.util.Locale.ROOT, "%.3f", rounds.get(rounds.size() / 2)) + " " + result);
    }

    private static int[] numbers(int count, int seed) {
        int[] values = new int[count];
        int next = seed;
        for (int index = 0; index < count; index++) {
            next = next * 1103515245 + 12345;
            values[index] = next >>> 12;
        }
        return values;
    }

    public static void main(String[] args) {
        String form = args[0];
        if (args.length > 1) only = args[1];
        for (int count : new int[] {100, 10_000, 1_000_000}) {
            int[] a = numbers(count, 1);
            int[] b = numbers(count, 2);
            SliceI32 values = SliceI32.of(a);
            SliceI32 others = SliceI32.of(b);
            if (form.equals("chain")) {
                time("squares", count, () -> IteratorKernels.squares(values));
                time("count", count, () -> IteratorKernels.count(values));
                time("evens", count, () -> IteratorKernels.evens(values));
                time("dot", count, () -> IteratorKernels.dot(values, others));
                time("max", count, () -> IteratorKernels.max(values));
                time("position", count, () -> IteratorKernels.position(values, -1));
                time("chained", count, () -> IteratorKernels.chained(values));
                time("nested", count, () -> IteratorKernels.nested(count));
                time("collected", count, () -> IteratorKernels.collected(values));
                time("windows", count, () -> IteratorKernels.windows(values));
                time("chunks", count, () -> IteratorKernels.chunks(values));
            } else if (form.equals("loop")) {
                time("squares", count, () -> IteratorKernels.squaresLoop(values));
                time("count", count, () -> IteratorKernels.countLoop(values));
                time("evens", count, () -> IteratorKernels.evensLoop(values));
                time("dot", count, () -> IteratorKernels.dotLoop(values, others));
                time("max", count, () -> IteratorKernels.maxLoop(values));
                time("position", count, () -> IteratorKernels.positionLoop(values, -1));
                time("chained", count, () -> IteratorKernels.chainedLoop(values));
                time("nested", count, () -> IteratorKernels.nestedLoop(count));
                time("collected", count, () -> IteratorKernels.collectedLoop(values));
                time("windows", count, () -> IteratorKernels.windowsLoop(values));
                time("chunks", count, () -> IteratorKernels.chunksLoop(values));
            } else if (form.equals("java")) {
                time("squares", count, () -> IteratorKernelsApp.squares(a));
                time("count", count, () -> IteratorKernelsApp.count(a));
                time("evens", count, () -> IteratorKernelsApp.evens(a));
                time("dot", count, () -> IteratorKernelsApp.dot(a, b));
                time("max", count, () -> IteratorKernelsApp.max(a));
                time("position", count, () -> IteratorKernelsApp.position(a, -1));
                time("chained", count, () -> IteratorKernelsApp.chained(a));
                time("nested", count, () -> IteratorKernelsApp.nested(count));
                time("collected", count, () -> IteratorKernelsApp.collected(a));
                time("windows", count, () -> IteratorKernelsApp.windows(a));
                time("chunks", count, () -> IteratorKernelsApp.chunks(a));
            } else {
                time("squares", count, () -> IntStream.of(a).mapToLong(value -> (long) value * value).sum());
                time("count", count, () -> IntStream.of(a).filter(value -> (value & 3) == 0).count());
                time("evens", count, () -> IntStream.of(a).filter(value -> (value & 1) == 0).mapToLong(value -> value * 3L).sum());
                time("dot", count, () -> IntStream.range(0, a.length).mapToLong(index -> (long) a[index] * b[index]).sum());
                time("max", count, () -> IntStream.of(a).max().orElse(-1));
                time("position", count, () -> IntStream.range(0, a.length).filter(index -> a[index] == -1).findFirst().orElse(-1));
                time("chained", count, () -> IntStream.concat(IntStream.of(a), IntStream.of(a).skip(10)).mapToLong(value -> value ^ 5).sum());
                time("nested", count, () -> IntStream.range(0, count / 8).flatMap(group -> IntStream.range(0, 8).map(place -> group ^ place))
                        .asLongStream().reduce(7L, (total, value) -> total * 31 + value));
                time("collected", count, () -> {
                    int[] made = IntStream.of(a).map(value -> value * 3 + 1).toArray();
                    return made[made.length - 1] + made.length;
                });
                time("windows", count, () -> IntStream.range(1, a.length).mapToLong(index -> Math.abs((long) (a[index] - a[index - 1]))).sum());
                time("chunks", count, () -> IntStream.range(0, (a.length + 15) / 16)
                        .mapToLong(part -> IntStream.range(part * 16, Math.min(part * 16 + 16, a.length)).mapToLong(index -> a[index]).sum()).max().orElse(-1));
            }
        }
    }
}
