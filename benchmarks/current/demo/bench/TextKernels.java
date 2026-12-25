package demo.bench;

import dev.rjc.rust.alloc.string.RustString;
import dev.rjc.rust.core.fmt.Fmt;
import dev.rjc.rust.primitive.I32;
import dev.rjc.rust.primitive.Str;

/**
 * Work on text with Rust's functions. Compiled by javac this is RJC on the JVM; packaged, native code. TextKernelsApp has the same work
 * on Java's String, text.rs in Rust.
 */
public final class TextKernels {
    private TextKernels() {}

    /** Nothing but the text itself: what it costs to hand it over. */
    public static long handed(String text) {
        return Str.len(text);
    }

    public static long letters(String text) {
        return Str.chars(text).count();
    }

    /** A piece that is not there. */
    public static long find(String text, String piece) {
        return Str.find(text, piece).unwrapOr(-1L);
    }

    public static long words(String text) {
        return Str.splitWhitespace(text).count();
    }

    /** Numbers with commas between them, added. */
    public static long numbers(String text) {
        return Str.splitChar(text, ',').map(part -> (long) I32.fromStr(part).unwrapOr(-1)).fold(0L, (total, value) -> total + value);
    }

    public static String upper(String text) {
        return Str.toUppercase(text).asStr();
    }

    public static String replace(String text, String from, String to) {
        return Str.replace(text, from, to).asStr();
    }

    /** A text made from many small pieces. */
    public static String built(int count) {
        RustString text = new RustString();
        for (int index = 0; index < count / 8; index++) {
            text.pushStr("item ");
            text.push('a' + index % 26);
            text.pushStr(", ");
        }
        return text.asStr();
    }

    /** Lines of about 24 letters by a format, their lengths added. */
    public static long format(int count) {
        long total = 0;
        for (int index = 0; index < count / 24; index++) {
            total += Fmt.format("row {:>6}: {:.2} [{}]", index, index * 0.37, index % 7).len();
        }
        return total;
    }
}
