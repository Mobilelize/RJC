package demo.bench.calls;

import java.util.function.IntToLongFunction;

/** What a call from native code into Java costs, beside a call from Java into native code. */
public final class OutApp {
    static final IllegalStateException FAILED = new IllegalStateException("expected");
    private static volatile long kept;

    private OutApp() {}

    public static void main(String[] args) {
        System.out.println("Java " + System.getProperty("java.version"));
        String text = "twenty characters :)";
        for (int pass = 0; pass < 2; pass++) {
            boolean shown = pass == 1;
            measure(shown, "Java calls native", rounds -> { long sum = 0; for (int i = 0; i < rounds; i++) sum = Out.one(sum); return sum; });
            measure(shown, "native calls Java", Out::numbers);
            measure(shown, "a loop of 1", rounds -> { long sum = 0; for (int i = 0; i < rounds; i++) sum += Out.numbers(1); return sum; });
            measure(shown, "text of 20 in", rounds -> Out.textIn(rounds, text));
            measure(shown, "text of 20 in and out", rounds -> Out.textBack(rounds, text));
            measure(shown, "exception through native", rounds -> {
                long caught = 0;
                for (int i = 0; i < rounds; i++) try { Out.fails(); } catch (IllegalStateException failed) { caught++; }
                return caught;
            });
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
