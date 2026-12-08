package demo.nativejar;

import dev.rjc.rust.alloc.vec.VecI32;
import dev.rjc.rust.core.iter.Chain;
import dev.rjc.rust.core.iter.Enumerate;
import dev.rjc.rust.core.iter.Filter;
import dev.rjc.rust.core.iter.Map;
import dev.rjc.rust.core.iter.Rev;
import dev.rjc.rust.core.iter.Skip;
import dev.rjc.rust.core.iter.StepBy;
import dev.rjc.rust.core.iter.Zip;
import dev.rjc.rust.core.option.Option;
import dev.rjc.rust.core.slice.IterI32;
import dev.rjc.rust.primitive.SliceI32;
import dev.rjc.rust.primitive.Tuple2;

/**
 * Rust's iterator adapters in native code. Each chain is the Rust iterator itself: the Java type
 * {@code Skip<Integer, IterI32>} is {@code core::iter::Skip<core::slice::Iter<'_, i32>>}.
 */
public final class RustIterators {
    private RustIterators() {}

    /** Chains written as one expression: every adapter takes the iterator before it. */
    public static long consumed(int count, long n) {
        VecI32 values = new VecI32();
        for (int index = 0; index < count; index++) {
            values.push(index * 5 - 7);
        }
        SliceI32 view = values.asSlice();
        long skipped = view.iter().skip(n).count();
        long taken = view.iter().take(n).count();
        long stepped = view.iter().stepBy(n + 1).count();
        long both = view.iter().chain(view.iter().rev()).skip(n).count();
        long pairs = view.iter().zip(view.iter().skip(n)).count();
        int last = view.iter().rev().take(n + 1).last().unwrapOr(-1);
        int third = view.iter().skip(1L).stepBy(2L).nth(n).unwrapOr(-2);
        return skipped + taken * 10 + stepped * 100 + both * 1000 + pairs * 10000 + last * 100000L + third * 1000000L;
    }

    /** Adapters kept in locals and read with next() until None. */
    public static long drained(int count, long n) {
        VecI32 values = new VecI32();
        for (int index = 0; index < count; index++) {
            values.push(index * 5 - 7);
        }
        SliceI32 view = values.asSlice();
        Skip<Integer, IterI32> rest = view.iter().skip(n);
        long total = 0;
        Option<Integer> item = rest.next();
        while (item.isSome()) {
            total = total * 3 + item.unwrapOr(0);
            item = rest.next();
        }
        StepBy<Integer, Rev<Integer, IterI32>> back = view.iter().rev().stepBy(2L);
        Option<Integer> stepped = back.next();
        while (stepped.isSome()) {
            total = total * 5 + stepped.unwrapOr(0);
            stepped = back.next();
        }
        Chain<Integer, IterI32, Skip<Integer, IterI32>> joined = view.iter().chain(view.iter().skip(n));
        Option<Integer> skippedTo = joined.nth(n);
        long left = joined.count();
        return total + skippedTo.unwrapOr(-3) * 7L + left * 11;
    }

    /** Items that are tuples: enumerate and zip. */
    public static long paired(int count, long n) {
        VecI32 values = new VecI32();
        for (int index = 0; index < count; index++) {
            values.push(index * 5 - 7);
        }
        SliceI32 view = values.asSlice();
        Enumerate<Integer, Skip<Integer, IterI32>> numbered = view.iter().skip(n).enumerate();
        long total = 0;
        Option<Tuple2<Long, Integer>> entry = numbered.next();
        while (entry.isSome()) {
            Tuple2<Long, Integer> pair = entry.unwrap();
            total = total * 3 + pair._0() * 2 + pair._1();
            entry = numbered.next();
        }
        Zip<Integer, Integer, IterI32, Rev<Integer, IterI32>> mirrored = view.iter().zip(view.iter().rev());
        Option<Tuple2<Integer, Integer>> ends = mirrored.nth(n);
        long remaining = mirrored.count();
        return total + remaining * 13 + (ends.isSome() ? 1 : 0);
    }

    /**
     * Functions that take a closure. A lambda is a Rust closure in native code; it may read a
     * local of the method ({@code limit}).
     */
    public static long closures(int count, long n) {
        VecI32 values = new VecI32();
        for (int index = 0; index < count; index++) {
            values.push(index * 5 - 7);
        }
        SliceI32 view = values.asSlice();
        int limit = (int) n * 5 - 7;
        long even = view.iter().filter(v -> (v & 1) == 0).count();
        long folded = view.iter().map(v -> v * 2L + limit).fold(0L, (sum, v) -> sum * 3 + v);
        boolean all = view.iter().all(v -> v > limit - 10);
        boolean any = view.iter().skip(n).any(v -> v == limit);
        long at = view.iter().position(v -> v > limit).unwrapOr(-1L);
        int found = view.iter().rev().find(v -> v < limit).unwrapOr(-2);
        int largest = view.iter().reduce((a, b) -> a * 31 + b).unwrapOr(-3);
        long numbered = view.iter().enumerate().filter(entry -> entry._0() >= n).map(entry -> entry._1() + entry._0()).fold(0L, (sum, v) -> sum + v);
        Map<Integer, Long, Filter<Integer, IterI32>> kept = view.iter().filter(v -> v != limit).map(v -> (long) v * v);
        long total = 0;
        Option<Long> item = kept.next();
        while (item.isSome()) {
            total = total * 7 + item.unwrapOr(0L);
            item = kept.next();
        }
        return even + folded * 3 + (all ? 5 : 0) + (any ? 7 : 0) + at * 11 + found * 13L + largest * 17L + numbered * 19 + total * 23;
    }
}
