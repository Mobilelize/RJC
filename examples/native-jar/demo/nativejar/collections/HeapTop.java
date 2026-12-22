package demo.nativejar.collections;

import dev.rjc.rust.alloc.collections.binary_heap.BinaryHeapI32;
import dev.rjc.rust.alloc.collections.binary_heap.BinaryHeapU16;
import dev.rjc.rust.alloc.collections.binary_heap.BinaryHeapU8;
import dev.rjc.rust.alloc.collections.binary_heap.BinaryHeapPeekMut;
import dev.rjc.rust.core.option.Option;

/**
 * Native methods that change or take the greatest element of a heap in place (Rust's peek_mut and
 * PeekMut::pop). The PeekMut borrows the heap, so its local stands in a block of its own.
 */
public final class HeapTop {
    private HeapTop() {}

    private static int value(int index, int seed) {
        return (index * 7919 + seed * 31) % 23 - 9;
    }

    /** Lowers the top until no element is above the limit; the answer holds the order of the heap's array. */
    public static long lower(int count, int seed, int limit) {
        BinaryHeapI32 heap = new BinaryHeapI32();
        for (int index = 0; index < count; index++) heap.push(value(index, seed));
        long changed = 0;
        boolean above = true;
        while (above) {
            Option<BinaryHeapPeekMut<Integer>> top = heap.peekMut();
            above = false;
            if (top.isSome()) {
                BinaryHeapPeekMut<Integer> greatest = top.unwrap();
                if (greatest.get() > limit) {
                    greatest.set(greatest.get() - 5);
                    changed++;
                    above = true;
                }
            }
        }
        return heap.asSlice().iter().fold(changed * 31 + heap.len(), (total, value) -> total * 31 + value);
    }

    /** Takes the top only when it is large enough, else replaces it. A written top is taken as written. */
    public static long take(int count, int seed, int least) {
        BinaryHeapI32 heap = new BinaryHeapI32();
        for (int index = 0; index < count; index++) heap.push(value(index, seed));
        long sum = 0;
        if (!heap.isEmpty()) {
            BinaryHeapPeekMut<Integer> top = heap.peekMut().unwrap();
            if (top.get() >= least) {
                sum = BinaryHeapPeekMut.pop(top);
            } else {
                top.set(least);
            }
        }
        if (!heap.isEmpty()) {
            BinaryHeapPeekMut<Integer> top = heap.peekMut().unwrap();
            top.set(-100);
            sum = sum * 1000 + BinaryHeapPeekMut.pop(top);
        }
        // The top taken and the heap read in one expression: the PeekMut ends before the length is read.
        if (!heap.isEmpty()) sum = sum * 1000 + (BinaryHeapPeekMut.pop(heap.peekMut().unwrap()) + heap.len());
        return heap.asSlice().iter().fold(sum * 31 + heap.len(), (total, value) -> total * 31 + value);
    }

    /** Unsigned elements: a byte of 0x80 and more is greater than 0x7f. One statement without a local. */
    public static long unsigned(int count, int seed, int put) {
        BinaryHeapU8 bytes = new BinaryHeapU8();
        BinaryHeapU16 chars = new BinaryHeapU16();
        for (int index = 0; index <= count; index++) {
            bytes.push((byte) (index * 67 + seed));
            chars.push((char) (index * 25013 + seed));
        }
        bytes.peekMut().unwrap().set((byte) put);
        chars.peekMut().unwrap().set((char) (put * 200));
        long sum = bytes.peekMut().unwrap().get() * 1000L + chars.peekMut().unwrap().get();
        sum = bytes.asSlice().iter().fold(sum, (total, value) -> total * 31 + value);
        return chars.asSlice().iter().fold(sum, (total, value) -> total * 31 + value);
    }
}
