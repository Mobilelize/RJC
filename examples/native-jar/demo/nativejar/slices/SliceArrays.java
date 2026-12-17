package demo.nativejar.slices;

import dev.rjc.runtime.Place;
import dev.rjc.rust.alloc.vec.VecF32;
import dev.rjc.rust.alloc.vec.VecI32;
import dev.rjc.rust.alloc.vec.VecU8;
import dev.rjc.rust.alloc.vec.VecU32;
import dev.rjc.rust.core.ops.Bound;
import dev.rjc.rust.core.option.Option;
import dev.rjc.rust.primitive.arrays.ArraysI32;
import dev.rjc.rust.primitive.arrays.ArraysMutU32;
import dev.rjc.rust.primitive.slice.SliceI32;
import dev.rjc.rust.primitive.slice.SliceMutI32;
import dev.rjc.rust.primitive.slice.SliceMutU32;
import dev.rjc.rust.primitive.slice.SliceU8;
import dev.rjc.rust.primitive.Tuple2;

/** Native methods with slices of arrays, selection, get_mut, and slices that are shortened in place. */
public final class SliceArrays {
    private SliceArrays() {}

    private static long hash(long hash, SliceI32 values) {
        return values.iter().fold(hash * 31 + values.len(), (total, value) -> total * 31 + value);
    }

    private static void fill(VecI32 values, int count) {
        for (int index = 0; index < count; index++) values.push(index * 37 % 23 - 5);
    }

    public static long chunks(int count) {
        VecI32 values = new VecI32();
        fill(values, count);
        var split = values.asSlice().asChunks(4);
        ArraysI32 arrays = split._0();
        long answer = hash(arrays.len(), split._1());
        for (long index = 0; index < arrays.len(); index++) answer = hash(answer, arrays.get(index).unwrap());
        var each = arrays.iter();
        for (var part = each.nextBack(); part.isSome(); part = each.nextBack()) answer = hash(answer, part.unwrap());
        if (!arrays.isEmpty()) answer = hash(answer, arrays.asFlattened());
        VecI32 whole = arrays.concat();
        VecI32 joined = arrays.join(count);
        VecI32 between = arrays.joinSlice(values.asSlice().splitAt(count / 2)._0());
        answer = hash(hash(hash(answer, whole.asSlice()), joined.asSlice()), between.asSlice());
        answer = answer * 31 + whole.capacity() + joined.capacity() * 100 + between.capacity() * 10000;
        var last = values.asSlice().asRchunks(3);
        return hash(hash(answer, last._0()), last._1().asFlattened());
    }

    public static long chunksMut(int count) {
        VecU32 values = new VecU32();
        for (int index = 0; index < count; index++) values.push(index - 3);
        var split = values.asMutSlice().asChunksMut(2);
        ArraysMutU32 pairs = split._0();
        for (long index = 0; index < pairs.len(); index++) pairs.getMut(index).unwrap().swap(0, 1);
        pairs.iterMut().forEach(pair -> pair.set(0, 9));
        SliceMutU32 rest = split._1();
        if (rest.len() > 0) rest.set(0, -7);
        SliceMutU32 all = values.asMutSlice().asRchunksMut(5)._1().asFlattenedMut();
        if (all.len() > 0) all.set(0, 70);
        return values.asSlice().iter().fold(1L, (total, value) -> total * 31 + value);
    }

    public static long windows(int count) {
        VecU8 values = new VecU8();
        for (int index = 0; index < count; index++) values.push((byte) (index * 67));
        var windows = values.asSlice().arrayWindows(3);
        long answer = windows.sizeHint()._0();
        Option<SliceU8> back = windows.nextBack();
        if (back.isSome()) answer = answer * 31 + back.unwrap().index(0);
        return windows.map(window -> window.index(0) * 3 - window.index(2)).fold(answer, (total, value) -> total * 31 + value);
    }

    /** The selected element, and how many on each side are on the wrong one: none. */
    public static long select(int count, int index) {
        VecI32 values = new VecI32();
        fill(values, count);
        SliceMutI32 all = values.asMutSlice();
        var parts = all.selectNthUnstable(index);
        int middle = parts._1().get();
        long wrong = parts._0().iter().filter(value -> value > middle).count() + parts._2().iter().filter(value -> value < middle).count();
        parts._1().set(middle + 1);
        int down = all.selectNthUnstableBy(index, (a, b) -> dev.rjc.rust.primitive.I32.cmp(b, a))._1().get();
        int keyed = all.selectNthUnstableByKey(index, value -> value * value)._1().get();
        return ((wrong * 1000 + middle) * 1000 + down) * 1000 + keyed * keyed;
    }

    public static float element(int count, int index) {
        VecF32 values = new VecF32();
        for (int at = 0; at < count; at++) values.push(at * 1.5f);
        Option<Place<Float>> place = values.asMutSlice().getMut(index);
        if (place.isNone()) return -1;
        Place<Float> held = place.unwrap();
        held.set(held.get() + 0.25f);
        return values.asSlice().iter().fold(0f, (total, value) -> total * 2 + value);
    }

    private static int head(Place<SliceI32> rest) {
        return SliceI32.splitOffFirst(rest).unwrapOr(-100);
    }

    /** A slice read from both ends: each call shortens the slice in the place. */
    public static long cursor(int count, long at) {
        VecI32 values = new VecI32();
        fill(values, count);
        SliceI32 whole = values.asSlice();
        Place<SliceI32> rest = Place.holding(whole);
        long answer = head(rest);
        answer = answer * 31 + SliceI32.splitOffLast(rest).unwrapOr(-200);
        Bound<Long> none = Bound.unbounded();
        var front = SliceI32.splitOff(rest, new Tuple2<>(none, Bound.excluded(at)));
        if (front.isSome()) answer = hash(answer, front.unwrap());
        answer = hash(answer, rest.get());
        var back = SliceI32.splitOff(rest, new Tuple2<>(Bound.included(1L), none));
        if (back.isSome()) answer = hash(answer, back.unwrap());
        while (true) {
            Option<Integer> next = SliceI32.splitOffFirst(rest);
            if (next.isNone()) break;
            answer = answer * 31 + next.unwrap();
        }
        return hash(answer, rest.get()) * 31 + whole.len();
    }

    public static long cursorMut(int count) {
        VecI32 values = new VecI32();
        fill(values, count);
        Place<SliceMutI32> rest = Place.holding(values.asMutSlice());
        var first = SliceMutI32.splitOffFirstMut(rest);
        var last = SliceMutI32.splitOffLastMut(rest);
        Bound<Long> none = Bound.unbounded();
        var two = SliceMutI32.splitOffMut(rest, new Tuple2<>(none, Bound.included(1L)));
        if (two.isSome()) two.unwrap().fill(8);
        if (last.isSome()) last.unwrap().set(1000);
        if (first.isSome()) first.unwrap().set(2000);
        return hash(3, values.asSlice());
    }

    /** Option's functions of &mut self on a local variable. */
    public static long taken(int value, int count) {
        Place<Option<Integer>> slot = Place.holding(value > 0 ? Option.some(value) : Option.<Integer>none());
        long answer = 0;
        for (int index = 0; index < count; index++) {
            answer = answer * 31 + Option.take(slot).unwrapOr(-9);
            if (index % 2 == 0) answer = answer * 31 + Option.replace(slot, index).unwrapOr(-8);
            Place<Integer> inside = Option.getOrInsert(slot, 50);
            inside.set(inside.get() + 1);
        }
        Place<Long> counter = Place.holding(answer);
        counter.set(counter.get() * 7);
        return counter.get() + slot.get().unwrapOr(-1);
    }
}
