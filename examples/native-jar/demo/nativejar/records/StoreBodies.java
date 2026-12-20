package demo.nativejar.records;

import dev.rjc.runtime.bridge.SharedArray;
import dev.rjc.runtime.bridge.SharedColumns;

/** Native loops over the living elements of a shared store, one for each layout. */
public final class StoreBodies {
    private StoreBodies() {}

    public static void stepRows(SharedArray<Body> bodies, float time) {
        for (int index = 0; index < bodies.length(); index++) bodies.set(index, moved(bodies.get(index), time));
    }

    public static void stepColumns(SharedColumns<Body> bodies, float time) {
        for (int index = 0; index < bodies.length(); index++) bodies.set(index, moved(bodies.get(index), time));
    }

    private static Body moved(Body body, float time) {
        Position at = body.position();
        return new Body(new Position(at.x() + body.speed() * time, at.y(), at.z()), body.speed(), body.id());
    }

    /** The row of the body that is farthest, or -1 if there is none. */
    public static int farthest(SharedColumns<Body> bodies) {
        int found = -1;
        float most = Float.NEGATIVE_INFINITY;
        for (int index = 0; index < bodies.length(); index++) {
            if (bodies.get(index).position().x() > most) {
                most = bodies.get(index).position().x();
                found = index;
            }
        }
        return found;
    }
}
