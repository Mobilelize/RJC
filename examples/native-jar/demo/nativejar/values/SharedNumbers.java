package demo.nativejar.values;

import dev.rjc.runtime.bridge.SharedArray;

/** Native methods on shared arrays of plain numbers. */
public final class SharedNumbers {
    private SharedNumbers() {}

    public static void scale(SharedArray<Float> values, float factor) {
        for (int index = 0; index < values.length(); index++) values.set(index, values.get(index) * factor + 1);
    }

    /** Elements of every other type, each read and written. */
    public static long mix(SharedArray<Byte> bytes, SharedArray<Short> shorts, SharedArray<Character> chars, SharedArray<Integer> ints) {
        long sum = 0;
        for (int index = 0; index < ints.length(); index++) {
            byte small = bytes.get(index);
            sum = sum * 31 + small + shorts.get(index) + chars.get(index) + ints.get(index);
            bytes.set(index, (byte) (small + 1));
            shorts.set(index, (short) -shorts.get(index));
            chars.set(index, (char) (chars.get(index) + index));
            ints.set(index, next(ints, index));
        }
        return sum;
    }

    private static int next(SharedArray<Integer> ints, int index) {
        int value = ints.get(index);
        return value * 31 + ints.get(ints.length() - 1);
    }

    /** Sums the chosen elements and inverts the choice. */
    public static double choose(SharedArray<Boolean> chosen, SharedArray<Long> whole, SharedArray<Double> real) {
        double sum = 0;
        for (int index = 0; index < chosen.length(); index++) {
            if (chosen.get(index)) sum += whole.get(index) * real.get(index);
            whole.set(index, whole.get(index) ^ index);
            real.set(index, -real.get(index));
            chosen.set(index, !chosen.get(index));
        }
        return sum;
    }
}
