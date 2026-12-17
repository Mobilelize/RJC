package demo.bench;

import dev.rjc.runtime.bridge.SharedArray;
import java.util.Arrays;
import java.util.Random;

/** Times SliceKernels against java.util.Arrays on a plain array: {@code <length>}, ns per element. */
public final class SliceKernelsApp {
    private SliceKernelsApp() {}

    private interface Work {
        void run();
    }

    /** Each round first restores the input (not timed for the sorts: restore is timed alone and subtracted). */
    private static double time(int length, Work prepare, Work work) {
        double best = Double.MAX_VALUE;
        for (int round = 0; round < 30; round++) {
            prepare.run();
            long start = System.nanoTime();
            work.run();
            if (round > 8) best = Math.min(best, (System.nanoTime() - start) / (double) length);
        }
        return best;
    }

    public static void main(String[] args) {
        int length = Integer.parseInt(args[0]);
        Random random = new Random(5);
        int[] ints = new int[length];
        float[] floats = new float[length];
        for (int index = 0; index < length; index++) {
            ints[index] = random.nextInt();
            floats[index] = random.nextFloat() * 1000 - 500;
        }
        int[] plainInts = new int[length];
        float[] plainFloats = new float[length];
        try (SharedArray<Integer> sharedInts = SharedArray.of(int.class, length); SharedArray<Float> sharedFloats = SharedArray.of(float.class, length)) {
            Work restoreInts = () -> { for (int i = 0; i < length; i++) sharedInts.set(i, ints[i]); };
            Work restoreFloats = () -> { for (int i = 0; i < length; i++) sharedFloats.set(i, floats[i]); };
            Work nothing = () -> { };
            int[] sorted = ints.clone();
            Arrays.sort(sorted);
            int[] targets = new int[length];
            for (int index = 0; index < length; index++) targets[index] = random.nextInt();
            try (SharedArray<Integer> sharedSorted = SharedArray.of(int.class, length); SharedArray<Integer> sharedTargets = SharedArray.of(int.class, length)) {
                for (int index = 0; index < length; index++) {
                    sharedSorted.set(index, sorted[index]);
                    sharedTargets.set(index, targets[index]);
                }
                try (dev.rjc.runtime.bridge.SharedView<Integer> values = sharedSorted.view(); dev.rjc.runtime.bridge.SharedView<Integer> wanted = sharedTargets.view()) {
                    long[] check = new long[2];
                    for (int turn = 0; turn < 2; turn++) {
                        System.out.printf("length %d binary search per target native %.2f java %.2f | contains (absent) native %.3f java %.3f ns/element%n", length,
                                time(length, () -> { }, () -> check[0] = SliceKernels.searchMany(values, wanted)),
                                time(length, () -> { }, () -> {
                                    // Arrays.binarySearch gives another index among equal elements; the values are random ints, so ties are rare.
                                    long sum = 0;
                                    for (int index = 0; index < length; index++) sum = sum * 31 + Arrays.binarySearch(sorted, targets[index]);
                                    check[1] = sum;
                                }),
                                time(length, () -> { }, () -> check[0] = SliceKernels.contains(values, 3) ? 1 : 0),
                                time(length, () -> { }, () -> {
                                    boolean found = false;
                                    for (int value : sorted) if (value == 3) { found = true; break; }
                                    check[1] = found ? 1 : 0;
                                }));
                    }
                }
            }
            Particle[] particles = new Particle[length];
            for (int index = 0; index < length; index++) particles[index] = new Particle(floats[index], index, 0, index);
            Particle[] plainParticles = new Particle[length];
            try (SharedArray<Particle> sharedParticles = SharedArray.of(Particle.class, length)) {
                Work restoreParticles = () -> { for (int i = 0; i < length; i++) sharedParticles.set(i, particles[i]); };
                java.util.Comparator<Particle> byX = java.util.Comparator.comparingDouble(Particle::x);
                Particle[] sortedParticles = particles.clone();
                Arrays.sort(sortedParticles, byX);
                Particle[] probes = new Particle[length];
                float[] xs = new float[length];
                try (SharedArray<Particle> sharedSorted = SharedArray.of(Particle.class, length); SharedArray<Float> sharedXs = SharedArray.of(float.class, length)) {
                    for (int index = 0; index < length; index++) {
                        sharedSorted.set(index, sortedParticles[index]);
                        // Half the targets are in the array.
                        xs[index] = index % 2 == 0 ? sortedParticles[random.nextInt(length)].x() : random.nextFloat() * 1000 - 500;
                        probes[index] = new Particle(xs[index], 0, 0, 0);
                        sharedXs.set(index, xs[index]);
                    }
                    try (dev.rjc.runtime.bridge.SharedView<Particle> values = sharedSorted.view(); dev.rjc.runtime.bridge.SharedView<Float> wanted = sharedXs.view()) {
                        long[] check = new long[2];
                        for (int turn = 0; turn < 2; turn++) {
                            System.out.printf("length %d search records by a float field native %.2f java %.2f ns/search%n", length,
                                    time(length, () -> { }, () -> check[0] = SliceKernels.searchParticles(values, wanted)),
                                    time(length, () -> { }, () -> {
                                        long sum = 0;
                                        for (int index = 0; index < length; index++) sum = sum * 31 + Arrays.binarySearch(sortedParticles, probes[index], byX);
                                        check[1] = sum;
                                    }));
                        }
                    }
                }
                for (int turn = 0; turn < 2; turn++) {
                    System.out.printf("length %d sort records by a float field native %.2f java %.2f | by a comparison native %.2f java %.2f ns/element%n", length,
                            time(length, restoreParticles, () -> SliceKernels.sortParticles(sharedParticles)),
                            time(length, () -> System.arraycopy(particles, 0, plainParticles, 0, length), () -> Arrays.sort(plainParticles, byX)),
                            time(length, restoreParticles, () -> SliceKernels.compareParticles(sharedParticles)),
                            time(length, () -> System.arraycopy(particles, 0, plainParticles, 0, length),
                                    () -> Arrays.sort(plainParticles, (a, b) -> Float.compare(a.x(), b.x()))));
                }
            }
            for (int turn = 0; turn < 2; turn++) {
                System.out.printf("length %d sort int native %.2f java %.2f | sort float native %.2f java %.2f | fill native %.3f java %.3f | reverse native %.3f ns/element%n",
                        length,
                        time(length, restoreInts, () -> SliceKernels.sortInts(sharedInts)),
                        time(length, () -> System.arraycopy(ints, 0, plainInts, 0, length), () -> Arrays.sort(plainInts)),
                        time(length, restoreFloats, () -> SliceKernels.sortFloats(sharedFloats)),
                        time(length, () -> System.arraycopy(floats, 0, plainFloats, 0, length), () -> Arrays.sort(plainFloats)),
                        time(length, nothing, () -> SliceKernels.fill(sharedInts, 7)),
                        time(length, nothing, () -> Arrays.fill(plainInts, 7)),
                        time(length, nothing, () -> SliceKernels.reverse(sharedInts)));
            }
        }
    }
}
