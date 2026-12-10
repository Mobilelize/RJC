package demo.nativejar;

import dev.rjc.rust.alloc.collections.BTreeSetI32;
import dev.rjc.rust.alloc.collections.BTreeSetU8;
import dev.rjc.rust.alloc.collections.BinaryHeapI32;
import dev.rjc.rust.alloc.collections.LinkedListF64;
import dev.rjc.rust.alloc.collections.BinaryHeapU16;
import dev.rjc.rust.alloc.collections.VecDequeI32;
import dev.rjc.rust.alloc.collections.VecDequeU8;
import dev.rjc.rust.std.collections.HashSetI64;
import dev.rjc.rust.std.collections.HashSetU64;
import dev.rjc.rust.core.option.Option;
import dev.rjc.rust.primitive.SliceI32;
import dev.rjc.rust.primitive.SliceMutI32;

/**
 * Native methods that use Rust's VecDeque, BinaryHeap, HashSet, BTreeSet and LinkedList. In native code a VecDequeI32 is a real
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
}
