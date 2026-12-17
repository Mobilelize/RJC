package demo.bench;

import dev.rjc.runtime.bridge.SharedArray;

/** Times Stepper: ns per call, for an array of the given length: {@code <length>}. */
public final class StepperApp {
    private StepperApp() {}

    private interface Work {
        void run();
    }

    private static double time(Work work) {
        double best = Double.MAX_VALUE;
        for (int round = 0; round < 25; round++) {
            long start = System.nanoTime();
            for (int call = 0; call < 20_000; call++) work.run();
            if (round > 6) best = Math.min(best, (System.nanoTime() - start) / 20_000.0);
        }
        return best;
    }

    public static void main(String[] args) {
        int length = Integer.parseInt(args[0]);
        try (SharedArray<Particle> particles = SharedArray.of(Particle.class, length); Stepper stepper = new Stepper(0.25f)) {
            for (int index = 0; index < length; index++) particles.set(index, new Particle(index, 1, 2, index));
            // Each in turn, so that neither has the JIT to itself.
            double object = Double.MAX_VALUE;
            double statics = Double.MAX_VALUE;
            for (int turn = 0; turn < 3; turn++) {
                statics = Math.min(statics, time(() -> Stepper.stepStatic(particles, 0.25f)));
                object = Math.min(object, time(() -> stepper.step(particles)));
            }
            System.out.printf("length %d object %.1f static %.1f ns/call%n", length, object, statics);
        }
    }
}
