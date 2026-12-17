package demo.nativejar.iterators;

import dev.rjc.rust.alloc.vec.VecI32;
import dev.rjc.rust.alloc.vec.VecU16;
import dev.rjc.rust.alloc.vec.VecU8;
import dev.rjc.rust.core.iter.Iterator;
import dev.rjc.rust.core.time.Duration;
import dev.rjc.rust.primitive.Char;
import dev.rjc.rust.primitive.U8;

/** The iterators Rust returns for a char, a byte, bytes and UTF-16 units, and flatten: Rust's own in native code. */
public final class TextIterators {
    private TextIterators() {}

    /** The chars of a char in both cases and of its three escapes. */
    public static long letters(int c) {
        long sum = 0;
        var lower = Char.toLowercase(c);
        sum = sum * 31 + lower.len();
        for (var item = lower.next(); item.isSome(); item = lower.next()) sum = sum * 31 + item.unwrap();
        var upper = Char.toUppercase(c);
        for (var item = upper.nextBack(); item.isSome(); item = upper.nextBack()) sum = sum * 31 + item.unwrap();
        var unicode = Char.escapeUnicode(c);
        for (var item = unicode.next(); item.isSome(); item = unicode.next()) sum = sum * 31 + item.unwrap();
        var plain = Char.escapeDefault(c);
        sum = sum * 31 + plain.len();
        return sum * 31 + Char.escapeDebug(c).count();
    }

    /** The escape of a byte and of some bytes, and the runs of valid UTF-8 in them. */
    public static long bytes(int first, int second) {
        long sum = U8.escapeAscii((byte) first).count();
        VecU8 data = new VecU8();
        data.push((byte) 'a');
        data.push((byte) first);
        data.push((byte) second);
        data.push((byte) 'b');
        var escaped = data.asSlice().escapeAscii();
        for (var item = escaped.next(); item.isSome(); item = escaped.next()) sum = sum * 31 + item.unwrap();
        var chunks = data.asSlice().utf8Chunks();
        for (var item = chunks.next(); item.isSome(); item = chunks.next()) {
            var chunk = item.unwrap();
            sum = sum * 31 + chunk.invalid().len();
        }
        return sum;
    }

    /** The chars of three UTF-16 units; an unpaired surrogate counts as its unit, negative. */
    public static long units(int first, int second, int third) {
        VecU16 data = new VecU16();
        data.push((char) first);
        data.push((char) second);
        data.push((char) third);
        long sum = 0;
        var chars = Char.decodeUtf16(data.asSlice().iter().copied());
        for (var item = chars.next(); item.isSome(); item = chars.next()) {
            var decoded = item.unwrap();
            if (decoded.isOk()) sum = sum * 31 + decoded.unwrap();
            else sum = sum * 31 - decoded.unwrapErr().unpairedSurrogate();
        }
        return sum;
    }

    /** Seconds as a Duration, or -1 for a value that has none: Rust's error instead of a panic. */
    public static long nanos(double seconds) {
        var made = Duration.tryFromSecsF64(seconds);
        return made.isOk() ? made.unwrapOr(Duration.ZERO).subsecNanos() : -1;
    }

    /** The elements of the windows of two, one after the other. */
    public static long flattened(int count) {
        VecI32 values = new VecI32();
        for (int index = 0; index < count; index++) values.push(index * 5 - 7);
        return Iterator.flatten(values.asSlice().windows(2)).fold(0L, (sum, value) -> sum * 3 + value);
    }
}
