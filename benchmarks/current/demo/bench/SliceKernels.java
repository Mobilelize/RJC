package demo.bench;

import dev.rjc.runtime.bridge.SharedArray;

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

    /** Many searches in one call: a hash of the results. */
    public static long searchMany(dev.rjc.runtime.bridge.SharedView<Integer> values, dev.rjc.runtime.bridge.SharedView<Integer> targets) {
        long sum = 0;
        for (int index = 0; index < targets.length(); index++) sum = sum * 31 + values.binarySearch(targets.get(index));
        return sum;
    }

    /** Many searches by a field in one call: a hash of the results. */
    public static long searchParticles(dev.rjc.runtime.bridge.SharedView<Particle> particles, dev.rjc.runtime.bridge.SharedView<Float> targets) {
        long sum = 0;
        for (int index = 0; index < targets.length(); index++) sum = sum * 31 + particles.binarySearchByKey(targets.get(index), Particle::x);
        return sum;
    }

    public static boolean contains(dev.rjc.runtime.bridge.SharedView<Integer> values, int value) {
        return values.contains(value);
    }

    public static void reverse(SharedArray<Integer> values) {
        values.reverse();
    }
}
