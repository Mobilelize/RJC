package demo.nativejar.values;

import dev.rjc.rust.alloc.string.RustString;
import dev.rjc.rust.alloc.vec.VecI32;

/** Native code that joins texts with {@code +}, {@code +=} and {@code String.valueOf}. */
public final class Joins {
    private Joins() {}

    private static final String SEPARATOR = ", ";

    /** Every type, with sums of numbers and of chars before the first text, and constants of every type. */
    public static String parts(byte b, short s, char c, int i, long l, boolean z, String text) {
        return b + s + " " + c + i + ' ' + l + (z ? " yes " : " no ") + z + 1 + 2 + (1 + 2) + text + (char) (c + 1) + 1.5f + 100.0 + '\uD83D' + '\uDE00' + SEPARATOR + (char) 65 + 7L + true + "\u0000é€";
    }

    public static String doubles(double x) { return "" + x + "|" + -x; }

    public static String floats(float x) { return x + "|" + (double) x; }

    public static String half(char unit) { return "<" + unit + ">"; }

    /** The String grows where it is. */
    public static String list(int n) {
        String out = "[";
        for (int i = 0; i < n; i++) {
            if (i > 0) out += SEPARATOR;
            out += i * i;
        }
        return out + "]";
    }

    /** The same with an assignment, with its own text as a part, and in front. */
    public static String grown(String text, int n) {
        String s = text;
        for (int i = 0; i < n; i++) {
            s = s + i + "/";
            if (i % 3 == 0) s = i + s;
            if (i % 4 == 1) s += s.length() + s + 'x';
            if (s.length() > 60) s = s.substring(0, 20);
        }
        return s;
    }

    /** Names that keep the old text when the variable gets a new one. */
    public static String kept(String text, int n) {
        String now = text, before = "", longest = text;
        for (int i = 0; i < n; i++) {
            before = now;
            String head = now.substring(0, Math.min(2, now.length()));
            now += head + i;
            String name = "n" + (n - i) + head;
            if (name.length() > longest.length() || i == 2) longest = name;
            before += "<" + head;
        }
        return now + " " + before + " " + longest;
    }

    /** A parameter that is assigned, a variable without a first value, and a choice. */
    public static String chosen(String text, int n) {
        String made;
        if (n > 2) made = text + n;
        else made = "few";
        text += "!";
        text = n % 2 == 0 ? text + "even" : text;
        String part = (n > 3 ? made + text : text).substring(1);
        String last = n > 4 ? "x" + part : part;
        return n > 5 ? last + made : made;
    }

    private static String label(String name, int count) {
        return name + "=" + count;
    }

    private static String either(String one, String other, boolean first) {
        return first ? one : other;
    }

    private static String tower(int n) {
        String all = ".";
        for (int i = 1; i <= n; i++) all = "(" + all + i + ")";
        return all;
    }

    /** Helper methods that give a new text back, or a view of one. */
    public static String helpers(String name, int n) {
        String line = label(name, n) + ";" + label(either(name + n, "b", n > 1), -n);
        String view = either("v" + n, line, n > 2);
        return line + "|" + view + "|" + tower(n) + "|" + label("", 0).length();
    }

    public static int measured(String text, int n) {
        String key = text + "#" + n;
        int known = switch (key) { case "a#1" -> 50; case "b#2" -> 60; default -> 0; };
        return key.length() * 1000 + (text + n).hashCode() % 997 + key.indexOf("#") + (label(text, n).startsWith(text + "=") ? 1 : 0) + (key.equals(text + "#3") ? 7 : 0)
                + known;
    }

    public static String values(int i, long l, char c, boolean z, double d, float f) {
        return String.valueOf(i) + Long.toString(l) + String.valueOf(c) + Character.toString(c) + String.valueOf(z) + Double.toString(d) + String.valueOf(f)
                + Integer.toString(-i).length();
    }

    /** A RustString and elements of a collection as parts. */
    public static String collected(String text, int n) {
        RustString all = new RustString();
        VecI32 numbers = new VecI32();
        for (int i = 0; i < n; i++) {
            numbers.push(i * 3);
            all.pushStr(text + numbers.asSlice().index(i) + ";");
        }
        String shown = "all: " + all + " of " + numbers.len();
        return shown + (n > 0 ? " last " + numbers.asSlice().index(n - 1) : "");
    }

    /** A message with a double. */
    public static int checked(double value) {
        if (value > 1.0) throw new IllegalArgumentException("too large: " + value + " of " + 0.5f);
        return 1;
    }

    /** For the speed comparison in benchmarks. */
    public static long lines(int n) {
        long total = 0;
        for (int i = 0; i < n; i++) {
            String line = "item " + i + " of " + n + ": " + (i * 31L) + (i % 2 == 0 ? " even" : " odd");
            total += line.length() + line.charAt(i % 5);
        }
        return total;
    }

    /** The same for one text that grows. */
    public static int growing(int n) {
        String all = "";
        for (int i = 0; i < n; i++) all += i;
        return all.length();
    }
}
