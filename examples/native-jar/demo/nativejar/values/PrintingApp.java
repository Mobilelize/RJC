package demo.nativejar.values;

import dev.rjc.rust.Panic;
import dev.rjc.rust.primitive.slice.SliceI32;

public final class PrintingApp {
    private PrintingApp() {}

    public static void main(String[] arguments) {
        System.out.println(Printing.struct(3, -2.5, "a\n\"b\"") + " " + Printing.struct(-1, 1e20, "") + " " + Printing.tuple(5, "x") + " " + Printing.tuple(1, "'\u00e9"));
        System.out.println(Printing.list(SliceI32.of(1, -2, 3)) + " " + Printing.list(SliceI32.of()) + " " + Printing.map(0) + " " + Printing.map(4));
        System.out.println(Printing.asks("ab") + " " + Printing.asks("abc") + " " + Printing.values(SliceI32.of(7, 8), 0.1) + " " + Printing.padded("text", -4));
        System.out.println(Printing.formatted(42, -3.14159, "t\u00e9\"") + " " + Printing.formatted(-1, 1e300, ""));
        try {
            System.out.println(Printing.half(1));
        } catch (Panic expected) {
            System.out.println("a Panic");
        }
    }
}
