package demo.nativejar.records;

import dev.rjc.rust.alloc.string.RustString;
import dev.rjc.rust.core.fmt.Fmt;
import dev.rjc.rust.core.hash.Hash;
import dev.rjc.rust.std.hash.DefaultHasher;

/** Records print as Rust's #[derive(Debug)] does, in native code and on the JVM. */
public final class RecordPrinting {
    private RecordPrinting() {}

    private static long sum(RustString text) {
        long sum = text.len() * 100000;
        for (int i = 0; i < text.len(); i++) sum += text.asBytes().get(i).unwrap() * (i % 7 + 1);
        return sum;
    }

    public static long plain(float low, float high) {
        return sum(Fmt.debug(SmallRecords.pair(low, high)));
    }

    public static long nested(int seed) {
        Inner inner = SmallRecords.inner(seed);
        return sum(Fmt.debugPretty(inner)) * 3 + sum(Fmt.format("{:?}|{:5?}", SmallRecords.flags(seed), new Real(seed / 4.0)));
    }

    /** A record hashes as Rust's #[derive(Hash)] does: its components in order. */
    public static long hashed(int seed) {
        DefaultHasher hasher = new DefaultHasher();
        Hash.hash(SmallRecords.inner(seed), hasher);
        Hash.hash(SmallRecords.flags(seed), hasher);
        return hasher.finish();
    }
}
