package demo.nativejar.pair.physics;

import dev.rjc.runtime.bridge.SharedArray;
import dev.rjc.rust.alloc.string.RustString;
import dev.rjc.rust.primitive.slice.SliceI32;
import dev.rjc.rust.primitive.slice.SliceMutI32;

/** The native code of a library, in a JAR of its own. Its public methods can be called by native code of other JARs. */
public final class Physics {
    private Physics() {}

    public static double fall(double speed, double seconds) {
        return speed + 9.81 * seconds;
    }

    public static int add(int left, int right) {
        return left + right;
    }

    public static double mixed(boolean flag, byte b, short s, char c, int i, long l, float f, double d) {
        return (flag ? 1 : 2) + b + s + c + i + l + f + d;
    }

    public static boolean heavy(long mass) {
        return mass > 1000;
    }

    public static char grade(int points) {
        return (char) ('A' + points);
    }

    /** Fails as Java does: a division by zero, and an index that is not in the array. */
    public static int share(int total, int parts) {
        return total / parts;
    }

    public static int at(SliceI32 values, int index) {
        return values.index(index);
    }

    public static int limited(int value) {
        if (value > 100) throw new IllegalArgumentException("value too big \u00e9");
        return value;
    }

    public static void scale(SliceI32 from, SliceMutI32 to, int factor) {
        for (int index = 0; index < from.len(); index++) to.set(index, from.index(index) * factor);
    }

    public static String name(String of, int number) {
        if (number < 0) throw new IllegalStateException("no name");
        if (number == 0) return "";
        if (number == 1) return of;
        RustString text = new RustString();
        text.pushStr("many ");
        text.pushStr(of);
        return text.asStr();
    }

    public static long total(SharedArray<Integer> values) {
        long sum = 0;
        for (int index = 0; index < values.length(); index++) {
            sum += values.get(index);
            values.set(index, values.get(index) + 1);
        }
        return sum;
    }

    /** Plain arrays of Java: one is read, one written. */
    public static void shift(int[] from, int[] to, int by) {
        for (int i = 0; i < from.length; i++) to[i] = from[i] + by;
    }

    public static int largest(int[] values) {
        int most = values[0];
        for (int value : values) most = Math.max(most, value);
        return most;
    }
}
