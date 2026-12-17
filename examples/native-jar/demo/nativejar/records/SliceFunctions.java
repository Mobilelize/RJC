package demo.nativejar.records;

import dev.rjc.runtime.bridge.SharedArray;
import dev.rjc.runtime.bridge.SharedView;

/** Rust's slice functions on shared arrays: in native code each is the Rust function on the array's memory. */
public final class SliceFunctions {
    private SliceFunctions() {}

    public static void ints(SharedArray<Integer> values, SharedArray<Integer> copy, int shift) {
        values.sortUnstable();
        copy.copyFromSlice(values);
        copy.reverse();
        copy.rotateLeft(shift);
        copy.swap(0, copy.length() - 1);
        values.copyWithin(0, values.length() / 2, values.length() / 4);
    }

    public static void floats(SharedArray<Float> values, SharedArray<Double> wide) {
        values.sortUnstable();
        wide.sortUnstable();
        wide.rotateRight(1);
    }

    public static void others(SharedArray<Long> longs, SharedArray<Character> letters, SharedArray<Boolean> flags,
                              SharedArray<Byte> bytes, SharedArray<Short> shorts) {
        longs.sortUnstable();
        letters.sortUnstable();
        flags.sortUnstable();
        bytes.sortUnstable();
        shorts.sortUnstable();
        shorts.fill((short) -3);
    }

    /** Records: everything but sorting, which needs an order. */
    public static void bodies(SharedArray<Body> bodies, SharedView<Body> before, float speed) {
        bodies.copyFromSlice(before);
        bodies.reverse();
        bodies.swap(0, bodies.length() / 2);
        bodies.rotateLeft(bodies.length() / 3);
    }

    public static void fillBodies(SharedArray<Body> bodies, float speed) {
        bodies.fill(new Body(new Position(1, 2, 3), speed, 7));
    }

    /** Records sorted by a key: stable, so bodies with equal keys keep their order. */
    public static void sortBodies(SharedArray<Body> bodies, int kind, float pivot) {
        if (kind == 0) bodies.sortByKey(Body::speed);
        if (kind == 1) bodies.sortByKey(body -> body.position().x());
        if (kind == 2) bodies.sortByKey(body -> -body.id());
        // Not Math.abs of a NaN speed: Java 8 to 17 keep the NaN's sign there, Java 18+ and Rust
        // clear it (Java promises only NaN), and the float key's total order would show it.
        if (kind == 3) bodies.sortByKey(body -> Math.abs(body.position().x() - pivot));
        if (kind == 4) bodies.sortByKey(body -> body.speed() > pivot);
        if (kind == 5) bodies.sortByKey(body -> (long) body.id() * body.id() % 7);
        if (kind == 6) bodies.sortByKey(body -> (double) body.position().y());
    }

    /** Sorted by a comparison: stable, by several fields, descending, ints too. */
    public static void compareBodies(SharedArray<Body> bodies, SharedArray<Integer> values, int kind) {
        if (kind == 0) bodies.sortBy((a, b) -> Float.compare(a.speed(), b.speed()));
        if (kind == 1) bodies.sortBy((a, b) -> {
            int byX = Float.compare(a.position().x(), b.position().x());
            if (byX != 0) return byX;
            return Integer.compare(b.id(), a.id());
        });
        if (kind == 2) bodies.sortBy((a, b) -> Double.compare(b.position().y(), a.position().y()));
        if (kind == 3) bodies.sortBy((a, b) -> Integer.compare(a.id() % 5, b.id() % 5));
        values.sortBy((a, b) -> Integer.compare(b, a));
    }

    /** A comparison that fails: the array stays as it was. */
    public static void compareFailing(SharedArray<Body> bodies, int divisor) {
        bodies.sortBy((a, b) -> Integer.compare(100 / (a.id() - divisor), 100 / (b.id() - divisor)));
    }

    /** A key that fails: the array stays as it was. */
    public static void sortFailing(SharedArray<Body> bodies, int divisor) {
        bodies.sortByKey(body -> 100 / (body.id() - divisor));
    }

    /** Fails where Rust panics; nothing is changed before. */
    public static void fail(SharedArray<Integer> values, int kind, int at) {
        if (kind == 0) values.swap(at, 0);
        if (kind == 1) values.rotateLeft(at);
        if (kind == 2) values.rotateRight(at);
        if (kind == 3) values.copyWithin(at, values.length(), 0);
        if (kind == 4) values.copyWithin(0, 1, at);
    }

    public static void mismatch(SharedArray<Integer> values, SharedArray<Integer> other) {
        values.copyFromSlice(other);
    }
}
