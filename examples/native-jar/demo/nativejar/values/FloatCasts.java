package demo.nativejar.values;

import dev.rjc.runtime.bridge.SharedArray;

/** Java's casts of floats and doubles to integers (JLS 5.1.3), one at a time and in loops that LLVM vectorizes. */
public final class FloatCasts {
    private FloatCasts() {}

    public static int floatToInt(float value) { return (int) value; }
    public static long floatToLong(float value) { return (long) value; }
    public static int doubleToInt(double value) { return (int) value; }
    public static long doubleToLong(double value) { return (long) value; }
    public static short floatToShort(float value) { return (short) value; }
    public static byte doubleToByte(double value) { return (byte) value; }
    public static char floatToChar(float value) { return (char) value; }
    public static int roundFloat(float value) { return Math.round(value); }
    public static long roundDouble(double value) { return Math.round(value); }

    /** Each float to an int and a short, and the double of it to a long: a loop of casts as a kernel has them. */
    public static long wholes(SharedArray<Float> values, SharedArray<Integer> ints, SharedArray<Short> shorts, SharedArray<Long> longs) {
        long sum = 0;
        for (int index = 0; index < values.length(); index++) {
            float value = values.get(index);
            ints.set(index, (int) value);
            shorts.set(index, (short) value);
            longs.set(index, (long) (double) value);
            sum += (int) (value * 0.5f);
        }
        return sum;
    }
}
