package demo.nativejar.values;

import dev.rjc.runtime.Place;
import dev.rjc.rust.alloc.rc.Rc;
import dev.rjc.rust.alloc.vec.VecI32;
import dev.rjc.rust.core.mem.Mem;
import dev.rjc.rust.core.option.Option;
import dev.rjc.rust.core.result.Result;
import dev.rjc.rust.primitive.Tuple0;
import dev.rjc.rust.std.sync.OnceLock;

/** Native methods with Rust's OnceLock: a place that is written once. */
public final class OnceForms {
    private OnceForms() {}

    /** The second write is refused, and gives its value back. */
    public static long written(int value) {
        OnceLock<Integer> lock = new OnceLock<>();
        long seen = lock.get().isNone() ? 1 : 0;
        Result<Tuple0, Integer> first = lock.set(value);
        Result<Tuple0, Integer> second = lock.set(value + 1);
        seen = seen * 10 + (first.isOk() ? 1 : 0);
        return seen * 1000 + second.unwrapErr() * 10L + lock.get().unwrap();
    }

    /** Only the first function runs. */
    public static long made(int rounds) {
        OnceLock<Long> lock = new OnceLock<>();
        long sum = 0;
        for (int round = 0; round < rounds; round++) {
            long start = round + 5;
            sum += held(lock, start);
        }
        return sum;
    }

    private static long held(OnceLock<Long> lock, long start) {
        return lock.getOrInit(() -> start * start);
    }

    /** It can be emptied, copied and compared by its owner. */
    public static long owned(int value) {
        OnceLock<Integer> lock = OnceLock.from(value);
        Place<Integer> inside = lock.getMut().unwrap();
        inside.set(inside.get() * 3);
        OnceLock<Integer> other = lock.clone();
        long seen = lock.eq(other) ? 1 : 0;
        Option<Integer> taken = lock.take();
        seen = seen * 10 + (lock.eq(other) ? 1 : 0);
        return seen * 1000 + taken.unwrap() + other.intoInner().unwrap();
    }

    public static long list(int count) {
        OnceLock<VecI32> lock = OnceLock.from(new VecI32());
        for (int index = 0; index < count; index++) lock.getMut().unwrap().get().push(index);
        return lock.intoInner().unwrap().len();
    }

    /** The end of the lock ends the handle in it. */
    public static long counted(int value) {
        Rc<Integer> shared = new Rc<>(value);
        OnceLock<Rc<Integer>> lock = OnceLock.from(shared.clone());
        long seen = Rc.strongCount(shared);
        Mem.drop(lock);
        return seen * 10 + Rc.strongCount(shared);
    }

    public static int failing(int value) {
        OnceLock<Integer> lock = new OnceLock<>();
        return lock.getOrInit(() -> 60 / value);
    }
}
