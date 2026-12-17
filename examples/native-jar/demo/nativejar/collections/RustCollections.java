package demo.nativejar.collections;

import dev.rjc.rust.alloc.collections.btree_map.BTreeMapI32;
import dev.rjc.rust.alloc.vec.VecI64;
import dev.rjc.rust.alloc.collections.btree_map.BTreeMapOccupiedEntry;
import dev.rjc.rust.alloc.collections.btree_map.BTreeMapEntry;
import dev.rjc.runtime.Place;
import dev.rjc.rust.std.collections.hash_map.HashMapI32;
import dev.rjc.rust.std.collections.hash_map.HashMapU32;
import dev.rjc.rust.alloc.collections.btree_map.BTreeMapU32;
import dev.rjc.rust.alloc.collections.btree_set.BTreeSetI32;
import dev.rjc.rust.alloc.collections.btree_set.BTreeSetU8;
import dev.rjc.rust.alloc.collections.binary_heap.BinaryHeapI32;
import dev.rjc.rust.alloc.collections.linked_list.LinkedListF64;
import dev.rjc.rust.alloc.collections.linked_list.LinkedListU8;
import dev.rjc.rust.alloc.vec.VecExtractIf;
import dev.rjc.rust.alloc.collections.linked_list.LinkedListExtractIf;
import dev.rjc.rust.std.collections.hash_set.HashSetExtractIf;
import dev.rjc.rust.std.collections.hash_map.HashMapExtractIf;
import dev.rjc.rust.alloc.collections.btree_set.BTreeSetExtractIf;
import dev.rjc.rust.alloc.collections.btree_map.BTreeMapExtractIf;
import dev.rjc.rust.alloc.collections.binary_heap.BinaryHeapU16;
import dev.rjc.rust.alloc.collections.vec_deque.VecDequeI32;
import dev.rjc.rust.alloc.collections.vec_deque.VecDequeU8;
import dev.rjc.rust.alloc.collections.binary_heap.BinaryHeapDrain;
import dev.rjc.rust.alloc.collections.binary_heap.BinaryHeapIntoIter;
import dev.rjc.rust.alloc.collections.btree_map.BTreeMapIntoIter;
import dev.rjc.rust.alloc.collections.btree_set.BTreeSetIntoIter;
import dev.rjc.rust.alloc.collections.linked_list.LinkedListIntoIter;
import dev.rjc.rust.alloc.collections.vec_deque.VecDequeIntoIter;
import dev.rjc.rust.std.collections.hash_map.HashMapIntoIter;
import dev.rjc.rust.std.collections.hash_set.HashSetIntoIter;
import dev.rjc.rust.alloc.collections.binary_heap.BinaryHeapIter;
import dev.rjc.rust.alloc.collections.btree_map.BTreeMapRange;
import dev.rjc.rust.alloc.collections.btree_set.BTreeSetRange;
import dev.rjc.rust.alloc.collections.vec_deque.VecDequeDrain;
import dev.rjc.rust.std.collections.hash_map.HashMapDrain;
import dev.rjc.rust.std.collections.hash_set.HashSetDrain;
import dev.rjc.rust.alloc.collections.btree_map.BTreeMapIter;
import dev.rjc.rust.std.collections.hash_map.HashMapIter;
import dev.rjc.rust.alloc.collections.btree_set.BTreeSetIter;
import dev.rjc.rust.alloc.collections.linked_list.LinkedListIter;
import dev.rjc.rust.alloc.collections.vec_deque.VecDequeIter;
import dev.rjc.rust.std.collections.hash_set.HashSetIter;
import dev.rjc.rust.alloc.string.FromUtf8Error;
import dev.rjc.rust.alloc.string.RustString;
import dev.rjc.rust.alloc.string.StringDrain;
import dev.rjc.rust.alloc.vec.VecDrain;
import dev.rjc.rust.alloc.vec.VecF64;
import dev.rjc.rust.alloc.vec.VecI32;
import dev.rjc.rust.primitive.slice.SliceMutU32;
import dev.rjc.rust.primitive.slice.SliceU32;
import dev.rjc.rust.primitive.U32;
import dev.rjc.rust.primitive.U8;
import dev.rjc.rust.alloc.vec.VecU32;
import dev.rjc.rust.alloc.vec.VecU16;
import dev.rjc.rust.alloc.vec.VecU8;
import dev.rjc.rust.core.result.Result;
import dev.rjc.rust.core.str.Utf8Error;
import dev.rjc.rust.primitive.Tuple2;
import dev.rjc.rust.std.collections.hash_map.HashMapI64;
import dev.rjc.rust.std.collections.hash_set.HashSetI64;
import dev.rjc.rust.std.collections.hash_set.HashSetU64;
import dev.rjc.rust.core.ops.Bound;
import dev.rjc.rust.core.option.Option;
import dev.rjc.rust.primitive.slice.SliceF64;
import dev.rjc.rust.primitive.slice.SliceI32;
import dev.rjc.rust.core.slice.Chunks;
import dev.rjc.rust.core.slice.ChunksExact;
import dev.rjc.rust.core.slice.RChunks;
import dev.rjc.rust.core.slice.RChunksExact;
import dev.rjc.rust.core.slice.Windows;
import dev.rjc.rust.core.slice.Split;
import dev.rjc.rust.core.slice.RSplit;
import dev.rjc.rust.core.slice.SplitN;
import dev.rjc.rust.core.slice.RSplitN;
import dev.rjc.rust.core.slice.SplitInclusive;
import dev.rjc.rust.core.slice.ChunkBy;
import dev.rjc.rust.primitive.slice.SliceMutI32;

/**
 * Native methods that use Rust's VecDeque, BinaryHeap, HashSet, BTreeSet, LinkedList, HashMap and
 * BTreeMap. A HashMapI64&lt;Integer&gt; is a real {@code HashMap<i64, i32>}: the value type is the native
 * type of the Java type argument. In native code a VecDequeI32 is a real
 * {@code VecDeque<i32>}: a ring buffer whose head moves, so pushes at the front and the back wrap
 * around the end of its storage. A BinaryHeapI32 is a real {@code BinaryHeap<i32>}, whose
 * {@code as_slice} shows the order Rust's sift steps leave. The capacities are compared too: they
 * follow Rust's growth rules. A HashSetI64 is a real {@code HashSet<i64>} with hashbrown's table;
 * its capacity is read only before a removal, after which Rust leaves it unspecified.
 */
public final class RustCollections {
    private RustCollections() {}

    /** Pushes at both ends, then pops from both ends; the head wraps around the buffer. */
    public static long pushAndPop(int count, int seed) {
        VecDequeI32 values = VecDequeI32.new_();
        for (int index = 0; index < count; index++) {
            if (index % 3 == 0) {
                values.pushFront(seed + index);
            } else {
                values.pushBack(seed - index);
            }
        }
        long sum = values.capacity() * 1000003L + values.front().unwrapOr(-1) * 31L + values.back().unwrapOr(-1);
        Option<Integer> last = values.popFront();
        boolean back = false;
        while (last.isSome()) {
            sum = sum * 3 + last.unwrap();
            last = back ? values.popBack() : values.popFront();
            back = !back;
        }
        return sum + values.len();
    }

    /** insert, remove, swapRemove*, get, contains and resize; an index past the end panics or gives None. */
    public static long edit(int count, long at) {
        VecDequeI32 values = VecDequeI32.withCapacity(3);
        for (int index = 0; index < count; index++) {
            values.pushFront(index * 7 % 5);
            values.pushBack(index);
        }
        values.insert(at, -5);
        long removed = values.remove(at / 2).unwrapOr(-9);
        long front = values.swapRemoveFront(at).unwrapOr(-8);
        long back = values.swapRemoveBack(1).unwrapOr(-7);
        boolean has = values.contains(3);
        values.resize(values.len() + 2, 9);
        long got = values.get(at).unwrapOr(-6);
        values.truncate(5);
        return removed * 1000003L + front * 10007L + back * 1009L + got * 101L + values.len() * 17
                + values.capacity() * 3 + (has ? 1 : 0);
    }

    /** rotate, swap and makeContiguous: the slice is the deque's buffer, which it sorts in place. */
    public static long rotate(int count, long by) {
        VecDequeI32 values = VecDequeI32.new_();
        for (int index = 0; index < count; index++) {
            values.pushFront(index * 13 % 7);
        }
        values.rotateLeft(by);
        values.rotateRight(by / 2);
        values.swap(0, by);
        long sum = 0;
        for (long index = 0; index < values.len(); index++) {
            sum = sum * 7 + values.get(index).unwrap();
        }
        SliceMutI32 slice = values.makeContiguous();
        slice.sortUnstable();
        return sum * 31 + slice.len() * 3 + values.front().unwrapOr(-1) + values.back().unwrapOr(-1) * 11L;
    }

    /** Two deques: splitOff makes the second, append moves it back; reserve follows Rust's rule. */
    public static long splitAndAppend(int count, long at) {
        VecDequeI32 head = VecDequeI32.new_();
        for (int index = 0; index < count; index++) {
            head.pushBack(index);
        }
        VecDequeI32 tail = head.splitOff(at);
        long lengths = head.len() * 100 + tail.len() + tail.capacity() * 10000;
        tail.reserve(10);
        tail.append(head);
        boolean emptied = head.isEmpty();
        head.clear();
        head.reserveExact(at);
        return lengths * 1000 + tail.len() * 10 + (emptied ? 1 : 0) + tail.capacity() * 100000000L + head.capacity();
    }

    /** An unsigned element type: a u8 is carried in a byte. */
    public static int bytes(byte first, byte second) {
        VecDequeU8 values = VecDequeU8.new_();
        values.pushBack(first);
        values.pushFront(second);
        values.reserveExact(5);
        return values.popBack().unwrapOr((byte) 0) * 256 + values.front().unwrapOr((byte) 0) + (int) values.capacity() * 65536;
    }

    /** Pushes, then pops the largest first; the array order and the capacity follow Rust's steps. */
    public static long heap(int count, int seed) {
        BinaryHeapI32 values = BinaryHeapI32.withCapacity(2);
        for (int index = 0; index < count; index++) {
            values.push((seed * index + 3) % 17 - 8);
        }
        SliceI32 order = values.asSlice();
        long sum = order.len();
        for (long index = 0; index < order.len(); index++) {
            sum = sum * 5 + order.get(index).unwrap();
        }
        sum = sum * 1009 + values.capacity() * 31 + values.peek().unwrapOr(-100);
        for (int index = 0; index < count / 2; index++) {
            sum = sum * 3 + values.pop().unwrap();
        }
        return sum + values.len();
    }

    /** append moves the shorter heap into the longer one, whose capacity then grows. */
    public static long merge(int first, int second, long reserve) {
        BinaryHeapI32 left = BinaryHeapI32.new_();
        BinaryHeapI32 right = BinaryHeapI32.new_();
        for (int index = 0; index < first; index++) {
            left.push(index * 3 % 11);
        }
        for (int index = 0; index < second; index++) {
            right.push(index * 5 % 13);
        }
        right.reserve(reserve);
        left.append(right);
        long sum = left.len() * 100 + right.len() + left.capacity() * 10000 + right.capacity() * 10000000L;
        boolean empty = right.isEmpty();
        left.clear();
        left.reserveExact(3);
        return sum * 10 + (empty ? 1 : 0) + left.capacity() * 1000000000000L;
    }

    /** An unsigned element type, carried in a char: the order is u16's, so 65535 is the largest. */
    public static int heapBytes(char first, char second) {
        BinaryHeapU16 values = BinaryHeapU16.new_();
        values.push(first);
        values.push(second);
        values.push((char) 7);
        return values.pop().unwrapOr((char) 0) * 7 + values.peek().unwrapOr((char) 0) + (int) values.capacity() * 65536;
    }

    /** Inserts with repeats, so present values neither grow the table nor count twice. */
    public static long set(int count, long reserve) {
        HashSetI64 values = HashSetI64.withCapacity(reserve);
        long added = 0;
        for (int index = 0; index < count; index++) {
            added = added * 2 + (values.insert(index * 7L % 23 - 5) ? 1 : 0);
        }
        long replaced = values.replace(2).unwrapOr(-1L);
        long sum = added * 1009 + values.len() * 31 + values.capacity() * 100003 + replaced;
        values.reserve(count);
        sum = sum * 7 + values.capacity();
        boolean removed = values.remove(-5);
        long taken = values.take(9).unwrapOr(-2L);
        long got = values.get(16).unwrapOr(-3L);
        return sum * 11 + values.len() + taken * 13 + got * 17 + (removed ? 1 : 0) + (values.contains(2) ? 4 : 0);
    }

    /** Subset, superset and disjoint: a shared borrow of the other set. */
    public static int compare(int first, int second) {
        HashSetU64 left = HashSetU64.new_();
        HashSetU64 right = HashSetU64.new_();
        for (int index = 0; index < first; index++) {
            left.insert(index * 2L);
        }
        for (int index = 0; index < second; index++) {
            right.insert(index * 4L);
        }
        if (second == 3) right.insert(-1L);
        int bits = (left.isSubset(right) ? 1 : 0) + (left.isSuperset(right) ? 2 : 0) + (left.isDisjoint(right) ? 4 : 0);
        right.clear();
        return bits * 10 + (right.isEmpty() ? 1 : 0) + (left.isSuperset(right) ? 100 : 0);
    }

    /** An ordered set: first, last and pops in key order, split_off at a key and append back. */
    public static long ordered(int count, int at) {
        BTreeSetI32 values = BTreeSetI32.new_();
        long added = 0;
        for (int index = 0; index < count; index++) {
            added = added * 2 + (values.insert(index * 11 % 19 - 9) ? 1 : 0);
        }
        long ends = values.first().unwrapOr(-100) * 1000L + values.last().unwrapOr(-100);
        BTreeSetI32 tail = values.splitOff(at);
        long split = values.len() * 100 + tail.len();
        boolean subset = tail.isSubset(values);
        boolean disjoint = tail.isDisjoint(values);
        values.append(tail);
        long popped = values.popFirst().unwrapOr(-50) * 7L + values.popLast().unwrapOr(-50);
        long taken = values.take(at).unwrapOr(-60) + values.replace(3).unwrapOr(-70) * 3L;
        boolean removed = values.remove(-9);
        return ((added * 1009 + ends) * 10007 + split) * 31 + popped * 13 + taken * 17 + values.len()
                + (subset ? 2 : 0) + (disjoint ? 4 : 0) + (removed ? 8 : 0) + (tail.isEmpty() ? 16 : 0)
                + (values.contains(at) ? 32 : 0) + (values.get(0).isSome() ? 64 : 0);
    }

    /** u8 keys order as unsigned: 255 is the last. */
    public static int orderedBytes(byte first, byte second) {
        BTreeSetU8 values = BTreeSetU8.new_();
        values.insert(first);
        values.insert(second);
        values.insert((byte) 7);
        return values.last().unwrapOr((byte) 0) * 256 + values.first().unwrapOr((byte) 0) + (int) values.len() * 65536;
    }

    /** A list of doubles: contains uses float equality, so NaN is never found and -0.0 equals 0.0. */
    public static double list(int count, long at) {
        LinkedListF64 values = new LinkedListF64();
        for (int index = 0; index < count; index++) {
            if (index % 2 == 0) {
                values.pushBack(index * 0.5);
            } else {
                values.pushFront(-index * 0.25);
            }
        }
        double nan = Double.NaN;    // a JDK constant field, folded as javac folds it
        values.pushBack(nan);
        values.pushFront(-0.0);
        int found = (values.contains(nan) ? 1 : 0) + (values.contains(0.0) ? 2 : 0) + (values.contains(1.0) ? 4 : 0);
        LinkedListF64 tail = values.splitOff(at);
        double sum = values.len() * 100 + tail.len() + found * 1000;
        sum = sum * 3 + known(values.front().unwrapOr(-7.0)) + known(tail.back().unwrapOr(-8.0)) * 0.5;
        tail.append(values);
        double popped = known(tail.popFront().unwrapOr(-9.0)) + known(tail.popBack().unwrapOr(-9.0)) * 2;
        return sum * 7 + popped + tail.len() + (values.isEmpty() ? 0.125 : 0);
    }

    /** NaN as a number that the sums keep apart. */
    private static double known(double value) {
        return value != value ? 4096 : value;
    }

    /** A hash map: insert gives the old value, get and remove find by key; capacity before any removal. */
    public static long map(int count, long reserve) {
        HashMapI64<Integer> values = HashMapI64.withCapacity(reserve);
        long old = 0;
        for (int index = 0; index < count; index++) {
            old = old * 3 + values.insert(index * 5L % 13, index).unwrapOr(-1);
        }
        long sum = old * 1009 + values.len() * 31 + values.capacity() * 100003;
        values.reserve(count);
        sum = sum * 7 + values.capacity();
        Option<Tuple2<Long, Integer>> pair = values.getKeyValue(5);
        long found = pair.isSome() ? pair.unwrap()._0() * 100 + pair.unwrap()._1() : -1;
        long removed = values.remove(0).unwrapOr(-2);
        Option<Tuple2<Long, Integer>> entry = values.removeEntry(10);
        long entryValue = entry.isSome() ? entry.unwrap()._1() : -3;
        return sum * 11 + found * 13 + removed * 17 + entryValue * 19 + values.len()
                + (values.containsKey(3) ? 1 : 0) + values.get(8).unwrapOr(-4) * 23L;
    }

    /** An ordered map with long values: first and last by key, pops, split_off and append. */
    public static long orderedMap(int count, int at) {
        BTreeMapI32<Long> values = BTreeMapI32.new_();
        for (int index = 0; index < count; index++) {
            values.insert(index * 7 % 11 - 4, index * 1000L);
        }
        Option<Tuple2<Integer, Long>> first = values.firstKeyValue();
        Option<Tuple2<Integer, Long>> last = values.lastKeyValue();
        long ends = (first.isSome() ? first.unwrap()._0() * 10 + first.unwrap()._1() : -1)
                + (last.isSome() ? last.unwrap()._0() * 10 + last.unwrap()._1() : -1) * 3;
        BTreeMapI32<Long> tail = values.splitOff(at);
        long split = values.len() * 100 + tail.len();
        values.append(tail);
        Option<Tuple2<Integer, Long>> popped = values.popFirst();
        long pop = popped.isSome() ? popped.unwrap()._0() + popped.unwrap()._1() : -5;
        return ends * 10007 + split * 31 + pop * 7 + values.get(at).unwrapOr(-6L) + values.remove(2).unwrapOr(-7L) * 3
                + values.len() + (tail.isEmpty() ? 1 : 0);
    }

    /**
     * try_reserve on every collection that has it: a refusal is a TryReserveError in a Result, not a
     * panic. 2^60 i32 elements are 2^62 bytes, which no allocator gives (AllocError); 2^62 of them
     * overflow isize (CapacityOverflow); the capacity after a refusal is unchanged.
     */
    public static long tryReserve(long additional) {
        VecI32 vector = new VecI32();
        vector.push(1);
        VecDequeI32 deque = VecDequeI32.new_();
        BinaryHeapI32 heap = BinaryHeapI32.new_();
        RustString text = RustString.new_();
        HashSetI64 set = HashSetI64.new_();
        HashMapI64<Integer> map = HashMapI64.new_();
        int refused = (vector.tryReserve(additional).isErr() ? 1 : 0)
                + (vector.tryReserveExact(additional).isErr() ? 2 : 0)
                + (deque.tryReserve(additional).isErr() ? 4 : 0)
                + (deque.tryReserveExact(additional).isErr() ? 8 : 0)
                + (heap.tryReserve(additional).isErr() ? 16 : 0)
                + (heap.tryReserveExact(additional).isErr() ? 32 : 0)
                + (text.tryReserve(additional).isErr() ? 64 : 0)
                + (text.tryReserveExact(additional).isErr() ? 128 : 0)
                + (set.tryReserve(additional).isErr() ? 256 : 0)
                + (map.tryReserve(additional).isErr() ? 512 : 0);
        return refused * 1000000000000L + vector.capacity() * 100000000 + deque.capacity() * 1000000
                + heap.capacity() * 10000 + text.capacity() * 100 + set.capacity() + map.capacity() * 7;
    }

    /**
     * extend_from_within with a range of Bounds built in native code: Rust's slice::range checks it
     * (a panic for an end past the length or a start after the end), then the copy grows the vector
     * by Vec's rule. The String's ends must also be char boundaries.
     */
    public static long within(int count, int startKind, long start, int endKind, long end) {
        VecI32 values = VecI32.withCapacity(count);
        for (int index = 0; index < count; index++) {
            values.push(index * 3 + 1);
        }
        // A native method takes and returns primitives, so the Bounds are chosen here, not in a helper.
        Bound<Long> first = Bound.unbounded();
        if (startKind == 0) {
            first = Bound.included(start);
        } else if (startKind == 1) {
            first = Bound.excluded(start);
        }
        Bound<Long> last = Bound.unbounded();
        if (endKind == 0) {
            last = Bound.included(end);
        } else if (endKind == 1) {
            last = Bound.excluded(end);
        }
        values.extendFromWithin(new Tuple2<>(first, last));
        long sum = values.len() * 1000 + values.capacity();
        Option<Integer> popped = values.pop();
        while (popped.isSome()) {
            sum = sum * 3 + popped.unwrap();
            popped = values.pop();
        }
        RustString text = RustString.new_();
        for (int index = 0; index < count; index++) {
            text.push(index % 3 == 0 ? 0xE9 : 0x61 + index);
        }
        text.extendFromWithin(new Tuple2<>(first, last));
        return sum * 31 + text.len() * 7 + text.capacity();
    }

    /**
     * Rust's own iterators over the collections: from both ends where the iterator is
     * double-ended, len as it runs, and the Iterator functions of the interface. A HashSet's order
     * is unspecified (native code and the JVM class may differ), so only its sum and count are used.
     */
    public static long iterate(int count) {
        VecDequeI32 deque = VecDequeI32.new_();
        BinaryHeapI32 heap = BinaryHeapI32.new_();
        BTreeSetI32 ordered = BTreeSetI32.new_();
        HashSetI64 hashed = HashSetI64.new_();
        LinkedListF64 list = new LinkedListF64();
        for (int index = 0; index < count; index++) {
            int value = index * 7 % 10 - 3;
            if (index % 2 == 0) {
                deque.pushFront(value);
            } else {
                deque.pushBack(value);
            }
            heap.push(value);
            ordered.insert(value);
            hashed.insert(value * 3L);
            list.pushBack(value * 0.5);
        }
        long sum = 0;
        VecDequeIter<Integer> fromDeque = deque.iter();
        Option<Integer> item = fromDeque.next();
        while (item.isSome()) {
            sum = sum * 5 + item.unwrap() + fromDeque.len();
            item = fromDeque.nextBack();
        }
        BinaryHeapIter<Integer> fromHeap = heap.iter();
        Option<Integer> top = fromHeap.next();
        while (top.isSome()) {
            sum = sum * 3 + top.unwrap();
            top = fromHeap.next();
        }
        BTreeSetIter<Integer> fromSet = ordered.iter();
        Option<Integer> last = fromSet.nextBack();
        while (last.isSome()) {
            sum = sum * 7 + last.unwrap() + fromSet.len();
            last = fromSet.nextBack();
        }
        long hashedSum = 0;
        HashSetIter<Long> fromHash = hashed.iter();
        long size = fromHash.len();
        Option<Long> member = fromHash.next();
        while (member.isSome()) {
            hashedSum += member.unwrap();
            member = fromHash.next();
        }
        double listSum = 0;
        LinkedListIter<Double> fromList = list.iter();
        Option<Double> element = fromList.next();
        while (element.isSome()) {
            listSum = listSum * 1.5 + element.unwrap();
            element = fromList.nextBack();
        }
        long counted = ordered.iter().count() * 100 + deque.iter().skip(2).count();
        return sum * 31 + hashedSum * 17 + size * 13 + (long) (listSum * 64) + counted;
    }

    /**
     * A map's iterator: each item is a (key, value) pair, a Tuple2 in Java and a pair of references
     * in Rust. The BTreeMap goes in key order from both ends; the HashMap's order is unspecified, so
     * only order-free sums of it are used.
     */
    public static long iterateMaps(int count) {
        BTreeMapI32<Long> ordered = BTreeMapI32.new_();
        HashMapI64<Integer> hashed = HashMapI64.new_();
        for (int index = 0; index < count; index++) {
            ordered.insert(index * 5 % 9 - 2, index * 10L);
            hashed.insert(index * 3L - 4, index);
        }
        long sum = 0;
        BTreeMapIter<Integer, Long> fromOrdered = ordered.iter();
        Option<Tuple2<Integer, Long>> front = fromOrdered.next();
        while (front.isSome()) {
            Tuple2<Integer, Long> pair = front.unwrap();
            sum = sum * 7 + pair._0() * 100 + pair._1() + fromOrdered.len();
            Option<Tuple2<Integer, Long>> back = fromOrdered.nextBack();
            if (back.isSome()) {
                sum = sum * 3 + back.unwrap()._0();
            }
            front = fromOrdered.next();
        }
        long keys = 0;
        long values = 0;
        HashMapIter<Long, Integer> fromHashed = hashed.iter();
        long size = fromHashed.len();
        Option<Tuple2<Long, Integer>> entry = fromHashed.next();
        while (entry.isSome()) {
            keys += entry.unwrap()._0();
            values += entry.unwrap()._1();
            entry = fromHashed.next();
        }
        long lastKey = ordered.keys().last().unwrapOr(-99) * 100000L + ordered.values().count() * 10;
        return sum * 31 + keys * 1009 + values * 17 + size + ordered.iter().count() * 1000 + lastKey
                + hashed.keys().count() * 3 + hashed.values().count();
    }

    /**
     * Ranges of a VecDeque (by index) and of a BTreeSet and BTreeMap (by key), then a drain of the
     * deque's range. Rust panics for a range it refuses (an end past the length, a start after
     * the end), and the Java classes raise the same Panic. A Drain borrows the deque until it is
     * dropped, so the deque is not used after it.
     */
    public static long ranges(int count, int startKind, long start, int endKind, long end) {
        Bound<Long> first = Bound.unbounded();
        Bound<Integer> low = Bound.unbounded();
        if (startKind == 0) {
            first = Bound.included(start);
            low = Bound.included((int) start);
        } else if (startKind == 1) {
            first = Bound.excluded(start);
            low = Bound.excluded((int) start);
        }
        Bound<Long> last = Bound.unbounded();
        Bound<Integer> high = Bound.unbounded();
        if (endKind == 0) {
            last = Bound.included(end);
            high = Bound.included((int) end);
        } else if (endKind == 1) {
            last = Bound.excluded(end);
            high = Bound.excluded((int) end);
        }
        VecDequeI32 deque = VecDequeI32.new_();
        BTreeSetI32 set = BTreeSetI32.new_();
        BTreeMapI32<Long> map = BTreeMapI32.new_();
        for (int index = 0; index < count; index++) {
            deque.pushFront(index * 5 + 1);
            set.insert(index * 3 % 11 - 1);
            map.insert(index * 7 % 13 - 2, index * 100L + 7);
        }
        long sum = 0;
        VecDequeIter<Integer> within = deque.range(new Tuple2<>(first, last));
        Option<Integer> item = within.next();
        while (item.isSome()) {
            sum = sum * 3 + item.unwrap() + within.len();
            item = within.next();
        }
        BTreeSetRange<Integer> keys = set.range(new Tuple2<>(low, high));
        Option<Integer> key = keys.nextBack();
        while (key.isSome()) {
            sum = sum * 5 + key.unwrap();
            key = keys.nextBack();
        }
        BTreeMapRange<Integer, Long> pairs = map.range(new Tuple2<>(low, high));
        Option<Tuple2<Integer, Long>> pair = pairs.next();
        while (pair.isSome()) {
            sum = sum * 7 + pair.unwrap()._0() * 1000 + pair.unwrap()._1();
            pair = pairs.next();
        }
        // The Drain is dropped at the end of its block, as in Rust: the rest of its range is
        // removed there, and the deque may be used again after it.
        {
            VecDequeDrain<Integer> drained = deque.drain(new Tuple2<>(first, last));
            sum = sum * 11 + drained.len();
            Option<Integer> taken = drained.nextBack();
            if (taken.isSome()) {
                sum = sum * 13 + taken.unwrap();
                taken = drained.next();
                if (taken.isSome()) {
                    sum = sum * 13 + taken.unwrap();
                }
            }
        }
        sum = sum * 17 + deque.len();
        VecI32 vector = VecI32.withCapacity(count);
        for (int index = 0; index < count; index++) {
            vector.push(index * 9 - 4);
        }
        {
            VecDrain<Integer> drained = vector.drain(new Tuple2<>(first, last));
            sum = sum * 23 + drained.len();
            Option<Integer> taken = drained.next();
            if (taken.isSome()) {
                sum = sum * 29 + taken.unwrap();
                taken = drained.nextBack();
                if (taken.isSome()) {
                    sum = sum * 29 + taken.unwrap();
                }
            }
        }
        sum = sum * 31 + vector.len() * 100 + vector.capacity();
        Option<Integer> kept = vector.pop();
        while (kept.isSome()) {
            sum = sum * 37 + kept.unwrap();
            kept = vector.pop();
        }
        Option<Integer> left = deque.popBack();
        while (left.isSome()) {
            sum = sum * 19 + left.unwrap();
            left = deque.popFront();
        }
        return sum;
    }

    /** Drains of a BinaryHeap (any order, so order-free sums), a HashSet and a HashMap. */
    public static long drains(int count) {
        BinaryHeapI32 heap = BinaryHeapI32.new_();
        HashSetI64 set = HashSetI64.new_();
        HashMapI64<Integer> map = HashMapI64.new_();
        for (int index = 0; index < count; index++) {
            heap.push(index * 9 % 7 - 3);
            set.insert(index * 4L - 5);
            map.insert(index * 2L + 1, index * 3);
        }
        // Each Drain borrows its collection until the end of its block, as in Rust.
        long sum;
        {
            BinaryHeapDrain<Integer> fromHeap = heap.drain();
            sum = fromHeap.len() * 1000;
            Option<Integer> item = fromHeap.next();
            while (item.isSome()) {
                sum += item.unwrap() * (long) item.unwrap() + item.unwrap();
                item = fromHeap.nextBack();
            }
        }
        {
            HashSetDrain<Long> fromSet = set.drain();
            sum = sum * 3 + fromSet.len();
            Option<Long> member = fromSet.next();
            while (member.isSome()) {
                sum += member.unwrap();
                member = fromSet.next();
            }
        }
        // A drain whose result is ignored is dropped at once: the whole set is emptied.
        set.insert(7L);
        set.insert(8L);
        set.drain();
        sum = sum * 7 + set.len() + heap.len();
        {
            HashMapDrain<Long, Integer> fromMap = map.drain();
            sum = sum * 5 + fromMap.len();
            Option<Tuple2<Long, Integer>> entry = fromMap.next();
            while (entry.isSome()) {
                sum += entry.unwrap()._0() * 17 + entry.unwrap()._1();
                entry = fromMap.next();
            }
        }
        map.insert(3L, 4);
        sum = sum * 11 + map.len();
        return sum;
    }

    /**
     * intoIter() moves each collection into its iterator, as Rust's into_iter does; the
     * collection is not used after it. A BinaryHeap yields its internal order and a hash
     * collection an unspecified one, so those are summed without regard to order.
     */
    public static long consume(int count) {
        VecDequeI32 deque = VecDequeI32.new_();
        BinaryHeapI32 heap = BinaryHeapI32.new_();
        BTreeSetI32 set = BTreeSetI32.new_();
        HashSetI64 hashed = HashSetI64.new_();
        LinkedListF64 list = new LinkedListF64();
        BTreeMapI32<Long> ordered = BTreeMapI32.new_();
        HashMapI64<Integer> map = HashMapI64.new_();
        for (int index = 0; index < count; index++) {
            int value = index * 7 % 11 - 4;
            deque.pushFront(value);
            heap.push(value);
            set.insert(value);
            hashed.insert(value * 5L);
            list.pushFront(value * 0.25);
            ordered.insert(value, index * 3L);
            map.insert(index * 2L - 3, value);
        }
        long sum = 0;
        VecDequeIntoIter<Integer> fromDeque = deque.intoIter();
        sum = sum * 3 + fromDeque.len();
        Option<Integer> item = fromDeque.nextBack();
        while (item.isSome()) {
            sum = sum * 3 + item.unwrap();
            item = fromDeque.next();
        }
        BinaryHeapIntoIter<Integer> fromHeap = heap.intoIter();
        long heapSum = fromHeap.len();
        Option<Integer> top = fromHeap.next();
        while (top.isSome()) {
            heapSum += top.unwrap() * (long) top.unwrap() * 3 + top.unwrap();
            top = fromHeap.nextBack();
        }
        BTreeSetIntoIter<Integer> fromSet = set.intoIter();
        Option<Integer> member = fromSet.nextBack();
        while (member.isSome()) {
            sum = sum * 5 + member.unwrap() + fromSet.len();
            member = fromSet.nextBack();
        }
        HashSetIntoIter<Long> fromHashed = hashed.intoIter();
        long hashedSum = fromHashed.len();
        Option<Long> hashedItem = fromHashed.next();
        while (hashedItem.isSome()) {
            hashedSum += hashedItem.unwrap();
            hashedItem = fromHashed.next();
        }
        LinkedListIntoIter<Double> fromList = list.intoIter();
        double listSum = 0;
        Option<Double> element = fromList.next();
        while (element.isSome()) {
            listSum = listSum * 1.25 + element.unwrap();
            element = fromList.nextBack();
        }
        BTreeMapIntoIter<Integer, Long> fromOrdered = ordered.intoIter();
        Option<Tuple2<Integer, Long>> pair = fromOrdered.nextBack();
        while (pair.isSome()) {
            sum = sum * 7 + pair.unwrap()._0() * 100 + pair.unwrap()._1();
            pair = fromOrdered.next();
        }
        HashMapIntoIter<Long, Integer> fromMap = map.intoIter();
        long mapSum = fromMap.len();
        Option<Tuple2<Long, Integer>> entry = fromMap.next();
        while (entry.isSome()) {
            mapSum += entry.unwrap()._0() * 31 + entry.unwrap()._1();
            entry = fromMap.next();
        }
        return sum * 31 + heapSum * 1009 + hashedSum * 17 + mapSum * 13 + (long) (listSum * 1024);
    }

    /** Move each map into a key or value iterator, keeping Rust's order for the tree. */
    public static long consumeMapProjections(int count) {
        BTreeMapU32<Long> sortedKeys = BTreeMapU32.new_();
        BTreeMapU32<Long> sortedValues = BTreeMapU32.new_();
        HashMapU32<Long> hashedKeys = HashMapU32.new_();
        HashMapU32<Long> hashedValues = HashMapU32.new_();
        for (int index = 0; index < count; index++) {
            int signedKey = index * 7 % 11 - 4;
            int unsignedKey = index % 2 == 0 ? signedKey : index;
            long value = index * 3L - 10;
            sortedKeys.insert(unsignedKey, value);
            sortedValues.insert(unsignedKey, value);
            hashedKeys.insert(unsignedKey, value);
            hashedValues.insert(unsignedKey, value);
        }

        var keys = sortedKeys.intoKeys();
        long ordered = keys.len();
        ordered = ordered * 31 + keys.nextBack().unwrapOr(-20);
        ordered = ordered * 31 + keys.next().unwrapOr(-21);
        for (Option<Integer> key = keys.nextBack(); key.isSome(); key = keys.nextBack()) {
            ordered = ordered * 31 + key.unwrap();
        }

        var values = sortedValues.intoValues();
        ordered = ordered * 31 + values.len();
        ordered = ordered * 31 + values.nextBack().unwrapOr(-20L);
        for (Option<Long> value = values.next(); value.isSome(); value = values.next()) {
            ordered = ordered * 31 + value.unwrap();
        }

        var unorderedKeys = hashedKeys.intoKeys();
        long unordered = unorderedKeys.len();
        for (Option<Integer> key = unorderedKeys.next(); key.isSome(); key = unorderedKeys.next()) {
            unordered += key.unwrap() * 17L;
        }
        var unorderedValues = hashedValues.intoValues();
        unordered += unorderedValues.len() * 31;
        for (Option<Long> value = unorderedValues.next(); value.isSome(); value = unorderedValues.next()) {
            unordered += value.unwrap() * 13;
        }
        return ordered * 31 + unordered;
    }

    /**
     * String::drain over a byte range of a text with one-, two- and three-byte chars: Rust panics
     * when an end is past the length or inside a char. The Drain is dropped at the end of its
     * block, and the String is read after it.
     */
    public static long drainText(int count, int startKind, long start, int endKind, long end) {
        Bound<Long> first = Bound.unbounded();
        if (startKind == 0) {
            first = Bound.included(start);
        } else if (startKind == 1) {
            first = Bound.excluded(start);
        }
        Bound<Long> last = Bound.unbounded();
        if (endKind == 0) {
            last = Bound.included(end);
        } else if (endKind == 1) {
            last = Bound.excluded(end);
        }
        RustString text = RustString.new_();
        for (int index = 0; index < count; index++) {
            text.push(index % 3 == 0 ? 0xE9 : index % 3 == 1 ? 0x61 + index : 0x20AC);
        }
        long sum = 0;
        {
            StringDrain drained = text.drain(new Tuple2<>(first, last));
            Option<Integer> c = drained.next();
            while (c.isSome()) {
                sum = sum * 31 + c.unwrap();
                c = drained.nextBack();
            }
        }
        return sum * 1000 + text.len() * 10 + text.capacity();
    }

    /**
     * String::replace_range with a shorter, an empty and a longer text: the capacity after it
     * shows Rust's growth rule, which native code reserves before the call.
     */
    public static long replaceText(int count, int startKind, long start, int endKind, long end, int which) {
        Bound<Long> first = Bound.unbounded();
        if (startKind == 0) {
            first = Bound.included(start);
        } else if (startKind == 1) {
            first = Bound.excluded(start);
        }
        Bound<Long> last = Bound.unbounded();
        if (endKind == 0) {
            last = Bound.included(end);
        } else if (endKind == 1) {
            last = Bound.excluded(end);
        }
        RustString text = RustString.new_();
        for (int index = 0; index < count; index++) {
            text.push(index % 3 == 0 ? 0xE9 : index % 3 == 1 ? 0x61 + index : 0x20AC);
        }
        if (which == 0) {
            text.replaceRange(new Tuple2<>(first, last), "x");
        } else if (which == 1) {
            text.replaceRange(new Tuple2<>(first, last), "");
        } else {
            text.replaceRange(new Tuple2<>(first, last), "\u00e9t\u00e9 \u20ac and a longer tail of text");
        }
        long sum = text.len() * 1000 + text.capacity();
        Option<Integer> c = text.pop();
        while (c.isSome()) {
            sum = sum * 31 + c.unwrap();
            c = text.pop();
        }
        return sum;
    }

    /**
     * String::from_utf16_lossy over units that mix plain chars, surrogate pairs and lone
     * surrogates: each lone one is U+FFFD. The capacity shows Rust's growth (a reserve of half
     * the units, then a push per char).
     */
    public static long utf16(int count, int seed) {
        VecU16 units = VecU16.withCapacity(0);
        for (int index = 0; index < count; index++) {
            int kind = (index * 7 + seed) % 5;
            if (kind == 0) {
                units.push((char) (0x61 + index));
            } else if (kind == 1) {
                units.push((char) 0xD83D);
                units.push((char) 0xDE00);
            } else if (kind == 2) {
                units.push((char) (0xD800 + seed));
            } else if (kind == 3) {
                units.push((char) 0xDC00);
            } else {
                units.push((char) 0x20AC);
            }
        }
        RustString text = RustString.fromUtf16Lossy(units.asSlice());
        long sum = text.len() * 1000 + text.capacity();
        Option<Integer> c = text.pop();
        while (c.isSome()) {
            sum = sum * 31 + c.unwrap();
            c = text.pop();
        }
        return sum;
    }

    /**
     * String::from_utf8 over bytes that are UTF-8 or break it at a chosen place: the String keeps
     * the Vec's capacity; the error tells where and how, and gives the bytes back. The Result
     * owns a String or the bytes, so it is lent to isOk and moved by unwrap, as in Rust.
     */
    public static long utf8(int count, int seed) {
        VecU8 bytes = VecU8.withCapacity(count * 4 + seed);
        for (int index = 0; index < count; index++) {
            int kind = (index * 3 + seed) % 4;
            if (kind == 0) {
                bytes.push((byte) (0x61 + index % 26));
            } else if (kind == 1) {
                bytes.push((byte) 0xC3);
                bytes.push((byte) 0xA9);
            } else if (kind == 2) {
                bytes.push((byte) 0xE2);
                bytes.push((byte) 0x82);
                bytes.push((byte) 0xAC);
            } else {
                bytes.push((byte) 0xF0);
                bytes.push((byte) 0x9F);
                bytes.push((byte) 0x98);
                bytes.push((byte) 0x80);
            }
        }
        if (seed == 1) {
            bytes.push((byte) 0xFF);
        } else if (seed == 2) {
            bytes.push((byte) 0xE2);
            bytes.push((byte) 0x82);
        } else if (seed == 3) {
            bytes.push((byte) 0xF0);
            bytes.push((byte) 0x41);
        } else if (seed == 4) {
            bytes.push((byte) 0xED);
            bytes.push((byte) 0xA0);
            bytes.push((byte) 0x80);
        }
        Result<RustString, FromUtf8Error> converted = RustString.fromUtf8(bytes);
        if (converted.isOk()) {
            RustString text = converted.unwrap();
            long sum = text.len() * 1000 + text.capacity();
            Option<Integer> c = text.pop();
            while (c.isSome()) {
                sum = sum * 31 + c.unwrap();
                c = text.pop();
            }
            return sum;
        }
        FromUtf8Error error = converted.unwrapErr();
        Utf8Error where = error.utf8Error();
        long sum = -(where.validUpTo() * 100 + where.errorLen().unwrapOr(9L) * 10) - error.asBytes().len() * 100000;
        VecU8 back = error.intoBytes();
        return sum - back.capacity() * 10000000L - back.len();
    }

    /** A bound of a range, chosen by kind: a helper that returns a Rust value (Copy, by value). */
    private static Bound<Long> bound(int kind, long value) {
        if (kind == 0) {
            return Bound.included(value);
        }
        if (kind == 1) {
            return Bound.excluded(value);
        }
        return Bound.unbounded();
    }

    /** Fills a vector the caller owns: the helper borrows it, and its pushes are the caller's. */
    private static void fill(VecI32 values, int count) {
        for (int index = 0; index < count; index++) {
            values.push(index * 5 - 7);
        }
    }

    /** Empties a vector from the back, folding its elements; the caller sees it empty. */
    private static long drainBack(VecI32 values) {
        long sum = 0;
        Option<Integer> popped = values.pop();
        while (popped.isSome()) {
            sum = sum * 3 + popped.unwrap();
            popped = values.pop();
        }
        return sum;
    }

    /** The first element, or none: a Copy Option returned by value. */
    private static Option<Integer> head(VecI32 values) {
        return values.asSlice().first();
    }

    /**
     * Helpers that take and return Rust library values: Bounds by value, the vector lent to
     * each helper, an Option returned.
     */
    public static long helpers(int count, int startKind, long start, int endKind, long end) {
        VecI32 values = VecI32.withCapacity(0);
        fill(values, count);
        values.extendFromWithin(new Tuple2<>(bound(startKind, start).asRef(), bound(endKind, end).cloned()));
        long length = values.len();
        long first = head(values).unwrapOr(-1000);
        long sum = drainBack(values);
        return sum * 1000 + length * 100 + first + values.len() * 7 + values.capacity();
    }

    /**
     * Slice functions whose results borrow the slice: binary_search (an Ok index or the Err place),
     * strip_prefix and strip_suffix (the rest, or none), split_first and split_last (an element and
     * the rest). The vector is sorted so that binary_search has Rust's meaning.
     */
    public static long sliceParts(int count, int probe, int cut) {
        VecI32 values = VecI32.withCapacity(0);
        for (int index = 0; index < count; index++) {
            values.push(index * 3 - 4);
        }
        VecI32 edge = VecI32.withCapacity(0);
        for (int index = 0; index < cut; index++) {
            edge.push(index * 3 - 4);
        }
        SliceI32 slice = values.asSlice();
        SliceI32 head = edge.asSlice();
        Result<Long, Long> found = slice.binarySearch(probe);
        long sum = found.isOk() ? found.unwrap() : -1000 - found.unwrapErr();
        Option<SliceI32> rest = slice.stripPrefix(head);
        sum = sum * 31 + (rest.isSome() ? rest.unwrap().len() * 7 + rest.unwrap().first().unwrapOr(-9) : -5);
        Option<SliceI32> front = slice.stripSuffix(head);
        sum = sum * 31 + (front.isSome() ? front.unwrap().len() * 7 + front.unwrap().last().unwrapOr(-9) : -5);
        Option<Tuple2<Integer, SliceI32>> first = slice.splitFirst();
        sum = sum * 37 + (first.isSome() ? first.unwrap()._0() * 100 + first.unwrap()._1().len() : -7);
        Option<Tuple2<Integer, SliceI32>> last = slice.splitLast();
        sum = sum * 37 + (last.isSome() ? last.unwrap()._0() * 100 + last.unwrap()._1().len() : -7);
        return sum;
    }

    /** A fold of a slice's parts: their lengths and first elements, in order. */
    private static long parts(long sum, SliceI32 part) {
        return sum * 7 + part.len() * 3 + part.first().unwrapOr(-11);
    }

    /**
     * extract_if on a Vec of u32 (a range from 1, which panics for an empty vector; elements
     * written through the Place), a LinkedList of u8 (stopped after two, the rest stays), a HashSet,
     * a HashMap (writing its values), a BTreeSet and a BTreeMap over key ranges. The list's
     * function divides by seed - 2, a fault while iterating.
     */
    public static long extractClosures(int count, int seed) {
        VecU32 values = VecU32.withCapacity(0);
        LinkedListU8 list = new LinkedListU8();
        HashSetI64 hashed = HashSetI64.new_();
        HashMapI64<Integer> counted = HashMapI64.new_();
        BTreeSetI32 ordered = BTreeSetI32.new_();
        BTreeMapU32<Long> keyed = BTreeMapU32.new_();
        for (int index = 0; index < count; index++) {
            values.push(index * seed * 0x2800_0001);
            list.pushBack((byte) (index * seed * 43));
            hashed.insert((long) index * seed - 7);
            counted.insert((long) index * 5, index * seed);
            ordered.insert(index * seed - 6);
            keyed.insert(index * 0x3000_0001, (long) index * seed);
        }
        long sum = 1;
        {
            VecExtractIf<Integer> taken = values.extractIf(new Tuple2<>(Bound.included(1L), Bound.unbounded()), p -> {
                p.set(p.get() + 3);
                return U32.cmp(p.get(), 0x8000_0000).isGe();
            });
            Option<Integer> item = taken.next();
            while (item.isSome()) {
                int value = item.unwrap();
                sum = sum * 31 + ((long) value & 0xFFFF_FFFFL);
                item = taken.next();
            }
        }
        sum = sum * 7 + values.len();
        for (long index = 0; index < values.len(); index++) {
            int value = values.asSlice().get(index).unwrapOr(0);
            sum = sum * 31 + ((long) value & 0xFFFF_FFFFL);
        }
        {
            LinkedListExtractIf<Byte> taken = list.extractIf(p -> {
                p.set((byte) (p.get() + 1));
                return (p.get() & 0xFF) / (seed - 2) % 2 == 0;
            });
            Option<Byte> item = taken.next();
            if (item.isSome()) {
                sum = sum * 31 + (item.unwrap() & 0xFF);
                item = taken.next();
                if (item.isSome()) sum = sum * 31 + (item.unwrap() & 0xFF);
            }
        }
        sum = sum * 7 + list.len();
        Option<Byte> rest = list.popFront();
        while (rest.isSome()) {
            sum = sum * 31 + (rest.unwrap() & 0xFF);
            rest = list.popFront();
        }
        {
            HashSetExtractIf<Long> taken = hashed.extractIf(v -> v % 2 == 0);
            Option<Long> item = taken.next();
            while (item.isSome()) {
                sum = sum + item.unwrap() * item.unwrap();
                item = taken.next();
            }
        }
        {
            HashMapExtractIf<Long, Integer> taken = counted.extractIf((k, p) -> {
                p.set(p.get() + 1);
                return k % 3 == 0;
            });
            Option<Tuple2<Long, Integer>> item = taken.next();
            while (item.isSome()) {
                sum = sum + item.unwrap()._0() * 1000 + item.unwrap()._1();
                item = taken.next();
            }
        }
        {
            BTreeSetExtractIf<Integer> taken = ordered.extractIf(new Tuple2<>(Bound.excluded(-3), Bound.unbounded()), v -> v % 2 != 0);
            Option<Integer> item = taken.next();
            while (item.isSome()) {
                sum = sum * 31 + item.unwrap();
                item = taken.next();
            }
        }
        {
            BTreeMapExtractIf<Integer, Long> taken = keyed.extractIf(new Tuple2<>(Bound.unbounded(), Bound.included(0x9000_0003)),
                    (k, p) -> {
                        p.set(p.get() * 3);
                        return p.get() % 2 == 1;
                    });
            Option<Tuple2<Integer, Long>> item = taken.next();
            while (item.isSome()) {
                int key = item.unwrap()._0();
                sum = sum * 31 + ((long) key & 0xFFFF_FFFFL) + item.unwrap()._1();
                item = taken.next();
            }
        }
        sum = sum * 7 + hashed.len() * 100 + counted.len() * 10 + ordered.len();
        for (int index = 0; index < count; index++) {
            sum = sum * 3 + (hashed.contains((long) index * seed - 7) ? 1 : 0) + (ordered.contains(index * seed - 6) ? 2 : 0);
            sum = sum * 31 + counted.get((long) index * 5).unwrapOr(-1) + keyed.get(index * 0x3000_0001).unwrapOr(-1L);
        }
        return sum;
    }

    /** A fold of a u32 slice's parts: their lengths and first elements, unsigned, in order. */
    private static long splitParts(long sum, SliceU32 part) {
        int first = part.first().unwrapOr(11);
        return sum * 7 + part.len() * 3 + ((long) first & 0xFFFF_FFFFL);
    }

    /**
     * Rust's iterators over parts of a slice that hold the function: split, rsplit, splitn,
     * rsplitn, split_inclusive and chunk_by, over u32 elements above i32::MAX, from the front and
     * the back. In the last form the function divides by seed - 2, a fault while iterating.
     */
    public static long sliceSplits(int count, int seed, int which) {
        VecU32 values = VecU32.withCapacity(0);
        for (int index = 0; index < count; index++) {
            values.push((index * seed) % 5 * 0x4000_0001);
        }
        SliceU32 slice = values.asSlice();
        long sum = 1;
        if (which == 0) {
            Split<SliceU32> parts = slice.split(v -> U32.cmp(v, 0x8000_0000).isGt());
            Option<SliceU32> part = parts.next();
            while (part.isSome()) {
                sum = splitParts(sum, part.unwrap());
                part = parts.nextBack();
            }
        } else if (which == 1) {
            RSplit<SliceU32> parts = slice.rsplit(v -> v == 0);
            Option<SliceU32> part = parts.next();
            while (part.isSome()) {
                sum = splitParts(sum, part.unwrap());
                part = parts.next();
            }
        } else if (which == 2) {
            SplitN<SliceU32> parts = slice.splitn(seed, v -> (v & 1) == 1);
            Option<SliceU32> part = parts.next();
            while (part.isSome()) {
                sum = splitParts(sum, part.unwrap());
                part = parts.next();
            }
        } else if (which == 3) {
            RSplitN<SliceU32> parts = slice.rsplitn(2, v -> v != 0x4000_0001);
            Option<SliceU32> part = parts.next();
            while (part.isSome()) {
                sum = splitParts(sum, part.unwrap());
                part = parts.next();
            }
        } else if (which == 4) {
            SplitInclusive<SliceU32> parts = slice.splitInclusive(v -> U32.cmp(v, 0x8000_0002).isLt());
            Option<SliceU32> part = parts.nextBack();
            while (part.isSome()) {
                sum = splitParts(sum, part.unwrap());
                part = parts.nextBack();
            }
        } else if (which == 5) {
            ChunkBy<SliceU32> parts = slice.chunkBy((a, b) -> U32.cmp(a, b).isLe());
            Option<SliceU32> part = parts.next();
            while (part.isSome()) {
                sum = splitParts(sum, part.unwrap());
                part = parts.nextBack();
            }
        } else {
            Split<SliceU32> parts = slice.split(v -> v / (seed - 2) == 1);
            Option<SliceU32> part = parts.next();
            while (part.isSome()) {
                sum = splitParts(sum, part.unwrap());
                part = parts.next();
            }
        }
        return sum;
    }

    /**
     * Rust's iterators over parts of a slice: chunks and windows from the front, rchunks from the
     * back, the exact forms with their remainder, and next_back. A size of 0 panics, as in Rust.
     */
    public static long sliceChunks(int count, int size, int which) {
        VecI32 values = VecI32.withCapacity(0);
        for (int index = 0; index < count; index++) {
            values.push(index * 5 % 13 - 6);
        }
        SliceI32 slice = values.asSlice();
        long sum = 1;
        if (which == 0) {
            Chunks<SliceI32> chunks = slice.chunks(size);
            Option<SliceI32> part = chunks.next();
            while (part.isSome()) {
                sum = parts(sum, part.unwrap());
                part = chunks.next();
            }
        } else if (which == 1) {
            Windows<SliceI32> windows = slice.windows(size);
            Option<SliceI32> part = windows.nextBack();
            while (part.isSome()) {
                sum = parts(sum, part.unwrap());
                part = windows.nextBack();
            }
        } else if (which == 2) {
            RChunks<SliceI32> chunks = slice.rchunks(size);
            Option<SliceI32> part = chunks.next();
            while (part.isSome()) {
                sum = parts(sum, part.unwrap());
                part = chunks.nextBack();
            }
        } else if (which == 3) {
            ChunksExact<SliceI32> chunks = slice.chunksExact(size);
            Option<SliceI32> part = chunks.next();
            while (part.isSome()) {
                sum = parts(sum, part.unwrap());
                part = chunks.next();
            }
            sum = parts(sum, chunks.remainder());
        } else {
            RChunksExact<SliceI32> chunks = slice.rchunksExact(size);
            Option<SliceI32> part = chunks.nextBack();
            while (part.isSome()) {
                sum = parts(sum, part.unwrap());
                part = chunks.nextBack();
            }
            sum = parts(sum, chunks.remainder());
        }
        return sum;
    }

    /** Edit the part yielded by each mutable slice iterator and the exact chunks' remainders. */
    public static long mutableSliceParts(int count, int size, int which) {
        VecU32 values = VecU32.withCapacity(0);
        for (int index = 0; index < count; index++) values.push(index % 5 * 0x4000_0001);
        SliceMutU32 slice = values.asMutSlice();
        Option<SliceMutU32> part;
        if (which == 0) {
            part = slice.chunksMut(size).nextBack();
        } else if (which == 1) {
            part = slice.rchunksMut(size).next();
        } else if (which == 2) {
            var chunks = slice.chunksExactMut(size);
            part = chunks.next();
            chunks.intoRemainder().fill(17);
        } else if (which == 3) {
            var chunks = slice.rchunksExactMut(size);
            part = chunks.nextBack();
            chunks.intoRemainder().fill(19);
        } else if (which == 4) {
            part = slice.splitMut(v -> U32.cmp(v, 0x8000_0000).isGt()).nextBack();
        } else if (which == 5) {
            part = slice.rsplitMut(v -> v == 0).next();
        } else if (which == 6) {
            part = slice.splitInclusiveMut(v -> (v & 1) != 0).nextBack();
        } else if (which == 7) {
            part = slice.splitnMut(size, v -> v != 0).next();
        } else if (which == 8) {
            part = slice.rsplitnMut(size, v -> v == 0).next();
        } else if (which == 9) {
            part = slice.chunkByMut((a, b) -> U32.cmp(a, b).isLe()).nextBack();
        } else {
            part = slice.splitMut(v -> v / (size - 2) == 0).next();
        }
        if (part.isSome()) part.unwrap().fill(71);
        return values.asSlice().iter().fold(0L, (sum, value) -> sum * 31 + value);
    }

    /**
     * Views compare by their elements, as Rust's slices do: the items of two iterators over
     * different storage, an Option of a view, and floats, where a NaN equals nothing.
     */
    public static long equalViews(int count, int size) {
        VecI32 values = new VecI32();
        VecI32 copy = new VecI32();
        VecF64 floats = new VecF64();
        for (int index = 0; index < count; index++) {
            values.push(index / 2);
            copy.push(index / 2);
            floats.push(index == 2 ? Double.NaN : index == 1 ? -0.0 : 0.0);
        }
        long result = values.asSlice().eq(copy.asSlice()) ? 1 : 0;
        result = result * 2 + (values.asSlice().chunks(size).eq(copy.asSlice().chunks(size)) ? 1 : 0);
        SliceI32 view = values.asSlice();
        result = result * 2 + (view.windows(size).ne(view.windows(size).skip(1)) ? 1 : 0);
        result = result * 2 + (values.asMutSlice().chunksMut(size).eq(copy.asMutSlice().chunksMut(size)) ? 1 : 0);
        if (count > 0) copy.asMutSlice().set(count - 1, -1);
        result = result * 2 + (values.asMutSlice().chunksMut(size).eq(copy.asMutSlice().chunksMut(size)) ? 1 : 0);
        result = result * 2 + (values.asMutSlice().ne(copy.asMutSlice()) ? 1 : 0);
        SliceF64 numbers = floats.asSlice();
        result = result * 2 + (numbers.chunks(size).eq(numbers.chunks(size)) ? 1 : 0);
        return result * 2 + (numbers.chunks(size).take(1).eq(numbers.chunks(size).take(1)) ? 1 : 0);
    }

    /** Retain two disjoint mutable chunks while the iterator advances, then edit both. */
    public static long disjointMutableChunks() {
        VecI32 values = new VecI32();
        values.resize(5, 0);
        var chunks = values.asMutSlice().chunksExactMut(2);
        SliceMutI32 first = chunks.next().unwrap();
        long remaining = chunks.sizeHint()._0();
        SliceMutI32 last = chunks.nextBack().unwrap();
        SliceMutI32 remainder = chunks.intoRemainder();
        first.fill(2);
        last.fill(3);
        remainder.fill(5);
        return remaining * 100000 + values.asSlice().iter().fold(0L, (sum, value) -> sum * 10 + value);
    }

    /**
     * Option and Result of values: flatten, transpose both ways, unzip and copied, which are
     * Rust's own on Rust's values in native code.
     */
    public static long optionShapes(int a, int b) {
        Option<Integer> first = Option.none();
        if (a > 0) {
            first = Option.some(a * 3);
        }
        Result<Integer, Long> checked = Result.err((long) b);
        if (b >= 0) {
            checked = Result.ok(b + 1);
        }
        Option<Integer> flat = Option.flatten(Option.some(first));
        Result<Option<Integer>, Long> turned = Option.transpose(Option.some(checked));
        Option<Result<Integer, Long>> back = Result.transpose(turned);
        Result<Integer, Long> merged = Result.flatten(Result.ok(checked));
        Tuple2<Option<Integer>, Option<Long>> parts = Option.unzip(first.zip(Option.some((long) b)));
        long sum = flat.unwrapOr(-1) * 7L + (turned.isOk() ? turned.unwrap().unwrapOr(-2) : turned.unwrapErr() * 11);
        sum = sum * 13 + (back.isSome() ? (back.unwrap().isOk() ? 1 : 2) : 3);
        sum = sum * 17 + (merged.isOk() ? merged.unwrap() : merged.unwrapErr() * 5);
        sum = sum * 19 + parts._0().unwrapOr(-4) + parts._1().unwrapOr(-5L) * 3;
        return sum * 23 + first.copied().unwrapOr(-6) + checked.copied().unwrapOr(-7);
    }

    /**
     * Option and Result functions that take a function, as Rust's own with a Rust closure: map,
     * and_then, filter, the or_else and unwrap_or_else forms, is_some_and, inspect. A closure that
     * divides by zero ends the method with that fault, as on the JVM.
     */
    public static long optionClosures(int a, int b) {
        Option<Integer> first = Option.none();
        if (a > 0) {
            first = Option.some(a * 3);
        }
        Result<Integer, Long> checked = Result.err((long) b);
        if (b >= 0) {
            checked = Result.ok(b + 1);
        }
        VecI64 seen = VecI64.withCapacity(0);
        long sum = first.map(v -> (long) v * 5).unwrapOr(-1L);
        sum = sum * 3 + first.andThen(v -> v > 6 ? Option.some(v - 6) : Option.<Integer>none()).unwrapOrElse(() -> b * 2);
        sum = sum * 3 + first.filter(v -> v % 2 == 0).mapOr(-3, v -> v + 1);
        sum = sum * 3 + first.mapOrElse(() -> b - 1, v -> v * v);
        sum = sum * 3 + (first.isSomeAnd(v -> v > b) ? 1 : 0) + (first.isNoneOr(v -> v < b) ? 2 : 0);
        sum = sum * 3 + first.okOrElse(() -> (long) b).unwrapOr(-9);
        sum = sum * 3 + first.orElse(() -> Option.some(b)).unwrapOr(-8);
        sum = sum * 3 + first.inspect(v -> seen.push((long) v)).unwrapOr(-7);
        sum = sum * 5 + checked.map(v -> (long) v * 2).unwrapOr(-6L);
        sum = sum * 5 + checked.mapErr(e -> (int) (e * 3)).unwrapOrElse(e -> e + 100);
        sum = sum * 5 + checked.andThen(v -> v > 3 ? Result.<Integer, Long>ok(v * 2) : Result.<Integer, Long>err(-1L)).mapOr(-5, v -> v);
        sum = sum * 5 + checked.orElse(e -> Result.<Integer, Integer>ok((int) (e * 7))).unwrapOr(-4);
        sum = sum * 5 + (checked.isOkAnd(v -> v > 2) ? 1 : 0) + (checked.isErrAnd(e -> e < -3) ? 2 : 0);
        sum = sum * 5 + checked.mapOrElse(e -> e * 11, v -> (long) v);
        sum = sum * 5 + checked.inspect(v -> seen.push((long) v)).inspectErr(e -> seen.push(e)).unwrapOr(-3);
        sum = sum * 7 + seen.len() + first.map(v -> v / (b + 2)).unwrapOr(0);
        return sum;
    }

    /**
     * Slice functions that take a function, as Rust's own with a Rust closure: sort_unstable_by and
     * its key form, binary_search_by, partition_point, is_sorted_by and its key form, fill_with. The
     * u32 comparison is unsigned (U32.cmp); each comparator ties only on equal values, so the order of
     * an unstable sort is the one any sort gives.
     */
    public static long sliceClosures(int count, int seed) {
        VecU32 values = VecU32.withCapacity(0);
        for (int index = 0; index < count; index++) {
            values.push(index * seed * 0x2F0F_1234 + seed);
        }
        SliceMutU32 view = values.asMutSlice();
        view.sortUnstableBy((a, b) -> U32.cmp(b, a));
        long sum = view.isSortedBy((a, b) -> U32.cmp(a, b).isLe()) ? 1 : 0;
        sum = sum * 3 + view.first().unwrapOr(-1) + view.partitionPoint(v -> U32.cmp(v, 0x8000_0000).isGe());
        view.sortUnstableByKey(v -> (long) v & 0xFFFF_FFFFL);
        sum = sum * 3 + (view.isSortedByKey(v -> (long) v & 0xFFFF_FFFFL) ? 1 : 0);
        Result<Long, Long> found = view.binarySearchBy(v -> U32.cmp(v, seed));
        sum = sum * 5 + (found.isOk() ? found.unwrap() : -found.unwrapErr() - 1);
        Result<Long, Long> missing = view.binarySearchBy(v -> U32.cmp(v, 7));
        sum = sum * 5 + (missing.isOk() ? missing.unwrap() : -missing.unwrapErr() - 1);
        long total = 0;
        for (int index = 0; index < view.len(); index++) {
            total = total * 31 + view.get(index).unwrapOr(0);
        }
        VecI32 filled = VecI32.withCapacity(0);
        for (int index = 0; index < count; index++) {
            filled.push(index);
        }
        SliceMutI32 target = filled.asMutSlice();
        target.fillWith(() -> seed * 100 / (count - 3));
        return sum * 7 + total + target.last().unwrapOr(-5);
    }

    /**
     * Collection functions that take a function: retain, retain_mut, dedup_by, dedup_by_key,
     * resize_with and pop_if on a Vec of u32 above i32::MAX; retain, retain_mut, resize_with,
     * pop_front_if, pop_back_if, partition_point and binary_search(_by) on a VecDeque of u8; retain
     * on a HashSet, a BTreeSet, a HashMap (writing its values), a BTreeMap and a BinaryHeap. A fault
     * in resize_with's function ends the call with it.
     */
    public static long collectionClosures(int count, int seed) {
        VecU32 values = VecU32.withCapacity(0);
        for (int index = 0; index < count; index++) {
            values.push((index * seed) % 7 * 0x3000_0001 + seed);
        }
        values.retain(v -> U32.cmp(v, 0x9000_0003).isLe() || v % 2 == 0);
        values.retainMut(p -> {
            p.set(p.get() + 1);
            return (p.get() & 4) == 0;
        });
        values.dedupBy((a, b) -> (a.get() ^ b.get()) >>> 28 == 0);
        values.dedupByKey(p -> p.get() >>> 30);
        values.resizeWith(values.len() + 2, () -> seed * 3);
        Option<Integer> popped = values.popIf(p -> {
            p.set(p.get() * 5);
            return p.get() % 3 == 0;
        });
        long sum = values.len() * 7 + popped.unwrapOr(-1);
        for (long index = 0; index < values.len(); index++) {
            int value = values.asSlice().get(index).unwrapOr(0);
            sum = sum * 31 + ((long) value & 0xFFFF_FFFFL);
        }
        VecDequeU8 deque = VecDequeU8.new_();
        for (int index = 0; index < count; index++) {
            deque.pushBack((byte) (index * seed * 37));
            deque.pushFront((byte) (index + seed * 50));
        }
        deque.retain(v -> (v & 1) == 0 || (v & 0xFF) > 200);
        deque.retainMut(p -> {
            p.set((byte) (p.get() + 100));
            return (p.get() & 0xFF) != 104;
        });
        deque.resizeWith(deque.len() + 3, () -> (byte) (seed * 41));
        byte front = deque.popFrontIf(p -> {
            p.set((byte) (p.get() ^ 0x55));
            return (p.get() & 0xFF) >= 128;
        }).unwrapOr((byte) 1);
        byte back = deque.popBackIf(p -> p.get() < 0).unwrapOr((byte) 2);
        sum = sum * 7 + deque.len() * 1000 + front * 3 + back;
        for (long index = 0; index < deque.len(); index++) {
            sum = sum * 31 + (deque.get(index).unwrapOr((byte) 0) & 0xFF);
        }
        VecDequeU8 sorted = VecDequeU8.withCapacity(4);
        for (int index = 0; index < count; index++) {
            sorted.pushBack((byte) (index * 6 + seed * 9));
            if (index % 3 == 1) sorted.popFront();
        }
        sum = sum * 7 + sorted.partitionPoint(v -> (v & 0xFF) < 130);
        Result<Long, Long> found = sorted.binarySearchBy(v -> U8.cmp(v, (byte) (seed * 15)));
        sum = sum * 5 + (found.isOk() ? found.unwrap() : -found.unwrapErr() - 1);
        Result<Long, Long> exact = sorted.binarySearch((byte) 141);
        sum = sum * 5 + (exact.isOk() ? exact.unwrap() : -exact.unwrapErr() - 1);
        HashSetI64 hashed = HashSetI64.new_();
        BTreeSetU8 ordered = BTreeSetU8.new_();
        HashMapI64<Integer> counted = HashMapI64.new_();
        BTreeMapU32<Long> keyed = BTreeMapU32.new_();
        BinaryHeapI32 heap = BinaryHeapI32.new_();
        for (int index = 0; index < count; index++) {
            hashed.insert((long) index * seed - 9);
            ordered.insert((byte) (index * seed * 29));
            counted.insert((long) index * 3, index * seed);
            keyed.insert(index * seed * 0x2000_0003, (long) index);
            heap.push(index * seed % 11 - 4);
        }
        hashed.retain(v -> v % 3 != 0);
        ordered.retain(v -> (v & 0xFF) >= 64);
        counted.retain((k, p) -> {
            p.set(p.get() * 2 + 1);
            return k % 2 == 0;
        });
        keyed.retain((k, p) -> U32.cmp(k, 0x8000_0000).isLt() || p.get() % 2 == 1);
        heap.retain(v -> v != 0);
        sum = sum * 7 + hashed.len() * 100 + ordered.len() * 10 + keyed.len();
        for (int index = 0; index < count; index++) {
            sum = sum * 3 + (hashed.contains((long) index * seed - 9) ? 1 : 0)
                    + (ordered.contains((byte) (index * seed * 29)) ? 2 : 0);
            sum = sum * 31 + counted.get((long) index * 3).unwrapOr(-1);
        }
        while (heap.len() > 0) {
            sum = sum * 13 + heap.pop().unwrapOr(99);
        }
        values.resizeWith(values.len() + 1, () -> seed * 100 / (count - 3));
        return sum + values.len();
    }

    /**
     * Entry functions that take a function: and_modify then or_insert_with (the counting idiom),
     * or_insert_with_key, on a HashMap and a BTreeMap of u32 keys above i32::MAX.
     */
    public static long entryClosures(int count, int seed) {
        HashMapI32<Long> counts = HashMapI32.new_();
        BTreeMapU32<Long> ordered = BTreeMapU32.new_();
        for (int index = 0; index < count; index++) {
            int key = (index * seed) % 5 - 2;
            {
                Place<Long> slot = counts.entry(key).andModify(p -> p.set(p.get() + 1)).orInsertWith(() -> 1L);
                slot.set(slot.get() * 2);
            }
            {
                Place<Long> slot = ordered.entry(key).orInsertWithKey(k -> (long) k & 0xFFFF_FFFFL);
                slot.set(slot.get() + index);
            }
        }
        long sum = counts.len() * 1000 + ordered.len();
        for (int key = -2; key <= 2; key++) {
            sum = sum * 31 + counts.get(key).unwrapOr(-1L) + ordered.get(key).unwrapOr(-1L) % 1_000_003;
        }
        return sum;
    }

    /**
     * The entry API on both maps: counting by or_insert and its Place, an occupied entry's insert,
     * remove and remove_entry, a vacant entry's insert_entry, and get_mut. Keys repeat by the seed.
     */
    public static long entries(int count, int seed) {
        HashMapI32<Long> counts = HashMapI32.new_();
        BTreeMapU32<Long> ordered = BTreeMapU32.new_();
        for (int index = 0; index < count; index++) {
            int key = (index * seed) % 7 - 3;
            {
                Place<Long> slot = counts.entry(key).orInsert(0L);
                slot.set(slot.get() + 1);
            }
            {
                Place<Long> slot = ordered.entry(key).orInsert(100L);
                slot.set(slot.get() * 2 + index);
            }
        }
        long sum = counts.len() * 1000 + ordered.len();
        Option<Place<Long>> first = counts.getMut(0);
        if (first.isSome()) {
            Place<Long> value = first.unwrap();
            value.set(value.get() * 10);
        }
        sum = sum * 31 + counts.get(0).unwrapOr(-1L);
        {
            BTreeMapEntry<Integer, Long> entry = ordered.entry(-3);
            sum = sum * 7 + entry.key();
            Place<Long> slot = entry.orInsert(5L);
            sum = sum * 7 + slot.get();
        }
        Option<BTreeMapOccupiedEntry<Integer, Long>> last = ordered.lastEntry();
        if (last.isSome()) {
            BTreeMapOccupiedEntry<Integer, Long> occupied = last.unwrap();
            sum = sum * 7 + occupied.key() + occupied.insert(42L);
            Tuple2<Integer, Long> removed = occupied.removeEntry();
            sum = sum * 7 + removed._0() + removed._1();
        }
        return sum * 13 + ordered.len() + ordered.get(-3).unwrapOr(-1L);
    }
}
