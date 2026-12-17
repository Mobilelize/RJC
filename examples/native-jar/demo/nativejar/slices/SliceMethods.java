package demo.nativejar.slices;

import dev.rjc.rust.alloc.vec.VecI32;
import dev.rjc.rust.alloc.vec.VecU8;
import dev.rjc.rust.primitive.slice.SliceI32;

/** Rust's sort, sort_by_key, to_vec, repeat, to_ascii_uppercase and fixed-size chunks on Vec slices, called as Rust's own in native code. */
public final class SliceMethods {
    private SliceMethods() {}

    public static long mix(int seed, long times) {
        VecI32 values = new VecI32();
        for (int index = 0; index < 9; index++) values.push((seed * (index + 3)) % 7 - 3);
        values.asMutSlice().sortByKey(x -> x * x);
        long sum = 0;
        for (int index = 0; index < 9; index++) sum = sum * 31 + values.asSlice().index(index);
        VecI32 copy = values.asSlice().toVec();
        copy.asMutSlice().sort();
        VecI32 repeated = copy.asSlice().repeat(times);
        sum = sum * 31 + repeated.len() + repeated.capacity() * 7 + copy.asSlice().index(0);
        VecU8 text = new VecU8();
        for (int index = 0; index < 5; index++) text.push((byte) ('a' + seed + index));
        VecU8 upper = text.asSlice().toAsciiUppercase();
        return sum * 31 + upper.asSlice().index(4);
    }

    /** Rust's fixed-size chunks: N is a compile-time constant, which native code passes as first_chunk::<N>. */
    public static long chunks(int count) {
        final long PAIR = 2;
        VecI32 values = new VecI32();
        for (int index = 0; index < count; index++) values.push(index * 3 - 4);
        SliceI32 all = values.asSlice();
        long sum = 0;
        var head = all.firstChunk(PAIR);
        if (head.isSome()) sum += head.unwrap().index(1) * 7L;
        var tail = all.lastChunk(3);
        if (tail.isSome()) sum += tail.unwrap().index(0) * 11L + tail.unwrap().len();
        var split = all.splitLastChunk(1L);
        if (split.isSome()) sum += split.unwrap()._0().len() * 13L + split.unwrap()._1().index(0);
        sum += all.asArray(4).isSome() ? 1000 : 0;
        var none = all.splitFirstChunk(0);
        return sum + (none.isSome() ? none.unwrap()._1().len() * 17L : -1);
    }
}
