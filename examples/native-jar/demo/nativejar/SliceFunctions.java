package demo.nativejar;

import dev.rjc.runtime.SharedArray;
import dev.rjc.runtime.SharedView;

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
