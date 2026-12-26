package demo.bench.pair;

import dev.rjc.rust.primitive.slice.SliceI32;
import java.util.function.IntToLongFunction;

/** What a call from the native code of one JAR into that of another costs, directly and through Java. */
public final class PairBench {
    private static volatile long kept;

    private PairBench() {}

    public static void main(String[] args) {
        System.out.println("Java " + System.getProperty("java.version"));
        String text = "twenty characters :)";
        int[] values = new int[16];
        for (int pass = 0; pass < 2; pass++) {
            boolean shown = pass == 1;
            measure(shown, "direct", Front::direct);
            measure(shown, "through Java", Front::throughJava);
            measure(shown, "slice of 16", rounds -> Front.slices(rounds, SliceI32.of(values)));
            measure(shown, "text of 20 in and out", rounds -> Front.texts(rounds, text));
            measure(shown, "the same through Java", rounds -> Front.textsThroughJava(rounds, text));
        }
    }

    private static void measure(boolean shown, String name, IntToLongFunction work) {
        int rounds = 1000;
        long took;
        while ((took = time(work, rounds)) < 40_000_000L) rounds *= took < 4_000_000L ? 8 : 2;
        long best = took;
        for (int again = 0; again < 6; again++) best = Math.min(best, time(work, rounds));
        if (shown) System.out.println(String.format("%-26s %8.1f ns", name, (double) best / rounds));
    }

    private static long time(IntToLongFunction work, int rounds) {
        long from = System.nanoTime();
        kept = work.applyAsLong(rounds);
        return System.nanoTime() - from;
    }
}
