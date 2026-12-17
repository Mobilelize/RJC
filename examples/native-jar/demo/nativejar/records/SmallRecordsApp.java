package demo.nativejar.records;

import dev.rjc.runtime.bridge.SharedArray;

/** Prints the records of SmallRecords, floats as their bits; the same on the JVM and in native code. */
public final class SmallRecordsApp {
    private SmallRecordsApp() {}

    private static String bits(Pair pair) {
        return Integer.toHexString(Float.floatToRawIntBits(pair.low())) + "/" + Integer.toHexString(Float.floatToRawIntBits(pair.high()));
    }

    public static void main(String[] args) {
        StringBuilder text = new StringBuilder();
        float[] values = {0f, -0f, 1.5f, -2.25f, Float.NaN, Float.intBitsToFloat(0xffc00001), Float.POSITIVE_INFINITY, Float.MIN_VALUE};
        for (float low : values) {
            for (float high : values) text.append(bits(SmallRecords.pair(low, high))).append(' ');
        }
        text.append('\n');
        for (int seed = -3; seed < 40; seed += 3) text.append(SmallRecords.flags(seed)).append(' ').append(SmallRecords.inner(seed)).append('\n');
        for (long value : new long[] {0, -1, Long.MIN_VALUE, Long.MAX_VALUE, 0x123456789abcdefL}) text.append(SmallRecords.wide(value)).append(' ');
        text.append('\n');
        for (double value : new double[] {0.0, -0.0, Double.NaN, Double.longBitsToDouble(0x7ff0000000000123L), Double.MIN_VALUE, 1e300}) {
            text.append(Long.toHexString(Double.doubleToRawLongBits(SmallRecords.real(value).value()))).append(' ');
        }
        text.append('\n').append(SmallRecords.divided(7, 2)).append(' ');
        try {
            SmallRecords.divided(7, 0);
        } catch (ArithmeticException failure) {
            text.append("ArithmeticException ");
        }
        // One NaN only: with two, which NaN's bits Math.max keeps is not specified, and Rust's differs.
        try (SharedArray<Float> shared = SharedArray.of(float.class, 5)) {
            for (int index = 0; index < 5; index++) shared.set(index, values[index]);
            text.append(bits(SmallRecords.range(shared))).append(' ');
        }
        try (SmallRecords object = new SmallRecords(0.5f)) {
            for (int step = 0; step < 4; step++) text.append(bits(object.step(step * 0.25f - 0.5f))).append(' ').append(object.counted()).append(' ');
        }
        System.out.println(text);
    }
}
