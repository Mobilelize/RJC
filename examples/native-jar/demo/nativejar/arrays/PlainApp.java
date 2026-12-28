package demo.nativejar.arrays;

import dev.rjc.rust.primitive.slice.SliceI32;
import java.util.Arrays;

/** Runs {@link Plain} and {@link Ledger} with short arrays, which are lent, long ones and none, the failures included. */
public final class PlainApp {
    private PlainApp() {}

    public static void main(String[] args) {
        for (int size : new int[] {0, 1, 7, 5000, 300_000}) {
            int[] xs = new int[size], zs = new int[size];
            for (int i = 0; i < size; i++) {
                xs[i] = i * 31 - 40;
                zs[i] = 1000 - i * i;
            }
            System.out.println(size + " " + Plain.sum(xs) + " " + Plain.farthest(xs, zs, 3, -4) + " " + Plain.addAndSum(xs, zs) + " " + Arrays.hashCode(xs)
                    + " " + Arrays.hashCode(Plain.doubled(xs)) + " " + Plain.steps(new Step(3, 5), xs, SliceI32.of(zs)));
            long[] longs = new long[size];
            try (Ledger ledger = new Ledger()) {
                ledger.add(xs);
                ledger.write(longs, size / 2);
                System.out.println("  " + ledger.total() + " " + Arrays.hashCode(longs));
                failing(() -> ledger.write(longs, -1));
                failing(() -> ledger.add(null));
            }
        }
        char[] text = "Hello, RJC \u00df\uffff z".toCharArray();
        System.out.println(Plain.upper(text) + " " + new String(text, 0, 10) + " " + Arrays.hashCode(text));
        long[] longs = {1, -2, Long.MIN_VALUE};
        System.out.println(Plain.mixed(new byte[] {-128, 5}, new short[] {-32768}, longs, new float[] {0.5f}, new double[] {1e9}, true) + " " + Arrays.toString(longs));
        System.out.println(Plain.mixed(new byte[0], new short[0], longs, new float[] {Float.NaN}, new double[0], false) + " " + Arrays.toString(longs));
        double[] doubles = {3, -0.5, 7, 2};
        Plain.sort(doubles);
        System.out.println(Arrays.toString(doubles) + " " + Plain.joined(new int[] {5, -6, 7}, ", "));
        int[] short1 = {1, 2}, long1 = {10, 20, 30};
        failing(() -> Plain.at(short1, 2));
        failing(() -> Plain.at(null, 0));
        failing(() -> Plain.add(short1, long1));
        System.out.println(Arrays.toString(short1) + " " + Plain.farthest(short1, short1, 0, 0));
    }

    private static void failing(Runnable call) {
        try {
            call.run();
            System.out.println("no failure");
        } catch (RuntimeException failure) {
            System.out.println(failure.getClass().getName() + (failure instanceof NullPointerException ? "" : " " + failure.getMessage()));
        }
    }
}
