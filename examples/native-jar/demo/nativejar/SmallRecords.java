package demo.nativejar;

import dev.rjc.runtime.NativeObject;
import dev.rjc.runtime.SharedArray;

/** Native methods that return records of at most 64 bits: one long in a register, no memory. */
public final class SmallRecords implements NativeObject {
    private int calls;
    private float last;

    public SmallRecords(float start) {
        calls = 0;
        last = start;
    }

    public static Pair pair(float low, float high) {
        if (low <= high) return new Pair(low, high);
        return new Pair(high, low);
    }

    public static Flags flags(int seed) {
        return new Flags(seed % 2 == 0, (byte) (seed * 37), (short) (seed * -1201), (char) (0xffff - seed), seed % 3 == 0);
    }

    public static Inner inner(int seed) {
        return new Inner(new Tiny((short) -seed, seed > 2), seed * -1_000_003);
    }

    public static Wide wide(long value) {
        return new Wide(value * 3 - 1);
    }

    public static Real real(double value) {
        return new Real(-value);
    }

    /** Fails as in Java: a division by zero. */
    public static Pair divided(int x, int by) {
        return new Pair(x / by, by);
    }

    /** The smallest and largest element of a shared array. */
    public static Pair range(SharedArray<Float> values) {
        float low = Float.POSITIVE_INFINITY;
        float high = Float.NEGATIVE_INFINITY;
        for (int index = 0; index < values.length(); index++) {
            low = Math.min(low, values.get(index));
            high = Math.max(high, values.get(index));
        }
        return new Pair(low, high);
    }

    /** A method of an object returns a small record. */
    public Pair step(float by) {
        calls++;
        float before = last;
        last = last + by;
        return new Pair(before, last);
    }

    /** A small record from another native method, inside native code. */
    public Inner counted() {
        Inner made = inner(calls);
        return new Inner(made.tiny(), made.id() + calls);
    }
}
