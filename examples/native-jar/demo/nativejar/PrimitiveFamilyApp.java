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
        equal(2, PrimitiveFamily.updateArray(1));
        equal((short) (1 + 299 * 300 / 2), PrimitiveFamily.updateArray(300));
        equal(11, PrimitiveFamily.updateBetweenBorrows(1));
        equal(12, PrimitiveFamily.updateBetweenBorrows(4));
        equal(1, PrimitiveFamily.borrowedWindow(1));
        equal(35, PrimitiveFamily.borrowedWindow(5));
        try {
            PrimitiveFamily.borrowedWindow(0);
            throw new AssertionError("borrowed indexing must check bounds");
        } catch (ArrayIndexOutOfBoundsException expected) { message(indexMessage(-1, 0), expected); }
        try {
            PrimitiveFamily.updateArray(0);
            throw new AssertionError("empty array must reject its first store");
        } catch (ArrayIndexOutOfBoundsException expected) { message(indexMessage(0, 0), expected); }
        try {
            PrimitiveFamily.updateArray(-1);
            throw new AssertionError("negative array length must throw");
        } catch (NegativeArraySizeException expected) { }
        for (int i = 0; i < 16; i++) {
            try {
                PrimitiveFamily.simpleStoreFault(5);
                throw new AssertionError("simple store must evaluate its value before checking bounds");
            } catch (ArithmeticException expected) { message("/ by zero", expected); }
            try {
                PrimitiveFamily.compoundStoreFault(5);
                throw new AssertionError("compound store must check bounds before evaluating its value");
            } catch (ArrayIndexOutOfBoundsException expected) { message(indexMessage(5, 5), expected); }
        }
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
        for (int rows = 0; rows < 12; rows++) {
            for (int columns = -1; columns < 12; columns++) {
                for (int limit : new int[] {-5, 0, 7, 40, 500, Integer.MAX_VALUE}) {
                    equal(labeled(rows, columns, limit), PrimitiveFamily.labeled(rows, columns, limit));
                }
            }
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

    private static long labeled(int rows, int columns, int limit) {
        long total = 0;
        boolean done = false;
        for (int row = 0; row < rows && !done; row++) {
            boolean skipped = false;
            int column = 0;
            while (true) {
                column++;
                if ((row + column) % 3 != 0) {
                    if (column > row + 2) {
                        skipped = true;
                        break;
                    }
                    total += row * columns + column;
                    if (total > limit) {
                        done = true;
                        break;
                    }
                }
                if (column >= columns) break;
            }
            if (!done && !skipped) total -= row;
        }
        return total < 0 ? total : total * 2;
    }

    /** What this JVM itself says for the index: the text differs between Java versions. */
    private static String indexMessage(int index, int length) {
        try {
            int[] values = new int[length];
            return Integer.toString(values[index]);
        } catch (ArrayIndexOutOfBoundsException own) {
            return own.getMessage();
        }
    }

    private static void message(String expected, RuntimeException failure) {
        if (!expected.equals(failure.getMessage())) throw new AssertionError("expected message " + expected, failure);
    }

    private static void equal(long expected, long actual) {
        if (expected != actual) throw new AssertionError("expected " + expected + ", got " + actual);
    }
}
