package demo.nativejar.values;

import dev.rjc.rust.alloc.string.RustString;
import dev.rjc.rust.core.ops.Bound;
import dev.rjc.rust.core.option.Option;
import dev.rjc.rust.core.str.iter.StrChars;
import dev.rjc.rust.core.str.iter.StrSplit;
import dev.rjc.rust.primitive.Char;
import dev.rjc.rust.primitive.I32;
import dev.rjc.rust.primitive.Str;
import dev.rjc.rust.primitive.Tuple2;

/** Native methods that read and take apart texts with the functions of Rust's str. */
public final class TextForms {
    private TextForms() {}

    /** The sum of the numbers in {@code name = number} lines; a line that has none counts as 1000. */
    public static long settings(String text) {
        long sum = 0;
        var lines = Str.lines(text);
        for (Option<String> line = lines.next(); line.isSome(); line = lines.next()) {
            String held = Str.trim(line.unwrap());
            if (Str.isEmpty(held) || Str.startsWithChar(held, '#')) continue;
            Option<Tuple2<String, String>> pair = Str.splitOnce(held, "=");
            if (pair.isNone()) {
                sum += 1000;
                continue;
            }
            var parts = pair.unwrap();
            sum = sum * 3 + Str.len(Str.trimEnd(parts._0())) + I32.fromStr(Str.trimStart(parts._1())).unwrapOr(1000);
        }
        return sum;
    }

    /** Every place of a piece in a text, found one after the other in what is left. */
    public static long places(String text, String piece) {
        long sum = 0;
        long from = 0;
        for (Option<Long> at = Str.find(text, piece); at.isSome(); at = Str.find(Str.splitAt(text, from)._1(), piece)) {
            sum = sum * 31 + at.unwrap() + 1;
            from += at.unwrap() + Str.len(piece);
        }
        return sum;
    }

    /** Gives a text away from the middle of a loop, or after it; another text is read until then. */
    public static String joined(String part, int most) {
        RustString all = new RustString();
        RustString last = new RustString();
        for (int round = 0; round < 1000; round++) {
            all.pushStr(part);
            if (all.len() > most) return all.asStr();
            last.clear();
            last.pushStr(all.asStr());
            if (Str.isEmpty(part)) break;
        }
        last.push('.');
        return last.asStr();
    }

    public static long words(String text, int least) {
        long longest = Str.splitWhitespace(text).map(word -> Str.len(word)).fold(0L, (most, length) -> length > most ? length : most);
        long many = Str.splitWhitespace(text).filter(word -> Str.len(word) >= least).count();
        long ascii = Str.splitAsciiWhitespace(text).rev().fold(0L, (sum, word) -> sum * 7 + Str.len(word));
        return longest * 1000 + many * 100 + ascii;
    }

    public static long chars(String text) {
        long sum = 0;
        StrChars chars = Str.chars(text);
        for (Option<Integer> ch = chars.next(); ch.isSome(); ch = chars.nextBack()) sum = sum * 31 + ch.unwrap() + Str.len(chars.asStr());
        sum = Str.charIndices(text).filter(item -> Char.isAlphabetic(item._1())).fold(sum, (total, item) -> total * 31 + item._0());
        sum += Str.bytes(text).rev().take(3L).map(value -> (long) value).fold(0L, (total, value) -> total * 5 + value);
        return sum * 31 + Str.encodeUtf16(text).count();
    }

    /** Every kind of pattern, from both ends. */
    public static long patterns(String text, int separator) {
        int[] asked = {0};
        StrSplit parts = Str.splitChar(text, separator);
        long sum = 0;
        for (Option<String> part = parts.nextBack(); part.isSome(); part = parts.next()) sum = sum * 13 + Str.len(part.unwrap());
        sum = sum * 31 + Str.rsplitn(text, 2, "a").map(part -> Str.len(part)).fold(0L, (total, value) -> total * 17 + value);
        sum = sum * 31 + Str.matchIndicesBy(text, ch -> ch == separator || ch == 'b').fold(0L, (total, item) -> total * 3 + item._0());
        sum = sum * 31 + Str.find(text, "b").unwrapOr(-1L) + Str.rfindChar(text, separator).unwrapOr(-2L);
        sum = sum * 31 + Str.findBy(text, ch -> {
            asked[0]++;
            return ch > 'm';
        }).unwrapOr(-3L) * 10 + asked[0];
        sum = sum * 31 + Str.len(Str.trimMatchesChar(text, 'a')) * 10 + Str.len(Str.trimStartMatches(text, "a"));
        return sum * 31 + (Str.endsWith(text, "a") ? 1 : 0) + Str.stripPrefix(text, "a").map(rest -> Str.len(rest)).unwrapOr(50L);
    }

    public static String changed(String text, String from, String to) {
        RustString result = Str.toUppercase(text);
        result.pushStr("/");
        RustString lower = Str.toLowercase(text);
        result.pushStr(lower.asStr());
        result.push('/');
        RustString replaced = Str.replace(text, from, to);
        result.pushStr(replaced.asStr());
        RustString once = Str.replacenBy(text, ch -> ch == 'a' || ch == 0xE9, to, 1);
        result.pushStr(once.asStr());
        RustString twice = Str.repeat(Str.trim(text), 2);
        result.pushStr(twice.asStr());
        result.extend(Str.escapeDebug(text));
        return result.asStr();
    }

    /** A view is returned where Rust has one: no text is copied before the last line. */
    public static String cut(String text, long from, long to) {
        Option<String> part = Str.get(text, new Tuple2<>(Bound.included(from), Bound.excluded(to)));
        String held = part.unwrapOr("none");
        var halves = Str.splitAt(held, Str.floorCharBoundary(held, Str.len(held) / 2));
        RustString result = Str.toOwned(halves._1());
        result.pushStr(halves._0());
        return result.asStr();
    }

    /** Lambdas that write an array of the method: it is one array, as in Java. */
    public static long counted(String text) {
        int[] seen = {0, 1};
        long found = seen[0] + Str.findBy(text, ch -> {
            seen[0]++;
            return ch == ',';
        }).unwrapOr(40L) * 100 + seen[0];
        long spaces = Str.chars(text).filter(ch -> {
            seen[1] = seen[1] * 3 + ch;
            return ch == ' ';
        }).count();
        return (found * 31 + spaces) * 31 + seen[0] + seen[1];
    }

    public static long index(String text, long from) {
        return Str.len(Str.index(text, new Tuple2<>(Bound.included(from), Bound.unbounded())));
    }

    /** Java's own String methods in native code: lengths, indexes and the order in UTF-16 units, and Java's hash. */
    public static long javaString(String text, String other) {
        long result = text.length() * 1000L + other.length();
        result = result * 7 + (text.isEmpty() ? 1 : 0) + (text.startsWith(other) ? 2 : 0) + (text.endsWith(other) ? 4 : 0);
        result = result * 1009 + text.indexOf(other) + 1;
        result = result * 31 + Integer.signum(text.compareTo(other)) + 1;
        result = result * 1013 + Math.abs(text.compareTo(other) % 1000);
        return result * 31 + text.hashCode() + "😀é".length() + "abc".hashCode();
    }

    /** The UTF-16 unit at an index, as Java's charAt: a bad index throws StringIndexOutOfBoundsException. */
    public static int unitAt(String text, int index) {
        return text.charAt(index);
    }

    /** Java's substring in UTF-16 units, as a view of the text; a bad range throws StringIndexOutOfBoundsException. */
    public static String cutJava(String text, int begin, int end) {
        return end == Integer.MIN_VALUE ? text.substring(begin) : text.substring(begin, end);
    }
}
