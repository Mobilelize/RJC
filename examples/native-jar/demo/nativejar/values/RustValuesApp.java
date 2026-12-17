package demo.nativejar.values;

import dev.rjc.rust.Panic;

/** Prints the results of RustValues; the test compares a plain Java run with the native run. */
public final class RustValuesApp {
    private RustValuesApp() {}

    public static void main(String[] args) {
        int[] values = {Integer.MIN_VALUE, -7, -1, 0, 1, 3, 46341, Integer.MAX_VALUE};
        var text = new StringBuilder();
        for (int a : values) {
            for (int b : values) {
                text.append(RustValues.checkedSum(a, b, 1)).append(' ').append(RustValues.choose(a, b > 0)).append(' ')
                        .append(RustValues.zipped(a, b)).append(' ').append(RustValues.ordered(a, b, 0)).append(' ')
                        .append(RustValues.resulted(a, b)).append(' ')
                        .append(RustValues.wrapped(a, b)).append(' ')
                        .append(RustValues.converted(a, b)).append(' ');
                try {
                    text.append(RustValues.unwrapped(a, b));
                } catch (Panic panic) {
                    text.append("panic");
                }
                text.append('\n');
            }
        }
        System.out.print(text);
    }
}
