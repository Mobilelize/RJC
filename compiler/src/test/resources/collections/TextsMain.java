package shapes;

public final class TextsMain {
    interface Run { Object run(); }

    static void show(String name, Run run) {
        String said;
        try {
            said = String.valueOf(run.run());
        } catch (Throwable thrown) {
            // Native code has the messages of JDK 25; an older JDK words some of them in another way.
            boolean worded = !(thrown instanceof NullPointerException) && (Runtime.version().feature() >= 25 || thrown.getClass().getName().endsWith("Panic"));
            said = thrown.getClass().getName() + (worded ? " " + thrown.getMessage() : "");
        }
        StringBuilder text = new StringBuilder(name).append(' ');
        for (char c : said.toCharArray()) if (c >= 32 && c < 127) text.append(c); else text.append("\\u").append(Integer.toHexString(c));
        System.out.println(text);
    }

    static final String[] ALL = {"", " ", "a", "abc", "Hello, World", "  a b\t\n", "aaa,b;; c,,", "\u00e4\u00d6\u00df x", "x\ud83d\ude00y\ud83d\ude00", "\u2003\u00a0z\u2003", "\u0130\u01c5\ufb01\u1fb3 \u03a3\u03b1\u03a3",
            "12.50", "bbb", "The cat. the Dog, a CAT!", "line1\nline2\r\nline3\rend", ",,,", "abcabc"};

    public static void main(String[] args) {
        for (String a : ALL) {
            show("trims", () -> Texts.trims(a));
            show("cases", () -> Texts.cases(a));
            show("sum", () -> Texts.sum(a));
            show("turned", () -> Texts.turned(a));
            show("patterns", () -> Texts.patterns(a));
            show("words", () -> Texts.words(a));
            for (String b : new String[] {"", "a", "b", "abc", "\ud83d\ude00", "HELLO, world", "\u03c3"}) {
                show("compareCase", () -> Texts.compareCase(a, b));
                if (!b.isEmpty() || a.indexOf('\ud83d') < 0) show("replaced", () -> Texts.replaced(a, b, "<$>"));
                show("joined", () -> Texts.joined(a, b));
                for (int n = -1; n < 7; n += 2) {
                    int m = n;
                    show("finds", () -> Texts.finds(a, b, m));
                    show("regions", () -> Texts.regions(a, b, m, 0));
                    if (Runtime.version().feature() >= 21) show("within", () -> Texts.within(a, b, m, m + 2));
                    show("inserted", () -> Texts.inserted(a, m, b));
                }
            }
            for (int n = -1; n < 6; n++) {
                int m = n;
                show("chars", () -> Texts.chars(a, 'a', m) + Texts.chars(a, 0x1f600, m) + Texts.chars(a, -1, m));
                if (Runtime.version().feature() >= 21) show("withinChar", () -> Texts.withinChar(a, 'b', m, 3));
                show("pointAt", () -> Texts.pointAt(a, m));
                show("pointBefore", () -> Texts.pointBefore(a, m));
                show("pointCount", () -> Texts.pointCount(a, m, 4));
                show("pointOffset", () -> Texts.pointOffset(a, 2, m));
                show("repeated", () -> Texts.repeated(a, m));
                show("indented", () -> Texts.indented(a, m));
                show("builds", () -> Texts.builds(a, m));
                show("deletedChar", () -> Texts.deletedChar(a, m));
                show("setLength", () -> Texts.setLength(a, m));
                show("setChar", () -> Texts.setChar(a, m, 'Q'));
                show("setChar", () -> Texts.setChar(a, m, '\u00e9'));
                show("builderChar", () -> Texts.builderChar(a, m));
                show("builderPoints", () -> Texts.builderPoints(a, m));
                show("split", () -> Texts.split(a, m));
                show("intoAt", () -> Texts.intoAt(a, m));
                show("loops", () -> Texts.loops(a, m));
                show("maybe", () -> Texts.maybe(a, m));
                show("constants", () -> Texts.constants(a));
                show("insertNumber", () -> Texts.insertNumber(m, 5));
                show("joiner", () -> Texts.joiner(a, m));
                show("arrays", () -> Texts.arrays(a, m));
                for (int t = 0; t < 5; t += 2) {
                    int to = t;
                    show("more", () -> Texts.more(a, m, to));
                    show("appendUnits", () -> Texts.appendUnits(a, m, to));
                    show("insertUnits", () -> Texts.insertUnits(a, 1, m, to));
                    show("insertUnits", () -> Texts.insertUnits(a, m, 0, to));
                    show("insertPart", () -> Texts.insertPart(a, 1, m, to));
                    show("insertPart", () -> Texts.insertPart(a, m, 0, to));
                    show("offsets", () -> Texts.offsets(a, to, m));
                    show("counts", () -> Texts.counts(a, m, to));
                    show("deleted", () -> Texts.deleted(a, m, to));
                    show("exchanged", () -> Texts.exchanged(a, m, to, "\u00e9!"));
                    show("partOf", () -> Texts.partOf(a, m, to));
                    show("appended", () -> Texts.appended(a, m, to));
                    show("part", () -> Texts.part(a, m, to));
                    show("copied", () -> Texts.copied(a, m, to, 2));
                }
            }
        }
        for (int x : new int[] {0, 1, 2, 3, 5, -1, 12, 255, Integer.MIN_VALUE, Integer.MAX_VALUE, 123456789}) {
            show("build", () -> Texts.build(Math.min(x, 12)));
            show("helped", () -> Texts.helped(Math.min(x, 12)));
            show("array", () -> Texts.array(x));
            show("nullText", () -> Texts.nullText(x));
            show("sized", () -> Texts.sized(Math.min(x, 1000)));
            show("boxes", () -> Texts.boxes(x));
            show("point", () -> Texts.point(x));
            show("points", () -> Texts.points(x, 'b'));
            show("ofPoint", () -> Texts.ofPoint(x));
            for (int r : new int[] {2, 10, 16, 36, 1}) show("numbers", () -> Texts.numbers(x, x * 98765432101L, r));
            for (double d : new double[] {0, -0.0, 1.5, 2.5, 0.125, 1234567.891, -1e-7, 1e20, 0.005, 1.005, 999.9999, Double.NaN, Double.NEGATIVE_INFINITY, Double.MIN_VALUE, x / 7.0}) {
                show("wrapped", () -> Texts.wrapped(x, x * 1000003L, d, x > 3, (char) (x & 127)));
                show("formats", () -> Texts.formats(x, x * 1000003L, d, "Str\u00e9", 'c'));
            }
        }
        for (String a : new String[] {"", " 1", "1", "+7", "-", "+", "-0", "007", "2147483647", "2147483648", "-2147483648", "-2147483649", "9223372036854775807", "9223372036854775808", "-9223372036854775808", "abc", "ff", "zz", "\u0661\u0662",
                "1.5", "1e3", "1.5f", " 2.5d ", "NaN", "-Infinity", "inf", ".5", "5.", ".", "1e", "1_0", "--1", "1e400", "0x", "127", "128", "-129", "32768", "true", "TRUE", "yes", "3.4028236e38", "1.17549435E-38"}) {
            show("parseInt " + a, () -> Texts.parseInt(a));
            show("parseLong " + a, () -> Texts.parseLong(a));
            show("parseShort " + a, () -> Texts.parseShort(a));
            show("parseByte " + a, () -> Texts.parseByte(a));
            if (!a.startsWith("0x")) show("parseDouble " + a, () -> Texts.parseDouble(a));
            if (!a.startsWith("0x")) show("parseFloat " + a, () -> Texts.parseFloat(a));
            show("parseBoolean " + a, () -> Texts.parseBoolean(a));
            for (int r : new int[] {2, 16, 36, 1, 37}) show("parseRadix " + a, () -> Texts.parseRadix(a, r));
        }
        long all = 0;
        for (int p = 0; p < 0x110000; p++) {
            all = all * 31 + Texts.character(p);
            if (p % 256 == 255) { System.out.println("character " + p + " " + all); all = 0; }
        }
        for (int c = 0; c < 65536; c++) all = all * 31 + Texts.characterChar((char) c);
        System.out.println("characterChar " + all);
        show("ofPoint", () -> Texts.ofPoint(0x1f600));
        show("ofPoint", () -> Texts.ofPoint(0x110000));
        show("point", () -> Texts.point(0x1f600));
    }
}
