package demo.bench;

import dev.rjc.runtime.NativeObject;
import dev.rjc.runtime.bridge.SharedArray;

/** The same step as a method of a native object, which keeps its settings in native memory, and as a static method. */
public final class Stepper implements NativeObject {
    private float speed;
    private long calls;

    public Stepper(float speed) {
        this.speed = speed;
        calls = 0;
    }

    public void step(SharedArray<Particle> particles) {
        for (int index = 0; index < particles.length(); index++) {
            Particle p = particles.get(index);
            particles.set(index, new Particle(p.x() + speed, p.y() * 0.5f, p.z(), p.id()));
        }
        calls++;
    }

    public static void stepStatic(SharedArray<Particle> particles, float speed) {
        for (int index = 0; index < particles.length(); index++) {
            Particle p = particles.get(index);
            particles.set(index, new Particle(p.x() + speed, p.y() * 0.5f, p.z(), p.id()));
        }
    }
}
