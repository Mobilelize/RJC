package demo.nativejar.values;

import dev.rjc.runtime.Place;
import dev.rjc.rust.alloc.rc.Rc;
import dev.rjc.rust.alloc.rc.RcWeak;
import dev.rjc.rust.alloc.sync.Arc;
import dev.rjc.rust.alloc.sync.ArcWeak;
import dev.rjc.rust.alloc.vec.VecI32;
import dev.rjc.rust.core.cell.Cell;
import dev.rjc.rust.core.cell.OnceCell;
import dev.rjc.rust.core.mem.Mem;
import dev.rjc.rust.core.option.Option;
import dev.rjc.rust.core.result.Result;
import dev.rjc.rust.primitive.Tuple0;

/** Native methods that share values with Rust's Rc and Arc. */
public final class RcForms {
    private RcForms() {}

    /** Two handles of one cell: what one writes, the other reads. */
    public static long shared(int count) {
        Rc<Cell<Integer>> total = new Rc<>(new Cell<>(0));
        Rc<Cell<Integer>> other = total.clone();
        for (int index = 0; index < count; index++) {
            total.asRef().set(total.asRef().get() + index);
            other.asRef().update(value -> value * 2);
        }
        return total.asRef().get() * 10L + Rc.strongCount(total) + (Rc.ptrEq(total, other) ? 100 : 0);
    }

    /** A value that lives as long as its last handle. */
    public static long counts(int value) {
        Rc<Integer> first = new Rc<>(value);
        RcWeak<Integer> weak = Rc.downgrade(first);
        long seen = weak.strongCount() * 10 + Rc.weakCount(first);
        for (int index = 0; index < 3; index++) {
            Rc<Integer> more = first.clone();
            RcWeak<Integer> watch = weak.clone();
            seen = seen * 10 + Rc.strongCount(more) + watch.weakCount();
            if (index == 1) {
                Rc.unwrapOrClone(more);
            } else {
                Mem.drop(more);
            }
            Mem.drop(watch);
        }
        Option<Rc<Integer>> up = weak.upgrade();
        if (up.isSome()) {
            Rc<Integer> held = up.unwrap();
            seen = seen * 100 + held.get() + Rc.strongCount(held);
            Mem.drop(held);
        }
        Mem.drop(first);
        Option<Rc<Integer>> gone = weak.upgrade();
        return seen * 10 + (gone.isNone() ? 1 : 0) + weak.weakCount();
    }

    /** What a method sees of handles that its caller holds. */
    private static long look(Rc<Cell<Integer>> shared, RcWeak<Cell<Integer>> weak) {
        Option<Rc<Cell<Integer>>> up = weak.upgrade();
        long seen = Rc.strongCount(shared) * 10 + weak.weakCount();
        if (up.isSome()) {
            Rc<Cell<Integer>> held = up.unwrap();
            held.asRef().set(held.asRef().get() + 1);
            seen += Rc.ptrEq(held, shared) ? 5 : 0;
            Mem.drop(held);
        }
        return seen;
    }

    public static long lent(int value) {
        Rc<Cell<Integer>> shared = new Rc<>(new Cell<>(value));
        RcWeak<Cell<Integer>> weak = Rc.downgrade(shared);
        long seen = look(shared, weak);
        seen = seen * 100 + look(shared, weak);
        return seen * 100 + shared.asRef().get() + Rc.strongCount(shared);
    }

    /** Copy on write: a handle that is shared gets a value of its own before it is changed. */
    public static long written(int value) {
        Rc<Integer> first = new Rc<>(value);
        Place<Integer> alone = Rc.makeMut(first);
        alone.set(alone.get() + 1);
        Rc<Integer> second = first.clone();
        Rc.makeMut(second).set(value * 3);
        long seen = first.get() * 1000L + second.get();
        Option<Place<Integer>> place = Rc.getMut(first);
        if (place.isSome()) place.unwrap().set(7);
        RcWeak<Integer> weak = Rc.downgrade(first);
        Rc.makeMut(first).set(8);
        return seen * 100 + first.get() * 10 + weak.strongCount() + (first.eq(second) ? 1 : 0) + (first.cmp(second).isGt() ? 2 : 0);
    }

    public static long taken(int value) {
        Rc<Integer> first = new Rc<>(value);
        Rc<Integer> second = first.clone();
        Result<Integer, Rc<Integer>> refused = Rc.tryUnwrap(first);
        long seen = refused.isErr() ? 1 : 0;
        Rc<Integer> back = refused.unwrapErr();
        seen = seen * 10 + Rc.strongCount(back);
        seen = seen * 10 + Rc.intoInner(back).unwrapOr(4);
        seen = seen * 10 + Rc.strongCount(second);
        return seen * 1000 + Rc.unwrapOrClone(second);
    }

    /** A value made while its own handle is there already, and a handle kept in a cell. */
    public static long cyclic(int value) {
        OnceCell<RcWeak<Integer>> own = new OnceCell<>();
        Cell<Long> inside = new Cell<>(9L);
        Rc<Integer> made = Rc.newCyclic(weak -> {
            inside.set(weak.strongCount() + weak.weakCount());
            return value + 1;
        });
        RcWeak<Integer> none = new RcWeak<>();
        long seen = inside.get() * 10 + made.get();
        Result<Tuple0, RcWeak<Integer>> kept = own.set(Rc.downgrade(made));
        Option<RcWeak<Integer>> itself = own.intoInner();
        seen = seen * 10 + Rc.weakCount(made) + (kept.isOk() ? 1 : 0);
        return seen * 10 + none.strongCount() + (itself.isSome() ? 2 : 0);
    }

    /** A list that several handles read. */
    public static long list(int count) {
        VecI32 values = new VecI32();
        for (int index = 0; index < count; index++) values.push(index * 7 % 5);
        Arc<VecI32> all = new Arc<>(values);
        Arc<VecI32> same = all.clone();
        ArcWeak<VecI32> weak = Arc.downgrade(all);
        long sum = all.asRef().asSlice().iter().fold(0L, (total, value) -> total * 3 + value) + same.asRef().len();
        boolean equal = all.eq(same);
        Mem.drop(all);
        Option<VecI32> last = Arc.intoInner(same);
        return sum * 100 + (last.isSome() ? last.unwrap().len() : -1) * 10 + weak.strongCount() + (equal ? 1 : 0);
    }
}
