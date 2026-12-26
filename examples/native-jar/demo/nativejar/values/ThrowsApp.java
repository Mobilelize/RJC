package demo.nativejar.values;

import dev.rjc.rust.primitive.slice.SliceMutI32;
import java.util.Arrays;

/** Runs {@link Throws} and prints the class and the message of what arrives, each char as a number where it is not ASCII. */
public final class ThrowsApp {
    private ThrowsApp() {}

    public static void main(String[] args) {
        for (int kind = -1; kind <= 16; kind++) {
            int which = kind;
            show(() -> Throws.kind(which, true));
            show(() -> Throws.kind(which, false));
        }
        for (String text : new String[] {"", "plain", "\u00e9\u4e2d", "\uD83D\uDE00", "\u0000"}) {
            show(() -> Throws.parts((byte) -3, (short) 5, 'x', -7, Long.MIN_VALUE, true, text));
        }
        // The two halves of one character come apart in the message: chars one after the other.
        for (char c : new char[] {'\uD83D', '\uDFFF', '\uFFFF', '\u007f', '\u0080', '\u07ff', '\u0800', '\u0000'}) {
            show(() -> Throws.parts(Byte.MAX_VALUE, Short.MIN_VALUE, c, Integer.MIN_VALUE, 0, false, "."));
        }
        for (String shape : new String[] {"square", "line", "", "circle", "\uD83D\uDE00"}) {
            for (int size : new int[] {-1, 0, 7, 1000, 1001}) show(() -> Throws.area(shape, size));
        }
        for (int length : new int[] {5, 5000}) {
            for (int bad : new int[] {-1, 0, 3, length - 1}) {
                int[] values = new int[length];
                for (int i = 0; i < length; i++) values[i] = i == bad ? -i - 1 : i;
                for (int by : new int[] {4, 0}) {
                    show(() -> Throws.halve(SliceMutI32.of(values), by));
                    System.out.println(Arrays.hashCode(values));
                }
            }
        }
        for (int n : new int[] {-1, 0, 4, 9}) show(() -> Throws.sorted(n));
        show(() -> {
            Throws.never();
            return 0;
        });
        // A message does not stay for a later exception that has none.
        show(() -> Throws.kind(2, true));
        show(() -> Throws.kind(2, false));
    }

    private static void show(java.util.function.Supplier<Object> call) {
        String line;
        try {
            line = String.valueOf(call.get());
        } catch (RuntimeException | Error failure) {
            line = failure.getClass().getName() + ": " + failure.getMessage() + " " + failure.getCause();
        }
        StringBuilder ascii = new StringBuilder();
        for (char c : line.toCharArray()) {
            if (c >= ' ' && c < 127) ascii.append(c);
            else ascii.append('<').append((int) c).append('>');
        }
        System.out.println(ascii);
    }
}
