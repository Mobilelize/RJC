package demo.bench;

import dev.rjc.rust.FastState;
import dev.rjc.rust.alloc.collections.binary_heap.BinaryHeapI32;
import dev.rjc.rust.alloc.collections.btree_map.BTreeMapI32;
import dev.rjc.rust.alloc.collections.linked_list.LinkedListI32;
import dev.rjc.rust.alloc.collections.vec_deque.VecDequeI32;
import dev.rjc.rust.alloc.vec.VecI32;
import dev.rjc.rust.std.collections.hash_map.HashMapI32;

/**
 * One collection per method, made, used and ended inside the call. Compiled by javac this is RJC on the JVM; packaged, native code.
 * CollectionKernelsApp has the same work on Java's collections, collections.rs in Rust. Every form returns the same number.
 */
public final class CollectionKernels {
    private CollectionKernels() {}

    /** Appends count numbers, then reads them all. */
    public static long vec(int count) {
        VecI32 values = new VecI32();
        int next = 1;
        for (int index = 0; index < count; index++) {
            next = next * 1103515245 + 12345;
            values.push(next >>> 8);
        }
        long sum = 0;
        for (int index = 0; index < count; index++) sum += values.asSlice().index(index);
        return sum;
    }

    /** A queue of at most 1000 numbers that count numbers pass through. */
    public static long deque(int count) {
        VecDequeI32 queue = new VecDequeI32();
        int next = 1;
        long sum = 0;
        for (int index = 0; index < count; index++) {
            next = next * 1103515245 + 12345;
            queue.pushBack(next >>> 8);
            if (queue.len() > 1000) sum = sum * 31 + queue.popFront().unwrap();
        }
        return sum + queue.len();
    }

    /** The same queue as a linked list. */
    public static long linked(int count) {
        LinkedListI32 queue = new LinkedListI32();
        int next = 1;
        long sum = 0;
        for (int index = 0; index < count; index++) {
            next = next * 1103515245 + 12345;
            queue.pushBack(next >>> 8);
            if (queue.len() > 1000) sum = sum * 31 + queue.popFront().unwrap();
        }
        return sum + queue.len();
    }

    /** Pushes count numbers, then pops them all, the greatest first. */
    public static long heap(int count) {
        BinaryHeapI32 heap = new BinaryHeapI32();
        int next = 1;
        for (int index = 0; index < count; index++) {
            next = next * 1103515245 + 12345;
            heap.push(next >>> 8);
        }
        long sum = 0;
        for (int index = 0; index < count; index++) sum = sum * 31 + heap.pop().unwrap();
        return sum;
    }

    /** Puts count keys in a map, then looks up count keys, half of which it does not have. */
    public static long hashMap(int count) {
        HashMapI32<Long> map = new HashMapI32<>();
        int next = 1;
        for (int index = 0; index < count; index++) {
            next = next * 1103515245 + 12345;
            map.insert(next >>> 8, (long) index);
        }
        next = 1;
        long sum = 0;
        for (int index = 0; index < count; index++) {
            next = next * 1103515245 + 12345;
            int key = (index & 1) == 0 ? next >>> 8 : -1 - (next >>> 8);
            sum = sum * 31 + map.get(key).unwrapOr(-1L);
        }
        return sum + map.len();
    }

    /** The same work with RJC's faster hasher. */
    public static long fastMap(int count) {
        HashMapI32<Long> map = HashMapI32.withHasher(new FastState());
        int next = 1;
        for (int index = 0; index < count; index++) {
            next = next * 1103515245 + 12345;
            map.insert(next >>> 8, (long) index);
        }
        next = 1;
        long sum = 0;
        for (int index = 0; index < count; index++) {
            next = next * 1103515245 + 12345;
            int key = (index & 1) == 0 ? next >>> 8 : -1 - (next >>> 8);
            sum = sum * 31 + map.get(key).unwrapOr(-1L);
        }
        return sum + map.len();
    }

    /** The same work on an ordered map. */
    public static long treeMap(int count) {
        BTreeMapI32<Long> map = new BTreeMapI32<>();
        int next = 1;
        for (int index = 0; index < count; index++) {
            next = next * 1103515245 + 12345;
            map.insert(next >>> 8, (long) index);
        }
        next = 1;
        long sum = 0;
        for (int index = 0; index < count; index++) {
            next = next * 1103515245 + 12345;
            int key = (index & 1) == 0 ? next >>> 8 : -1 - (next >>> 8);
            sum = sum * 31 + map.get(key).unwrapOr(-1L);
        }
        return sum + map.len();
    }
}
