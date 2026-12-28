package shapes;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.StringJoiner;
import java.nio.charset.StandardCharsets;

/** The methods of Java's text classes. */
public final class Texts {
    private Texts() {}

    public static String trims(String a) { return "[" + a.trim() + "][" + a.strip() + "][" + a.stripLeading() + "][" + a.stripTrailing() + "]" + a.isBlank() + a.isEmpty() + a.toString() + a.intern(); }
    public static String cases(String a) { return a.toUpperCase() + "|" + a.toLowerCase() + "|" + a.toUpperCase(Locale.ROOT) + "|" + a.toLowerCase(Locale.ENGLISH); }
    public static String finds(String a, String b, int n) {
        return a.contains(b) + " " + a.startsWith(b) + a.startsWith(b, n) + a.endsWith(b) + " " + a.indexOf(b) + " " + a.indexOf(b, n) + " " + a.lastIndexOf(b) + " " + a.lastIndexOf(b, n)
                + " " + a.contentEquals(b) + a.equalsIgnoreCase(b) + a.equals(b);
    }
    public static String chars(String a, int c, int n) {
        return a.indexOf(c) + " " + a.indexOf(c, n) + " " + a.lastIndexOf(c) + " " + a.lastIndexOf(c, n) + " " + a.indexOf('b') + " " + a.lastIndexOf('b', n);
    }
    public static int within(String a, String b, int from, int to) { return a.indexOf(b, from, to); }
    public static int withinChar(String a, int c, int from, int to) { return a.indexOf(c, from, to); }
    public static int pointAt(String a, int n) { return a.codePointAt(n); }
    public static int pointBefore(String a, int n) { return a.codePointBefore(n); }
    public static int pointCount(String a, int n, int m) { return a.codePointCount(n, m); }
    public static int pointOffset(String a, int n, int m) { return a.offsetByCodePoints(n, m); }
    public static int compareCase(String a, String b) { return a.compareToIgnoreCase(b); }
    public static String regions(String a, String b, int n, int m) {
        return a.regionMatches(n, b, m, 2) + " " + a.regionMatches(true, n, b, m, 2) + " " + a.regionMatches(false, n, b, m, 1) + " " + a.regionMatches(true, n, b, m, -1);
    }
    public static String repeated(String a, int n) { return a.repeat(n); }
    public static String replaced(String a, String b, String c) { return a.replace(b, c) + " " + a.replace('a', 'z') + " " + a.replace('b', '\u00e9'); }
    public static String joined(String a, String b) { return a.concat(b).concat("!") + String.valueOf(a) + String.join(b, a, "x", a) + String.join("-", a, b); }
    public static String indented(String a, int n) { return a.indent(n); }
    public static int sum(String a) {
        int s = 0;
        for (char c : a.toCharArray()) s = s * 31 + c;
        char[] all = a.toCharArray();
        for (int i = 0; i < all.length / 2; i++) { char t = all[i]; all[i] = all[all.length - 1 - i]; all[all.length - 1 - i] = t; }
        for (byte b : a.getBytes(StandardCharsets.UTF_8)) s += b;
        return s + all.length + a.getBytes().length;
    }
    public static String turned(String a) {
        char[] all = a.toCharArray();
        java.util.ArrayList<String> parts = new java.util.ArrayList<>();
        for (int i = 0; i < all.length; i++) if (all[i] >= 'a') all[i]--;
        parts.add(new String(all));
        parts.add(String.valueOf(all));
        return parts.get(0) + parts.get(1) + new String(all, 0, all.length / 2) + String.copyValueOf(all) + new String(a) + new String() + new String(a.getBytes(), StandardCharsets.UTF_8);
    }
    public static String part(String a, int from, int count) { return new String(a.toCharArray(), from, count); }
    public static String points(int a, int b) { return new String(new int[] {a, b, 'c'}, 0, 3); }
    public static String copied(String a, int from, int to, int at) {
        char[] into = new char[5];
        a.getChars(from, to, into, at);
        int s = 0;
        for (char c : into) s = s * 7 + c;
        return "" + s;
    }

    public static String build(int x) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < x; i++) b.append(i).append(',');
        b.append(x > 2).append(1.5).append(2.5f).append(7L).append('c').append("text").append((Object) "o");
        if (b.length() > 3) b.setLength(b.length() - 1);
        return b.reverse().toString();
    }
    public static String builds(String a, int n) {
        StringBuilder b = new StringBuilder(a);
        b.insert(0, n).insert(1, a).insert(0, 'q').insert(0, true).insert(0, 2.5).insert(0, 5L);
        b.append(a, 0, a.length() / 2);
        b.append(a.toCharArray()).append(a.toCharArray(), 0, 1);
        b.append(b.length());
        b.append(b.toString());
        StringBuilder c = new StringBuilder().append(b).append(n);
        StringBuffer d = new StringBuffer(16);
        d.append(c.indexOf(a)).append(' ').append(c.lastIndexOf(a)).append(' ').append(c.indexOf(a, 5)).append(' ').append(c.lastIndexOf(a, 9));
        return b + "|" + c + "|" + d + "|" + c.length() + c.isEmpty() + b.compareTo(c) + new StringBuilder(a).reverse() + new StringBuilder().append(a).append(n).toString().length();
    }
    public static String deleted(String a, int from, int to) { return new StringBuilder(a).delete(from, to).toString(); }
    public static String deletedChar(String a, int at) { StringBuilder b = new StringBuilder(a); b.deleteCharAt(at); return b.toString(); }
    public static String exchanged(String a, int from, int to, String c) { StringBuilder b = new StringBuilder(a); return b.replace(from, to, c).toString(); }
    public static String inserted(String a, int at, String c) { StringBuilder b = new StringBuilder(a); return b.insert(at, c).toString(); }
    public static String partOf(String a, int from, int to) { StringBuilder b = new StringBuilder(a); return b.substring(from, to) + b.substring(from); }
    public static String setChar(String a, int at, char c) { StringBuilder b = new StringBuilder(a); b.setCharAt(at, c); return b.append(b.charAt(at)).toString(); }
    public static int builderChar(String a, int at) { StringBuilder b = new StringBuilder(a); return b.charAt(at); }
    public static int builderPoints(String a, int at) { StringBuilder b = new StringBuilder(a); return b.codePointAt(at) + b.codePointBefore(at + 1) + b.codePointCount(0, at) + b.offsetByCodePoints(0, 1); }
    public static String setLength(String a, int n) { StringBuilder b = new StringBuilder(a); b.setLength(n); b.ensureCapacity(99); b.trimToSize(); return b.toString().replace('\0', '0'); }
    public static String appended(String a, int from, int to) { return new StringBuilder("x").append(a, from, to).toString(); }
    public static String point(int p) { return new StringBuilder().appendCodePoint(p).append(1).toString(); }
    public static String sized(int n) { return new StringBuilder(n).append(n).toString(); }
    static void add(StringBuilder b, int n) { b.append(n).append(';'); }
    static StringBuilder start(int n) { StringBuilder b = new StringBuilder("s"); b.append(n); return b; }
    public static String helped(int n) {
        StringBuilder b = start(n);
        for (int i = 0; i < n; i++) add(b, i);
        String s = start(1).append(n).toString();
        return b.append(s).toString() + start(4);
    }
    public static String joiner(String a, int n) {
        StringJoiner j = new StringJoiner(", ", "{", "}");
        j.setEmptyValue("none");
        String before = j.toString();
        for (int i = 0; i < n; i++) j.add(a + i);
        StringJoiner k = new StringJoiner("/");
        k.add("k").add(a);
        j.merge(k);
        return before + j + j.length() + k;
    }

    public static String split(String a, int limit) {
        StringBuilder b = new StringBuilder();
        for (String s : a.split(",")) b.append('<').append(s).append('>');
        String[] parts = a.split("[,;]\\s*", limit);
        b.append(parts.length).append(':');
        for (int i = 0; i < parts.length; i++) b.append(i).append('=').append(parts[i]).append(' ');
        b.append(a.split("").length).append(a.split("\\.").length).append(a.split("a|b").length).append(String.join("+", a.split("\\s+", limit)));
        return b.append(a.split(";", limit).length).append(a.split(",")[0]).toString();
    }
    public static String patterns(String a) {
        return a.matches("[a-c]+") + " " + a.matches("(\\d+)[.,](\\d{2,3})?") + " " + a.replaceAll("[aeiou]", "*") + " " + a.replaceAll("(\\w)(\\w)", "$2$1") + " " + a.replaceFirst("b+?", "<$0>")
                + " " + a.replaceAll("\\s+", "_") + " " + a.replaceAll("^\\W|.$", "#") + " " + a.replaceAll("x*", "-") + " " + a.replaceAll("\\bb", "B") + " " + a.replaceAll(",", ";")
                + " " + a.replaceAll("[^\\d\\s]", "\\$") + " " + a.matches(".*(ab|abc)c?") + " " + a.replaceAll("\\p{Upper}", "u");
    }

    public static String array(int x) {
        String[] a = {"b", "a" + x, "c"};
        for (int i = 0; i < a.length; i++) for (int j = i + 1; j < a.length; j++) if (a[i].compareTo(a[j]) > 0) { String t = a[i]; a[i] = a[j]; a[j] = t; }
        String[] b = new String[4];
        b[0] = a[1];
        b[1] = "z";
        b[1] += x;
        String none = "";
        for (String s : b) none += s == null ? "?" : s;
        return String.join(",", a) + b[2] + b[1] + none + (b[3] == null) + b.length + a[x].length();
    }
    public static int nullText(int x) { String[] a = new String[3]; a[0] = "q"; return a[x].length(); }
    private static String[] made(String a, int n) { String[] all = new String[n]; for (int i = 0; i < n; i++) all[i] = a + i; return all; }
    private static int count(String[] all) { int n = 0; for (String s : all) n += s.length(); return n; }
    private static String longest(String[] all) { String most = ""; for (String s : all) if (s.length() > most.length()) most = s; return most; }
    public static String arrays(String a, int n) { String[] all = made(a, n); return count(all) + longest(all) + made(a, 2)[1] + count(a.split(" ")); }

    public static String formats(int a, long b, double c, String d, char e) {
        return String.format("%d|%5d|%-5d|%05d|%+d|%,d|% d|%(d", a, a, a, a, a, a, a, a) + String.format("%x %X %08x %#x %o", a, b, a, b, a)
                + String.format("|%f|%.2f|%10.3f|%-10.1f|%010.2f|%,.2f|%+.0f|%e|%.3E", c, c, c, c, c, c, c, c, c)
                + String.format("|%s|%10s|%-10s|%.2s|%S|%c|%5c|%b|%%|%n", d, d, d, d, d, e, e, a > 0) + "%s=%d".formatted(d, a) + String.format(Locale.ROOT, "%2$s%1$s %s", a, c)
                + String.format("%s %s %s", a, c, e);
    }
    public static String numbers(int a, long b, int r) {
        return Integer.toHexString(a) + " " + Integer.toBinaryString(a) + " " + Integer.toOctalString(a) + " " + Integer.toString(a, r) + " " + Long.toHexString(b) + " " + Long.toString(b, r)
                + " " + Long.toBinaryString(b) + " " + Long.toOctalString(b) + " " + Integer.toUnsignedString(a) + " " + Long.toUnsignedString(b);
    }
    public static int parseInt(String a) { return Integer.parseInt(a) + Integer.valueOf(a); }
    public static int parseRadix(String a, int r) { return Integer.parseInt(a, r); }
    public static long parseLong(String a) { return Long.parseLong(a); }
    public static short parseShort(String a) { return Short.parseShort(a); }
    public static byte parseByte(String a) { return Byte.parseByte(a); }
    public static double parseDouble(String a) { return Double.parseDouble(a); }
    public static float parseFloat(String a) { return Float.parseFloat(a); }
    public static boolean parseBoolean(String a) { return Boolean.parseBoolean(a); }

    public static long character(int p) {
        long s = 0;
        s = s * 2 + (Character.isLetter(p) ? 1 : 0);
        s = s * 2 + (Character.isDigit(p) ? 1 : 0);
        s = s * 2 + (Character.isLetterOrDigit(p) ? 1 : 0);
        s = s * 2 + (Character.isDefined(p) ? 1 : 0);
        s = s * 2 + (Character.isTitleCase(p) ? 1 : 0);
        s = s * 2 + (Character.isSpaceChar(p) ? 1 : 0);
        s = s * 2 + (Character.isISOControl(p) ? 1 : 0);
        s = s * 2 + (Character.isWhitespace(p) ? 1 : 0);
        s = s * 2 + (Character.isUpperCase(p) ? 1 : 0);
        s = s * 2 + (Character.isLowerCase(p) ? 1 : 0);
        s = s * 2 + (Character.isAlphabetic(p) ? 1 : 0);
        s = s * 32 + Character.getType(p);
        s = s * 64 + Character.digit(p, 36) + Character.digit(p, 10) + Character.charCount(p);
        return s * 1200000 + Character.toUpperCase(p) * 3L + Character.toLowerCase(p);
    }
    public static int characterChar(char c) {
        return (Character.isLetter(c) ? 1 : 0) + (Character.isDigit(c) ? 2 : 0) + (Character.isUpperCase(c) ? 4 : 0) + Character.toUpperCase(c) + Character.toLowerCase(c) * 3 + Character.digit(c, 16)
                + (Character.isSurrogate(c) ? 8 : 0) + Character.forDigit(c % 16, 16) + (Character.isHighSurrogate(c) ? 16 : 0) + (Character.isWhitespace(c) ? 32 : 0) + Character.toCodePoint(c, c);
    }
    public static String ofPoint(int p) { return Character.toString(p) + Character.toChars(p).length + (int) Character.highSurrogate(p) + (int) Character.lowSurrogate(p); }
    public static String words(String a) {
        java.util.Map<String, Integer> counts = new java.util.TreeMap<>();
        for (String w : a.toLowerCase().split("[^a-z]+")) if (!w.isEmpty()) counts.merge(w, 1, Integer::sum);
        List<String> out = new ArrayList<>();
        for (java.util.Map.Entry<String, Integer> e : counts.entrySet()) out.add(e.getKey() + "=" + e.getValue());
        return String.join(" ", out);
    }
    public static String more(String a, int n, int m) {
        StringBuilder b = new StringBuilder(a);
        char[] into = new char[6];
        b.getChars(n, m, into, 3);
        return b.append(into[3]).append(into, 1, 3).insert(1, into, 3, 1).insert(0, a.toCharArray()).insert(2, a, 0, 1).append((String) a).toString().replace('\0', '0');
    }
    public static String intoAt(String a, int at) { char[] into = new char[6]; new StringBuilder(a).getChars(0, 1, into, at); return new String(into).replace('\0', '0'); }
    public static String appendUnits(String a, int n, int m) { return new StringBuilder("q").append(a.toCharArray(), n, m).toString(); }
    public static String insertUnits(String a, int at, int n, int m) { return new StringBuilder("q").insert(at, a.toCharArray(), n, m).toString(); }
    public static String insertPart(String a, int at, int n, int m) { return new StringBuilder("q").insert(at, a, n, m).toString(); }
    public static String insertNumber(int at, int n) { return new StringBuilder("q").insert(at, n).insert(at, 'c').insert(at, true).toString(); }
    public static int offsets(String a, int n, int m) { return new StringBuilder(a).offsetByCodePoints(n, m); }
    public static int counts(String a, int n, int m) { return new StringBuilder(a).codePointCount(n, m) + new StringBuilder(a).codePointBefore(n); }
    public static String maybe(String a, int n) {
        java.util.Map<String, String> map = new java.util.HashMap<>();
        map.put("k", a);
        String found = map.get(n > 0 ? "k" : "j");
        StringBuilder b = new StringBuilder().append(found).append(map.get("j"));
        b.insert(0, found);
        return b + String.valueOf(found) + String.format("%s|%5s", found, map.get("j")) + (found == null ? "" : found.trim());
    }
    private static final String PATTERN = "[a-z]" + "+";
    public static String constants(String a) {
        String s = a;
        for (int i = 0; i < 2; i++) s = s.replaceAll(PATTERN, "<$0>").trim();
        String t = s.substring(0, Math.min(2, s.length()));
        s += "!";
        String[] parts = s.isEmpty() ? new String[] {"e"} : s.split("<");
        parts[0] = parts[parts.length - 1].concat(t);
        String kind = switch (a.toLowerCase()) { case "abc" -> "1"; case "" -> "2"; default -> "3"; };
        return parts[0] + s + t + kind;
    }
    public static String loops(String a, int n) {
        StringBuilder b = new StringBuilder();
        String s = a;
        for (int i = 0; i < a.length(); i++) b.append((int) a.charAt(i)).append(' ');
        for (int i = a.length() - 1; i >= 0; i--) b.append((int) a.charAt(i)).append(a.codePointAt(i)).append(' ');
        while (s.length() > 0 && s.charAt(0) < 0xd800 && s.charAt(s.length() - 1) < 0xd800) { b.append(s.charAt(s.length() / 2) + s.length()).append('|'); s = s.substring(1); s += s.length() % 3 == 0 ? "\u00e9" : ""; if (b.length() > 900) break; }
        for (String w : a.split(" ")) for (int i = 0; i < w.length(); i++) if (w.charAt(i) == 'a') b.append(w.substring(i)).append(w.substring(0, i));
        for (int i = 0; i < 3; i++) { String t = a + i; for (int j = 0; j < t.length(); j += 3) b.append((int) t.charAt(j)); }
        for (int i = 0; i < 1; i++) b.append((int) a.charAt(n));
        return b.toString();
    }
    public static String wrapped(int a, long b, double c, boolean d, char e) {
        Integer i = a; Long l = b; Double f = c; Boolean z = d; Character k = e; Short s = (short) a; Byte y = (byte) a; Float g = (float) c;
        return i.intValue() + " " + i.longValue() + i.shortValue() + i.byteValue() + i.floatValue() + i.doubleValue() + l.intValue() + f.intValue() + f.longValue() + g.doubleValue() + s.intValue() + y.longValue()
                + z.booleanValue() + k.charValue() + " " + i.toString() + l.toString() + f.toString() + z.toString() + k.toString() + s.toString() + y.toString() + g.toString()
                + " " + i.hashCode() + "," + l.hashCode() + "," + f.hashCode() + "," + z.hashCode() + "," + k.hashCode() + "," + s.hashCode() + "," + y.hashCode() + "," + g.hashCode()
                + " " + i.compareTo(7) + l.compareTo(7L) + f.compareTo(0.0) + z.compareTo(true) + k.compareTo('c') + s.compareTo((short) 7) + y.compareTo((byte) 7) + g.compareTo(0f)
                + i.equals(12) + l.equals(7L) + f.equals(0.0) + z.equals(true) + k.equals('c') + s.equals((short) 12) + y.equals((byte) 12) + g.equals(Float.NaN) + f.equals(Double.NaN)
                + f.isNaN() + g.isNaN() + f.isInfinite() + g.isInfinite();
    }
    public static String boxes(int x) {
        Integer a = x;
        Double d = x + 0.5;
        return a.toString() + a.intValue() + a.longValue() + a.doubleValue() + d.intValue() + a.compareTo(3) + a.hashCode();
    }
}
