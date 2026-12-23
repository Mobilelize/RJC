package demo.nativejar.values;

import dev.rjc.runtime.bridge.SharedArray;
import java.util.Random;

/** Every cast of FloatCasts against the JVM's at the edges of each range and on random bits. */
public final class FloatCastsApp {
    private FloatCastsApp() {}

    public static void main(String[] args) {
        double[] edges = {0.0, -0.0, 0.5, -0.5, 1.5, -1.5, 2.5, -2.5, 0.49999997, -0.49999997, Double.NaN, -Double.NaN,
                Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, Double.MAX_VALUE, -Double.MAX_VALUE, Double.MIN_VALUE, -Double.MIN_VALUE,
                Float.MAX_VALUE, -Float.MAX_VALUE, Float.MIN_VALUE, 32767.5, -32768.5, 65535.9, 65536.0, 127.9, -128.9, 256.9,
                2147483520.0, 2147483647.0, 2147483647.9, 2147483648.0, -2147483648.0, -2147483648.9, -2147483649.0, -2147483904.0,
                9223371487098961920.0, 9223372036854774784.0, 9223372036854775807.0, 9223372036854775808.0, -9223372036854775808.0,
                -9223372036854777856.0, -9.3e18, 1e19, -1e19, 4194303.5, 8388608.5, 3.99, -3.99};
        var random = new Random(51315);
        var values = new double[edges.length + 20000];
        System.arraycopy(edges, 0, values, 0, edges.length);
        for (int index = edges.length; index < values.length; index++) {
            values[index] = index % 2 == 0 ? Float.intBitsToFloat(random.nextInt()) : Double.longBitsToDouble(random.nextLong());
        }
        for (double value : values) {
            float single = (float) value;
            equal((int) single, FloatCasts.floatToInt(single), "int", single);
            equal((long) single, FloatCasts.floatToLong(single), "long", single);
            equal((int) value, FloatCasts.doubleToInt(value), "int", value);
            equal((long) value, FloatCasts.doubleToLong(value), "long", value);
            equal((short) single, FloatCasts.floatToShort(single), "short", single);
            equal((byte) value, FloatCasts.doubleToByte(value), "byte", value);
            equal((char) single, FloatCasts.floatToChar(single), "char", single);
            equal(Math.round(single), FloatCasts.roundFloat(single), "round", single);
            equal(Math.round(value), FloatCasts.roundDouble(value), "round", value);
        }
        int n = values.length;
        try (SharedArray<Float> floats = SharedArray.of(float.class, n); SharedArray<Integer> ints = SharedArray.of(int.class, n);
             SharedArray<Short> shorts = SharedArray.of(short.class, n); SharedArray<Long> longs = SharedArray.of(long.class, n)) {
            long expected = 0;
            for (int index = 0; index < n; index++) {
                float value = (float) values[index];
                floats.set(index, value);
                expected += (int) (value * 0.5f);
            }
            equal(expected, FloatCasts.wholes(floats, ints, shorts, longs), "sum", 0);
            for (int index = 0; index < n; index++) {
                float value = floats.get(index);
                equal((int) value, ints.get(index), "int in a loop", value);
                equal((short) value, shorts.get(index), "short in a loop", value);
                equal((long) (double) value, longs.get(index), "long in a loop", value);
            }
        }
        System.out.println("float casts ok, " + values.length + " values");
    }

    private static void equal(long expected, long actual, String what, double value) {
        if (expected != actual) throw new AssertionError(what + " of " + value + ": " + actual + ", not " + expected);
    }
}
