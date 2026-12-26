package demo.bench.pair;

import dev.rjc.rust.primitive.slice.SliceI32;

/** Native code of the other JAR. */
public final class Back {
    private Back() {}

    public static long step(long value) {
        return value * 31 + 7;
    }

    public static long total(SliceI32 values) {
        long sum = 0;
        for (int index = 0; index < values.len(); index++) sum += values.index(index);
        return sum;
    }

    public static String same(String text) {
        return text;
    }
}
