package demo.bench;

import dev.rjc.runtime.SharedArray;

/** Rust slice functions on shared arrays. */
public final class SliceKernels {
    private SliceKernels() {}

    public static void sortInts(SharedArray<Integer> values) {
        values.sortUnstable();
    }

    public static void sortFloats(SharedArray<Float> values) {
        values.sortUnstable();
    }

    public static void fill(SharedArray<Integer> values, int value) {
        values.fill(value);
    }

    public static void sortParticles(SharedArray<Particle> particles) {
        particles.sortByKey(Particle::x);
    }

    public static void compareParticles(SharedArray<Particle> particles) {
        particles.sortBy((a, b) -> Float.compare(a.x(), b.x()));
    }

    public static void reverse(SharedArray<Integer> values) {
        values.reverse();
    }
}
