package demo.bench.calls;

import dev.rjc.runtime.Jvm;

/** Native code that calls Java in a loop. */
public final class Out {
    private Out() {}

    public static long one(long value) {
        return value * 31 + 7;
    }

    /** The loop in native code, each step in Java. */
    public static long numbers(int rounds) {
        long sum = 0;
        for (int round = 0; round < rounds; round++) sum = step(sum);
        return sum;
    }

    public static long textIn(int rounds, String text) {
        long sum = 0;
        for (int round = 0; round < rounds; round++) sum += length(text);
        return sum;
    }

    public static long textBack(int rounds, String text) {
        long sum = 0;
        for (int round = 0; round < rounds; round++) sum += same(text).length();
        return sum;
    }

    /** The first call into Java throws. */
    public static long fails() {
        return thrown() + 1;
    }

    @Jvm static long step(long value) { return value * 31 + 7; }

    @Jvm static int length(String text) { return text.length(); }

    @Jvm static String same(String text) { return text; }

    @Jvm static long thrown() { throw OutApp.FAILED; }
}
