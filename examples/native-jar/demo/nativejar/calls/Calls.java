package demo.nativejar.calls;

import dev.rjc.runtime.bridge.SharedArray;
import dev.rjc.runtime.Jvm;
import dev.rjc.rust.primitive.slice.SliceI32;
import dev.rjc.rust.primitive.slice.SliceMutI32;

/** Native methods that call Java: every method of {@link Game}, and one of this class that is marked {@code @Jvm}. */
public final class Calls {
    private Calls() {}

    /** Each primitive goes to Java and comes back changed. */
    public static double primitives(boolean flag, byte b, short s, char c, int i, long l, float f, double d) {
        double sum = Game.flag(flag) ? 1 : 2;
        sum += Game.small(b);
        sum += Game.half(s);
        sum += Game.letter(c);
        sum += Game.number(i);
        sum += Game.big(l);
        sum += Game.single(f);
        return Game.all(flag, b, s, c, i, l, f, d) + sum;
    }

    /** A text goes to Java, another one comes back and is used here. */
    public static String greeting(String name, int times) {
        String title = Game.title(name, times);
        Game.say(title);
        return title.isEmpty() ? "nobody" : title;
    }

    /** Many calls in one: each result is used at once. */
    public static long sum(int count) {
        long sum = 0;
        for (int index = 0; index < count; index++) {
            sum = sum * 31 + Game.number(index);
            if (index % 1000 == 0) sum += Game.title("n", index).length();
        }
        return sum;
    }

    /** What Java throws ends this method, and nothing after the call runs. */
    public static int guarded(int kind) {
        Game.mark(kind);
        int value = Game.fails(kind);
        Game.mark(-kind);
        return value;
    }

    /** Java that native code called calls native code again, and so on. */
    public static int down(int depth) {
        return depth == 0 ? 0 : 1 + up(depth);
    }

    @Jvm
    static int up(int depth) {
        return depth > 0 ? down(depth - 1) : 0;
    }

    /** No end: Java's StackOverflowError arrives as in Java. */
    public static int forever(int depth) {
        return Game.deeper(depth) + 1;
    }

    /** Two arrays are in use here while Java runs a native method that uses others, of the same thread. */
    public static int arrays(SliceI32 from, SliceMutI32 to) {
        int sum = 0;
        for (int index = 0; index < from.len(); index++) {
            to.set(index, Game.inner(from.index(index)));
            sum += from.index(index) * 100 + to.index(index);
        }
        return sum;
    }

    public static int add(SliceI32 values, SliceMutI32 sums) {
        int sum = 0;
        for (int index = 0; index < values.len(); index++) {
            sum += values.index(index);
            sums.set(index, sum);
        }
        return sum;
    }

    /** A record of more than two words comes back through memory of the thread, which the inner call needs too. */
    public static Place place(int depth, double x, double y) {
        double moved = depth == 0 ? x : Game.moved(depth, x, y);
        return new Place(moved, y + depth, depth);
    }

    /** Native code works on the shared array while Java runs. */
    public static long shared(SharedArray<Integer> values) {
        long sum = 0;
        for (int index = 0; index < values.length(); index++) {
            values.set(index, Game.number(values.get(index)));
            sum += values.get(index);
        }
        return sum;
    }
}
