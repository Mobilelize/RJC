package demo.nativejar.values;

import dev.rjc.rust.alloc.collections.btree_map.BTreeMapU32;
import dev.rjc.rust.alloc.collections.binary_heap.BinaryHeapU8;
import dev.rjc.rust.alloc.collections.vec_deque.VecDequeU32;
import dev.rjc.rust.alloc.string.RustString;
import dev.rjc.rust.core.net.Ipv4Addr;
import dev.rjc.rust.core.option.Option;
import dev.rjc.rust.core.time.Duration;
import dev.rjc.rust.std.collections.hash_map.HashMapI32;

/** Values that are copied, compared and ordered as whole values: collections, Option, String, Duration, addresses. */
public final class Compared {
    private Compared() {}

    /** A copy stays as it was when the original changes. */
    public static long copies(int x) {
        VecDequeU32 first = new VecDequeU32();
        first.pushBack(x);
        first.pushFront(-x);
        VecDequeU32 second = first.clone();
        first.pushBack(7);
        BTreeMapU32<Integer> map = new BTreeMapU32<>();
        map.insert(x, x * 3);
        BTreeMapU32<Integer> other = map.clone();
        boolean same = map.eq(other);
        other.insert(x + 1, 0);
        BinaryHeapU8 heap = new BinaryHeapU8();
        heap.push((byte) x);
        heap.push((byte) 200);
        BinaryHeapU8 copy = heap.clone();
        heap.clear();
        return second.len() * 1000 + first.len() * 100 + (same ? 10 : 0) + (map.ne(other) ? 1 : 0) + copy.len() * 100000;
    }

    /** Unsigned elements, and a shorter sequence before a longer one. */
    public static long order(int x, int y) {
        VecDequeU32 left = new VecDequeU32();
        VecDequeU32 right = new VecDequeU32();
        left.pushBack(x);
        right.pushBack(y);
        long bits = (left.lt(right) ? 1 : 0) + (left.le(right) ? 2 : 0) + (left.gt(right) ? 4 : 0) + (left.ge(right) ? 8 : 0);
        right.pushBack(0);
        bits += left.cmp(right).isLt() ? 16 : 0;
        VecDequeU32 most = left.max(right);
        return bits * 10 + most.len();
    }

    public static long options(int x, int y) {
        Option<Integer> a = x > 0 ? Option.some(x) : Option.none();
        Option<Integer> b = y > 0 ? Option.some(y) : Option.none();
        long bits = (a.eq(b) ? 1 : 0) + (a.lt(b) ? 2 : 0) + (a.cmp(b).isGt() ? 4 : 0) + (a.clone().ne(b) ? 8 : 0);
        Option<Integer> most = a.max(b);
        return bits * 1000 + (most.isSome() ? most.unwrap() : 0);
    }

    public static long others(int x, int y) {
        RustString text = new RustString();
        text.push('a' + x);
        RustString copy = text.clone();
        text.push('b');
        Duration one = Duration.fromMillis(x * 100L);
        Duration two = Duration.fromMillis(y * 100L);
        Duration held = one.clamp(Duration.ZERO, Duration.fromMillis(250L)).max(two);
        Ipv4Addr address = Ipv4Addr.fromBits(x - y);
        HashMapI32<Integer> map = new HashMapI32<>();
        map.insert(x, y);
        HashMapI32<Integer> same = new HashMapI32<>();
        same.insert(y, x);
        long bits = (copy.lt(text) ? 1 : 0) + (address.gt(Ipv4Addr.LOCALHOST) ? 2 : 0) + (map.eq(same) ? 4 : 0);
        return held.asSecs() * 10_000 + held.subsecMillis() * 10 + bits;
    }
}
