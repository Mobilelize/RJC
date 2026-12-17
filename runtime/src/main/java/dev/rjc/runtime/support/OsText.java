package dev.rjc.runtime.support;

import dev.rjc.rust.Panic;
import dev.rjc.rust.alloc.collections.TryReserveError;
import dev.rjc.rust.alloc.string.RustString;
import dev.rjc.rust.core.result.Result;
import dev.rjc.rust.primitive.Tuple0;
import dev.rjc.rust.std.ffi.OsStr;
import dev.rjc.rust.std.ffi.OsString;
import dev.rjc.rust.std.path.Path;
import dev.rjc.rust.std.path.PathBuf;

/**
 * The growable text of an {@code OsString} and a {@code PathBuf}. A Java String is UTF-16 that may hold half of a
 * surrogate pair alone, which is what a name of Windows is; Rust holds the same text in WTF-8 (core/src/wtf8.rs), and its
 * lengths and capacities count those bytes. The capacity is the number that Rust would have; the JVM reserves nothing.
 * Not a Rust item.
 */
public final class OsText {
    private static final int SMALLEST = 8;      // RawVec's first capacity for bytes

    /** The text. */
    public String text;
    /** Rust's capacity, in bytes. */
    public long capacity;

    /** A copy of a text, as Rust's {@code to_owned} makes it: exactly as large as it needs to be. */
    public OsText(String text) {
        this(text, length(text));
    }

    /** A text with a given capacity. */
    public OsText(String text, long capacity) {
        this.text = text;
        this.capacity = capacity;
    }

    /** The number of bytes of a text in WTF-8. */
    public static int length(String text) {
        int bytes = text.length();
        for (int index = 0; index < text.length(); index++) {
            char unit = text.charAt(index);
            if (unit < 0x80) continue;
            // A pair is four bytes for two chars; a half of one alone is three, as any other char from 0x800.
            if (unit < 0x800) {
                bytes++;
            } else {
                bytes += 2;
                if (Character.isHighSurrogate(unit) && index + 1 < text.length() && Character.isLowSurrogate(text.charAt(index + 1))) index++;
            }
        }
        return bytes;
    }

    /** The bytes of a text in WTF-8. */
    public static byte[] encode(String text) {
        byte[] bytes = new byte[length(text)];
        int at = 0;
        for (int index = 0; index < text.length(); ) {
            int ch = text.codePointAt(index);
            index += Character.charCount(ch);
            if (ch < 0x80) {
                bytes[at++] = (byte) ch;
                continue;
            }
            if (ch < 0x800) {
                bytes[at++] = (byte) (0xc0 | ch >> 6);
            } else {
                if (ch < 0x10000) {
                    bytes[at++] = (byte) (0xe0 | ch >> 12);
                } else {
                    bytes[at++] = (byte) (0xf0 | ch >> 18);
                    bytes[at++] = (byte) (0x80 | ch >> 12 & 0x3f);
                }
                bytes[at++] = (byte) (0x80 | ch >> 6 & 0x3f);
            }
            bytes[at++] = (byte) (0x80 | ch & 0x3f);
        }
        return bytes;
    }

    /** Whether a text is valid Unicode: no half of a surrogate pair is alone. */
    public static boolean unicode(String text) {
        return lone(text, 0) < 0;
    }

    private static int lone(String text, int from) {
        for (int index = from; index < text.length(); index++) {
            char unit = text.charAt(index);
            if (!Character.isSurrogate(unit)) continue;
            if (Character.isLowSurrogate(unit) || index + 1 == text.length() || !Character.isLowSurrogate(text.charAt(index + 1))) return index;
            index++;
        }
        return -1;
    }

    /** The text with U+FFFD in place of every half of a surrogate pair, as Rust's {@code to_string_lossy}. */
    public static String lossy(String text) {
        int at = lone(text, 0);
        if (at < 0) return text;
        StringBuilder clean = new StringBuilder(text);
        for (; at >= 0; at = lone(text, at + 1)) clean.setCharAt(at, '�');
        return clean.toString();
    }

    /** The order of the bytes, which is the order of the code points. */
    public static int compare(String left, String right) {
        int end = Math.min(left.length(), right.length());
        for (int index = 0; index < end; index++) {
            if (left.charAt(index) == right.charAt(index)) continue;
            // The second half of two pairs that start the same.
            if (index > 0 && Character.isHighSurrogate(left.charAt(index - 1)) && (Character.isLowSurrogate(left.charAt(index)) || Character.isLowSurrogate(right.charAt(index)))) index--;
            return Integer.compare(left.codePointAt(index), right.codePointAt(index));
        }
        return Integer.compare(left.length(), right.length());
    }

    /** The text with its ASCII letters in the other case. */
    public static String ascii(String text, boolean upper) {
        char[] chars = text.toCharArray();
        for (int index = 0; index < chars.length; index++) {
            char unit = chars[index];
            if (upper ? unit >= 'a' && unit <= 'z' : unit >= 'A' && unit <= 'Z') chars[index] ^= 0x20;
        }
        return new String(chars);
    }

    /** Rust's {@code len}. */
    public int length() {
        return length(text);
    }

    /** Keeps the first chars. The capacity stays. */
    public void cut(int chars) {
        text = text.substring(0, chars);
    }

    /** Rust's {@code push}. */
    public void push(String more) {
        int added = length(more);
        if (added > 0) reserve(added);
        text += more;
    }

    /** Rust's {@code reserve}. */
    public void reserve(long additional) {
        grow(additional, false);
    }

    /** Rust's {@code reserve_exact}. */
    public void reserveExact(long additional) {
        grow(additional, true);
    }

    private void grow(long additional, boolean exact) {
        int length = length();
        if (Long.compareUnsigned(additional, capacity - length) <= 0) return;
        Result<Long, TryReserveError> grown = TryReserveError.grow(length, capacity, additional, exact, SMALLEST, 1);
        if (grown.isErr()) throw new Panic("capacity overflow");
        capacity = grown.unwrap();
    }

    /** Rust's {@code try_reserve} and {@code try_reserve_exact}. */
    public Result<Tuple0, TryReserveError> tryReserve(long additional, boolean exact) {
        int length = length();
        if (Long.compareUnsigned(additional, capacity - length) > 0) {
            Result<Long, TryReserveError> grown = TryReserveError.grow(length, capacity, additional, exact, SMALLEST, 1);
            if (grown.isErr()) return Result.err(grown.unwrapErr());
            capacity = grown.unwrap();
        }
        return Result.ok(Tuple0.UNIT);
    }

    /** Rust's {@code shrink_to}; 0 is {@code shrink_to_fit}. */
    public void shrinkTo(long least) {
        long needed = Long.compareUnsigned(length(), least) > 0 ? length() : least;
        if (Long.compareUnsigned(capacity, needed) > 0) capacity = needed;
    }

    /** The text of what is {@code AsRef<OsStr>} in Rust. */
    public static String of(Object value) {
        if (value instanceof Path) return ((Path) value).text();
        if (value instanceof PathBuf) return ((PathBuf) value).asPath().text();
        if (value instanceof OsStr) return ((OsStr) value).text();
        if (value instanceof OsString) return ((OsString) value).asOsStr().text();
        if (value instanceof String) return (String) value;
        if (value instanceof RustString) return ((RustString) value).asStr();
        throw new UnsupportedOperationException(value.getClass().getName() + " is not AsRef<OsStr>: Rust does not compile this call");
    }
}
