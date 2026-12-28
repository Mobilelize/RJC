/** Java that becomes native code. */
public final class Loops {
    private Loops() {}

    public static long sumOfSquares(int n) {
        long sum = 0;
        for (int i = 1; i <= n; i++) sum += (long) i * i;
        return sum;
    }

    public static double diagonal(double a, double b) { return Math.sqrt(a * a + b * b); }
}
