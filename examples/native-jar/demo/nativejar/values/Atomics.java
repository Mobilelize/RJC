package demo.nativejar.values;

import dev.rjc.rust.alloc.vec.VecI32;
import dev.rjc.rust.core.option.Option;
import dev.rjc.rust.core.result.Result;
import dev.rjc.rust.core.sync.atomic.AtomicBool;
import dev.rjc.rust.core.sync.atomic.AtomicI32;
import dev.rjc.rust.core.sync.atomic.AtomicI64;
import dev.rjc.rust.core.sync.atomic.AtomicOrdering;
import dev.rjc.rust.core.sync.atomic.AtomicU8;
import dev.rjc.rust.core.sync.atomic.AtomicUsize;

/** Native methods with Rust's atomics in their locals. No other thread sees such an atomic. */
public final class Atomics {
    private Atomics() {}

    public static long integers(int first, int step, int rounds) {
        AtomicI32 value = new AtomicI32(first);
        long seen = 0;
        for (int round = 0; round < rounds; round++) {
            seen = seen * 31 + value.fetchAdd(step, AtomicOrdering.Relaxed);
            seen = seen * 31 + value.fetchXor(round, AtomicOrdering.AcqRel);
            seen = seen * 31 + value.fetchMax(round * 1000, AtomicOrdering.SeqCst);
        }
        value.store(value.swap(step, AtomicOrdering.AcqRel) - 1, AtomicOrdering.Release);
        return seen * 31 + value.intoInner();
    }

    /** Both cases of compare_exchange, and fetch_update with a function that stops. */
    public static long exchanges(int first, int expected, int limit) {
        AtomicU8 narrow = new AtomicU8((byte) first);
        Result<Byte, Byte> exchanged = narrow.compareExchange((byte) expected, (byte) 200, AtomicOrdering.AcqRel, AtomicOrdering.Acquire);
        long answer = exchanged.isOk() ? 1000 + exchanged.unwrap() : 2000 + exchanged.unwrapErr();
        answer = answer * 1000 + narrow.fetchAdd((byte) 100, AtomicOrdering.SeqCst);
        AtomicI64 wide = new AtomicI64(first);
        Result<Long, Long> updated = wide.fetchUpdate(AtomicOrdering.SeqCst, AtomicOrdering.Relaxed,
                held -> held < limit ? Option.some(held * 3 + 1) : Option.<Long>none());
        return answer * 1000 + (updated.isOk() ? 1 : 0) + wide.load(AtomicOrdering.SeqCst);
    }

    public static long flags(boolean first, int count) {
        AtomicBool flag = new AtomicBool(first);
        AtomicUsize hits = new AtomicUsize(0);
        for (int index = 0; index < count; index++) {
            if (flag.fetchNot(AtomicOrdering.SeqCst)) hits.fetchAdd(index, AtomicOrdering.Relaxed);
            flag.fetchAnd(index % 3 != 0, AtomicOrdering.SeqCst);
        }
        return hits.load(AtomicOrdering.Acquire) * 2 + (flag.load(AtomicOrdering.Relaxed) ? 1 : 0);
    }

    /** A lambda that yields nothing may be one call with a value, as in Java: the value is dropped. */
    public static long summed(int count) {
        VecI32 values = new VecI32();
        for (int index = 0; index < count; index++) values.push(index * 3 - 4);
        AtomicI64 total = new AtomicI64(0);
        values.asSlice().iter().forEach(v -> total.fetchAdd(v, AtomicOrdering.Relaxed));
        VecI32 doubled = new VecI32();
        values.asSlice().iter().forEach(v -> doubled.push(v * 2));
        return total.load(AtomicOrdering.SeqCst) * 100 + doubled.len();
    }

    /** Rust has no release load: the call panics. */
    public static int refused(int value, boolean release) {
        AtomicI32 held = new AtomicI32(value);
        return held.load(release ? AtomicOrdering.Release : AtomicOrdering.Acquire);
    }
}
