package demo.nativejar.records;

import dev.rjc.runtime.NativeObject;
import dev.rjc.runtime.bridge.SharedArray;

/** Native methods that return records, like a Rust function that returns a struct. */
public final class RecordResults implements NativeObject {
    private Position total;
    private int count;

    public RecordResults(float start) {
        total = new Position(start, start, start);
        count = 0;
    }

    /** The centre of all bodies: a record made in native code from a shared array. */
    public static Position centre(SharedArray<Body> bodies) {
        float x = 0;
        float y = 0;
        float z = 0;
        for (int index = 0; index < bodies.length(); index++) {
            Position at = bodies.get(index).position();
            x += at.x();
            y += at.y();
            z += at.z();
        }
        int count = Math.max(1, bodies.length());
        return new Position(x / count, y / count, z / count);
    }

    /** Every primitive type in one record. */
    public static Mixed mixed(int seed, boolean flag) {
        return new Mixed((byte) (seed * 7), seed / 3.0, flag != (seed % 2 == 0), (char) ('a' + seed % 26), (short) (seed * -301),
                (long) seed * 1_000_000_007L, seed * 0.5f - 1, -seed);
    }

    /** A record of records. */
    public static Settings settings(float time, boolean bounce) {
        return new Settings(time * 2, new Position(time, -time, Float.NaN), !bounce);
    }

    /** Fails as in Java: the division by zero and the index out of bounds. */
    public static Position divided(int x, int by, SharedArray<Integer> values) {
        return new Position(x / by, values.get(by), 0);
    }

    /** A method of an object returns a record and keeps one in its fields. */
    public Position add(Body body) {
        Position at = body.position();
        total = new Position(total.x() + at.x(), total.y() + at.y(), total.z() + at.z() * body.speed());
        count++;
        return total;
    }

    /** A record from a method of the same object, called in native code. */
    public Body summary(int id) {
        Position average = average();
        return new Body(average, count, id);
    }

    public Position average() {
        int divisor = Math.max(1, count);
        return new Position(total.x() / divisor, total.y() / divisor, total.z() / divisor);
    }
}
