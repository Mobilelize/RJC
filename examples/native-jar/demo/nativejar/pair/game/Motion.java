package demo.nativejar.pair.game;

import demo.nativejar.pair.physics.Physics;
import dev.rjc.runtime.bridge.SharedArray;
import dev.rjc.rust.primitive.slice.SliceI32;
import dev.rjc.rust.primitive.slice.SliceMutI32;

/** The native code of a program. It calls the native code of the other JAR directly, without Java between them. */
public final class Motion {
    private Motion() {}

    public static double speed(int steps) {
        double speed = 0;
        for (int step = 0; step < steps; step++) speed = Physics.fall(speed, 0.05);
        return speed;
    }

    public static double mixed(boolean flag, byte b, short s, char c, int i, long l, float f, double d) {
        return Physics.mixed(flag, b, s, c, i, l, f, d) + Physics.add(i, 1);
    }

    public static int grades(long mass, int points) {
        return Physics.heavy(mass) ? Physics.grade(points) : -Physics.grade(points);
    }

    public static int failing(int kind, SliceI32 values) {
        if (kind == 0) return Physics.share(7, 0);
        if (kind == 1) return Physics.at(values, 1000);
        if (kind == 2) return Physics.limited(101);
        if (kind == 3) return Physics.name("x", -1).length();
        return Physics.share(7, 2) + Physics.at(values, 1) + Physics.limited(5);
    }

    public static int arrays(SliceI32 from, SliceMutI32 to) {
        Physics.scale(from, to, 3);
        int sum = 0;
        for (int index = 0; index < to.len(); index++) sum = sum * 31 + to.index(index);
        return sum;
    }

    public static String title(String name, int number) {
        String made = Physics.name(name, number);
        return made.isEmpty() ? "nobody" : made;
    }

    public static long shared(SharedArray<Integer> values) {
        return Physics.total(values) * 1000 + Physics.total(values);
    }

    public static int plain(int[] from, int[] to, int count) {
        Physics.shift(from, to, 5);
        int[] own = new int[count];
        own[count - 1] = 9;
        int[] made = {1, 2, 3};
        Physics.shift(made, own, 100);
        return Physics.largest(to) * 1000 + Physics.largest(own);
    }
}
