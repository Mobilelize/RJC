package demo.nativejar.values;

import dev.rjc.rust.Panic;

public final class LayoutFormsApp {
    private LayoutFormsApp() {}

    public static void main(String[] args) {
        for (int value = 0; value < 4; value++) {
            System.out.println(LayoutForms.struct(value) + " " + LayoutForms.values(value) + " " + LayoutForms.types()
                    + " " + LayoutForms.name(value) + " " + LayoutForms.same(value));
        }
        long[] sizes = {0, 1, 24, 1L << 62, Long.MAX_VALUE - 7, Long.MAX_VALUE, Long.MIN_VALUE, -1};
        for (long size : sizes) {
            for (long align : new long[] {0, 1, 3, 8, 128, Long.MIN_VALUE, -1}) System.out.print(LayoutForms.checked(size, align) + " ");
            System.out.println(LayoutForms.arrays(size) + " " + LayoutForms.arrays(size >>> 4));
        }
        try {
            System.out.println(LayoutForms.struct(-1));
        } catch (Panic panic) {
            System.out.println("panic");
        }
    }
}
