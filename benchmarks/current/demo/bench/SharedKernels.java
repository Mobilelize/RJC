package demo.bench;

import dev.rjc.runtime.SharedArray;
import dev.rjc.rust.primitive.SliceMutF32;
import dev.rjc.rust.primitive.SliceMutI32;

/** One step over records of four floats' size: in shared memory, and over a Java array that the boundary lends or copies. */
public final class SharedKernels {
    private SharedKernels() {}

    public static void step(SharedArray<Particle> particles, float time) {
        for (int i = 0; i < particles.length(); i++) {
            Particle p = particles.get(i);
            particles.set(i, new Particle(p.x() + p.y() * time, p.y(), p.z(), p.id()));
        }
    }

    /** More arithmetic for each record, so that the memory is not the limit. */
    public static void heavy(SharedArray<Particle> particles, float time) {
        for (int i = 0; i < particles.length(); i++) {
            Particle p = particles.get(i);
            float x = p.x();
            float y = p.y();
            for (int round = 0; round < 32; round++) {
                float next = x + y * time;
                y = y - x * time;
                x = next;
            }
            particles.set(i, new Particle(x, y, p.z(), p.id()));
        }
    }

    public static float sum(SharedArray<Particle> particles) {
        float sum = 0;
        for (int i = 0; i < particles.length(); i++) sum += particles.get(i).x();
        return sum;
    }

    public static void numbers(SharedArray<Integer> values) {
        for (int i = 0; i < values.length(); i++) values.set(i, values.get(i) * 31 + 1);
    }

    public static void numbersSlice(SliceMutI32 values) {
        for (long i = 0; i < values.len(); i++) values.set(i, values.index(i) * 31 + 1);
    }

    public static void stepSlice(SliceMutF32 values, float time) {
        for (long i = 0; i < values.len(); i += 4) values.set(i, values.index(i) + values.index(i + 1) * time);
    }
}
