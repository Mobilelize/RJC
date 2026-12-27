package demo.nativejar.values;

import dev.rjc.rust.primitive.slice.SliceMutI32;
import java.util.Arrays;
import java.util.function.Supplier;

public final class CatchesApp {
    private CatchesApp() {}

    public static void main(String[] arguments) {
        for (int kind = 0; kind < 28; kind++) {
            System.out.println("caught " + kind + " " + Catches.caught(kind, true) + " " + Catches.caught(kind, false));
        }
        for (int by = 1; by < 8; by++) {
            int[] values = {900, 800, 700, 600};
            System.out.println("loops " + by + " " + Catches.loops(SliceMutI32.of(values), by) + " " + Arrays.toString(values));
        }
        for (int n = 0; n < 4; n++) System.out.println("last " + n + " " + Catches.last(n));
        int[] log = {0, 0};
        for (int n = 0; n < 6; n++) {
            int given = n;
            System.out.println("passes " + n + " " + ended(() -> Catches.passes(given, SliceMutI32.of(log))) + " " + Arrays.toString(log));
        }
        for (int n = 0; n < 4; n++) {
            int given = n;
            System.out.println("said " + n + " " + ended(() -> Catches.said(given)));
        }
        for (int n = 0; n < 9; n++) System.out.println("made " + n + " " + Catches.made(n));
        int[] filled = new int[6];
        Catches.fill(SliceMutI32.of(filled), 60);
        System.out.println("fill " + Arrays.toString(filled));
        for (int n = -1; n < 6; n++) {
            int given = n;
            int[] values = new int[4];
            Catches.early(SliceMutI32.of(values), n);
            System.out.println("early " + n + " " + Arrays.toString(values));
            System.out.println("text " + n + " " + ended(() -> Catches.text("abc", given)));
            System.out.println("inCatch " + n + " " + ended(() -> Catches.inCatch(given)));
            System.out.println("deep " + n + " " + ended(() -> Catches.deep(given)));
            System.out.println("keptText " + n + " " + ended(() -> Catches.keptText(given, SliceMutI32.of(values))) + " " + values[0]);
            System.out.println("rows " + n + " " + ended(() -> Catches.rows(given)));
        }
        // The same operations in this JVM's own code.
        int[] row = {1, 2, 3};
        System.out.println("checked " + Catches.checked(0) + " " + Catches.checked(6) + " " + Catches.checked(7));
        same(1, () -> row[6]);
        same(2, () -> "ab\u0100".charAt(3));
        same(3, () -> "abc".charAt(3));
        same(4, () -> "abc".substring(4));
        same(5, () -> "abcdef".substring(5, 2));
    }

    private static void same(int kind, Supplier<Object> own) {
        String expected;
        try {
            expected = "" + own.get();
        } catch (RuntimeException e) {
            expected = e.getMessage();
        }
        String caught = Catches.checked(kind);
        System.out.println("checked " + kind + " " + (caught.equals(expected) ? "same" : caught + " instead of " + expected));
    }

    private static Object ended(Supplier<Object> body) {
        try {
            StringBuilder ascii = new StringBuilder();
            for (char c : String.valueOf(body.get()).toCharArray()) ascii.append(c < 127 ? "" + c : "<" + (int) c + ">");
            return ascii;
        } catch (RuntimeException e) {
            return e.getClass().getName() + ": " + e.getMessage();
        }
    }
}
