package demo.nativejar.records;

import dev.rjc.runtime.NativeObject;
import dev.rjc.runtime.bridge.SharedArray;
import dev.rjc.runtime.bridge.SharedView;

/**
 * A native object that works on shared arrays: its fields are a Rust struct that stays in native
 * memory, and each call borrows the arrays that JVM code passes, without copying them.
 */
public final class Simulation implements NativeObject {
    private float gravity;
    private long steps;
    private int bounces;

    public Simulation(float gravity) {
        this.gravity = gravity;
        steps = 0;
        bounces = 0;
    }

    /** Moves every body; a body that falls below the floor bounces. Returns how many bounced. */
    public int step(SharedArray<Body> bodies, float time) {
        int bounced = 0;
        for (int index = 0; index < bodies.length(); index++) {
            Body body = bodies.get(index);
            Position at = body.position();
            float y = at.y() - gravity * time * body.speed();
            if (y < 0) {
                y = Math.abs(y);
                bounced++;
            }
            bodies.set(index, new Body(new Position(at.x() + time, y, Math.max(at.z(), y)), body.speed(), body.id()));
        }
        steps++;
        bounces += bounced;
        return bounced;
    }

    /** Reads a view; many threads may read it at once. */
    public float heaviest(SharedView<Float> masses) {
        float most = 0;
        for (int index = 0; index < masses.length(); index++) most = Math.max(most, masses.get(index) * gravity);
        return most;
    }

    /** A whole record of shared arrays, as a static method takes it. */
    public int stepWorld(World world) {
        SharedArray<Integer> hits = world.hits();
        for (int index = 0; index < hits.length(); index++) hits.set(index, hits.get(index) + world.tick());
        return step(world.bodies(), world.settings().time());
    }

    /** Another native object and a shared array in one call; its fields are read as in Java. */
    public long merge(Simulation other, SharedArray<Integer> into) {
        for (int index = 0; index < into.length(); index++) into.set(index, (int) (steps * 10 + other.steps));
        bounces += other.bounces;
        return bounces;
    }

    /** Writes outside the array: the call fails as in Java, and the object and the array stay usable. */
    public void mark(SharedArray<Integer> into, int index) {
        into.set(index, bounces);
        steps++;
    }

    public long summary() {
        return steps * 1000 + bounces;
    }
}
