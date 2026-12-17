package demo.nativejar.values;

import dev.rjc.rust.alloc.rc.Rc;
import dev.rjc.rust.alloc.vec.VecI32;
import dev.rjc.runtime.Place;
import dev.rjc.rust.core.alloc.Layout;
import dev.rjc.rust.core.alloc.LayoutError;
import dev.rjc.rust.core.any.TypeId;
import dev.rjc.rust.core.any.Types;
import dev.rjc.rust.core.cell.Cell;
import dev.rjc.rust.core.mem.Mem;
import dev.rjc.rust.core.option.Option;
import dev.rjc.rust.core.result.Result;
import dev.rjc.rust.core.time.Duration;
import dev.rjc.rust.primitive.Tuple2;
import dev.rjc.rust.primitive.U16;
import dev.rjc.rust.primitive.U128;
import dev.rjc.rust.primitive.slice.SliceI32;

/** Native methods with the sizes of Rust's types. A class such as int.class is Rust's type argument. */
public final class LayoutForms {
    private LayoutForms() {}

    /** A struct in C's layout: each field at its offset, and the size of an array of them. */
    public static long struct(int count) {
        Layout layout = new Layout(byte.class);
        Tuple2<Layout, Long> number = layout.extend(new Layout(long.class)).unwrap();
        Tuple2<Layout, Long> last = number._0().extend(Layout.array(U16.class, count).unwrap()).unwrap();
        Layout whole = last._0().padToAlign();
        long seen = number._1() * 100 + last._1();
        seen = seen * 1000 + last._0().size();
        return (seen * 1000 + whole.size()) * 100 + whole.align();
    }

    public static long checked(long size, long align) {
        Result<Layout, LayoutError> made = Layout.fromSizeAlign(size, align);
        if (made.isErr()) {
            LayoutError error = made.unwrapErr();
            return error.eq(error.clone()) ? -1 : -2;
        }
        Layout layout = made.unwrap();
        Option<Layout> wider = layout.alignTo(64).ok();
        long seen = layout.eq(layout.clone()) ? 1 : 0;
        return seen * 10 + (wider.isSome() ? wider.unwrap().align() : 9);
    }

    public static long arrays(long count) {
        long seen = Layout.array(int.class, count).isOk() ? 1 : 0;
        seen = seen * 10 + (Layout.array(U128.class, count).isOk() ? 1 : 0);
        return seen * 10 + (Layout.array(VecI32.class, count).isOk() ? 1 : 0);
    }

    /** A String, a slice and an array have the layout of what they refer to. */
    public static long values(int number) {
        VecI32 items = new VecI32();
        for (int index = 0; index < number; index++) items.push(index);
        SliceI32 slice = items.asSlice();
        long seen = Layout.forValue(slice).size();
        long[] longs = {number, 2, 3};
        seen = seen * 100 + Mem.sizeOfVal(longs) + Mem.alignOfVal(longs);
        Cell<Integer> cell = new Cell<>(number);
        Place<Integer> place = cell.getMut();
        place.set(place.get() + 1);
        seen = seen * 10 + Mem.sizeOfVal(place);
        seen = seen * 100 + Mem.sizeOfVal("héllo") * 10 + Mem.alignOfVal("héllo");
        seen = seen * 100 + Mem.sizeOfVal(number) * 10 + Mem.alignOfVal((short) number);
        seen = seen * 100 + Mem.sizeOfVal(Duration.fromSecs(number));
        Rc<Integer> shared = new Rc<>(number);
        seen = seen * 10 + Layout.forValue(shared).align();
        return seen * 100 + Mem.sizeOfVal(items) + items.len();
    }

    /** The name of a type: of a class, of a value and of what a Place refers to. */
    public static String name(int which) {
        if (which == 0) return Types.typeName(VecI32.class);
        if (which == 1) return Types.typeNameOfVal(Duration.fromSecs(which));
        if (which == 2) return Types.typeNameOfVal("text");
        Cell<Integer> cell = new Cell<>(which);
        return Types.typeNameOfVal(cell.getMut());
    }

    public static int same(int number) {
        TypeId whole = TypeId.of(int.class);
        int seen = whole.eq(Types.typeId(number)) ? 1 : 0;
        seen = seen * 10 + (whole.clone().eq(Types.typeId((long) number)) ? 1 : 0);
        return seen * 10 + (whole.eq(TypeId.of(Integer.class)) ? 1 : 0);
    }

    public static long types() {
        Class<Integer> type = int.class;
        long seen = Mem.sizeOf(type) * 10 + Mem.alignOf(Character.class);
        seen = seen * 100 + Mem.sizeOf(VecI32.class);
        return seen * 100 + (Mem.needsDrop(VecI32.class) ? 10 : 0) + (Mem.needsDrop(double.class) ? 1 : 0);
    }
}
