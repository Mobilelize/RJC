package demo.nativejar.iterators;

import dev.rjc.rust.alloc.vec.IntoIterI32;
import dev.rjc.rust.alloc.vec.VecI32;
import dev.rjc.rust.alloc.vec.VecU32;
import dev.rjc.rust.alloc.vec.VecF64;
import dev.rjc.rust.primitive.slice.SliceF64;
import dev.rjc.rust.alloc.vec.VecI64;
import dev.rjc.rust.core.ops.range.RangeI32;
import dev.rjc.rust.primitive.I64;
import dev.rjc.rust.core.ops.range.RangeInclusiveI32;
import dev.rjc.rust.core.ops.range.RangeInclusiveI64;
import dev.rjc.rust.core.ops.range.RangeI64;
import dev.rjc.rust.core.ops.range.RangeU8;
import dev.rjc.rust.core.iter.adapters.Chain;
import dev.rjc.rust.core.ops.range.RangeInclusiveU32;
import dev.rjc.rust.core.iter.sources.RepeatN;
import dev.rjc.rust.core.iter.sources.Repeat;
import dev.rjc.rust.core.iter.sources.Empty;
import dev.rjc.rust.core.iter.sources.Once;
import dev.rjc.rust.core.cmp.Ordering;
import dev.rjc.rust.core.iter.adapters.Enumerate;
import dev.rjc.rust.core.iter.adapters.FilterMap;
import dev.rjc.rust.core.iter.adapters.Peekable;
import dev.rjc.rust.core.iter.adapters.TakeWhile;
import dev.rjc.rust.core.iter.adapters.Filter;
import dev.rjc.rust.core.iter.adapters.Map;
import dev.rjc.rust.core.iter.adapters.Rev;
import dev.rjc.rust.core.iter.adapters.Skip;
import dev.rjc.rust.core.iter.adapters.StepBy;
import dev.rjc.rust.core.iter.adapters.Zip;
import dev.rjc.rust.core.option.Option;
import dev.rjc.rust.core.slice.iter.IterI32;
import dev.rjc.rust.primitive.I32;
import dev.rjc.rust.primitive.slice.SliceI32;
import dev.rjc.rust.primitive.Tuple2;

/**
 * Rust's iterator adapters in native code. Each chain is the Rust iterator itself: the Java type
 * {@code Skip<Integer, IterI32>} is {@code core::iter::Skip<core::slice::Iter<'_, i32>>}.
 */
public final class RustIterators {
    private RustIterators() {}

    /** Exact, filtered and unbounded hints, plus a size hint that exceeds Java's signed long. */
    public static long sizeHints(int count, long limit) {
        VecI32 values = new VecI32();
        for (int index = 0; index < count; index++) values.push(index);
        var exact = values.asSlice().iter();
        long result = exact.sizeHint()._0();
        exact.next();
        result = result * 31 + exact.sizeHint()._1().unwrapOr(-1L);
        var filtered = exact.filter(value -> value > limit);
        result = result * 31 + filtered.sizeHint()._0();
        filtered.next();
        result = result * 31 + filtered.sizeHint()._1().unwrapOr(-1L);
        var repeat = Repeat.repeat(count);
        result = result * 31 + repeat.sizeHint()._0() + (repeat.sizeHint()._1().isNone() ? 2 : 0);
        var wide = new RangeInclusiveI64(Long.MIN_VALUE, limit);
        result = result * 31 + wide.sizeHint()._0();
        return result * 31 + wide.sizeHint()._1().unwrapOr(-3L);
    }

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

    /** The adapters and searches that take a closure, and peekable. */
    public static long searched(int count, long n) {
        VecI32 values = new VecI32();
        for (int index = 0; index < count; index++) {
            values.push((index * 7 + 3) % 11 - 4);
        }
        SliceI32 view = values.asSlice();
        int limit = (int) n - 2;
        long head = view.iter().takeWhile(v -> v != limit).count();
        long tail = view.iter().skipWhile(v -> v != limit).fuse().count();
        long mapped = view.iter().mapWhile(v -> v > limit ? Option.some(v * 3L) : Option.none()).fold(0L, (sum, v) -> sum * 5 + v);
        long first = view.iter().findMap(v -> v < limit ? Option.some(v - 100L) : Option.none()).unwrapOr(-1L);
        int greatest = view.iter().maxByKey(v -> v & 3).unwrapOr(-50);
        int least = view.iter().minByKey(v -> v & 3).unwrapOr(-51);
        int highest = view.iter().maxBy((a, b) -> (a >> 1) < (b >> 1) ? Ordering.Less : (a >> 1) > (b >> 1) ? Ordering.Greater : Ordering.Equal).unwrapOr(-52);
        int lowest = view.iter().minBy((a, b) -> (a >> 1) < (b >> 1) ? Ordering.Less : (a >> 1) > (b >> 1) ? Ordering.Greater : Ordering.Equal).unwrapOr(-53);
        int back = view.iter().rfind(v -> v < limit).unwrapOr(-54);
        long folded = view.iter().rfold(0L, (sum, v) -> sum * 3 + v);
        FilterMap<Integer, Long, TakeWhile<Integer, IterI32>> kept = view.iter().takeWhile(v -> v != limit + 4)
                .filterMap(v -> (v & 1) == 0 ? Option.some(v * 2L) : Option.none());
        long total = 0;
        Option<Long> item = kept.next();
        while (item.isSome()) {
            total = total * 7 + item.unwrapOr(0L);
            item = kept.next();
        }
        Peekable<Integer, IterI32> ahead = view.iter().peekable();
        int peeked = ahead.peek().unwrapOr(-55);
        int accepted = ahead.nextIf(v -> v > limit).unwrapOr(-56);
        int after = ahead.next().unwrapOr(-57);
        return head + tail * 3 + mapped * 5 + first * 7 + greatest * 11L + least * 13L + highest * 17L + lowest * 19L + back * 23L
                + folded * 29 + total * 31 + peeked * 37L + accepted * 41L + after * 43L + ahead.count() * 47;
    }

    /**
     * Iterators that are not over a slice: ranges, and the iterator that owns a vector. A vector
     * is built from an iterator with fromIter, which is what Rust's collect calls.
     */
    public static long sources(int count, long n) {
        RangeI32 numbers = new RangeI32(-3, count);
        long total = numbers.skip(1L).filter(v -> (v & 1) == 0).map(v -> v * 3L).fold(0L, (sum, v) -> sum * 3 + v);
        RangeI64 big = new RangeI64(n, 1000000000000L);
        long far = big.nth(n * 1000).unwrapOr(-1L) + big.count();
        RangeU8 bytes = new RangeU8((byte) 250, (byte) -1);
        int top = bytes.max().unwrapOr((byte) 0);
        VecI32 kept = VecI32.fromIter(new RangeI32(0, count).filter(v -> v != (int) n));
        kept.extend(new RangeI32(100, 103).rev());
        long capacity = kept.capacity();
        long length = kept.len();
        IntoIterI32 owned = kept.intoIter();
        int first = owned.next().unwrapOr(-1);
        int last = owned.nextBack().unwrapOr(-2);
        int largest = owned.max().unwrapOr(-3);
        VecI64 wide = VecI64.fromIter(new RangeI32(0, count).map(v -> v * 1000000000L));
        long mixed = wide.intoIter().fold(0L, (sum, v) -> sum * 31 ^ v);
        boolean reversed = new RangeI32(count, 0).isEmpty();
        return total + far * 3 + top * 5L + capacity * 7 + length * 11 + first * 13L + last * 17L + largest * 19L + mixed * 23
                + (reversed ? 29 : 0);
    }

    /** A method of the program, called from a lambda. */
    public static int scaled(int value, int by) {
        return value * 3 / by;
    }

    /**
     * Lambdas whose body may fail or has an effect. A fault inside a lambda ends this method with
     * that fault, as the Java exception does: a division by zero is an ArithmeticException, a
     * Rust panic is a Panic. Nothing after the failing item runs.
     */
    public static long effects(int count, long n) {
        VecI32 values = new VecI32();
        for (int index = 0; index < count; index++) {
            values.push(index * 5 - 7);
        }
        SliceI32 view = values.asSlice();
        VecI32 out = new VecI32();
        view.iter().forEach(v -> out.push(v * 2));
        long seen = view.iter().inspect(v -> out.push(v + 1)).skip(1L).count();
        int highest = view.iter().maxBy((a, b) -> I32.cmp(a, b)).unwrapOr(-1);
        long called = view.iter().map(v -> scaled(v, 4)).fold(0L, (sum, v) -> sum * 3 + v);
        // n == 2 divides by zero at the second item; a larger count reads outside the slice.
        long divided = view.iter().map(v -> 1000 / (v + (int) n)).fold(0L, (sum, v) -> sum * 7 + v);
        long read = view.iter().take(3L).map(v -> view.index((long) v + 7)).fold(0L, (sum, v) -> sum * 11 + v);
        long length = out.len();
        long last = out.pop().unwrapOr(-9);
        return seen + highest * 3L + called * 5 + divided * 7 + read * 11 + length * 13 + last * 17;
    }

    /** A method of the program, named by a method reference. */
    public static int clamped(int value) {
        return value < 0 ? 0 : value;
    }

    /**
     * Lambdas with a block of statements, and method references: to a method of the program, to a
     * function of the Rust library, and to a method of a local.
     */
    public static long blocks(int count, long n) {
        VecI32 values = new VecI32();
        for (int index = 0; index < count; index++) {
            values.push(index * 5 - 7);
        }
        SliceI32 view = values.asSlice();
        VecI32 out = new VecI32();
        view.iter().forEach(v -> {
            if (v > n) {
                out.push(v);
            } else if (v == n) {
                return;
            }
            int twice = v * 2;
            out.push(twice);
        });
        long even = view.iter().filter(v -> {
            int shifted = v + (int) n;
            return shifted > 0 && (shifted & 1) == 0;
        }).count();
        // n == 0 and n == -1 divide by zero inside the loop of the lambda.
        long weighed = view.iter().map(v -> {
            long weight = 1;
            for (int step = 0; step < 3; step++) {
                weight = weight * 3 + v / (step + (int) n);
            }
            return weight;
        }).fold(0L, (sum, v) -> sum * 5 + v);
        long kept = view.iter().map(RustIterators::clamped).fold(0L, (sum, v) -> sum * 3 + v);
        int greatest = view.iter().maxBy(I32::cmp).unwrapOr(-1);
        VecI32 copy = new VecI32();
        view.iter().rev().forEach(copy::push);
        return even + weighed * 3 + kept * 5 + greatest * 7L + out.len() * 11 + out.pop().unwrapOr(-2) * 13L
                + copy.len() * 17 + copy.pop().unwrapOr(-3) * 19L;
    }

    /**
     * start..=end, a vector or a slice given where Rust takes any IntoIterator, and a conditional
     * on two boxed lambda parameters.
     */
    public static long everyday(int count, long n) {
        VecI32 values = new VecI32();
        for (int index = 0; index < count; index++) {
            values.push(index * 5 - 7);
        }
        SliceI32 view = values.asSlice();
        RangeInclusiveI32 through = new RangeInclusiveI32(1, count);
        long sum = through.fold(0L, (total, v) -> total + v);
        RangeInclusiveI64 wide = new RangeInclusiveI64(-9223372036854775807L - 1, n);
        long reach = wide.nthBack(2L).unwrapOr(-1L) ^ wide.count();
        int greatest = view.iter().reduce((a, b) -> a > b ? a : b).unwrapOr(-3);
        VecI32 kept = VecI32.fromIter(view);
        kept.extend(new RangeInclusiveI32(7, 9));
        kept.extend(view);
        long capacity = kept.capacity();
        VecI32 more = VecI32.fromIter(new RangeI32(0, 3));
        long joined = view.iter().copied().chain(more).zip(view).fold(0L, (total, pair) -> total * 3 + pair._0() - pair._1());
        long last = kept.intoIter().chain(new RangeI32(50, 52)).last().unwrapOr(-4);
        boolean empty = new RangeInclusiveI32(count, 0).isEmpty();
        return sum + reach * 3 + greatest * 5L + capacity * 7 + joined * 11 + last * 13 + (empty ? 17 : 0);
    }

    /** Clone, ==, contains, len and Default of ranges; a clone is advanced without the original. */
    public static long ranges(int count, long n) {
        RangeI32 range = new RangeI32(-3, count);
        RangeI32 copy = range.clone();
        boolean same = range.eq(copy);
        copy.nthBack(1L);
        long lengths = range.len() * 31 + copy.len();
        boolean inside = range.contains(count - 1) && !copy.contains(count - 1) && !range.contains(count);
        RangeInclusiveI64 wide = new RangeInclusiveI64(n, n);
        RangeInclusiveI64 taken = wide.clone();
        taken.next();
        boolean spent = wide.contains(n) && !taken.contains(n) && wide.ne(taken);
        RangeI32 zero = RangeI32.default_();
        return lengths + (same ? 1000 : 0) + (range.ne(copy) ? 2000 : 0) + (inside ? 4000 : 0) + (spent ? 8000 : 0)
                + (zero.isEmpty() && zero.len() == 0 ? 16000 : 0) + I32.clamp(count, 2, 9) * 100000L + I64.rem(n, 7L) + (I32.bitand(count, 6) | I32.not(count));
    }

    /** Rust's + and an iterator's sum: no overflow for these inputs. */
    public static long summed(int count, long n) {
        VecI32 values = new VecI32();
        for (int index = 0; index < count; index++) {
            values.push(index * 5 - 7);
        }
        int slice = values.asSlice().iter().sum();
        int range = new RangeInclusiveI32(1, count).sum();
        int owned = values.intoIter().sum();
        return I32.add(slice, range) * 31L + I32.sub(owned, count) + I64.neg(n) + I32.shr(range, 1);
    }

    /** Overflow panics in every build: 21! does not fit an i64, 1 << 40 does not fit an i32. */
    public static long multiplied(int count, long n) {
        return new RangeInclusiveI64(1L, n).product();
    }

    public static long shifted(int count, long n) {
        return I32.shl(1, count) + I32.mul(count * 1000, count * 1000);
    }

    /** A clone of a vector is another vector: pushing to it leaves the first as it was. */
    public static long cloned(int count, long n) {
        VecI32 values = new VecI32();
        for (int index = 0; index < count; index++) {
            values.push(index * 5 - 7);
        }
        VecI32 copy = values.clone();
        boolean same = values.eq(copy);
        copy.push(1);
        VecI32 empty = VecI32.default_();
        return copy.len() * 10 + values.len() + (same ? 100000 : 0) + (values.ne(copy) ? 200000 : 0) + (empty.eq(values) ? 400000 : 0);
    }

    /** A vector and a slice of f64: sum, product, a closure over the items, ==, contains. */
    public static long floats(int count, long n) {
        VecF64 values = new VecF64();
        for (int index = 0; index < count; index++) {
            values.push(index * 0.5 - 1.25);
        }
        SliceF64 view = values.asSlice();
        double total = view.iter().sum();
        double doubled = view.iter().map(x -> x * 2.0).fold(0.0, (sum, x) -> sum + x);
        boolean found = view.contains(-0.25) && view.isSorted();
        VecF64 twin = values.clone();
        boolean same = values.eq(twin);
        twin.push(n * 0.5);
        double product = twin.intoIter().product();
        return (long) (total * 8.0) + (long) (doubled * 16.0) * 1000 + (found ? 7 : 0) + (long) product + (same ? 100000000L : 0);
    }

    /**
     * Lexicographic comparison of iterators, as Rust's: cmp, partial_cmp, lt/le/gt/ge, and
     * is_sorted, on vectors that differ at a chosen place or in length.
     */
    public static long compared(int count, long n) {
        VecI32 left = VecI32.withCapacity(0);
        VecI32 right = VecI32.withCapacity(0);
        for (int index = 0; index < count; index++) {
            left.push(index * 2);
            right.push(index == n ? index * 2 + 1 : index * 2);
        }
        if (n < 0) {
            right.push(7);
        }
        Ordering order = left.clone().intoIter().cmp(right.clone().intoIter());
        long sum = (order.isLt() ? 1 : 0) + (order.isGt() ? 2 : 0);
        Option<Ordering> partial = left.clone().intoIter().partialCmp(right.clone().intoIter());
        sum = sum * 5 + (partial.isSome() && partial.unwrap().isEq() ? 1 : 0);
        sum = sum * 2 + (left.clone().intoIter().lt(right.clone().intoIter()) ? 1 : 0);
        sum = sum * 2 + (left.clone().intoIter().le(right.clone().intoIter()) ? 1 : 0);
        sum = sum * 2 + (left.clone().intoIter().gt(right.clone().intoIter()) ? 1 : 0);
        sum = sum * 2 + (left.clone().intoIter().ge(right.clone().intoIter()) ? 1 : 0);
        sum = sum * 2 + (right.intoIter().isSorted() ? 1 : 0);
        // u32: -1 is u32::MAX, greater than every other value in Rust's order.
        VecU32 high = VecU32.withCapacity(0);
        VecU32 low = VecU32.withCapacity(0);
        high.push((int) n);
        low.push(count);
        sum = sum * 2 + (high.clone().intoIter().gt(low.clone().intoIter()) ? 1 : 0);
        Ordering unsigned = high.clone().intoIter().cmp(low.intoIter());
        sum = sum * 3 + (unsigned.isGt() ? 2 : unsigned.isLt() ? 1 : 0);
        return sum * 2 + (high.intoIter().isSorted() ? 1 : 0);
    }

    /**
     * The sources of core::iter (once, empty, repeat, repeat_n) from both ends, RangeInclusive's
     * start, end and into_inner as it is consumed (u32 bounds above i32::MAX too), and the slice an
     * IntoIter has left.
     */
    public static long sourcesAndBounds(int count, long n) {
        Once<Integer> one = Once.once(count);
        long sum = one.next().unwrapOr(-1) + (one.next().isNone() ? 10 : 0);
        Empty<Long> none = Empty.empty();
        sum = sum * 3 + (none.nextBack().isNone() ? 1 : 0);
        Repeat<Integer> same = Repeat.repeat(count * 2);
        sum = sum * 5 + same.next().unwrapOr(-2) + same.nextBack().unwrapOr(-3);
        RepeatN<Long> some = RepeatN.repeatN(n, count);
        long taken = 0;
        Option<Long> item = some.next();
        while (item.isSome()) {
            taken = taken * 7 + item.unwrap();
            item = some.nextBack();
        }
        sum = sum * 11 + taken;
        RangeInclusiveU32 range = new RangeInclusiveU32(count, (int) n);
        range.next();
        sum = sum * 13 + range.start() + range.end() * 3L;
        Tuple2<Integer, Integer> inner = range.intoInner();
        sum = sum * 13 + inner._0() + inner._1();
        VecI32 values = VecI32.withCapacity(0);
        for (int index = 0; index < count; index++) {
            values.push(index * 3);
        }
        IntoIterI32 rest = values.intoIter();
        rest.next();
        SliceI32 left = rest.asSlice();
        sum = sum * 17 + left.len() + left.last().unwrapOr(-4);
        return sum;
    }

    /** core::iter::chain and core::iter::zip as free functions, over a vector and ranges they move. */
    public static long chainedAndZipped(int count, long n) {
        VecI32 values = VecI32.withCapacity(0);
        for (int index = 0; index < count; index++) {
            values.push(index * 5 - 2);
        }
        Chain<Integer, IntoIterI32, RangeI32> both = Chain.chain(values, new RangeI32(-1, count));
        long sum = 0;
        Option<Integer> item = both.next();
        while (item.isSome()) {
            sum = sum * 3 + item.unwrap();
            item = both.next();
        }
        Zip<Integer, Long, RangeI32, RangeI64> pairs = Zip.zip(new RangeI32(0, count), new RangeI64(n, n + 4));
        Option<Tuple2<Integer, Long>> pair = pairs.next();
        while (pair.isSome()) {
            sum = sum * 7 + pair.unwrap()._0() * pair.unwrap()._1();
            pair = pairs.next();
        }
        return sum;
    }
}
