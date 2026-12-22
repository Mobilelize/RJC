package demo.bench;

import dev.rjc.rust.primitive.slice.SliceI32;
import dev.rjc.rust.primitive.slice.SliceMutI32;

/**
 * Times the kernels of {@link SameLengthKernels} in turns, with and without {@code @SameLength}, and the same loop in Java:
 * {@code <dot|add> <count>}. ns per element, the best of the rounds after a warm-up. dot also times dotInt, with an int counter.
 */
public final class SameLengthKernelsApp {
    private SameLengthKernelsApp() {}

    private interface Work {
        long run();
    }

    public static void main(String[] args) {
        int count = Integer.parseInt(args[1]);
        var random = new java.util.Random(7);
        int[] a = new int[count], b = new int[count], out = new int[count];
        for (int i = 0; i < count; i++) {
            a[i] = random.nextInt(1000) - 500;
            b[i] = random.nextInt(1000) - 500;
        }
        Work[] work = switch (args[0]) {
            case "dot" -> new Work[] {
                    () -> SameLengthKernels.dot(SliceI32.of(a), SliceI32.of(b)),
                    () -> SameLengthKernels.dotChecked(SliceI32.of(a), SliceI32.of(b)),
                    () -> { long sum = 0; for (int i = 0; i < a.length; i++) sum += (long) a[i] * b[i]; return sum; },
                    () -> SameLengthKernels.dotInt(SliceI32.of(a), SliceI32.of(b))};
            case "add" -> new Work[] {
                    () -> { SameLengthKernels.add(SliceI32.of(a), SliceI32.of(b), SliceMutI32.of(out)); return out[count / 2]; },
                    () -> { SameLengthKernels.addChecked(SliceI32.of(a), SliceI32.of(b), SliceMutI32.of(out)); return out[count / 2]; },
                    () -> { for (int i = 0; i < a.length; i++) out[i] = a[i] + b[i]; return out[count / 2]; },
                    null};
            default -> throw new IllegalArgumentException(args[0]);
        };
        int calls = Math.max(1, 20_000_000 / count);
        int forms = work[3] == null ? 3 : 4;
        double[] best = {Double.MAX_VALUE, Double.MAX_VALUE, Double.MAX_VALUE, Double.MAX_VALUE};
        long[] results = new long[4];
        for (int round = 0; round < 30; round++) {
            for (int form = 0; form < forms; form++) {
                long start = System.nanoTime();
                long result = 0;
                for (int call = 0; call < calls; call++) result += work[form].run();
                double time = (System.nanoTime() - start) / (double) calls / count;
                if (round >= 10) best[form] = Math.min(best[form], time);
                results[form] = result;
            }
        }
        if (results[0] != results[1] || results[1] != results[2] || forms == 4 && results[3] != results[0]) {
            throw new AssertionError("the forms disagree");
        }
        System.out.printf("%s %d: @SameLength %.3f checked %.3f java %.3f%s ns/element%n", args[0], count, best[0], best[1], best[2],
                forms == 4 ? String.format(" @SameLength-int %.3f", best[3]) : "");
    }
}
