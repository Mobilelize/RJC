package demo.bench.pair;

import dev.rjc.runtime.Jvm;
import dev.rjc.rust.primitive.slice.SliceI32;

/** Native code that calls {@link Back}: directly, and through Java. */
public final class Front {
    private Front() {}

    public static long direct(int rounds) {
        long value = 1;
        for (int round = 0; round < rounds; round++) value = Back.step(value);
        return value;
    }

    public static long throughJava(int rounds) {
        long value = 1;
        for (int round = 0; round < rounds; round++) value = java(value);
        return value;
    }

    public static long slices(int rounds, SliceI32 values) {
        long sum = 0;
        for (int round = 0; round < rounds; round++) sum += Back.total(values);
        return sum;
    }

    public static long texts(int rounds, String text) {
        long sum = 0;
        for (int round = 0; round < rounds; round++) sum += Back.same(text).length();
        return sum;
    }

    public static long textsThroughJava(int rounds, String text) {
        long sum = 0;
        for (int round = 0; round < rounds; round++) sum += javaText(text).length();
        return sum;
    }

    @Jvm
    static long java(long value) {
        return Back.step(value);
    }

    @Jvm
    static String javaText(String text) {
        return Back.same(text);
    }
}
