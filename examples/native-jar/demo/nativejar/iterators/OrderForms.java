package demo.nativejar.iterators;

import dev.rjc.rust.alloc.collections.btree_map.BTreeMapU32;
import dev.rjc.rust.alloc.collections.btree_set.BTreeSetU8;
import dev.rjc.rust.alloc.vec.VecF64;
import dev.rjc.rust.alloc.vec.VecI32;
import dev.rjc.rust.alloc.vec.VecU32;
import dev.rjc.rust.core.cmp.Ordering;
import dev.rjc.rust.core.option.Option;

/** Iterator's comparing functions on any iterator: unsigned items through adapters and collection iterators, and floats. */
public final class OrderForms {
    private OrderForms() {}

    private static long code(Option<Ordering> order) {
        if (order.isNone()) return 9;
        Ordering found = order.unwrap();
        return found.isLt() ? 1 : found.isEq() ? 2 : 3;
    }

    /** The largest and smallest of some u32 values above and below i32::MAX, through filter, rev and take. */
    public static long unsigned(int seed, int count) {
        VecU32 values = new VecU32();
        for (int index = 0; index < count; index++) values.push(seed * (index + 1) * 1_000_003);
        Option<Integer> max = values.asSlice().iter().filter(v -> v % 3 != 0).max();
        Option<Integer> min = values.asSlice().iter().rev().take(4L).min();
        boolean sorted = values.asSlice().iter().skip(1L).isSorted();
        long high = max.isSome() ? Integer.toUnsignedLong(max.unwrap()) : -1;
        long low = min.isSome() ? Integer.toUnsignedLong(min.unwrap()) : -1;
        return high * 31 + low * 7 + (sorted ? 1 : 0);
    }

    /** The same values without an adapter, and how many a filter and a filter_map let through. */
    public static long counted(int seed, int count) {
        VecU32 values = new VecU32();
        for (int index = 0; index < count; index++) values.push(seed * (index + 1) * 1_000_003);
        Option<Integer> max = values.asSlice().iter().max();
        Option<Integer> min = values.asSlice().iter().min();
        Option<Integer> last = values.asSlice().iter().filter(v -> v % 3 != 0).min();
        long odd = values.asSlice().iter().filter(v -> (v & 1) == 1).count();
        long small = values.asSlice().iter().filterMap(v -> v > 0 ? Option.some(v * 2L) : Option.<Long>none()).count();
        long rest = values.asSlice().iter().filter(v -> v > 0).skip(1L).filter(v -> v % 5 != 0).count();
        long high = max.isSome() ? Integer.toUnsignedLong(max.unwrap()) : -1;
        long low = min.isSome() ? Integer.toUnsignedLong(min.unwrap()) : -1;
        long kept = last.isSome() ? Integer.toUnsignedLong(last.unwrap()) : -1;
        return (high * 31 + low * 7 + kept) * 1000 + odd * 100 + small * 10 + rest;
    }

    /** The keys of two maps of u32, compared as Rust compares them. */
    public static long keys(int seed) {
        BTreeMapU32<Integer> a = new BTreeMapU32<>();
        BTreeMapU32<Integer> b = new BTreeMapU32<>();
        for (int index = 0; index < 4; index++) {
            a.insert(seed * index * 977_777_777, index);
            b.insert(seed * index * 977_777_777 + (index == 2 ? 1 : 0), -index);
        }
        long cmp = code(Option.some(a.keys().cmp(b.keys())));
        long lt = a.keys().lt(b.keys()) ? 1 : 0;
        Option<Integer> top = a.values().max();
        BTreeSetU8 set = new BTreeSetU8();
        set.insert((byte) (seed * 61));
        set.insert((byte) 3);
        boolean sorted = set.iter().isSorted();
        return cmp * 1000 + lt * 100 + (top.isSome() ? top.unwrap() * 10 : 0) + (sorted ? 1 : 0);
    }

    /** Floats have a partial order: NaN makes partial_cmp None and is_sorted false. */
    public static long floats(double x) {
        VecF64 left = new VecF64();
        left.push(1.0);
        left.push(x);
        VecF64 right = new VecF64();
        right.push(1.0);
        right.push(2.0);
        long order = code(left.asSlice().iter().filter(v -> true).partialCmp(right.asSlice().iter()));
        boolean sorted = left.asSlice().iter().take(2L).isSorted();
        boolean less = left.asSlice().iter().skip(0L).lt(right.asSlice().iter());
        return order * 100 + (sorted ? 10 : 0) + (less ? 1 : 0);
    }

    /** Values that Java code made: map's results are i32. */
    public static long mapped(int count) {
        VecI32 values = new VecI32();
        for (int index = 0; index < count; index++) values.push(index * 7 % 5 - 2);
        Option<Integer> max = values.asSlice().iter().map(v -> v * 3).max();
        Option<Integer> min = values.asSlice().iter().map(v -> -v).min();
        return (max.isSome() ? max.unwrap() : 99) * 100L + (min.isSome() ? min.unwrap() : 99);
    }
}
