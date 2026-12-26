package demo.nativejar.calls;

import dev.rjc.runtime.Jvm;
import dev.rjc.runtime.bridge.SharedArray;
import dev.rjc.rust.primitive.slice.SliceI32;
import dev.rjc.rust.primitive.slice.SliceMutI32;
import java.io.IOException;

/** The Java side: ordinary objects that native code cannot hold. */
@Jvm
final class Game {
    static final StringBuilder SAID = new StringBuilder();
    static Counter counter;
    static SharedArray<Integer> numbers;
    static int misuse;

    private Game() {}

    static boolean flag(boolean value) { return !value; }
    static byte small(byte value) { return (byte) (value + 1); }
    static short half(short value) { return (short) (value + 1); }
    static char letter(char value) { return (char) (value + 1); }
    static float single(float value) { return value / 3; }
    static long big(long value) { return value ^ 1; }

    static int number(int value) {
        if (numbers != null) use(numbers);
        return value * 3 + 1;
    }

    static double all(boolean flag, byte b, short s, char c, int i, long l, float f, double d) {
        return (flag ? 0.5 : 0.25) + b + s + c + i + l + f + d;
    }

    static String title(String name, int times) {
        StringBuilder title = new StringBuilder();
        for (int index = 0; index < times % 5; index++) title.append(name).append(index);
        return title.toString();
    }

    static void say(String text) { SAID.append(text).append(';'); }
    static void mark(int kind) { SAID.append(kind).append(';'); }

    static int fails(int kind) {
        switch (kind) {
            case 0: return 5;
            case 1: throw new IllegalStateException("no such place \u00e9\ud83d\ude00", new RuntimeException("the cause"));
            case 2: throw Game.<RuntimeException>any(new IOException("a checked one"));
            case 3: return Integer.parseInt("x" + title(null, 1));
            case 4: throw new AssertionError(4);
            default: return title("abc", 1).charAt(kind);
        }
    }

    @SuppressWarnings("unchecked")
    private static <E extends Throwable> E any(Throwable thrown) throws E { throw (E) thrown; }

    static int deeper(int depth) { return Calls.forever(depth + 1); }

    static int inner(int value) {
        int[] values = {value, value, value};
        int[] sums = new int[3];
        int sum = Calls.add(SliceI32.of(values), SliceMutI32.of(sums));
        return sum + sums[0] + sums[2];
    }

    static double moved(int depth, double x, double y) {
        Place inner = Calls.place(depth - 1, x + 1, y * 2);
        return inner.x() + inner.y() / 8;
    }

    static long counted(long total) {
        try (Counter other = new Counter(2)) {
            if (counter != null) use(counter);
            return total + other.total();
        }
    }

    private static void use(Counter counter) {
        if (misuse == 1) counter.total();
        if (misuse == 2) counter.close();
        if (misuse == 3) counter.add(1);
    }

    private static void use(SharedArray<Integer> numbers) {
        if (misuse == 4) numbers.get(0);
        if (misuse == 5) numbers.set(0, 1);
        if (misuse == 6) numbers.close();
        if (misuse == 7) Calls.shared(numbers);
        if (misuse == 8) numbers.view();
    }
}
