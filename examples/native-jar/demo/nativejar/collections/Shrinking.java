package demo.nativejar.collections;

import dev.rjc.rust.alloc.collections.binary_heap.BinaryHeapU8;
import dev.rjc.rust.alloc.collections.vec_deque.VecDequeI32;
import dev.rjc.rust.alloc.string.RustString;
import dev.rjc.rust.alloc.vec.VecF64;
import dev.rjc.rust.alloc.vec.VecU16;
import dev.rjc.rust.primitive.slice.SliceI32;
import dev.rjc.rust.primitive.slice.SliceU8;
import dev.rjc.rust.primitive.Tuple2;
import dev.rjc.rust.std.collections.hash_map.HashMapI64;
import dev.rjc.rust.std.collections.hash_set.HashSetU8;

/**
 * Native methods that give memory back: Rust's shrink_to and shrink_to_fit. The capacities are Rust's
 * own, and so is the place where a VecDeque's elements wrap afterwards. A refused allocation would be a
 * Java OutOfMemoryError with the collection unchanged, where std ends the process.
 */
public final class Shrinking {
    private Shrinking() {}

    /** The capacity after shrinkTo, after shrinkToFit and after one more push, and the elements. */
    public static long vector(int capacity, int count, long least) {
        VecU16 values = VecU16.withCapacity(capacity);
        for (int index = 0; index < count; index++) values.push((char) (index * 7919));
        values.shrinkTo(least);
        long sum = values.capacity();
        values.shrinkToFit();
        sum = sum * 1000 + values.capacity();
        values.push((char) 5);
        sum = sum * 1000 + values.capacity();
        for (long index = 0; index < values.len(); index++) sum = sum * 31 + values.asSlice().get(index).unwrap();
        return sum;
    }

    /** A vector emptied and shrunk holds no memory and can grow again. */
    public static double emptied(int count) {
        VecF64 values = new VecF64();
        for (int index = 0; index < count; index++) values.push(index * 0.5);
        values.clear();
        values.shrinkToFit();
        double capacity = values.capacity();
        values.push(0.25);
        return capacity + values.asSlice().get(0).unwrap() + values.capacity();
    }

    /** Both halves of a deque after the shrink: their lengths show where its elements wrap. */
    public static long deque(int capacity, int turned, int count, long least) {
        VecDequeI32 values = VecDequeI32.withCapacity(capacity);
        for (int index = 0; index < turned; index++) {
            values.pushBack(index);
            values.popFront();
        }
        for (int index = 0; index < count; index++) values.pushBack(index + 1);
        values.shrinkTo(least);
        long sum = halves(values, values.capacity());
        values.pushFront(-1);
        values.pushBack(-2);
        sum = halves(values, sum);
        values.shrinkToFit();
        return halves(values, sum * 31 + values.capacity());
    }

    private static long halves(VecDequeI32 values, long sum) {
        Tuple2<SliceI32, SliceI32> halves = values.asSlices();
        SliceI32 front = halves._0();
        SliceI32 back = halves._1();
        sum = sum * 31 + front.len();
        for (long index = 0; index < front.len(); index++) sum = sum * 31 + front.get(index).unwrap();
        for (long index = 0; index < back.len(); index++) sum = sum * 31 + back.get(index).unwrap();
        return sum;
    }

    /** The heap keeps the order of its buffer. */
    public static long heap(int count, long least) {
        BinaryHeapU8 values = BinaryHeapU8.withCapacity(200);
        for (int index = 0; index < count; index++) values.push((byte) (index * 37 % 11));
        values.shrinkTo(least);
        long sum = values.capacity();
        values.shrinkToFit();
        sum = sum * 1000 + values.capacity();
        SliceU8 order = values.asSlice();
        for (long index = 0; index < order.len(); index++) sum = sum * 31 + order.get(index).unwrap();
        return sum;
    }

    /** The bytes of the text stay as they are. */
    public static long text(int count, long least) {
        RustString text = RustString.withCapacity(100);
        for (int index = 0; index < count; index++) text.pushStr("hé😀");
        text.shrinkTo(least);
        long sum = text.capacity();
        text.shrinkToFit();
        sum = sum * 1000 + text.capacity();
        SliceU8 bytes = text.asBytes();
        for (long index = 0; index < bytes.len(); index++) sum = sum * 31 + bytes.get(index).unwrap();
        return sum;
    }

    /** A map and a set that were made too large; every element is still found. */
    public static long tables(int capacity, int count, long least) {
        HashMapI64<Integer> map = HashMapI64.withCapacity(capacity);
        HashSetU8 set = HashSetU8.withCapacity(capacity);
        for (int index = 0; index < count; index++) {
            map.insert(index * 1000003L, index * 3);
            set.insert((byte) index);
        }
        map.shrinkTo(least);
        set.shrinkTo(least);
        long sum = map.capacity() * 1000 + set.capacity();
        map.shrinkToFit();
        set.shrinkToFit();
        sum = sum * 1000 + map.capacity();
        sum = sum * 1000 + set.capacity();
        for (int index = 0; index < count; index++) {
            sum = sum * 31 + map.get(index * 1000003L).unwrapOr(-1);
            if (!set.contains((byte) index)) sum++;
        }
        return sum * 31 + map.len() + set.len();
    }

    /** Most elements go and the table follows: it keeps room for the rest, and no more than it had. */
    public static boolean removed(int count, int kept) {
        HashMapI64<Integer> map = new HashMapI64<>();
        for (int index = 0; index < count; index++) map.insert(index, index);
        long before = map.capacity();
        for (int index = kept; index < count; index++) map.remove(index);
        map.shrinkToFit();
        boolean right = map.len() == kept && map.capacity() >= kept && map.capacity() <= before;
        for (int index = 0; index < count; index++) right &= map.containsKey(index) == (index < kept);
        return right;
    }
}
