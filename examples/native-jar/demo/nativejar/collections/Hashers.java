package demo.nativejar.collections;

import dev.rjc.rust.FastState;
import dev.rjc.rust.alloc.vec.VecI32;
import dev.rjc.rust.core.mem.Mem;
import dev.rjc.rust.std.collections.hash_map.HashMapI32;
import dev.rjc.rust.std.collections.hash_map.HashMapI64;
import dev.rjc.rust.std.collections.hash_map.HashMapU8;
import dev.rjc.rust.std.collections.hash_map.HashMapU16;
import dev.rjc.rust.std.collections.hash_map.HashMapUSize;
import dev.rjc.rust.std.collections.hash_set.HashSetI32;
import dev.rjc.rust.std.collections.hash_set.HashSetI64;
import dev.rjc.rust.std.hash.RandomState;

/** Maps and sets made with a hasher: the contents are the same with each, and maps of both mix. */
public final class Hashers {
    private Hashers() {}

    private static long filled(HashMapI32<Long> map, int count) {
        for (int i = 0; i < count; i++) map.insert(i * 65536, (long) i);
        for (int i = 0; i < count; i += 3) map.remove(i * 65536);
        long sum = map.len();
        for (int i = 0; i < count; i++) sum = sum * 31 + map.get(i * 65536).unwrapOr(-1L);
        return sum;
    }

    public static long maps(int count) {
        HashMapI32<Long> fast = HashMapI32.withHasher(new FastState());
        HashMapI32<Long> random = HashMapI32.withHasher(new RandomState());
        HashMapI32<Long> plain = new HashMapI32<>();
        long sum = filled(fast, count) + filled(random, count) * 3 + filled(plain, count) * 5;
        HashMapI32<Long> copy = fast.clone();
        copy.shrinkToFit();
        boolean same = fast.eq(random) && plain.eq(fast) && copy.eq(plain);
        copy.entry(1).orInsert(4L);
        return sum * 10 + (same ? 1 : 0) + (copy.eq(fast) ? 2 : 0) + copy.values().fold(0L, (total, value) -> total + value);
    }

    public static long sets(int count) {
        FastState state = new FastState();
        HashSetI32 left = HashSetI32.withCapacityAndHasher(count, state);
        HashSetI32 right = HashSetI32.withHasher(state);
        HashSetI32 other = new HashSetI32();
        long room = left.capacity();
        for (int i = 0; i < count; i++) {
            left.insert(i * 2);
            right.insert(i * 3);
            other.insert(i * 5);
        }
        boolean kept = left.capacity() == room;
        long sum = left.union(right).fold(0L, (total, value) -> total + value);
        sum = sum * 7 + left.intersection(other).fold(0L, (total, value) -> total + value);
        sum = sum * 7 + other.difference(right).count();
        return sum * 10 + (kept ? 1 : 0) + room;
    }

    /** Keys of each width, and keys whose low bits are all alike. */
    public static long keys(int count) {
        HashMapI64<Integer> wide = HashMapI64.withHasher(new FastState());
        HashMapU8<Integer> bytes = HashMapU8.withHasher(new FastState());
        HashMapU16<Integer> shorts = HashMapU16.withCapacityAndHasher(9L, new FastState());
        HashMapUSize<Integer> sizes = HashMapUSize.withHasher(new FastState());
        HashSetI64 high = HashSetI64.withHasher(new FastState());
        for (int i = 0; i < count; i++) {
            wide.insert((long) i << 40, i);
            bytes.insert((byte) i, i);
            shorts.insert((char) (i * 31), i);
            sizes.insert(-1L - i, i);
            high.insert(Long.MIN_VALUE + i);
        }
        long sum = wide.len() * 7 + bytes.len() * 5 + shorts.len() * 3 + sizes.len() + high.len();
        for (int i = 0; i < count; i++) {
            sum = sum * 31 + wide.get((long) i << 40).unwrapOr(-1) + bytes.get((byte) i).unwrapOr(-1) + shorts.get((char) (i * 31)).unwrapOr(-1)
                    + sizes.get(-1L - i).unwrapOr(-1) + (high.contains(Long.MIN_VALUE + i) ? 1 : 0);
        }
        return sum;
    }

    /** A map of owned values with a chosen hasher, given away; the layout is said to be that of Rust's own type. */
    public static long kept(int count) {
        HashMapI32<VecI32> groups = HashMapI32.withHasher(new FastState());
        for (int i = 0; i < count; i++) groups.entry(i % 7).orInsert(new VecI32()).get().push(i);
        long size = Mem.sizeOf(HashSetI32.class) * 100 + Mem.sizeOfVal(groups);
        return size * 1_000_000 + groups.intoValues().fold(0L, (total, group) -> total + group.len());
    }
}
