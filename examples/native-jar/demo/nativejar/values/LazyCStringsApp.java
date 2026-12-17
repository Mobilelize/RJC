package demo.nativejar.values;

import dev.rjc.rust.primitive.slice.SliceU8;

public final class LazyCStringsApp {
    private LazyCStringsApp() {}

    private static SliceU8 bytes(int... all) {
        byte[] made = new byte[all.length];
        for (int index = 0; index < all.length; index++) made[index] = (byte) all[index];
        return SliceU8.of(made);
    }

    public static void main(String[] arguments) {
        System.out.println(LazyCStrings.lazily(0, 0) + " " + LazyCStrings.lazily(5, 4) + " " + LazyCStrings.locked(7));
        try {
            LazyCStrings.lazily(3, 0);
            System.out.println("no exception");
        } catch (ArithmeticException expected) {
            System.out.println("division");
        }
        System.out.println(LazyCStrings.lent("hello") + " " + LazyCStrings.check("hello") + " " + LazyCStrings.check("he\0lo"));
        System.out.println(LazyCStrings.read(bytes(1, 2, 0)) + " " + LazyCStrings.read(bytes(1, 0, 2, 0)) + " " + LazyCStrings.read(bytes(1)));
        System.out.println(LazyCStrings.text(bytes(65, 66, 0)) + " " + LazyCStrings.text(bytes(65, 66)) + " " + LazyCStrings.text(bytes(65, -1, 0)));
        System.out.println(LazyCStrings.order("ab", "b") + " " + LazyCStrings.order("b", "ab") + " " + LazyCStrings.error());
    }
}
