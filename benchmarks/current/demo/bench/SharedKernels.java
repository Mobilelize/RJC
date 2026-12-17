package demo.bench;

import dev.rjc.runtime.bridge.SharedArray;
import dev.rjc.runtime.bridge.SharedView;
import dev.rjc.rust.primitive.slice.SliceMutF32;
import dev.rjc.rust.primitive.slice.SliceMutI32;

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

    /** Every record looks at all records: the part is written, the view is read by all threads. */
    public static void neighbours(SharedView<Particle> all, SharedArray<Particle> part, int start) {
        for (int i = 0; i < part.length(); i++) {
            Particle p = all.get(start + i);
            float pull = 0;
            for (int j = 0; j < all.length(); j++) {
                float away = all.get(j).x() - p.x();
                pull += away / (1 + away * away);
            }
            part.set(i, new Particle(p.x(), pull, p.z(), p.id()));
        }
    }

    public static int touch(SharedView<Particle> all) {
        return all.length();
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
