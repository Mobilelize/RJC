package demo.nativejar;

import dev.rjc.rust.alloc.vec.VecI32;
import dev.rjc.rust.alloc.vec.VecU8;

/** Rust's sort, sort_by_key, to_vec, repeat and to_ascii_uppercase on Vec slices, called as Rust's own in native code. */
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
}
