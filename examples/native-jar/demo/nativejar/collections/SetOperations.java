package demo.nativejar.collections;

import dev.rjc.rust.alloc.collections.btree_set.BTreeSetI32;
import dev.rjc.rust.alloc.collections.btree_set.BTreeSetU8;
import dev.rjc.rust.alloc.collections.btree_set.BTreeSetDifference;
import dev.rjc.rust.alloc.collections.btree_set.BTreeSetIntersection;
import dev.rjc.rust.alloc.collections.btree_set.BTreeSetIntoIter;
import dev.rjc.rust.alloc.collections.btree_set.BTreeSetIter;
import dev.rjc.rust.alloc.collections.btree_set.BTreeSetSymmetricDifference;
import dev.rjc.rust.alloc.collections.btree_set.BTreeSetUnion;
import dev.rjc.rust.alloc.vec.VecDrain;
import dev.rjc.rust.alloc.vec.VecI32;
import dev.rjc.rust.alloc.vec.VecU32;
import dev.rjc.rust.alloc.vec.VecU8;
import dev.rjc.rust.core.ops.Bound;
import dev.rjc.rust.core.option.Option;
import dev.rjc.rust.primitive.Tuple2;
import dev.rjc.rust.std.collections.hash_set.HashSetI64;
import dev.rjc.rust.std.collections.hash_set.HashSetU32;
import dev.rjc.rust.std.collections.hash_set.HashSetDifference;
import dev.rjc.rust.std.collections.hash_set.HashSetIntersection;
import dev.rjc.rust.std.collections.hash_set.HashSetSymmetricDifference;
import dev.rjc.rust.std.collections.hash_set.HashSetUnion;

/**
 * Native methods that combine two sets: Rust's union, intersection, difference and
 * symmetric_difference of BTreeSet and HashSet. Each gives an iterator that reads both sets and copies
 * neither. A BTreeSet gives its elements in order; a HashSet's order is unspecified, so only sums that
 * do not depend on it are used.
 */
public final class SetOperations {
    private SetOperations() {}

    /** The multiples of `step` below `end`, from `start`. */
    private static void fill(BTreeSetI32 set, int start, int end, int step) {
        for (int value = start; value < end; value += step) set.insert(value);
    }

    private static long hint(Tuple2<Long, Option<Long>> hint) {
        return hint._0() * 1000 + hint._1().unwrapOr(-1L);
    }

    /** Every element in order, with the size hint before and after it. */
    public static long ordered(int start, int end, int step, int otherStart, int otherEnd, int otherStep) {
        BTreeSetI32 left = BTreeSetI32.new_();
        BTreeSetI32 right = BTreeSetI32.new_();
        fill(left, start, end, step);
        fill(right, otherStart, otherEnd, otherStep);
        long sum = 7;
        BTreeSetUnion<Integer> union = left.union(right);
        sum = sum * 31 + hint(union.sizeHint());
        Option<Integer> item = union.next();
        while (item.isSome()) {
            sum = (sum * 31 + item.unwrap()) * 31 + hint(union.sizeHint());
            item = union.next();
        }
        BTreeSetIntersection<Integer> both = left.intersection(right);
        sum = sum * 31 + hint(both.sizeHint());
        item = both.next();
        while (item.isSome()) {
            sum = (sum * 31 + item.unwrap()) * 31 + hint(both.sizeHint());
            item = both.next();
        }
        BTreeSetDifference<Integer> only = left.difference(right);
        sum = sum * 31 + hint(only.sizeHint());
        item = only.next();
        while (item.isSome()) {
            sum = (sum * 31 + item.unwrap()) * 31 + hint(only.sizeHint());
            item = only.next();
        }
        BTreeSetSymmetricDifference<Integer> either = left.symmetricDifference(right);
        sum = sum * 31 + hint(either.sizeHint());
        item = either.next();
        while (item.isSome()) {
            sum = (sum * 31 + item.unwrap()) * 31 + hint(either.sizeHint());
            item = either.next();
        }
        // The borrows have ended, so the sets may change again.
        left.insert(-1);
        right.clear();
        return sum * 31 + left.len() + right.len();
    }

    /** The result collected, then a set changed by what another one lacks; u8 elements above 127 stay in Rust's order. */
    public static long bytes(int count, int shift) {
        BTreeSetU8 left = BTreeSetU8.new_();
        BTreeSetU8 right = BTreeSetU8.new_();
        for (int index = 0; index < count; index++) {
            left.insert((byte) (index * 3));
            right.insert((byte) (index * 5 + shift));
        }
        VecU8 all = VecU8.fromIter(left.union(right));
        VecU8 missing = VecU8.fromIter(right.difference(left));
        for (long index = 0; index < missing.len(); index++) left.insert(missing.asSlice().get(index).unwrap());
        long sum = left.len() == all.len() ? 1 : 0;
        for (long index = 0; index < all.len(); index++) sum = sum * 31 + all.asSlice().get(index).unwrap();
        return sum * 31 + left.intersection(right).count() * 100 + left.symmetricDifference(right).count();
    }

    /** Functions of every iterator on the result. */
    public static long chained(int count) {
        BTreeSetI32 left = BTreeSetI32.new_();
        BTreeSetI32 right = BTreeSetI32.new_();
        fill(left, 0, count, 2);
        fill(right, 0, count, 3);
        long sum = left.union(right).map(value -> value * 2).filter(value -> value % 4 == 0).fold(0L, (total, value) -> total * 3 + value);
        VecI32 odd = VecI32.fromIter(right.difference(left).skip(1).take(5));
        sum = sum * 31 + odd.len();
        sum = sum * 31 + left.intersection(right).last().unwrapOr(-1);
        return sum * 31 + left.symmetricDifference(right).position(value -> value > 10).unwrapOr(-1L);
    }

    /** Hash tables: sums, counts and the hints, which depend on the sizes only. */
    public static long hashed(int count, int otherCount, int shift) {
        HashSetI64 left = HashSetI64.new_();
        HashSetI64 right = HashSetI64.new_();
        for (int index = 0; index < count; index++) left.insert(index * 1000003L);
        for (int index = 0; index < otherCount; index++) right.insert((index + shift) * 1000003L);
        long sum = 0;
        HashSetUnion<Long> union = left.union(right);
        sum = sum * 31 + hint(union.sizeHint());
        Option<Long> item = union.next();
        while (item.isSome()) {
            sum += item.unwrap();
            item = union.next();
        }
        HashSetIntersection<Long> both = left.intersection(right);
        sum = sum * 31 + hint(both.sizeHint());
        long found = 0;
        item = both.next();
        while (item.isSome()) {
            found += item.unwrap();
            item = both.next();
        }
        HashSetDifference<Long> only = left.difference(right);
        sum = (sum * 31 + found) * 31 + hint(only.sizeHint()) + only.count();
        HashSetSymmetricDifference<Long> either = right.symmetricDifference(left);
        sum = sum * 31 + hint(either.sizeHint());
        return sum * 31 + either.fold(0L, (total, value) -> total + value);
    }

    /** The sets may be read while an iterator reads them, by other iterators too, and one set may be both sides. */
    public static long reading(int count) {
        BTreeSetI32 left = BTreeSetI32.new_();
        BTreeSetI32 right = BTreeSetI32.new_();
        fill(left, 0, count, 2);
        fill(right, 1, count, 3);
        long sum = 0;
        BTreeSetUnion<Integer> union = left.union(right);
        BTreeSetDifference<Integer> only = left.difference(right);
        Option<Integer> item = union.next();
        while (item.isSome()) {
            sum = sum * 7 + item.unwrap() + (left.contains(item.unwrap()) ? 1 : 0) + right.len() + only.next().unwrapOr(-1);
            item = union.next();
        }
        sum = sum * 31 + left.union(left).count() * 100 + left.difference(left).count() + (left.isSubset(left) ? 1 : 0);
        return sum * 31 + both(left, right);
    }

    /** A helper passes its own parameters on. */
    private static long both(BTreeSetI32 left, BTreeSetI32 right) {
        return left.symmetricDifference(right).count() * 10 + left.len() + (left.isDisjoint(right) ? 1 : 0);
    }

    /** The iterator of one u8 set and of a u32 vector as locals: their elements are unsigned in Rust. */
    public static long iterators(int count) {
        BTreeSetU8 set = BTreeSetU8.new_();
        VecU32 vector = new VecU32();
        for (int index = 0; index < count; index++) {
            set.insert((byte) (index * 7));
            vector.push(-index);
        }
        BTreeSetIter<Byte> bytes = set.iter();
        BTreeSetIntoIter<Byte> owned = BTreeSetU8.new_().intoIter();
        VecDrain<Integer> drained = vector.drain(new Tuple2<>(Bound.included(1L), Bound.unbounded()));
        long sum = bytes.nextBack().unwrapOr((byte) 9) * 31L + bytes.len() + owned.len();
        return sum * 31 + drained.next().unwrapOr(8);
    }

    /** u32 elements: an iterator of the result gives Java the carrier of the same bits. */
    public static long unsigned(int first, int second) {
        HashSetU32 left = HashSetU32.new_();
        HashSetU32 right = HashSetU32.new_();
        left.insert(first);
        left.insert(second);
        right.insert(second);
        HashSetDifference<Integer> only = left.difference(right);
        long sum = only.next().unwrapOr(1);
        return sum * 31 + right.union(left).map(value -> (long) value).fold(0L, (total, value) -> total + value);
    }
}
