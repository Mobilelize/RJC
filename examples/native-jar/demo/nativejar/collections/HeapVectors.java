package demo.nativejar.collections;

import dev.rjc.rust.alloc.collections.binary_heap.BinaryHeapI32;
import dev.rjc.rust.alloc.collections.binary_heap.BinaryHeapI64;
import dev.rjc.rust.alloc.collections.binary_heap.BinaryHeapU16;
import dev.rjc.rust.alloc.collections.binary_heap.BinaryHeapU8;
import dev.rjc.rust.alloc.vec.VecI32;
import dev.rjc.rust.alloc.vec.VecI64;
import dev.rjc.rust.alloc.vec.VecU16;
import dev.rjc.rust.alloc.vec.VecU8;

/**
 * Native methods that turn a heap into a Vec (Rust's into_vec and into_sorted_vec). The heap's memory
 * becomes the Vec's, nothing is copied, and the heap is not used after it.
 */
public final class HeapVectors {
    private HeapVectors() {}

    private static int value(int index, int seed) {
        return (index * 7919 + seed * 31) % 23 - 9;
    }

    /** The order of the heap's array, its length and its capacity. */
    public static long unsorted(int count, int seed) {
        BinaryHeapI32 heap = BinaryHeapI32.withCapacity(count + 3);
        for (int index = 0; index < count; index++) heap.push(value(index, seed));
        if (seed % 2 == 0) heap.pop();
        VecI32 values = heap.intoVec();
        long sum = values.len() * 1000 + values.capacity();
        for (long index = 0; index < values.len(); index++) sum = sum * 31 + values.asSlice().get(index).unwrap();
        values.push(seed);
        return sum * 31 + values.len();
    }

    /** Ascending order, with equal elements. The answer says where the order is broken, or minus one. */
    public static long sorted(int count, int seed) {
        BinaryHeapI32 heap = BinaryHeapI32.new_();
        for (int index = 0; index < count; index++) heap.push(value(index, seed));
        VecI32 values = heap.intoSortedVec();
        long sum = values.capacity();
        sum = values.asSlice().iter().fold(sum, (total, value) -> total * 31 + value);
        return values.asSlice().isSorted() ? sum : -1;
    }

    /** Unsigned elements sort by Rust's order: 0x80 after 0x7f. */
    public static long unsigned(int count, int seed) {
        BinaryHeapU8 bytes = BinaryHeapU8.new_();
        BinaryHeapU16 chars = BinaryHeapU16.new_();
        BinaryHeapI64 longs = BinaryHeapI64.new_();
        for (int index = 0; index < count; index++) {
            bytes.push((byte) (index * 67 + seed));
            chars.push((char) (index * 25013 + seed));
            longs.push(value(index, seed) * 0x1_0000_0001L);
        }
        VecU8 sortedBytes = bytes.intoSortedVec();
        VecU16 sortedChars = chars.intoSortedVec();
        VecI64 unsortedLongs = longs.intoVec();
        long sum = sortedBytes.len();
        sum = sortedBytes.asSlice().iter().fold(sum, (total, value) -> total * 31 + value);
        sum = sortedChars.asSlice().iter().fold(sum, (total, value) -> total * 31 + value);
        sum = unsortedLongs.asSlice().iter().fold(sum, (total, value) -> total * 31 + value);
        return sum;
    }

    /** The largest values of a stream, smallest first: the heap keeps at most {@code room} negated values. */
    public static long largest(int count, int room, int seed) {
        BinaryHeapI32 heap = BinaryHeapI32.withCapacity(room + 1);
        for (int index = 0; index < count; index++) {
            heap.push(-value(index, seed));
            if (heap.len() > room) heap.pop();
        }
        long sum = 0;
        sum = heap.intoSortedVec().asSlice().iter().fold(sum, (total, value) -> total * 100 - value);
        return sum;
    }
}
