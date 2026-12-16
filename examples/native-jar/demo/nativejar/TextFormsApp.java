package demo.nativejar;

import dev.rjc.rust.Panic;

/** Runs {@link TextForms}; the texts are printed as code points, so the console's encoding does not matter. */
public final class TextFormsApp {
    private TextFormsApp() {}

    public static void main(String[] args) {
        int[] chars = {0, 'a', 0xE9, 0x20AC, 0xFFFD, 0x10000, 0x1F600, 0x10FFFF};
        for (int first : chars) {
            for (int second : chars) System.out.println(TextForms.utf16(first, second, false) + " " + TextForms.utf16(first, second, true));
        }
        try {
            System.out.println(TextForms.utf16(0xD800, 1, false));
        } catch (Panic panic) {
            System.out.println("Panic");
        }
        for (int seed = 0; seed < 12; seed++) {
            for (int count : new int[] {0, 1, 2, 5, 17, 40}) {
                StringBuilder points = new StringBuilder();
                TextForms.lossy(seed, count).codePoints().forEach(point -> points.append(Integer.toHexString(point)).append(' '));
                System.out.println(points + "| " + TextForms.lengths(seed, count));
            }
        }
        for (int value = -1; value < 3; value++) System.out.println(TextForms.items(value, 1));
    }
}
