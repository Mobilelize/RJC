package demo.nativejar.iterators;

import dev.rjc.rust.alloc.vec.VecI32;
import dev.rjc.rust.alloc.vec.VecU32;
import dev.rjc.rust.core.option.Option;

/** Adapters walked from the back: rev and next_back over map, filter, enumerate, skip, take, step_by, chain and others. */
public final class BackForms {
    private BackForms() {}

    private static void fill(VecI32 values, int count) {
        for (int index = 0; index < count; index++) values.push(index * 37 % 23 - 5);
    }

    /** map and filter, then rev: the usual chain. */
    public static long reversed(int count, int by) {
        VecI32 values = new VecI32();
        fill(values, count);
        return values.asSlice().iter().map(v -> v * by).filter(v -> v % 2 == 0).rev().fold(7L, (sum, v) -> sum * 31 + v);
    }

    /** Both ends in turn. */
    public static long ends(int count) {
        VecI32 values = new VecI32();
        fill(values, count);
        var items = values.asSlice().iter().skip(1L).take(9L).stepBy(2L).map(v -> v + 1);
        long sum = 1;
        while (true) {
            Option<Integer> back = items.nextBack();
            if (back.isNone()) return sum;
            sum = sum * 17 + back.unwrap();
            Option<Integer> front = items.next();
            if (front.isSome()) sum = sum * 13 + front.unwrap();
        }
    }

    /** The place and value of the last item above a limit. */
    public static long lastAbove(int count, int limit) {
        VecI32 values = new VecI32();
        fill(values, count);
        var found = values.asSlice().iter().enumerate().rev().find(pair -> pair._1() > limit);
        if (found.isNone()) return -1;
        var pair = found.unwrap();
        return pair._0() * 1000 + pair._1();
    }

    public static long joined(int count) {
        VecI32 left = new VecI32();
        fill(left, count);
        VecU32 right = new VecU32();
        for (int index = 0; index < count; index++) right.push(index - 2);
        long sum = left.asSlice().iter().copied().chain(left.asSlice().iter().copied()).fuse().rev().fold(1L, (total, v) -> total * 7 + v);
        Option<Integer> top = right.asSlice().iter().filter(v -> v != -1).rev().max();
        return sum * 3 + (top.isSome() ? top.unwrap() : 99);
    }
}
