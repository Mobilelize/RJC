package demo.nativejar.values;

import dev.rjc.runtime.Place;
import dev.rjc.rust.alloc.collections.btree_map.BTreeMapU32;
import dev.rjc.rust.alloc.collections.linked_list.LinkedListU16;
import dev.rjc.rust.alloc.collections.vec_deque.VecDequeU32;
import dev.rjc.rust.alloc.vec.VecF64;
import dev.rjc.rust.alloc.vec.VecI32;
import dev.rjc.rust.alloc.vec.VecU32;
import dev.rjc.rust.alloc.vec.VecU8;
import dev.rjc.rust.core.ops.Bound;
import dev.rjc.rust.core.option.Option;
import dev.rjc.rust.primitive.slice.SliceMutI32;
import dev.rjc.rust.primitive.Tuple2;
import dev.rjc.rust.std.collections.hash_map.HashMapI32;

/** Rust's {@code &mut T} to one element, a {@link Place} in Java: results, pairs, iterators and closures. */
public final class Places {
    private Places() {}

    /** iter_mut in a loop, from the back, and with the index of each element. */
    public static long doubled(int count) {
        VecI32 values = new VecI32();
        fill(values, count);
        var items = values.asMutSlice().iterMut();
        for (var item = items.next(); item.isSome(); item = items.next()) {
            Place<Integer> place = item.unwrap();
            place.set(place.get() * 2);
        }
        values.asMutSlice().iterMut().rev().take(3L).forEach(place -> place.set(place.get() + 100));
        values.asMutSlice().intoIter().enumerate().forEach(pair -> pair._1().set(pair._1().get() ^ (int) (long) pair._0()));
        var rest = values.asMutSlice().iterMut();
        long length = rest.len();
        var third = rest.nth(2L);
        if (third.isSome()) bump(third.unwrap(), 1000);
        var last = rest.nthBack(0L);
        if (last.isSome()) bump(last.unwrap(), 5);
        length = length * 31 + rest.asSlice().len();
        SliceMutI32 middle = rest.intoSlice();
        if (middle.len() > 0) middle.set(0, -1);
        return length * 31 + hash(values);
    }

    /** Both halves of split_at_mut are written in turn, which one borrow of the slice does not allow. */
    public static long halves(int count) {
        VecI32 values = new VecI32();
        fill(values, count);
        var halves = values.asMutSlice().splitAtMut(count / 2);
        SliceMutI32 left = halves._0();
        SliceMutI32 right = halves._1();
        for (int at = 0; at < left.len(); at++) {
            int kept = left.index(at);
            left.set(at, right.index(at));
            right.set(at, kept * 3);
        }
        var parts = values.asMutSlice().splitFirstChunkMut(2);
        if (parts.isSome()) {
            var pair = parts.unwrap();
            pair._0().set(1, pair._0().index(0) + (int) pair._1().len());
            if (pair._1().len() > 0) pair._1().set(0, pair._0().index(1));
        }
        return hash(values);
    }

    /** The first and last element, alone and beside the rest of the slice, of unsigned elements. */
    public static long ends(int count) {
        VecU32 values = new VecU32();
        for (int i = 0; i < count; i++) values.push(i - 2);
        var first = values.asMutSlice().firstMut();
        if (first.isSome()) first.unwrap().set(-7);
        var split = values.asMutSlice().splitLastMut();
        if (split.isSome()) {
            var pair = split.unwrap();
            Place<Integer> last = pair._0();
            last.set(last.get() + (int) pair._1().len());
            if (pair._1().len() > 1) pair._1().set(1, last.get() + 1);
        }
        long hash = 0;
        for (int i = 0; i < count; i++) hash = hash * 31 + values.asSlice().index(i);
        VecU8 bytes = new VecU8();
        for (int i = 0; i < count; i++) bytes.push((byte) (i * 90));
        bytes.asMutSlice().iterMut().forEach(place -> place.set((byte) (place.get() - 1)));
        VecF64 reals = new VecF64();
        for (int i = 0; i < count; i++) reals.push(i * 0.5);
        reals.asMutSlice().iterMut().zip(bytes.asSlice().iter()).forEach(pair -> pair._0().set(pair._0().get() + pair._1()));
        return hash * 31 + (long) (reals.asSlice().iter().fold(0.0, (sum, value) -> sum * 3 + value) * 4);
    }

    /** The &mut of a deque and of a linked list. */
    public static long queues(int count) {
        VecDequeU32 deque = new VecDequeU32();
        LinkedListU16 list = new LinkedListU16();
        for (int i = 0; i < count; i++) {
            deque.pushBack(i);
            deque.pushFront(-i);
            list.pushBack((char) (65000 + i * 100));
        }
        var front = deque.frontMut();
        if (front.isSome()) front.unwrap().set(11);
        var back = deque.backMut();
        if (back.isSome()) bump(back.unwrap(), 12);
        var one = deque.getMut(1L);
        if (one.isSome()) one.unwrap().set(13);
        deque.iterMut().forEach(place -> place.set(place.get() * 3));
        if (count > 1) deque.rangeMut(new Tuple2<>(Bound.included(1L), Bound.excluded(3L))).forEach(place -> place.set(place.get() - 1));
        var slices = deque.asMutSlices();
        if (slices._0().len() > 0 && slices._1().len() > 0) slices._0().set(0, slices._1().index(0));
        var head = list.frontMut();
        if (head.isSome()) head.unwrap().set('a');
        var tail = list.backMut();
        if (tail.isSome()) tail.unwrap().set('z');
        var chars = list.iterMut();
        for (var item = chars.nextBack(); item.isSome(); item = chars.nextBack()) {
            var place = item.unwrap();
            place.set((char) (place.get() + 1));
        }
        return deque.iter().fold(0L, (sum, value) -> sum * 31 + value) * 31 + list.iter().fold(0L, (sum, value) -> sum * 31 + value);
    }

    /** The &mut of the values of both maps. A hash map's order is its own, so the sums do not depend on it. */
    public static long maps(int count) {
        BTreeMapU32<Long> tree = new BTreeMapU32<>();
        HashMapI32<Long> table = new HashMapI32<>();
        for (int i = 0; i < count; i++) {
            tree.insert(i - 2, (long) i);
            table.insert(i, i * 10L);
        }
        var found = tree.getMut(-1);
        if (found.isSome()) found.unwrap().set(50L);
        tree.iterMut().forEach(entry -> entry._1().set(entry._1().get() * 7 + entry._0()));
        tree.valuesMut().take(2L).forEach(value -> value.set(value.get() + 1));
        var range = tree.rangeMut(new Tuple2<>(Bound.included(1), Bound.unbounded()));
        for (var item = range.next(); item.isSome(); item = range.next()) {
            var entry = item.unwrap();
            Place<Long> value = entry._1();
            value.set(value.get() - entry._0());
        }
        table.valuesMut().forEach(value -> value.set(value.get() + 1));
        table.iterMut().forEach(entry -> entry._1().set(entry._1().get() * entry._0()));
        return tree.values().fold(0L, (sum, value) -> sum * 31 + value) * 31 + table.values().fold(0L, (sum, value) -> sum + value);
    }

    /** scan: running sums until one passes the limit, and a state that is an Option. */
    public static long running(int count, long limit) {
        VecI32 values = new VecI32();
        fill(values, count);
        long hash = values.asSlice().iter().scan(0L, (sum, value) -> {
            sum.set(sum.get() + value);
            return sum.get() > limit ? Option.none() : Option.some(sum.get());
        }).fold(7L, (made, sum) -> made * 31 + sum);
        Option<Integer> none = Option.none();
        return values.asSlice().iter().scan(none, (before, value) -> {
            int old = Option.replace(before, value).unwrapOr(-1);
            return Option.some((long) old * value);
        }).fold(hash, (made, product) -> made * 31 + product);
    }

    /** Option's functions of &mut self on an Option held by a map. */
    public static long slots(int count) {
        HashMapI32<Option<Long>> slots = new HashMapI32<>();
        long hash = 0;
        for (int i = 0; i < count; i++) {
            Option<Long> none = Option.none();
            Place<Option<Long>> slot = slots.entry(i % 3).orInsert(none);
            hash = hash * 31 + Option.getOrInsert(slot, 5L).get();
            Place<Long> inside = Option.getOrInsertWith(slot, () -> 6L);
            inside.set(inside.get() + i);
            var held = Option.asMut(slot);
            if (held.isSome()) held.unwrap().set(9L + i);
            Option.iterMut(slot).forEach(place -> place.set(place.get() * 2));
            hash = hash * 31 + Option.takeIf(slot, place -> place.get() % 4 == 0).unwrapOr(-3L);
            hash = hash * 31 + Option.replace(slot, 40L + i).unwrapOr(-4L);
            if (i % 2 == 0) hash = hash * 31 + Option.take(slot).unwrapOr(-5L);
            if (i % 5 == 0) Option.insert(slot, 1L).set(2L);
        }
        return hash;
    }

    private static void bump(Place<Integer> place, int by) {
        place.set(place.get() + by);
    }

    private static void fill(VecI32 values, int count) {
        for (int i = 0; i < count; i++) values.push(i * 7 - 3);
    }

    private static long hash(VecI32 values) {
        return values.asSlice().iter().fold(1L, (made, value) -> made * 31 + value);
    }
}
