import dev.rjc.runtime.NativeIntKernel;
import dev.rjc.runtime.NativeIntKernel.OwnedInts;
import java.nio.file.Path;
import java.util.Locale;

public final class ArrayBoundaryBench {
    private enum Mode { JVM, COPY_EACH, REUSE_COPY, NATIVE_OWNED }

    private static long batch(Mode mode, NativeIntKernel kernel, int[] values, OwnedInts nativeValues,
                              int count, int iterations) {
        long checksum = 0;
        for (int i = 0; i < iterations; i++) {
            int index = i & (count - 1);
            if (mode == Mode.NATIVE_OWNED) {
                nativeValues.set(index, nativeValues.get(index) ^ (i + 1));
                checksum += kernel.invoke(nativeValues);
            } else {
                values[index] ^= i + 1;
                checksum += switch (mode) {
                    case JVM -> NativeKernels.sum(values);
                    case COPY_EACH -> kernel.invoke(values);
                    case REUSE_COPY -> {
                        nativeValues.copyFrom(values);
                        yield kernel.invoke(nativeValues);
                    }
                    case NATIVE_OWNED -> throw new AssertionError(mode);
                };
            }
        }
        return checksum;
    }

    public static void main(String[] args) {
        var mode = Mode.valueOf(args[1]);
        int count = 16_384;
        int iterations = 10_000;
        boolean nativeMode = mode != Mode.JVM;
        boolean reuse = mode == Mode.REUSE_COPY || mode == Mode.NATIVE_OWNED;
        long start = System.nanoTime();
        try (var kernel = nativeMode ? new NativeIntKernel(Path.of(args[0]), "sum") : null;
             var nativeValues = reuse ? new OwnedInts(count) : null) {
            int[] values = mode == Mode.NATIVE_OWNED ? null : new int[count];
            int state = 0x12345678;
            for (int i = 0; i < count; i++) {
                state ^= state << 13;
                state ^= state >>> 17;
                state ^= state << 5;
                if (mode == Mode.NATIVE_OWNED) nativeValues.set(i, state);
                else values[i] = state;
            }
            System.out.printf(Locale.ROOT, "setup_ms=%.3f%n", (System.nanoTime() - start) / 1e6);
            for (int i = 0; i < 5; i++) batch(mode, kernel, values, nativeValues, count, iterations);
            for (int sample = 0; sample < 7; sample++) {
                start = System.nanoTime();
                long checksum = batch(mode, kernel, values, nativeValues, count, iterations);
                double ns = (double) (System.nanoTime() - start) / ((long) iterations * count);
                System.out.printf(Locale.ROOT, "checksum=%d ns/element=%.3f%n", checksum, ns);
            }
            start = System.nanoTime();
        }
        System.out.printf(Locale.ROOT, "cleanup_ms=%.3f%n", (System.nanoTime() - start) / 1e6);
    }
}
