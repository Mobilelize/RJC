package demo.nativejar.collections;

import dev.rjc.rust.alloc.vec.VecF64;
import dev.rjc.rust.alloc.vec.VecI32;
import dev.rjc.rust.alloc.vec.VecSplice;
import dev.rjc.rust.alloc.vec.VecU16;
import dev.rjc.rust.alloc.vec.VecU8;
import dev.rjc.rust.core.ops.Bound;
import dev.rjc.rust.core.option.Option;
import dev.rjc.rust.core.ops.range.RangeI32;
import dev.rjc.rust.primitive.Tuple2;

/** Native methods that replace a part of a vector by other elements (Rust's Vec::splice). */
public final class Splicing {
    private Splicing() {}

    /** The elements, length and capacity after replacing start..end by {@code fresh} elements, and what was removed. */
    public static long replace(int count, int start, int end, int fresh) {
        VecI32 values = new VecI32();
        for (int index = 0; index < count; index++) values.push(index);
        VecSplice<Integer> removed = values.splice(new Tuple2<>(Bound.included((long) start), Bound.excluded((long) end)),
                new RangeI32(100, 100 + fresh));
        long sum = removed.len();
        Option<Integer> item = removed.nextBack();
        while (item.isSome()) {
            sum = sum * 31 + item.unwrap();
            item = removed.next();
        }
        sum = sum * 31 + values.capacity();
        values.push(-1);
        return values.asSlice().iter().fold(sum * 31 + values.len(), (total, value) -> total * 31 + value);
    }

    /** A replacement whose length is not known before it ran; the removed elements are not looked at. */
    public static long filtered(int count, int start, int keep) {
        VecI32 values = new VecI32();
        for (int index = 0; index < count; index++) values.push(index * 3);
        int limit = keep;
        values.splice(new Tuple2<>(Bound.included((long) start), Bound.included((long) start)),
                new RangeI32(0, 40).filter(value -> value % 5 < limit).map(value -> value * 7));
        return values.asSlice().iter().fold(values.len() * 1000 + values.capacity(), (total, value) -> total * 31 + value);
    }

    /** Unsigned and floating elements, replaced by those of another vector. */
    public static long kinds(int count, int start) {
        VecU8 bytes = new VecU8();
        VecU16 chars = new VecU16();
        VecF64 reals = new VecF64();
        VecU8 other = new VecU8();
        for (int index = 0; index < count; index++) {
            bytes.push((byte) (index * 50));
            chars.push((char) (index * 20000));
            reals.push(index * 0.5);
            other.push((byte) (200 + index));
        }
        long sum = bytes.splice(new Tuple2<>(Bound.unbounded(), Bound.excluded((long) start)), other.asSlice())
                .fold(0L, (total, value) -> total * 31 + value);
        sum = bytes.asSlice().iter().fold(sum, (total, value) -> total * 31 + value);
        sum = chars.splice(new Tuple2<>(Bound.included((long) start), Bound.unbounded()), new RangeI32(65, 70).map(value -> (char) (int) value))
                .fold(sum, (total, value) -> total * 31 + value);
        sum = chars.asSlice().iter().fold(sum, (total, value) -> total * 31 + value);
        reals.splice(new Tuple2<>(Bound.excluded((long) start - 1), Bound.unbounded()), new RangeI32(0, start).map(value -> value * 0.25));
        return sum * 31 + (long) (reals.asSlice().iter().fold(0.0, (total, value) -> total * 1.5 + value) * 1024);
    }

    /** A replacement that fails while it is read ends the method with its exception. */
    public static long failing(int count, int zero) {
        VecI32 values = new VecI32();
        for (int index = 0; index < count; index++) values.push(index);
        values.splice(new Tuple2<>(Bound.included(1L), Bound.excluded(2L)), new RangeI32(0, 4).map(value -> 100 / (value - zero)));
        return values.asSlice().iter().fold(values.len(), (total, value) -> total * 31 + value);
    }
}
