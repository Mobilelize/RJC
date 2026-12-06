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
}
