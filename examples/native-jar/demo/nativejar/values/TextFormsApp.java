package demo.nativejar.values;

/** Runs {@link TextForms}. */
public final class TextFormsApp {
    private TextFormsApp() {}

    public static void main(String[] args) {
        String[] texts = {"", "a", "width = 12\r\n# note\n height=-4 \nbroken\nlast = x", "aabé,b😀 ,, aa", " ΟΣ 　 one\ttwo\n", "字,ßá"};
        for (int length : new int[] {40, 63, 64, 65, 80, 127, 200, 1000, 5000}) {
            StringBuilder made = new StringBuilder();
            while (made.length() < length) made.append(texts[2 + made.length() % 4]).append("aab".charAt(made.length() % 3));
            String text = made.toString();
            for (String piece : new String[] {"a", "aa", "é,b", "😀 ,", "ßáa", "broken\nlast", "missing", "xa", text.substring(3, 30), text}) {
                System.out.print(TextForms.places(text, piece) + " ");
            }
            System.out.println(TextForms.joined(text, 3000).hashCode() + " " + escaped(TextForms.joined("é", length % 7)) + " " + TextForms.joined("", 1));
        }
        for (String text : texts) {
            System.out.println(TextForms.settings(text) + " " + TextForms.words(text, 3) + " " + TextForms.chars(text) + " " + TextForms.counted(text)
                    + " " + TextForms.patterns(text, ',') + " " + TextForms.patterns(text, 0xE9));
            System.out.println(escaped(TextForms.changed(text, "a", "é!")) + " " + escaped(TextForms.changed(text, "", "-")));
            for (String other : texts) System.out.print(TextForms.javaString(text, other) + " ");
            System.out.println(TextForms.javaString(text, "b😀") + " " + TextForms.javaString(text, "aa"));
            for (int at : new int[] {-1, 0, 1, 2, 3, 4, 5, 7, 9, 15, 16, Integer.MAX_VALUE, Integer.MIN_VALUE}) System.out.print(unitAt(text, at) + " ");
            System.out.println();
            int[] bounds = {Integer.MIN_VALUE, -1, 0, 1, 2, 3, 5, 6, 7, 8, 13, 14, 15, Integer.MAX_VALUE};
            for (int begin : bounds) {
                for (int end : bounds) System.out.print(cutJava(text, begin, end) + " ");
                System.out.println();
            }
            for (long at = 0; at < 6; at++) {
                System.out.println(escaped(TextForms.cut(text, at, 8)) + " " + index(text, at));
            }
        }
    }

    private static String cutJava(String text, int begin, int end) {
        // A cut inside a surrogate pair: Java gives a lone surrogate, which no Rust str holds, so native code panics there.
        try {
            String part = TextForms.cutJava(text, begin, end);
            for (int at = 0; at < part.length(); at++) {
                if (Character.isSurrogate(part.charAt(at)) && !Character.isSurrogatePair(part.charAt(at), at + 1 < part.length() ? part.charAt(at + 1) : 'x')
                        && (at == 0 || !Character.isSurrogatePair(part.charAt(at - 1), part.charAt(at)))) return "split";
            }
            return escaped(part);
        } catch (dev.rjc.rust.Panic split) {
            return "split";
        } catch (RuntimeException fault) {
            return fault.getClass().getSimpleName() + "(" + fault.getMessage() + ")";
        }
    }

    private static String unitAt(String text, int at) {
        try {
            return Integer.toString(TextForms.unitAt(text, at));
        } catch (RuntimeException fault) {
            return fault.getClass().getSimpleName() + "(" + fault.getMessage() + ")";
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
