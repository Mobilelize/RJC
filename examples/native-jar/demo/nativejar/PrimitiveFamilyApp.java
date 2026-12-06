package demo.nativejar;

import java.util.Random;

public final class PrimitiveFamilyApp {
    private PrimitiveFamilyApp() {}

    public static void main(String[] args) {
        var random = new Random(56239);
        double[] edges = {0.0, -0.0, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY,
                2147483648.0, -2147483649.0, 65535.0, Double.MIN_VALUE, -0.5, 256.9};
        for (double value : edges) {
            equal((byte) value, PrimitiveFamily.narrow(value));
            equal((short) value, PrimitiveFamily.small(value));
            equal((char) value, PrimitiveFamily.codeUnit(value));
        }
        equal(28, PrimitiveFamily.constant());
        equal(0, PrimitiveFamily.count(0));
        equal(41, PrimitiveFamily.count(81));
        equal(Long.MIN_VALUE, PrimitiveFamily.quotient(Long.MIN_VALUE, -1));
        equal(0, PrimitiveFamily.predicate(false, 7, 0, false) ? 1 : 0);
        equal(7, PrimitiveFamily.flowDivide(7, 0));
        equal(0x7fc12345, Float.floatToRawIntBits(PrimitiveFamily.identity(Float.intBitsToFloat(0x7fc12345))));
        try {
            PrimitiveFamily.quotient(7, 0);
            throw new AssertionError("zero long divisor must throw");
        } catch (ArithmeticException expected) {
            if (!"/ by zero".equals(expected.getMessage())) throw expected;
        }
        try {
            PrimitiveFamily.flowDivide(7, 3);
            throw new AssertionError("arithmetic failure in a loop must replay on the JVM");
        } catch (ArithmeticException expected) {
            if (!"/ by zero".equals(expected.getMessage())) throw expected;
        }
        try {
            PrimitiveFamily.predicate(true, 7, 0, false);
            throw new AssertionError("zero int divisor must throw when reached");
        } catch (ArithmeticException expected) {
            if (!"/ by zero".equals(expected.getMessage())) throw expected;
        }
        for (int i = 0; i < 2_000; i++) {
            byte a = (byte) random.nextInt();
            char c = (char) random.nextInt();
            long x = random.nextLong();
            long y = random.nextLong() | 1L;
            float f = Float.intBitsToFloat(random.nextInt());
            float g = Float.intBitsToFloat(random.nextInt());
            double d = Double.longBitsToDouble(random.nextLong());
            boolean toggle = random.nextBoolean();
            equal(~((a + c) * 3) + (a >>> x) - (c << x), PrimitiveFamily.integral(a, c, x));
            equal(x / y + x % y, PrimitiveFamily.quotient(x, y));
            equal((x >>> a) ^ ((x >> a) & y) | (x << a), PrimitiveFamily.bits(x, a, y));
            equal(Float.floatToIntBits(((x + f) / g) % f), Float.floatToIntBits(PrimitiveFamily.single(x, f, g)));
            equal(Double.doubleToLongBits(-(f / d)), Double.doubleToLongBits(PrimitiveFamily.real(f, d)));
            equal(((a / 3) > 1 ^ toggle) ? 1 : 0, PrimitiveFamily.predicate(true, a, 3, toggle) ? 1 : 0);
            equal(flow(a, (byte) c, toggle), PrimitiveFamily.flow(a, (byte) c, toggle));
        }
        System.out.println("Java and native primitive behavior verified");
    }

    private static int flow(int count, byte total, boolean stop) {
        int i = 0;
        for (; i < count; i++) {
            if (i % 2 != 0) {
                total = (byte) (total + i);
                if (stop && total < 0) break;
            }
        }
        for (; i > 10; i -= 7) { }
        i = Math.min(i - 1, 3);
        return stop ? total - i : total + i;
    }

    private static void equal(long expected, long actual) {
        if (expected != actual) throw new AssertionError("expected " + expected + ", got " + actual);
    }
}
