package demo.nativejar;

import dev.rjc.rust.alloc.string.FromUtf16Error;
import dev.rjc.rust.alloc.string.RustString;
import dev.rjc.rust.alloc.vec.VecU16;
import dev.rjc.rust.alloc.vec.VecU8;
import dev.rjc.rust.core.option.Option;
import dev.rjc.rust.core.option.OptionIter;
import dev.rjc.rust.core.result.Result;
import dev.rjc.rust.primitive.Char;
import dev.rjc.rust.primitive.SliceMutU16;

/** Native methods that decode UTF-8 and UTF-16, and the one item of an Option or a Result. */
public final class TextForms {
    private TextForms() {}

    /** The units of two chars, decoded again: the String, or 0 when a unit was changed to a lone surrogate. */
    public static long utf16(int first, int second, boolean broken) {
        VecU16 units = new VecU16();
        char[] buffer = new char[2];
        SliceMutU16 one = Char.encodeUtf16(first, SliceMutU16.of(buffer));
        long length = one.len();
        units.extendFromSlice(one.shared());
        SliceMutU16 two = Char.encodeUtf16(second, SliceMutU16.of(buffer));
        length = length * 10 + two.len();
        units.extendFromSlice(two.shared());
        if (broken) units.push((char) 0xD83D);
        Result<RustString, FromUtf16Error> decoded = RustString.fromUtf16(units.asSlice());
        if (decoded.isErr()) return -length;
        RustString text = decoded.unwrap();
        return text.asBytes().iter().fold(length * 1000 + text.capacity(), (total, value) -> total * 31 + value);
    }

    /** Two texts at once: each call has its own storage. */
    public static String lossy(int seed, int count) {
        VecU8 bytes = new VecU8();
        for (int index = 0; index < count; index++) bytes.push((byte) (seed * 37 + index * 61));
        VecU8 valid = new VecU8();
        for (int index = 0; index < count; index++) valid.push((byte) ('a' + (seed + index) % 26));
        String decoded = RustString.fromUtf8Lossy(bytes.asSlice());
        String kept = RustString.fromUtf8Lossy(valid.asSlice());
        return seed % 2 == 0 ? decoded : kept;
    }

    public static long lengths(int seed, int count) {
        VecU8 bytes = new VecU8();
        long total = 0;
        for (int index = 0; index < count; index++) {
            bytes.push((byte) (seed * 37 + index * 61));
            String text = RustString.fromUtf8Lossy(bytes.asSlice());
            RustString copy = RustString.new_();
            copy.pushStr(text);
            total = total * 31 + copy.len();
        }
        return total;
    }

    public static long items(int value, int least) {
        Option<Integer> held = value >= least ? Option.some(value) : Option.none();
        OptionIter<Integer> one = held.iter();
        long answer = one.len();
        answer = answer * 1000 + one.nextBack().unwrapOr(-1);
        answer = answer * 1000 + one.next().unwrapOr(-2);
        Result<Integer, Integer> result = held.asRef().okOr(least);
        answer = answer * 1000 + result.iter().fold(5, (total, item) -> total * 7 + item);
        return answer * 1000 + (result.asRef().isOk() ? 1 : 2) + held.iter().count() * 10 + held.intoIter().next().unwrapOr(3);
    }
}
