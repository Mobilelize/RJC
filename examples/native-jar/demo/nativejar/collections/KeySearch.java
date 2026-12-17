package demo.nativejar.collections;

import dev.rjc.rust.alloc.collections.vec_deque.VecDequeI32;
import dev.rjc.rust.alloc.collections.vec_deque.VecDequeU8;
import dev.rjc.rust.alloc.vec.VecF64;
import dev.rjc.rust.alloc.vec.VecI32;
import dev.rjc.rust.alloc.vec.VecU16;
import dev.rjc.rust.alloc.vec.VecU32;
import dev.rjc.rust.core.cmp.Ordering;
import dev.rjc.rust.core.option.Option;
import dev.rjc.rust.core.result.Result;
import dev.rjc.rust.primitive.Bool;
import dev.rjc.rust.primitive.I32;
import dev.rjc.rust.primitive.slice.SliceI32;
import dev.rjc.rust.primitive.slice.SliceMutU32;

/**
 * Native methods that search by a key a lambda computes (Rust's binary_search_by_key on slices and
 * VecDeque), and that run a lambda only when it is needed (bool::then, Ordering::then_with).
 */
public final class KeySearch {
    private KeySearch() {}

    /** Where a value is, or minus one less than where it would go. */
    private static long place(Result<Long, Long> found) {
        return found.isOk() ? found.ok().unwrap() : -1 - found.err().unwrap();
    }

    /** Elements 0, 3, 6, ... searched by a third of them and by a key that repeats; a block lambda reads a local. */
    public static long slice(int count, int wanted) {
        VecI32 values = new VecI32();
        for (int index = 0; index < count; index++) values.push(index * 3);
        SliceI32 view = values.asSlice();
        long sum = place(view.binarySearchByKey(wanted, value -> value / 3));
        sum = sum * 1000 + place(view.binarySearchByKey(wanted / 4, value -> value / 12));
        sum = sum * 1000 + place(view.binarySearchByKey((long) wanted * 1000003L, value -> value * 1000003L));
        int offset = wanted / 2;
        return sum * 1000 + place(view.binarySearchByKey(wanted, value -> {
            int shifted = value - offset;
            return shifted * 2;
        }));
    }

    /** Elements that are unsigned in Rust; the key is Java's value of the same bits. */
    public static long unsigned(int count, int wanted) {
        VecU32 numbers = new VecU32();
        VecU16 chars = new VecU16();
        VecF64 halves = new VecF64();
        for (int index = 0; index < count; index++) {
            numbers.push(-count + index);
            chars.push((char) ('a' + index));
            halves.push(index * 0.5);
        }
        SliceMutU32 writable = numbers.asMutSlice();
        long sum = place(writable.binarySearchByKey(wanted, value -> value + count));
        sum = sum * 1000 + place(chars.asSlice().binarySearchByKey((char) ('A' + wanted), value -> (char) (value - 32)));
        sum = sum * 1000 + place(halves.asSlice().binarySearchByKey(wanted, value -> (int) (value * 2)));
        return sum * 1000 + place(halves.asSlice().binarySearchByKey(wanted > 3, value -> value > 2));
    }

    /** A deque whose elements wrap around the end of its buffer. */
    public static long deque(int count, int wanted) {
        VecDequeI32 values = VecDequeI32.withCapacity(8);
        VecDequeU8 bytes = VecDequeU8.withCapacity(8);
        for (int index = 0; index < 5; index++) {
            values.pushBack(0);
            values.popFront();
            bytes.pushBack((byte) 0);
            bytes.popFront();
        }
        for (int index = 0; index < count; index++) {
            values.pushBack(index * index);
            bytes.pushBack((byte) (index * 20));
        }
        long sum = place(values.binarySearchByKey((long) wanted, value -> (long) value * 2));
        sum = sum * 1000 + place(values.binarySearchByKey(I32.cmp(wanted, 4), value -> I32.cmp(wanted, value)));
        return sum * 1000 + place(bytes.binarySearchByKey(wanted, value -> (value & 0xff) / 20));
    }

    /** A key that fails for one element ends the method, as in Java. */
    public static long failing(int count, int zero) {
        VecI32 values = new VecI32();
        for (int index = 0; index < count; index++) values.push(index);
        return place(values.asSlice().binarySearchByKey(-1, value -> -100 / (zero - value)));
    }

    /** The lambda of then and thenWith runs only when its value is used: a division by zero shows it. */
    public static int lazy(int left, int right, int divisor) {
        Option<Integer> some = Bool.then(divisor != 0, () -> left / divisor);
        Ordering order = I32.cmp(left, right).thenWith(() -> I32.cmp(100 / divisor, 10));
        Option<Long> wide = Bool.then(left > right, () -> {
            long product = (long) left * right;
            return product + 1;
        });
        return some.unwrapOr(-7) * 100 + (order.isLt() ? 1 : order.isGt() ? 2 : 3) * 10 + (int) (wide.unwrapOr(-1L) % 10);
    }
}
