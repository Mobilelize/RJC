package demo.nativejar.records;

import dev.rjc.runtime.bridge.SharedArray;
import dev.rjc.runtime.bridge.SharedColumns;

/** The same source as for a shared array of records, over memory that keeps each field in a column. */
public final class ColumnBodies {
    private ColumnBodies() {}

    /** Reads whole elements and replaces them; most fields stay as they are. */
    public static void step(SharedColumns<Body> bodies, float time) {
        for (int index = 0; index < bodies.length(); index++) {
            Body body = bodies.get(index);
            Position at = body.position();
            bodies.set(index, new Body(new Position(at.x() + body.speed() * time, at.y() - time, at.z()), body.speed(), body.id()));
        }
    }

    /** One field of each element, a nested one. */
    public static double height(SharedColumns<Body> bodies) {
        double sum = 0;
        for (int index = 0; index < bodies.length(); index++) sum += bodies.get(index).position().y();
        return sum;
    }

    /** A nested record alone, and an index with a call in it. */
    public static float corner(SharedColumns<Body> bodies, int index) {
        Position at = bodies.get(clamp(index, bodies.length())).position();
        return at.x() + at.y() * 2 + at.z() * 3;
    }

    private static int clamp(int index, int length) {
        return Math.max(0, Math.min(index, length - 1));
    }

    /** One element, in a method of one expression. */
    public static int id(SharedColumns<Body> bodies, int index) {
        return bodies.get(index).id();
    }

    /** A bad index fails as in a Java array, after what happened before it, and changes no field of the element. */
    public static int swap(SharedColumns<Body> bodies, int left, int right) {
        Body first = bodies.get(left);
        bodies.set(left, bodies.get(right));
        bodies.set(right, first);
        return bodies.get(left).id();
    }

    /** The value is made before the index is checked. */
    public static void replace(SharedColumns<Body> bodies, int index, int divisor) {
        bodies.set(index, new Body(new Position(1, 2, 3), 4, 12 / divisor));
    }

    /** From rows to columns, through a helper that takes both. */
    public static int copy(SharedArray<Body> from, SharedColumns<Body> to) {
        int count = 0;
        while (count < from.length() && count < to.length()) {
            transfer(from, to, count);
            count++;
        }
        return count;
    }

    private static void transfer(SharedArray<Body> from, SharedColumns<Body> to, int index) {
        to.set(index, from.get(index));
    }

    /** Two columns of the same record in one call. */
    public static int both(SharedColumns<Body> from, SharedColumns<Body> to) {
        int count = Math.min(from.length(), to.length());
        for (int index = 0; index < count; index++) to.set(index, from.get(index));
        return count;
    }

    /** Columns inside a record, and a second name for them. */
    public static int mark(ColumnWorld world) {
        SharedColumns<Body> bodies = world.bodies();
        int marked = 0;
        for (int index = 0; index < world.bodies().length(); index++) {
            if (bodies.get(index).position().x() > world.time()) {
                world.hits().set(index, world.hits().get(index) + bodies.get(index).id());
                marked++;
            }
        }
        return marked;
    }

    /** Uses every component type, in both directions. */
    public static long turn(SharedColumns<Mixed> values) {
        long sum = 0;
        for (int index = 0; index < values.length(); index++) {
            Mixed value = values.get(index);
            sum = sum * 31 + value.small() + value.letter() + value.half() + value.big() + value.whole() + (value.flag() ? 1 : 0);
            values.set(index, new Mixed((byte) (value.small() + 1), value.wide() / 2, !value.flag(), (char) (value.letter() + 1),
                    (short) -value.half(), value.big() ^ sum, value.real() * 3, value.whole() + index));
        }
        return sum;
    }

    /** Work for one part: start is the index of its first element in the whole. */
    public static void number(SharedColumns<Body> part, int start) {
        for (int index = 0; index < part.length(); index++) {
            Body body = part.get(index);
            part.set(index, new Body(body.position(), body.speed(), body.id() * 10 + start + index));
        }
    }
}
