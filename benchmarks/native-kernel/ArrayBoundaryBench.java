import dev.rjc.runtime.bridge.NativeIntKernel;
import dev.rjc.runtime.bridge.NativeIntKernel.OwnedInts;
import java.nio.file.Path;
import java.util.Locale;

public final class ArrayBoundaryBench {
    private enum Mode { JVM, COPY_EACH, BULK_EACH, REUSE_ELEMENTS, REUSE_COPY, NATIVE_OWNED }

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
                    case BULK_EACH -> kernel.invokeBulk(values);
                    case REUSE_ELEMENTS -> {
                        nativeValues.copyElementsFrom(values);
                        yield kernel.invoke(nativeValues);
                    }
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

    private record ScratchTimings(long checksum, long allocation, long copy, long invoke, long cleanup) {}

    private static ScratchTimings profileScratch(Mode mode, NativeIntKernel kernel, int[] values, int iterations) {
        long allocation = 0, copy = 0, invoke = 0, cleanup = 0;
        long checksum = 0;
        for (int i = 0; i < iterations; i++) {
            values[i & (values.length - 1)] ^= i + 1;
            long start = System.nanoTime();
            long afterAllocate;
            long afterCopy;
            long afterCall;
            try (var scratch = new OwnedInts(values.length)) {
                afterAllocate = System.nanoTime();
                if (mode == Mode.BULK_EACH) scratch.copyFrom(values);
                else scratch.copyElementsFrom(values);
                afterCopy = System.nanoTime();
                checksum += kernel.invoke(scratch);
                afterCall = System.nanoTime();
            }
            allocation += afterAllocate - start;
            copy += afterCopy - afterAllocate;
            invoke += afterCall - afterCopy;
            cleanup += System.nanoTime() - afterCall;
        }
        return new ScratchTimings(checksum, allocation, copy, invoke, cleanup);
    }

    public static void main(String[] args) {
        var mode = Mode.valueOf(args[1]);
        int count = args.length > 2 ? Integer.parseInt(args[2]) : 16_384;
        if (count <= 0 || Integer.bitCount(count) != 1) throw new IllegalArgumentException("expected a power-of-two size");
        int iterations = 10_000;
        boolean nativeMode = mode != Mode.JVM;
        boolean reuse = mode == Mode.REUSE_COPY || mode == Mode.REUSE_ELEMENTS || mode == Mode.NATIVE_OWNED;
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
            if (args.length > 3 && args[3].equals("phases") && (mode == Mode.COPY_EACH || mode == Mode.BULK_EACH)) {
                for (int i = 0; i < 5; i++) profileScratch(mode, kernel, values, iterations);
                var profile = profileScratch(mode, kernel, values, iterations);
                System.out.printf(Locale.ROOT,
                        "profile_checksum=%d zeroed_alloc_ns/op=%.1f copy_ns/op=%.1f invoke_ns/op=%.1f cleanup_ns/op=%.1f%n",
                        profile.checksum(), (double) profile.allocation() / iterations, (double) profile.copy() / iterations,
                        (double) profile.invoke() / iterations, (double) profile.cleanup() / iterations);
            }
            start = System.nanoTime();
        }
        System.out.printf(Locale.ROOT, "cleanup_ms=%.3f%n", (System.nanoTime() - start) / 1e6);
    }
}
