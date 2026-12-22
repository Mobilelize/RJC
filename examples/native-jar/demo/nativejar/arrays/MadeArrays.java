package demo.nativejar.arrays;

/**
 * Arrays that native code makes: of any length, of records, and given back by the helper that made them. A length known
 * only when the code runs is a Vec, with Java's checks of a negative length; a helper's array moves to its caller.
 */
public final class MadeArrays {
    /** Constants of the class: javac folds them into each use, in native code as on the JVM. */
    private static final int CORNERS = 4;
    static final double HALF = 0.5;
    private static final String SIDE = "corner";

    private MadeArrays() {}

    /** The squares below n, from a helper. */
    public static long squares(int n) {
        long[] all = squaresBelow(n);
        long total = 0;
        for (long square : all) total += square;
        return total * 31 + all.length;
    }

    private static long[] squaresBelow(int n) {
        long[] all = new long[n];
        for (int i = 0; i < n; i++) all[i] = (long) i * i;
        return all;
    }

    /** A fixed array given back: it becomes a Vec of the caller. */
    public static int corners(int size) {
        int[] four = cornersOf(size);
        return four[0] + 10 * four[1] + 100 * four[2] + 1000 * four[3] + four.length * CORNERS;
    }

    private static int[] cornersOf(int size) {
        int[] four = new int[] {0, size, size * size, size * size * size};
        return four;
    }

    /** Running sums kept in an array of the length given; a negative length fails as in Java. */
    public static double running(int n, double step) {
        double[] sums = new double[n];
        double sum = 0;
        for (int i = 0; i < sums.length; i++) {
            sum += step * i;
            sums[i] = sum;
        }
        double last = sums.length == 0 ? -1 : sums[sums.length - 1];
        boolean[] seen = new boolean[n + 1];
        seen[n] = true;
        return last + (seen[n] ? HALF : 0);
    }

    /** An array of records made by a helper, read, changed and passed on. */
    public static double walk(int n) {
        Step[] steps = path(n);
        Step[] ends = new Step[] {new Step(-1, 0.5), new Step(n, 2.0)};
        if (steps.length > 0) steps[0] = ends[1];
        double total = weigh(steps) + weigh(ends);
        for (int i = 0; i < steps.length; i++) total += steps[i].at();
        Step first = ends[0];
        return total + first.weight();
    }

    private static Step[] path(int n) {
        Step[] steps = new Step[n];
        for (int i = 0; i < steps.length; i++) steps[i] = new Step(i * 3, 1.0 / (i + 1));
        return steps;
    }

    private static double weigh(Step[] steps) {
        double total = 0;
        for (Step step : steps) total += step.at() * step.weight();
        return total;
    }

    /** An element and the length of an array without a name, as Java reads them: the index is checked after it is evaluated. */
    public static long unnamed(int n, int at) {
        Step step = path(n)[at];
        return squaresBelow(n)[at] * 1000 + cornersOf(n).length * 100 + path(n).length + step.at();
    }

    /** Arrays that Java receives: a new Java array of each primitive type, copied from the native one. */
    public static int[] table(int n) {
        int[] values = new int[n];
        for (int i = 0; i < n; i++) values[i] = i * i - 7;
        return values;
    }

    public static long[] longs(int n) {
        return squaresBelow(n);
    }

    public static double[] halves(int n) {
        double[] values = new double[n];
        for (int i = 0; i < values.length; i++) values[i] = i / 2.0 - 0.25;
        return values;
    }

    public static float[] thirds(int n) {
        float[] values = new float[] {n / 3f, -n, Float.NaN};
        return values;
    }

    public static boolean[] odd(int n) {
        boolean[] values = new boolean[n];
        for (int i = 0; i < n; i++) values[i] = i % 2 == 1;
        return values;
    }

    public static byte[] bytes(int n) {
        byte[] values = new byte[n];
        for (int i = 0; i < n; i++) values[i] = (byte) (i * 37);
        return values;
    }

    public static short[] shorts(int n) {
        short[] values = new short[] {(short) n, (short) (n * 1000), -1};
        return values;
    }

    public static char[] letters(int n) {
        char[] values = new char[n];
        for (int i = 0; i < n; i++) values[i] = (char) ('a' + i % 26);
        return values;
    }

    /** A fault in the value that fills an array of records leaves the call: the half-filled array is never seen. */
    public static int divided(int n, int by) {
        Step[] steps = new Step[n];
        for (int i = 0; i < n; i++) steps[i] = new Step(i / by, by);
        int total = 0;
        for (Step step : steps) total += step.at();
        return total;
    }
}
