package demo.nativejar;

public final class PrimitiveFamily {
    private PrimitiveFamily() {}

    public static byte narrow(double value) {
        return (byte) value;
    }

    public static short small(double value) {
        return (short) value;
    }

    public static char codeUnit(double value) {
        return (char) value;
    }

    public static int integral(byte a, char b, long distance) {
        return ~((a + b) * 3) + (a >>> distance) - (b << distance);
    }

    public static long quotient(long a, long b) {
        return a / b + remainder(a, b);
    }

    public static long bits(long n, int distance, long mask) {
        return (n >>> distance) ^ ((n >> distance) & mask) | (n << distance);
    }

    private static long remainder(long a, long b) {
        return a % b;
    }

    public static float single(long n, float a, float b) {
        return ((n + a) / b) % a;
    }

    public static double real(float numerator, double denominator) {
        return -(numerator / denominator);
    }

    public static boolean predicate(boolean gate, int n, int d, boolean flip) {
        return gate && ((n / d) > 1 ^ flip) || !gate && (flip & (n == d) | n <= d);
    }

    public static float identity(float value) {
        return value;
    }

    public static int constant() {
        return (true ? 4 : 3) * 7;
    }

    public static int flow(int n, byte accumulator, boolean stop) {
        int i;
        for (i = 0; i < n; i++) {
            if ((i & 1) == 0) continue;
            accumulator += i;
            if (stop && accumulator < 0) break;
        }
        while (i > 10) i -= 7;
        do {
            --i;
        } while (i > 3);
        if (stop) return accumulator - i;
        return accumulator + i;
    }

    public static long labeled(int rows, int columns, int limit) {
        long total = 0;
        outer:
        for (int row = 0; row < rows; row++) {
            int column = 0;
            do {
                column++;
                if ((row + column) % 3 == 0) continue;
                if (column > row + 2) continue outer;
                total += row * columns + column;
                if (total > limit) break outer;
            } while (column < columns);
            total -= row;
        }
        guard: {
            if (total < 0) break guard;
            total *= 2;
        }
        return total;
    }

    public static int flowDivide(int value, int count) {
        while (count > 0) {
            value /= count - 1;
            count--;
        }
        return value;
    }

    public static int count(int length) {
        boolean[] values = new boolean[length];
        for (int i = 0; i < length; i++) {
            values[i] = (i & 1) == 0;
        }
        return countTrue(values);
    }

    private static int countTrue(boolean[] values) {
        int sum = 0;
        for (boolean present : values) {
            sum += present ? 1 : 0;
        }
        return sum;
    }

    public static int updateArray(int length) {
        short[] values = new short[length];
        for (int i = 1; i < values.length; i++) {
            values[i] = (short) (values[i - 1] + i);
        }
        values[(char) 0]++;
        values[0] += values[values.length - 1];
        return values[0];
    }

    public static int updateBetweenBorrows(int length) {
        boolean[] values = new boolean[length];
        values[length - 1] = true;
        int before = bitAt(length - 1, values);
        values[0] = true;
        return before * 10 + countTrue(values);
    }

    private static int bitAt(int index, boolean[] values) {
        return values[index] ? 1 : 0;
    }

    public static int borrowedWindow(int length) {
        int[] values = new int[length];
        for (int i = 0; i < length; i++) values[i] = i * 3;
        return window(values, length - 1);
    }

    private static int window(int[] values, int end) {
        return readWindow(0, values, end);
    }

    private static int readWindow(int start, int[] values, int end) {
        int sum = values[end];
        for (int index = end - 1; index >= start; index--) {
            sum += values[index];
        }
        return sum + values.length;
    }

    public static int simpleStoreFault(int length) {
        int[] values = new int[length];
        values[length] = 1 / (length - length);
        return values[0];
    }

    public static int compoundStoreFault(int length) {
        int[] values = new int[length];
        values[length] += 1 / (length - length);
        return values[-1];
    }
}
