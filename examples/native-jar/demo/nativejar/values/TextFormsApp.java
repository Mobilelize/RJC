package demo.nativejar.values;

/** Runs {@link TextForms}. */
public final class TextFormsApp {
    private TextFormsApp() {}

    public static void main(String[] args) {
        String[] texts = {"", "a", "width = 12\r\n# note\n height=-4 \nbroken\nlast = x", "aabé,b😀 ,, aa", " ΟΣ 　 one\ttwo\n", "字,ßá"};
        for (String text : texts) {
            System.out.println(TextForms.settings(text) + " " + TextForms.words(text, 3) + " " + TextForms.chars(text) + " " + TextForms.counted(text)
                    + " " + TextForms.patterns(text, ',') + " " + TextForms.patterns(text, 0xE9));
            System.out.println(escaped(TextForms.changed(text, "a", "é!")) + " " + escaped(TextForms.changed(text, "", "-")));
            for (String other : texts) System.out.print(TextForms.javaString(text, other) + " ");
            System.out.println(TextForms.javaString(text, "b😀") + " " + TextForms.javaString(text, "aa"));
            for (long at = 0; at < 6; at++) {
                System.out.println(escaped(TextForms.cut(text, at, 8)) + " " + index(text, at));
            }
        }
    }

    private static String index(String text, long at) {
        try {
            return String.valueOf(TextForms.index(text, at));
        } catch (RuntimeException panic) {
            return panic.getClass().getSimpleName();
        }
    }

    /** ASCII only, so that the console's encoding does not matter. */
    private static String escaped(String text) {
        StringBuilder shown = new StringBuilder();
        for (char unit : text.toCharArray()) {
            if (unit >= ' ' && unit < 0x7f) shown.append(unit);
            else shown.append('<').append(Integer.toHexString(unit)).append('>');
        }
        return shown.toString();
    }
}
