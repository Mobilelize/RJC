package demo.nativejar.records;

import dev.rjc.runtime.NativeObject;
import dev.rjc.runtime.bridge.SharedArray;

/** condition ? record : record in native code: Rust's if, which runs the chosen arm only. */
public final class RecordChoices implements NativeObject {
    private Position held;
    private int changes;

    public RecordChoices(float start) {
        held = new Position(start, start, start);
        changes = 0;
    }

    /** A local chosen from two elements, then a result whose other arm would divide by zero. */
    public static Position closer(SharedArray<Body> bodies, int a, int b, int by) {
        Position first = bodies.get(a).position();
        Position second = bodies.get(b).position();
        Position chosen = first.x() * first.x() <= second.x() * second.x() ? first : second;
        return by == 0 ? chosen : new Position(chosen.x(), chosen.y(), 10 / by);
    }

    /** A choice inside a constructor, one arm a native call. */
    public static Settings settle(float time, boolean bounce) {
        return new Settings(time, bounce ? new Position(1, 2, 3) : centre(time), !bounce);
    }

    public static Position centre(float time) {
        return new Position(time, time * 2, time * 3);
    }

    /** The condition itself may fail: a division by zero there throws. */
    public static Position divided(int x, int by) {
        return 10 / by > x ? new Position(x, by, 0) : new Position(by, x, 1);
    }

    /** Nested choices. */
    public static Position quadrant(float x, float y) {
        return x >= 0 ? (y >= 0 ? new Position(1, 1, 0) : new Position(1, -1, 0)) : (y >= 0 ? new Position(-1, 1, 0) : new Position(-1, -1, 0));
    }

    /** A choice stored into a shared array. */
    public static void reset(SharedArray<Body> bodies, float below) {
        for (int index = 0; index < bodies.length(); index++) {
            Body body = bodies.get(index);
            bodies.set(index, body.speed() < below ? new Body(new Position(0, 0, 0), 0, body.id()) : body);
        }
    }

    /** A small record (one long): a choice of pairs. */
    public static Pair ordered(float a, float b) {
        return a <= b ? new Pair(a, b) : new Pair(b, a);
    }

    /** A field chosen in a method of the object. */
    public Position clamp(float limit) {
        held = held.x() > limit ? new Position(limit, held.y(), held.z()) : new Position(held.x() + 1, held.y(), held.z());
        changes++;
        return changes % 2 == 0 ? held : new Position(held.z(), held.y(), held.x());
    }
}
