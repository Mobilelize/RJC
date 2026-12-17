package demo.nativejar.collections;

import dev.rjc.rust.alloc.vec.VecI32;
import dev.rjc.rust.alloc.vec.VecU8;
import dev.rjc.rust.core.ops.range.RangeInclusiveUSize;
import dev.rjc.rust.core.ops.range.RangeUSize;
import dev.rjc.rust.core.option.Option;
import dev.rjc.rust.core.result.Result;
import dev.rjc.rust.core.slice.GetDisjointMutError;
import dev.rjc.rust.primitive.slice.SliceMutI32;
import dev.rjc.rust.primitive.slice.SliceMutU8;
import dev.rjc.rust.std.collections.hash_map.HashMapI32;
import dev.rjc.runtime.Place;

/** Native methods that hold several mutable borrows of one vector or map at once (Rust's get_disjoint_mut). */
public final class Disjoint {
    private Disjoint() {}

    /** Rotates three elements in place. */
    public static long elements(int count, long first, long second, long third) {
        VecI32 values = new VecI32();
        for (int index = 0; index < count; index++) values.push(index * 10);
        long changed = 0;
        Result<Place<Integer>[], GetDisjointMutError> held = values.asMutSlice().getDisjointMut(first, second, third);
        if (held.isErr()) return -1;
        Place<Integer>[] places = held.unwrap();
        int kept = places[0].get();
        places[0].set(places[1].get());
        places[1].set(places[2].get());
        places[2].set(kept + 1);
        for (int index = 0; index < places.length; index++) changed = changed * 100 + places[index].get();
        for (Place<Integer> place : places) place.set(place.get() + 5);
        return values.asSlice().iter().fold(changed, (total, value) -> total * 31 + value);
    }

    /** A range and the element after it, through slices; an inclusive range of a vector of bytes. */
    public static long ranges(int count, long start, long middle, long end) {
        VecI32 values = new VecI32();
        VecU8 bytes = new VecU8();
        for (int index = 0; index < count; index++) {
            values.push(index * 10);
            bytes.push((byte) (index * 40));
        }
        long answer = 0;
        Result<SliceMutI32[], GetDisjointMutError> held = values.asMutSlice().getDisjointMut(new RangeUSize(start, middle), new RangeUSize(middle, end));
        if (held.isOk()) {
            SliceMutI32[] parts = held.unwrap();
            parts[0].fill(3);
            parts[1].reverse();
            answer = parts[0].len() * 100 + parts[1].len();
        }
        RangeInclusiveUSize whole = new RangeInclusiveUSize(start, end);
        Result<SliceMutU8[], GetDisjointMutError> one = bytes.asMutSlice().getDisjointMut(whole);
        if (one.isOk()) {
            SliceMutU8[] parts = one.unwrap();
            for (SliceMutU8 part : parts) part.fill((byte) 200);
        }
        answer = bytes.asSlice().iter().fold(answer, (total, value) -> total * 31 + value);
        return values.asSlice().iter().fold(answer, (total, value) -> total * 31 + value);
    }

    /** The values of three keys, one of which is absent. Two equal keys that are present panic. */
    public static long keys(int count, int first, int second) {
        HashMapI32<Long> map = new HashMapI32<>();
        for (int index = 0; index < count; index++) map.insert(index, index * 7L);
        long answer;
        {
            Option<Place<Long>>[] places = map.getDisjointMut(first, second, -1);
            answer = (places[0].isSome() ? 1 : 0) + (places[2].isSome() ? 10 : 0);
            for (int index = 0; index < places.length; index++) {
                if (places[index].isSome()) places[index].unwrap().set(1000L + index);
            }
        }
        for (int index = 0; index < count; index++) answer = answer * 31 + map.get(index).unwrapOr(-1L);
        return answer;
    }

    /** An index past the array of borrows is Java's exception. */
    public static int outside(int index) {
        VecI32 values = new VecI32();
        for (int value = 0; value < 4; value++) values.push(value);
        Place<Integer>[] places = values.asMutSlice().getDisjointMut(1, 3).unwrap();
        places[index].set(places[index + 1].get() + 40);
        return places[index].get();
    }
}
