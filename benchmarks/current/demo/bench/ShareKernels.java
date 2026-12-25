package demo.bench;

import dev.rjc.rust.alloc.rc.Rc;
import dev.rjc.rust.alloc.sync.Arc;
import dev.rjc.rust.core.cell.Cell;
import dev.rjc.rust.core.cell.RefCell;
import dev.rjc.rust.core.cell.RefMut;
import dev.rjc.rust.core.mem.Mem;
import dev.rjc.rust.core.option.Option;
import dev.rjc.rust.core.sync.atomic.AtomicI64;
import dev.rjc.rust.core.sync.atomic.AtomicOrdering;
import dev.rjc.rust.std.sync.Mutex;
import dev.rjc.rust.std.sync.MutexGuard;
import dev.rjc.rust.std.sync.RwLock;
import dev.rjc.rust.std.sync.RwLockReadGuard;

/**
 * Values that several places share: cells, counted pointers, locks and atomics, each step one use. Compiled by javac this is RJC on the
 * JVM; packaged, native code. ShareKernelsApp has the same work with Java's classes, share.rs in Rust.
 */
public final class ShareKernels {
    private ShareKernels() {}

    public static long cell(int count) {
        Cell<Long> total = new Cell<>(1L);
        for (int index = 0; index < count; index++) total.set(total.get() * 31 + index);
        return total.get();
    }

    public static long refcell(int count) {
        RefCell<Long> total = new RefCell<>(1L);
        for (int index = 0; index < count; index++) {
            RefMut<Long> writer = total.borrowMut();
            writer.set(writer.get() * 31 + index);
            Mem.drop(writer);
        }
        return total.intoInner();
    }

    /** Another handle, a read through it, its end. */
    public static long rc(int count) {
        Rc<Cell<Long>> first = new Rc<>(new Cell<>(1L));
        for (int index = 0; index < count; index++) {
            Rc<Cell<Long>> second = first.clone();
            second.asRef().set(second.asRef().get() * 31 + index);
            Mem.drop(second);
        }
        return first.asRef().get();
    }

    public static long arc(int count) {
        Arc<Long> first = new Arc<>(7L);
        long total = 1;
        for (int index = 0; index < count; index++) {
            Arc<Long> second = first.clone();
            total = total * 31 + second.get();
            Mem.drop(second);
        }
        return total;
    }

    public static long mutex(int count) {
        Mutex<Long> total = new Mutex<>(1L);
        for (int index = 0; index < count; index++) {
            MutexGuard<Long> guard = total.lock().unwrap();
            guard.set(guard.get() * 31 + index);
            Mem.drop(guard);
        }
        return total.intoInner().unwrap();
    }

    public static long rwlock(int count) {
        RwLock<Long> held = new RwLock<>(7L);
        long total = 1;
        for (int index = 0; index < count; index++) {
            RwLockReadGuard<Long> guard = held.read().unwrap();
            total = total * 31 + guard.get();
            Mem.drop(guard);
        }
        return total;
    }

    public static long load(int count) {
        AtomicI64 value = new AtomicI64(7);
        long total = 1;
        for (int index = 0; index < count; index++) total = total * 31 + value.load(AtomicOrdering.Acquire);
        return total;
    }

    public static long store(int count) {
        AtomicI64 value = new AtomicI64(7);
        for (int index = 0; index < count; index++) value.store(index, AtomicOrdering.Release);
        return value.load(AtomicOrdering.Acquire);
    }

    public static long add(int count) {
        AtomicI64 value = new AtomicI64(7);
        long total = 1;
        for (int index = 0; index < count; index++) total = total * 31 + value.fetchAdd(index, AtomicOrdering.Relaxed);
        return total;
    }

    public static long xor(int count) {
        AtomicI64 value = new AtomicI64(7);
        long total = 1;
        for (int index = 0; index < count; index++) total = total * 31 + value.fetchXor(index, AtomicOrdering.AcqRel);
        return total;
    }

    /** Every second exchange finds another value and fails. */
    public static long exchange(int count) {
        AtomicI64 value = new AtomicI64(0);
        long done = 0;
        for (int index = 0; index < count; index++) {
            if (value.compareExchange(index & 2, index & 3, AtomicOrdering.AcqRel, AtomicOrdering.Acquire).isOk()) done++;
        }
        return done * 10 + value.load(AtomicOrdering.Acquire);
    }

    public static long update(int count) {
        AtomicI64 value = new AtomicI64(1);
        for (int index = 0; index < count; index++) {
            long step = index;
            value.fetchUpdate(AtomicOrdering.AcqRel, AtomicOrdering.Acquire, held -> Option.some(held * 31 + step)).unwrap();
        }
        return value.load(AtomicOrdering.Acquire);
    }
}
