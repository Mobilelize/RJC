import java.util.Locale;

public final class JavaKernelBench {
    private static long batch(int[] values, int iterations) {
        long checksum = 0;
        for (int i = 0; i < iterations; i++) {
            values[i & (values.length - 1)] ^= i + 1;
            checksum += NativeKernels.sum(values);
        }
        return checksum;
    }

    public static void main(String[] args) {
        if (NativeKernels.sum(new int[0]) != 0
                || NativeKernels.sum(new int[]{Integer.MAX_VALUE, 1}) != Integer.MIN_VALUE
                || NativeKernels.sum(new int[]{Integer.MIN_VALUE, -1}) != Integer.MAX_VALUE
                || NativeKernels.sum(new int[]{4, -9, 2}) != -3) throw new AssertionError("sum semantics");
        int[] values = new int[16_384];
        int state = 0x12345678;
        for (int i = 0; i < values.length; i++) {
            state ^= state << 13;
            state ^= state >>> 17;
            state ^= state << 5;
            values[i] = state;
        }
        int iterations = 10_000;
        for (int i = 0; i < 5; i++) batch(values, iterations);
        for (int sample = 0; sample < 7; sample++) {
            long start = System.nanoTime();
            long checksum = batch(values, iterations);
            double nsPerElement = (double) (System.nanoTime() - start) / ((long) iterations * values.length);
            System.out.printf(Locale.ROOT, "checksum=%d ns/element=%.3f%n", checksum, nsPerElement);
        }
    }
}
