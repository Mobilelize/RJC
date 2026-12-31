import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.LongSupplier;
import speed.Work;

/** One line for each piece of work: name, result, median and lowest nanoseconds of a call. */
public final class Measure {
    static volatile long sink;

    static void run(String name, LongSupplier work) {
        long result = work.getAsLong(), end = System.nanoTime() + 700_000_000L;
        while (System.nanoTime() < end) sink = work.getAsLong();
        long[] times = new long[41];
        for (int i = 0; i < times.length; i++) {
            long start = System.nanoTime();
            sink = work.getAsLong();
            times[i] = System.nanoTime() - start;
            if (sink != result) throw new AssertionError(name);
        }
        Arrays.sort(times);
        System.out.println(name + " " + result + " " + times[times.length / 2] + " " + times[0]);
    }

    public static void main(String[] args) {
        List<Integer> given = new ArrayList<>();
        for (int i = 0; i < 100_000; i++) given.add(i);
        run("objects", () -> Work.objects(1000));
        run("tree", () -> Work.tree(20_000));
        run("functions", () -> Work.functions(200_000));
        run("counts", () -> Work.counts(200_000));
        run("groups", () -> Work.groups(200_000));
        run("stream", () -> Work.stream(200_000));
        run("sorted", () -> Work.sorted(50_000));
        run("text", () -> Work.text(50_000));
        run("array", () -> Work.array(200_000));
        run("listToJava", () -> Work.listToJava(100_000).size());
        run("listFromJava", () -> Work.listFromJava(given));
    }
}
