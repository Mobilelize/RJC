package demo.nativejar.values;

import dev.rjc.rust.alloc.string.RustString;
import dev.rjc.rust.alloc.vec.VecI32;
import dev.rjc.rust.core.hash.Hash;
import dev.rjc.rust.core.option.Option;
import dev.rjc.rust.core.time.Duration;
import dev.rjc.rust.std.hash.DefaultHasher;
import dev.rjc.rust.std.hash.RandomState;

/** Hashes by Rust's DefaultHasher, the same in native code and on the JVM; copies of iterators, and cycle. */
public final class Hashed {
    private Hashed() {}

    public static long values(int x, String name) {
        DefaultHasher hasher = new DefaultHasher();
        Hash.hash(x, hasher);
        Hash.hash(name, hasher);
        long first = hasher.finish();
        VecI32 numbers = new VecI32();
        for (int i = 0; i < x; i++) numbers.push(i * x);
        Hash.hash(numbers, hasher);
        DefaultHasher copy = hasher.clone();
        Hash.hash(Option.some(x), hasher);
        copy.writeU32(x);
        RustString text = new RustString();
        text.push('a' + x);
        Hash.hash(text, copy);
        Hash.hash(Duration.fromMillis(x * 1001L), copy);
        return first * 31 + hasher.finish() * 7 + copy.finish();
    }

    public static boolean random(int x) {
        RandomState state = new RandomState();
        return state.hashOne(x) == state.hashOne(x) && state.hashOne(x) != state.hashOne(x + 1);
    }

    /** The numbers around and around, and two walks from one place. */
    public static long around(int count) {
        VecI32 numbers = new VecI32();
        for (int i = 0; i < count; i++) numbers.push(i * 3 - 4);
        long sum = numbers.asSlice().iter().cycle().skip(2L).take(11L).map(v -> v * 2).fold(1L, (total, v) -> total * 5 + v);
        var items = numbers.asSlice().iter().enumerate().skip(1L);
        items.next();
        var copy = items.clone();
        long left = items.count();
        while (true) {
            var item = copy.next();
            if (item.isNone()) return sum * 100 + left;
            var pair = item.unwrap();
            sum = sum * 7 + pair._0() * pair._1();
        }
    }
}
