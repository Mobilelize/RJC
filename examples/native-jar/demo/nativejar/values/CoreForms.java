package demo.nativejar.values;

import dev.rjc.runtime.Place;
import dev.rjc.rust.alloc.vec.VecI32;
import dev.rjc.rust.core.cell.Cell;
import dev.rjc.rust.core.cell.OnceCell;
import dev.rjc.rust.core.cmp.Cmp;
import dev.rjc.rust.core.cmp.Ordering;
import dev.rjc.rust.core.hint.Hint;
import dev.rjc.rust.core.mem.Mem;
import dev.rjc.rust.core.ops.ControlFlow;
import dev.rjc.rust.core.option.Option;
import dev.rjc.rust.primitive.Tuple0;
import dev.rjc.rust.primitive.Tuple2;

/** Native methods with ControlFlow, cells that two lambdas share, and functions of core::mem, core::cmp and core::hint. */
public final class CoreForms {
    private CoreForms() {}

    private static void fill(VecI32 values, int count) {
        for (int index = 0; index < count; index++) values.push(index * 37 % 23 - 5);
    }

    /** The first value above a limit with the sum before it, or the whole sum. */
    public static long search(int count, int limit) {
        VecI32 values = new VecI32();
        fill(values, count);
        var items = values.asSlice().iter();
        ControlFlow<Tuple2<Integer, Integer>, Integer> found = items.tryFold(ControlFlow.continue_(0),
                (sum, value) -> value > limit ? ControlFlow.break_(new Tuple2<>(value, sum)) : ControlFlow.continue_(sum + value));
        long answer = items.count();
        if (found.isBreak()) {
            var pair = found.breakValue().unwrap();
            answer = answer * 1000 + pair._0() * 31 + pair._1();
        }
        ControlFlow<Integer, Tuple0> last = values.asSlice().iter().rev().tryForEach(ControlFlow.continue_(Tuple0.UNIT),
                value -> value > limit ? ControlFlow.break_(value) : ControlFlow.continue_(Tuple0.UNIT));
        ControlFlow<Long, Integer> mapped = last.mapBreak(value -> value * 3L).mapContinue(unit -> count);
        return answer * 1000 + mapped.breakValue().unwrapOr(-7L) * 10 + mapped.continueValue().unwrapOr(-9) + (last.isContinue() ? 1 : 0);
    }

    /** One lambda writes the cell that another reads, which a captured variable does not allow. */
    public static long shared(int count) {
        VecI32 values = new VecI32();
        fill(values, count);
        Cell<Integer> highest = new Cell<>(Integer.MIN_VALUE);
        Cell<Long> steps = new Cell<>(0L);
        long records = values.asSlice().iter()
                .inspect(value -> steps.update(old -> old + 1))
                .filter(value -> value > highest.get())
                .map(value -> {
                    int before = highest.replace(value);
                    return before == Integer.MIN_VALUE ? 1L : (long) value - before;
                })
                .fold(0L, (total, value) -> total * 31 + value + steps.get());
        Cell<Integer> other = new Cell<>(count);
        highest.swap(other);
        Place<Integer> place = other.getMut();
        place.set(place.get() / 2);
        return records * 100 + highest.get() + other.intoInner() + steps.intoInner();
    }

    public static long once(int count, int limit) {
        VecI32 values = new VecI32();
        fill(values, count);
        OnceCell<Integer> first = new OnceCell<>();
        Cell<Integer> made = new Cell<>(0);
        long sum = 0;
        for (int index = 0; index < count; index++) {
            int value = values.asSlice().index(index);
            if (value <= limit) continue;
            sum += first.getOrInit(() -> {
                made.set(made.get() + 1);
                return value * 2;
            });
        }
        sum = sum * 10 + made.get();
        sum = sum * 10 + (first.set(limit).isOk() ? 1 : 0);
        Option<Place<Integer>> place = first.getMut();
        if (place.isSome()) {
            var held = place.unwrap();
            held.set(held.get() + 1);
        }
        sum = sum * 1000 + first.take().unwrapOr(-1);
        return sum * 10 + (first.get().isNone() ? 1 : 0) + first.intoInner().unwrapOr(3);
    }

    public static long moved(int a, int b) {
        Place<Integer> x = Place.holding(a), y = Place.holding(b);
        Mem.swap(x, y);
        int old = Mem.replace(x, 70);
        VecI32 values = new VecI32();
        values.push(a);
        values.push(b);
        long seen = values.len();
        Mem.drop(values);
        return ((old * 31L + x.get()) * 31 + y.get()) * 10 + seen;
    }

    private static Ordering order(int left, int right) {
        return left < right ? Ordering.Less : left > right ? Ordering.Greater : Ordering.Equal;
    }

    public static long compared(int a, int b) {
        long answer = Cmp.min(a, b) * 31L + Cmp.max(a, b);
        answer = answer * 31 + Cmp.minBy(a, b, (x, y) -> order(x & 3, y & 3));
        answer = answer * 31 + Cmp.maxBy(a, b, (x, y) -> order(x & 3, y & 3));
        answer = answer * 31 + Cmp.minByKey(a, b, value -> value / 4);
        answer = answer * 31 + Cmp.maxByKey(a, b, value -> value / 4);
        Hint.spinLoop();
        return answer * 31 + Hint.selectUnpredictable(a > b, a, Hint.blackBox(b));
    }
}
