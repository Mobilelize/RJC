package demo.nativejar.collections;

import dev.rjc.rust.alloc.collections.vec_deque.VecDequeF64;
import dev.rjc.rust.alloc.collections.vec_deque.VecDequeI32;
import dev.rjc.rust.alloc.collections.vec_deque.VecDequeU8;
import dev.rjc.rust.alloc.string.FromUtf8Error;
import dev.rjc.rust.alloc.string.RustString;
import dev.rjc.rust.alloc.string.StringDrain;
import dev.rjc.rust.alloc.vec.IntoIterI32;
import dev.rjc.rust.alloc.vec.VecI32;
import dev.rjc.rust.alloc.vec.VecU16;
import dev.rjc.rust.alloc.vec.VecU8;
import dev.rjc.rust.primitive.Char;
import dev.rjc.rust.core.char_.DecodeUtf16Error;
import dev.rjc.rust.core.ops.Bound;
import dev.rjc.rust.core.ops.range.RangeI32;
import dev.rjc.rust.core.ops.range.RangeU8;
import dev.rjc.rust.core.ops.range.RangeUSize;
import dev.rjc.rust.core.option.Option;
import dev.rjc.rust.core.str.Utf8Error;
import dev.rjc.rust.primitive.Tuple2;

/** Native methods that build and extend a VecDeque and a String from an iterator. */
public final class Collected {
    private Collected() {}

    private static long sum(VecDequeI32 values) {
        return values.iter().fold(values.len() * 1000 + values.capacity(), (total, value) -> total * 31 + value);
    }

    public static long deques(int count, int step) {
        VecDequeI32 values = VecDequeI32.fromIter(new RangeI32(0, count).map(value -> value * step));
        long answer = sum(values);
        values.popFront();
        values.pushBack(step);
        values.extend(new RangeI32(0, count / 2));
        answer = answer * 31 + sum(values);
        values.extend(new RangeI32(0, count).filter(value -> value % 3 == 0));
        answer = answer * 31 + sum(values);
        VecI32 more = new VecI32();
        more.push(count);
        more.push(step);
        values.extend(more.asSlice().iter());
        values.extend(more);
        return answer * 31 + sum(values);
    }

    /** A Vec, its iterator and a VecDeque's iterator keep their buffer, as in Rust. */
    public static long kept(int count, int taken) {
        VecI32 source = VecI32.withCapacity(count + 9);
        for (int index = 0; index < count; index++) source.push(index * 7);
        VecI32 copy = source.clone();
        copy.reserve(21);
        long answer = sum(VecDequeI32.fromIter(source));
        IntoIterI32 left = copy.intoIter();
        for (int index = 0; index < taken; index++) left.next();
        VecDequeI32 rest = VecDequeI32.fromIter(left);
        answer = answer * 31 + sum(rest);
        rest.pushFront(5);
        return answer * 31 + sum(VecDequeI32.fromIter(rest.intoIter()));
    }

    /** The same for a Vec: the buffer is kept unless less than half of it is left. */
    public static long vectors(int count, int taken) {
        VecI32 source = VecI32.withCapacity(count + 9);
        for (int index = 0; index < count; index++) source.push(index * 7);
        IntoIterI32 left = source.intoIter();
        for (int index = 0; index < taken; index++) left.next();
        VecI32 rest = VecI32.fromIter(left);
        return rest.asSlice().iter().fold(rest.len() * 1000 + rest.capacity(), (total, value) -> total * 31 + value);
    }

    public static double others(int count) {
        VecDequeF64 halves = VecDequeF64.fromIter(new RangeI32(0, count).map(value -> value / 2.0));
        halves.extend(new RangeI32(0, count).map(value -> value * 4.0));
        VecDequeU8 bytes = VecDequeU8.fromIter(new RangeU8((byte) 0, (byte) count));
        bytes.extend(new RangeU8((byte) 250, (byte) 255));
        return halves.iter().fold(0.5, (total, value) -> total * 1.5 + value) + bytes.iter().fold(0, (total, value) -> total * 3 + value);
    }

    public static String chars(int count, int first) {
        RustString text = RustString.fromIter(new RangeI32(0, count).map(value -> first + value));
        text.extend(new RangeI32(0, 3).map(value -> 'x' + value));
        VecI32 points = new VecI32();
        points.push(0x1F600);
        text.extend(points.asSlice().iter());
        return text.asStr();
    }

    public static String texts(int count, String word) {
        RustString text = RustString.fromIterStr(new RangeI32(0, count).map(value -> value % 2 == 0 ? word : "-"));
        text.extendStr(new RangeUSize(0, 2).map(value -> word));
        text.extendString(new RangeI32(0, count).map(value -> {
            RustString part = RustString.new_();
            part.push('a' + value);
            part.pushStr(word);
            return part;
        }));
        RustString joined = RustString.fromIterString(new RangeI32(0, count).map(value -> {
            RustString part = RustString.withCapacity(40);
            part.push('A' + value);
            return part;
        }));
        text.push('0' + (int) (joined.capacity() / 40));
        text.pushStr(joined.asStr());
        return text.asStr();
    }

    /** Two conversion errors of each kind compared, and a copy with its original. */
    public static int errors(int first, int second) {
        VecU8 left = new VecU8();
        for (int index = 0; index < first; index++) left.push((byte) 'a');
        left.push((byte) 0xFF);
        VecU8 right = new VecU8();
        for (int index = 0; index < second; index++) right.push((byte) 'a');
        right.push((byte) 0xFF);
        FromUtf8Error bad = RustString.fromUtf8(left).unwrapErr();
        FromUtf8Error worse = RustString.fromUtf8(right).unwrapErr();
        Utf8Error one = bad.utf8Error();
        Utf8Error two = worse.utf8Error();
        Utf8Error same = one.clone();
        int answer = (one.eq(two) ? 1 : 0) + (one.ne(two) ? 2 : 0) + (same.eq(one) ? 4 : 0);
        VecU16 units = new VecU16();
        units.push((char) (0xDC00 + first));
        units.push((char) (0xDC00 + second));
        var chars = Char.decodeUtf16(units.asSlice().iter().copied());
        DecodeUtf16Error lone = chars.next().unwrap().unwrapErr();
        DecodeUtf16Error next = chars.next().unwrap().unwrapErr();
        DecodeUtf16Error copy = lone.clone();
        return answer + (lone.eq(next) ? 8 : 0) + (lone.ne(next) ? 16 : 0) + (copy.eq(lone) ? 32 : 0);
    }

    /** What a Drain has left while it is read. */
    public static String drained(String text, int taken) {
        RustString source = RustString.new_();
        source.pushStr(text);
        RustString seen = RustString.new_();
        StringDrain drain = source.drain(new Tuple2<>(Bound.included(1L), Bound.unbounded()));
        for (int index = 0; index < taken; index++) {
            Option<Integer> next = index % 2 == 0 ? drain.next() : drain.nextBack();
            if (next.isNone()) break;
            seen.pushStr(drain.asStr());
            seen.push('|');
        }
        return seen.asStr();
    }
}
