package demo.nativejar;

import java.util.Locale;

/** Measures one ordinary Java call to the same sum with either backend. */
public final class BatchBench {
    private static long batch(int[] values, int iterations) {
        long checksum = 0;
        for (int i = 0; i < iterations; i++) {
            values[i & (values.length - 1)] ^= i + 1;
            checksum += Arithmetic.sum(values);
        }
        return checksum;
    }

    public static void main(String[] args) {
        int size = Integer.parseInt(args[0]);
        int iterations = Integer.parseInt(args[1]);
        if (size <= 0 || Integer.bitCount(size) != 1 || iterations <= 0) {
            throw new IllegalArgumentException("expected a positive power-of-two size and positive iterations");
        }
        int[] values = new int[size];
        int state = 0x12345678;
        for (int i = 0; i < size; i++) {
            state ^= state << 13;
            state ^= state >>> 17;
            state ^= state << 5;
            values[i] = state;
        }
        long first = System.nanoTime();
        int initial = Arithmetic.sum(values);
        System.out.printf(Locale.ROOT, "first-call-ms=%.3f initial=%d%n",
                (System.nanoTime() - first) / 1_000_000.0, initial);
        for (int warmup = 0; warmup < 5; warmup++) batch(values, iterations);
        for (int sample = 0; sample < 7; sample++) {
            long start = System.nanoTime();
            long checksum = batch(values, iterations);
            System.out.printf(Locale.ROOT, "checksum=%d ns/element=%.3f%n",
                    checksum, (double) (System.nanoTime() - start) / ((long) iterations * size));
        }
    }
}
