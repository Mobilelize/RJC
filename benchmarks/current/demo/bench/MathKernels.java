package demo.bench;

import dev.rjc.runtime.bridge.SharedArray;

/** One Math function over an array of doubles. */
public final class MathKernels {
    private MathKernels() {}

    public static void sqrtAbs(SharedArray<Double> values, SharedArray<Double> out) {
        for (int i = 0; i < out.length(); i++) out.set(i, Math.sqrt(Math.abs(values.get(i))));
    }

    public static void minMax(SharedArray<Double> values, SharedArray<Double> out) {
        for (int i = 0; i < out.length(); i++) out.set(i, Math.max(0.1, Math.min(0.9, values.get(i))));
    }

    public static void floor(SharedArray<Double> values, SharedArray<Double> out) {
        for (int i = 0; i < out.length(); i++) out.set(i, values.get(i) - Math.floor(values.get(i)));
    }

    public static void sin(SharedArray<Double> values, SharedArray<Double> out) {
        for (int i = 0; i < out.length(); i++) out.set(i, Math.sin(values.get(i)));
    }

    public static void exp(SharedArray<Double> values, SharedArray<Double> out) {
        for (int i = 0; i < out.length(); i++) out.set(i, Math.exp(values.get(i)));
    }

    public static void pow(SharedArray<Double> values, SharedArray<Double> out) {
        for (int i = 0; i < out.length(); i++) out.set(i, Math.pow(values.get(i), 1.7));
    }
}
