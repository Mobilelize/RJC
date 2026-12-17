package demo.bench;

import dev.rjc.runtime.bridge.SharedArray;

/** Times one case per process: {@code <name>}, in native code and in Java over a double[]. */
public final class MathKernelsApp {
    private MathKernelsApp() {}

    private interface Work {
        void run();
    }

    private static double time(int count, Work work) {
        double best = Double.MAX_VALUE;
        for (int round = 0; round < 25; round++) {
            long start = System.nanoTime();
            for (int call = 0; call < 300; call++) work.run();
            if (round > 6) best = Math.min(best, (System.nanoTime() - start) / 300.0 / count);
        }
        return best;
    }

    private static void sqrtAbs(double[] values, double[] out) {
        for (int i = 0; i < out.length; i++) out[i] = Math.sqrt(Math.abs(values[i]));
    }

    private static void minMax(double[] values, double[] out) {
        for (int i = 0; i < out.length; i++) out[i] = Math.max(0.1, Math.min(0.9, values[i]));
    }

    private static void floor(double[] values, double[] out) {
        for (int i = 0; i < out.length; i++) out[i] = values[i] - Math.floor(values[i]);
    }

    private static void sin(double[] values, double[] out) {
        for (int i = 0; i < out.length; i++) out[i] = Math.sin(values[i]);
    }

    private static void exp(double[] values, double[] out) {
        for (int i = 0; i < out.length; i++) out[i] = Math.exp(values[i]);
    }

    private static void pow(double[] values, double[] out) {
        for (int i = 0; i < out.length; i++) out[i] = Math.pow(values[i], 1.7);
    }

    public static void main(String[] args) {
        int count = 10_000;
        var values = SharedArray.of(double.class, count);
        var out = SharedArray.of(double.class, count);
        var array = new double[count];
        var result = new double[count];
        var random = new java.util.Random(3);
        for (int i = 0; i < count; i++) {
            array[i] = random.nextDouble() * 3;
            values.set(i, array[i]);
        }
        Work[] work = switch (args[0]) {
            case "sqrtAbs" -> new Work[] {() -> MathKernels.sqrtAbs(values, out), () -> sqrtAbs(array, result)};
            case "minMax" -> new Work[] {() -> MathKernels.minMax(values, out), () -> minMax(array, result)};
            case "floor" -> new Work[] {() -> MathKernels.floor(values, out), () -> floor(array, result)};
            case "sin" -> new Work[] {() -> MathKernels.sin(values, out), () -> sin(array, result)};
            case "exp" -> new Work[] {() -> MathKernels.exp(values, out), () -> exp(array, result)};
            case "pow" -> new Work[] {() -> MathKernels.pow(values, out), () -> pow(array, result)};
            default -> throw new IllegalArgumentException(args[0]);
        };
        System.out.printf("%s native %.3f java %.3f ns/value%n", args[0], time(count, work[0]), time(count, work[1]));
    }
}
