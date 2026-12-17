package demo.nativejar.values;

import dev.rjc.runtime.Place;
import dev.rjc.rust.alloc.rc.Rc;
import dev.rjc.rust.alloc.vec.VecI32;
import dev.rjc.rust.core.cell.BorrowError;
import dev.rjc.rust.core.cell.BorrowMutError;
import dev.rjc.rust.core.cell.Ref;
import dev.rjc.rust.core.cell.RefCell;
import dev.rjc.rust.core.cell.RefMut;
import dev.rjc.rust.core.mem.Mem;
import dev.rjc.rust.core.result.Result;

/** Native methods that share a value with Rust's RefCell: many readers or one writer, checked while they run. */
public final class RefCellForms {
    private RefCellForms() {}

    /** A writer in each round of a loop, then a reader. */
    public static long sum(int count) {
        RefCell<Long> total = new RefCell<>(0L);
        for (int index = 0; index < count; index++) {
            RefMut<Long> writer = total.borrowMut();
            writer.set(writer.get() * 3 + index);
            Mem.drop(writer);
        }
        Ref<Long> reader = total.borrow();
        return reader.get();
    }

    /** What the cell allows while it is read by two, by one and by nobody. */
    public static long states(int value) {
        RefCell<Integer> cell = new RefCell<>(value);
        Ref<Integer> first = cell.borrow();
        Ref<Integer> second = Ref.clone(first);
        long seen = state(cell);
        Mem.drop(first);
        seen = seen * 10 + state(cell);
        int read = second.get();
        Mem.drop(second);
        seen = seen * 10 + state(cell);
        RefMut<Integer> writer = cell.borrowMut();
        writer.set(read + 1);
        seen = seen * 10 + state(cell);
        Mem.drop(writer);
        return seen * 100 + cell.intoInner();
    }

    /** 2 for a cell that may be written, 1 for one that may only be read. */
    private static int state(RefCell<Integer> cell) {
        Result<RefMut<Integer>, BorrowMutError> writer = cell.tryBorrowMut();
        if (writer.isOk()) {
            Mem.drop(writer);
            return 2;
        }
        Result<Ref<Integer>, BorrowError> reader = cell.tryBorrow();
        boolean reads = reader.isOk();
        Mem.drop(reader);
        return reads ? 1 : 0;
    }

    /** One list with two owners: the value is in an Rc, and each owner may change it. */
    public static long shared(int count) {
        Rc<RefCell<VecI32>> first = new Rc<>(new RefCell<>(new VecI32()));
        Rc<RefCell<VecI32>> second = first.clone();
        for (int index = 0; index < count; index++) {
            RefMut<VecI32> list = index % 2 == 0 ? first.asRef().borrowMut() : second.asRef().borrowMut();
            list.asMut().get().push(index * index);
            Mem.drop(list);
        }
        Ref<VecI32> list = second.asRef().borrow();
        return list.asRef().asSlice().iter().fold(0L, (total, value) -> total * 2 + value) * 10 + list.asRef().len() + Rc.strongCount(first);
    }

    /** The functions that borrow for one call. */
    public static long calls(int value) {
        RefCell<Integer> left = new RefCell<>(value);
        RefCell<Integer> right = left.clone();
        long seen = left.eq(right) ? 1 : 0;
        seen = seen * 100 + left.replace(7);
        seen = seen * 100 + right.replaceWith(place -> {
            place.set(place.get() + 1);
            return place.get() * 2;
        });
        left.swap(right);
        Place<Integer> inside = right.getMut();
        inside.set(inside.get() + 1);
        seen = seen * 10 + (left.cmp(right).isGt() ? 1 : 0);
        return seen * 10000 + left.intoInner() * 100L + right.intoInner();
    }

    /** A writer beside a reader is Rust's panic. */
    public static int refused(int value) {
        RefCell<Integer> cell = new RefCell<>(value);
        Ref<Integer> reader = cell.borrow();
        if (value > 2) {
            RefMut<Integer> writer = cell.borrowMut();
            writer.set(1);
            Mem.drop(writer);
        }
        return reader.get();
    }
}
