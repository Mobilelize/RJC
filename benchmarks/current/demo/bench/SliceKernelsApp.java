package demo.bench;

import dev.rjc.runtime.SharedArray;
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
            Particle[] particles = new Particle[length];
            for (int index = 0; index < length; index++) particles[index] = new Particle(floats[index], index, 0, index);
            Particle[] plainParticles = new Particle[length];
            try (SharedArray<Particle> sharedParticles = SharedArray.of(Particle.class, length)) {
                Work restoreParticles = () -> { for (int i = 0; i < length; i++) sharedParticles.set(i, particles[i]); };
                java.util.Comparator<Particle> byX = java.util.Comparator.comparingDouble(Particle::x);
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
