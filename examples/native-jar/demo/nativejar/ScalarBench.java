package demo.nativejar;

public final class ScalarBench {
    private static long batch(int iterations) {
        long checksum = 0;
        for (int i = 0; i < iterations; i++) {
            checksum += Arithmetic.add(i * 0x9e3779b9, Integer.rotateLeft(i, 9));
        }
        return checksum;
    }

    public static void main(String[] args) {
        int iterations = 2_000_000;
        for (int i = 0; i < 5; i++) batch(iterations);
        for (int i = 0; i < 7; i++) {
            long start = System.nanoTime();
            long checksum = batch(iterations);
            System.out.printf(java.util.Locale.ROOT, "checksum=%d ns/call=%.3f%n",
                    checksum, (double) (System.nanoTime() - start) / iterations);
        }
    }
}
