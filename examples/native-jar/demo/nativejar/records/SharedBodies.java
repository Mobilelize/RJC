package demo.nativejar.records;

import dev.rjc.rust.primitive.slice.SliceF32;
import dev.rjc.runtime.bridge.SharedArray;

/**
 * Native methods that work on memory shared with Java. The bodies stay where they are: a call
 * passes their address, and Java then reads what the method wrote without another call.
 */
public final class SharedBodies {
    private SharedBodies() {}

    /** Moves every body. */
    public static void step(SharedArray<Body> bodies, float time) {
        for (int index = 0; index < bodies.length(); index++) {
            Body body = bodies.get(index);
            bodies.set(index, new Body(moved(body.position(), body.speed() * time), body.speed(), body.id()));
        }
    }

    private static Position moved(Position position, float distance) {
        return new Position(position.x() + distance, position.y() - distance, position.z());
    }

    /** Reads one component of each element. */
    public static double height(SharedArray<Body> bodies) {
        double sum = 0;
        for (int index = 0; index < bodies.length(); index++) sum += bodies.get(index).position().y();
        return sum;
    }

    /** Exchanges two elements; a bad index fails as in a Java array, after what happened before it. */
    public static int swap(SharedArray<Body> bodies, int left, int right) {
        Body first = bodies.get(left);
        bodies.set(left, bodies.get(right));
        bodies.set(right, first);
        return bodies.get(left).id();
    }

    /** Copies between two arrays, through a helper that takes both. */
    public static int copy(SharedArray<Body> from, SharedArray<Body> to, int limit) {
        int count = 0;
        while (count < from.length() && count < limit) {
            transfer(from, to, count);
            count++;
        }
        return count;
    }

    private static void transfer(SharedArray<Body> from, SharedArray<Body> to, int index) {
        to.set(index, from.get(index));
    }

    /** A shared array beside a Java array. */
    public static void speeds(SharedArray<Body> bodies, SliceF32 speeds) {
        for (int index = 0; index < bodies.length(); index++) {
            Body body = bodies.get(index);
            if (index % 2 == 0) {
                body = new Body(body.position(), speeds.index(index), body.id() + 1);
            }
            bodies.set(index, body);
        }
    }

    /** Uses every component type, in both directions. */
    public static long turn(SharedArray<Mixed> values) {
        long sum = 0;
        for (int index = 0; index < values.length(); index++) {
            Mixed value = values.get(index);
            sum = sum * 31 + value.small() + value.letter() + value.half() + value.big() + value.whole() + (value.flag() ? 1 : 0);
            values.set(index, new Mixed((byte) (value.small() + 1), value.wide() / 2, !value.flag(), (char) (value.letter() + 1),
                    (short) -value.half(), value.big() ^ sum, value.real() * 3, value.whole() + index));
        }
        return sum;
    }
}
