package demo.nativejar.arrays;

import dev.rjc.rust.primitive.slice.SliceI32;

/** Java passes its arrays as they are: native code reads them, and what it writes Java sees. */
public final class Plain {
    private Plain() {}

    public static int sum(int[] values) {
        int sum = 0;
        for (int i = 0; i < values.length; i++) sum += values[i];
        return sum;
    }

    public static int at(int[] values, int index) {
        return values[index];
    }

    public static int farthest(int[] xs, int[] zs, int x, int z) {
        int most = 0;
        for (int i = 0; i < xs.length; i++) most = Math.max(most, distance(xs, zs, i, x, z));
        return most;
    }

    private static int distance(int[] xs, int[] zs, int i, int x, int z) {
        return Math.max(Math.abs(xs[i] - x), Math.abs(zs[i] - z));
    }

    /** Writes until the index fails: Java then sees what was written before. */
    public static void add(int[] to, int[] from) {
        for (int i = 0; i < from.length; i++) to[i] += from[i];
    }

    public static int upper(char[] text) {
        int count = 0;
        for (int i = 0; i < text.length; i++) {
            if (text[i] < 'a' || text[i] > 'z') continue;
            text[i] -= 32;
            count++;
        }
        return count;
    }

    public static long mixed(byte[] bytes, short[] shorts, long[] longs, float[] floats, double[] doubles, boolean twice) {
        double all = 0;
        for (byte value : bytes) all += value;
        for (short value : shorts) all += value;
        for (float value : floats) all += value;
        for (double value : doubles) all += value;
        for (int i = 0; i < longs.length; i++) longs[i] = twice ? longs[i] * 2 : -longs[i];
        return (long) all;
    }

    public static void sort(double[] values) {
        for (int i = 1; i < values.length; i++) {
            for (int j = i; j > 0 && values[j - 1] > values[j]; j--) {
                double held = values[j];
                values[j] = values[j - 1];
                values[j - 1] = held;
            }
        }
    }

    /** A record goes in and one comes out, beside an array and a slice. */
    public static Step steps(Step from, int[] values, SliceI32 more) {
        long sum = 0;
        for (int value : values) sum += value;
        return new Step(from.at() + values.length, from.weight() + sum + more.len());
    }

    public static int[] doubled(int[] values) {
        int[] made = new int[values.length];
        for (int i = 0; i < values.length; i++) made[i] = 2 * values[i];
        return made;
    }

    public static String joined(int[] values, String between) {
        String text = "";
        for (int i = 0; i < values.length; i++) text = text + (i == 0 ? "" : between) + values[i];
        return text;
    }

    /** One native method calls another with the array it received. */
    public static int addAndSum(int[] to, int[] from) {
        add(to, from);
        return sum(to);
    }
}
