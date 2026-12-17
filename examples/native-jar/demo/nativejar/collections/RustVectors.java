package demo.nativejar.collections;

import dev.rjc.rust.core.option.Option;
import dev.rjc.rust.primitive.slice.SliceI32;
import dev.rjc.rust.core.slice.iter.IterI32;
import dev.rjc.rust.primitive.slice.SliceMutI32;
import dev.rjc.rust.primitive.Tuple2;
import dev.rjc.rust.alloc.vec.VecI32;
import dev.rjc.rust.alloc.vec.VecU8;
import dev.rjc.rust.alloc.string.RustString;

/**
 * Native methods that use Rust's Vec. In native code a VecI32 is a real {@code Vec<i32>}: it has
 * one local, its methods are the Rust functions, and Rust frees it when the method returns.
 */
public final class RustVectors {
    private RustVectors() {}

    /** Pushes count values, then folds them from the back with pop. */
    public static long pushAndPop(int count, int seed) {
        VecI32 values = new VecI32();
        for (int index = 0; index < count; index++) {
            values.push(seed + index * 31);
        }
        long sum = values.capacity();
        Option<Integer> last = values.pop();
        while (last.isSome()) {
            sum = sum * 3 + last.unwrap();
            last = values.pop();
        }
        return sum + values.len();
    }

    /** insert, remove, swapRemove, truncate, resize and dedup; an argument reads the vector it changes. */
    public static long edit(int count, long at) {
        VecI32 values = VecI32.withCapacity(2);
        for (int index = 0; index < count; index++) {
            values.push((int) values.len() / 2);
        }
        values.insert(at, -5);
        values.dedup();
        values.resize(values.len() + 3, 9);
        int removed = values.remove(at);
        int swapped = values.swapRemove(0);
        values.truncate(4);
        return removed * 1000003L + swapped * 1009L + values.len() * 17 + values.capacity();
    }

    /** Two vectors: splitOff makes the second, append moves it back. */
    public static long splitAndAppend(int count, long at) {
        VecI32 head = new VecI32();
        for (int index = 0; index < count; index++) {
            head.push(index);
        }
        VecI32 tail = head.splitOff(at);
        long lengths = head.len() * 100 + tail.len();
        tail.reserve(10);
        tail.append(head);
        boolean emptied = head.isEmpty();
        head.clear();
        return lengths * 1000 + tail.len() * 10 + (emptied ? 1 : 0) + tail.capacity() * 100000;
    }

    /** An unsigned element type: a u8 is carried in a byte. */
    public static int bytes(byte first, byte second) {
        VecU8 values = new VecU8();
        values.push(first);
        values.push(second);
        values.reserveExact(5);
        return values.pop().unwrapOr((byte) 0) * 256 + values.swapRemove(0) + (int) values.capacity() * 65536;
    }

    /**
     * Slices borrow the vector: first a shared view, split in two, then a mutable view that sorts
     * and rotates in place. In native code these are Rust references and rustc checks the borrows.
     */
    public static long slices(int count, long mid) {
        VecI32 values = new VecI32();
        for (int index = 0; index < count; index++) {
            values.push((index * 7) % 5);
        }
        SliceI32 view = values.asSlice();
        Tuple2<SliceI32, SliceI32> halves = view.splitAt(mid);
        long sum = halves._0().len() * 100 + halves._1().first().unwrapOr(-1) + (view.contains(3) ? 1000 : 0);
        SliceMutI32 all = values.asMutSlice();
        all.sortUnstable();
        boolean sorted = all.isSorted();
        all.reverse();
        all.rotateLeft(mid);
        all.swap(0, mid);
        long edited = all.get(0).unwrapOr(-7) * 31L + all.last().unwrapOr(-9);
        // A shared view of the mutable one is a value: it can be used twice in one expression.
        SliceI32 whole = all.shared();
        boolean prefixed = whole.startsWith(whole.splitAt(1)._0());
        values.push(1);
        return sum * 1000 + edited * 4 + (sorted ? 2 : 0) + (prefixed ? 1 : 0) + values.len() * 1000000;
    }

    /**
     * Writes through an index, then walks the slice with its iterator from both ends. An index
     * outside the slice panics, in Rust and here.
     */
    public static long iterate(int count, long at) {
        VecI32 values = new VecI32();
        for (int index = 0; index < count; index++) {
            values.push(index * 3 - 4);
        }
        SliceMutI32 all = values.asMutSlice();
        all.set(at, 50);
        SliceI32 view = all.shared();
        long total = view.index(at);
        IterI32 items = view.iter();
        Option<Integer> back = items.nextBack();
        Option<Integer> item = items.next();
        while (item.isSome()) {
            total = total * 3 + item.unwrapOr(0);
            item = items.next();
        }
        IterI32 rest = view.iter();
        Option<Integer> third = rest.nth(2);
        long left = rest.len();
        long tail = rest.asSlice().len();
        Option<Integer> largest = rest.max();
        return total + back.unwrapOr(-1) * 7L + third.unwrapOr(-2) * 11L + left * 13 + tail * 17
                + largest.unwrapOr(-3) * 19L + rest.count() * 23;
    }

    /**
     * Rust's String: lengths and indexes count UTF-8 bytes, a char is an int code point, and the
     * Java String argument is a borrowed &str. An index inside a char panics, in Rust and here.
     */
    public static long text(int count, long at, String piece) {
        RustString text = RustString.withCapacity(3);
        for (int index = 0; index < count; index++) {
            text.push(index % 2 == 0 ? 0x61 + index : 0x1F600);
            text.pushStr(piece);
        }
        text.insert(at, 0xE9);
        text.insertStr(0, piece);
        long bytes = text.asBytes().len();
        int removed = text.remove(0);
        long popped = text.pop().unwrapOr(-1);
        text.truncate(at + 2);
        RustString tail = text.splitOff(at / 2);
        boolean empty = tail.isEmpty();
        tail.clear();
        tail.reserve(at);
        return removed * 1000003L + popped * 1009L + bytes * 13 + text.len() * 101 + text.capacity() * 100000L
                + tail.capacity() * 7 + (empty ? 1 : 0);
    }

    /** Keep Unicode scalar values, then consume the String and read the UTF-8 bytes as a Vec. */
    public static long retainBytes(String piece, int rejected, int divisor) {
        RustString text = RustString.withCapacity(32);
        text.pushStr(piece);
        text.retain(codePoint -> codePoint != rejected && (codePoint % divisor >= 0));
        VecU8 bytes = text.intoBytes();
        long result = bytes.capacity();
        for (long index = 0; index < bytes.len(); index++) {
            result = result * 31 + (bytes.asSlice().index(index) & 255);
        }
        return result;
    }

    /**
     * A String result: native code builds a Rust String and returns a view of it; the Java caller
     * gets a java.lang.String with the same text.
     */
    public static String repeat(int count, String piece) {
        RustString text = RustString.new_();
        for (int index = 0; index < count; index++) {
            text.pushStr(piece);
            text.push(0x30 + index % 10);
        }
        return text.asStr();
    }

    /** The argument back: a borrowed &str becomes an owned String before the call returns. */
    public static String echo(String piece) {
        return piece;
    }

    /** A string constant chosen by control flow. */
    public static String pick(int which) {
        if (which > 0) {
            return "positive é😀";
        }
        return "";
    }
}
