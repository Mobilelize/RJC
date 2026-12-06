package demo.nativejar;

import java.util.Locale;

public final class OwnedArrayBench {
    private static long batch(int size, int iterations) {
        long checksum = 0;
        for (int i = 0; i < iterations; i++) {
            checksum += Arithmetic.calculate(size + (i & 3));
        }
        return checksum;
    }

    public static void main(String[] args) {
        int size = Integer.parseInt(args[0]);
        int iterations = Integer.parseInt(args[1]);
        for (int i = 0; i < 5; i++) batch(size, iterations);
        for (int i = 0; i < 7; i++) {
            long start = System.nanoTime();
            long checksum = batch(size, iterations);
            System.out.printf(Locale.ROOT, "checksum=%d ns/op=%.3f%n",
                    checksum, (double) (System.nanoTime() - start) / iterations);
        }
    }
}
