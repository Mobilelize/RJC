package demo.nativejar.values;

import dev.rjc.runtime.Place;
import dev.rjc.rust.alloc.sync.Arc;
import dev.rjc.rust.alloc.vec.VecI32;
import dev.rjc.rust.core.mem.Mem;
import dev.rjc.rust.core.result.Result;
import dev.rjc.rust.std.sync.Mutex;
import dev.rjc.rust.std.sync.MutexGuard;
import dev.rjc.rust.std.sync.PoisonError;
import dev.rjc.rust.std.sync.RwLock;
import dev.rjc.rust.std.sync.RwLockReadGuard;
import dev.rjc.rust.std.sync.RwLockWriteGuard;
import dev.rjc.rust.std.sync.TryLockError;

/** Native methods with Rust's locks: Mutex, RwLock, their guards and their errors. */
public final class LockForms {
    private LockForms() {}

    /** A guard reads and writes, and its end frees the lock. */
    public static long locked(int value) {
        Mutex<Integer> mutex = new Mutex<>(value);
        MutexGuard<Integer> guard = mutex.lock().unwrap();
        guard.set(guard.get() * 2);
        Place<Integer> inside = guard.asMut();
        inside.set(inside.get() + 1);
        long seen = taken(mutex) ? 1 : 0;
        Mem.drop(guard);
        seen = seen * 10 + (taken(mutex) ? 1 : 0);
        return seen * 1000 + mutex.intoInner().unwrap();
    }

    private static boolean taken(Mutex<Integer> mutex) {
        Result<MutexGuard<Integer>, TryLockError<MutexGuard<Integer>>> tried = mutex.tryLock();
        boolean held = tried.isErr();
        Mem.drop(tried);
        return held;
    }

    /** A list that two owners share. */
    public static long shared(int count) {
        Arc<Mutex<VecI32>> first = new Arc<>(new Mutex<>(new VecI32()));
        Arc<Mutex<VecI32>> second = first.clone();
        for (int index = 0; index < count; index++) {
            MutexGuard<VecI32> guard = index % 2 == 0 ? first.asRef().lock().unwrap() : second.asRef().lock().unwrap();
            guard.asMut().get().push(index * 3);
            Mem.drop(guard);
        }
        MutexGuard<VecI32> last = first.asRef().lock().unwrap();
        long length = last.asRef().len();
        long sum = last.asRef().asSlice().iter().fold(0L, (total, value) -> total * 2 + value);
        Mem.drop(last);
        return sum * 100 + length;
    }

    /** A guard that ends in a panic poisons the lock until that is cleared. */
    public static long poisoned(int value) {
        Mutex<Integer> mutex = new Mutex<>(value);
        MutexGuard<Integer> broken = mutex.lock().unwrap();
        broken.set(broken.get() + 1);
        broken.dropPanicking();
        long seen = mutex.isPoisoned() ? 1 : 0;
        Result<MutexGuard<Integer>, PoisonError<MutexGuard<Integer>>> again = mutex.lock();
        if (again.isErr()) {
            MutexGuard<Integer> guard = again.unwrapErr().intoInner();
            seen = seen * 100 + guard.get();
            Mem.drop(guard);
        }
        mutex.clearPoison();
        MutexGuard<Integer> clean = mutex.lock().unwrap();
        seen = seen * 100 + clean.get();
        Mem.drop(clean);
        return seen * 10 + (mutex.isPoisoned() ? 1 : 0);
    }

    /** Many readers or one writer, and a writer that turns into a reader. */
    public static long readers(int value) {
        RwLock<Integer> lock = new RwLock<>(value);
        RwLockReadGuard<Integer> one = lock.read().unwrap();
        RwLockReadGuard<Integer> two = lock.read().unwrap();
        long seen = state(lock) * 10 + one.get() + two.get();
        Mem.drop(one);
        Mem.drop(two);
        RwLockWriteGuard<Integer> writer = lock.write().unwrap();
        writer.set(writer.get() + 3);
        seen = seen * 10 + state(lock);
        RwLockReadGuard<Integer> reader = RwLockWriteGuard.downgrade(writer);
        seen = seen * 10 + state(lock);
        seen = seen * 100 + reader.get();
        Mem.drop(reader);
        return seen * 10 + state(lock);
    }

    /** 1 if it may be read, plus 2 if it may be written. */
    private static int state(RwLock<Integer> lock) {
        Result<RwLockReadGuard<Integer>, TryLockError<RwLockReadGuard<Integer>>> read = lock.tryRead();
        int found = read.isOk() ? 1 : 0;
        Mem.drop(read);
        Result<RwLockWriteGuard<Integer>, TryLockError<RwLockWriteGuard<Integer>>> written = lock.tryWrite();
        found += written.isOk() ? 2 : 0;
        Mem.drop(written);
        return found;
    }

    /** Locking twice on one thread is a Panic. */
    public static long twice(int value) {
        Mutex<Integer> mutex = new Mutex<>(value);
        MutexGuard<Integer> guard = mutex.lock().unwrap();
        if (value > 4) {
            MutexGuard<Integer> second = mutex.lock().unwrap();
            Mem.drop(second);
        }
        long seen = guard.get();
        Mem.drop(guard);
        return seen;
    }
}
