package demo.nativejar.iterators;

import dev.rjc.rust.alloc.collections.btree_set.BTreeSetI32;
import dev.rjc.rust.alloc.collections.btree_set.BTreeSetRange;
import dev.rjc.rust.alloc.vec.VecI32;
import dev.rjc.rust.core.iter.sources.FromFn;
import dev.rjc.rust.core.iter.sources.OnceWith;
import dev.rjc.rust.core.iter.sources.RepeatWith;
import dev.rjc.rust.core.iter.sources.Successors;
import dev.rjc.rust.core.ops.Bound;
import dev.rjc.rust.core.ops.range.RangeI32;
import dev.rjc.rust.core.ops.range.RangeU8;
import dev.rjc.rust.core.option.Option;
import dev.rjc.rust.primitive.Tuple2;

/** Native methods with the iterators that hold a function: from_fn, once_with, repeat_with and successors. */
public final class FunctionSources {
    private FunctionSources() {}

    /** The function takes from a vector of the method; what it leaves is read afterwards. */
    public static long popped(int count, int stop) {
        VecI32 values = new VecI32();
        for (int index = 0; index < count; index++) values.push(index * 3 - 4);
        long total = FromFn.fromFn(() -> values.pop()).takeWhile(value -> value != stop).fold(7L, (sum, value) -> sum * 31 + value);
        return total * 31 + values.len();
    }

    public static long stepped(int first, int count) {
        FromFn<Integer> none = FromFn.fromFn(() -> first > 2 ? Option.some(first) : Option.none());
        long answer = none.next().unwrapOr(-8);
        RangeI32 numbers = new RangeI32(first, first + count);
        long seen = RepeatWith.repeatWith(() -> numbers.next().unwrapOr(-1)).take(count + 2).fold(answer, (sum, value) -> sum * 31 + value);
        RepeatWith<Integer> same = RepeatWith.repeatWith(() -> first * 5);
        return seen * 31 + same.next().unwrap() + same.sizeHint()._0();
    }

    public static long once(int value, int divisor) {
        OnceWith<Integer> late = OnceWith.onceWith(() -> value / divisor);
        long answer = late.sizeHint()._0();
        answer = answer * 1000 + late.next().unwrapOr(-1);
        answer = answer * 1000 + late.nextBack().unwrapOr(-2);
        answer = answer * 1000 + late.sizeHint()._0();
        OnceWith<Integer> never = OnceWith.onceWith(() -> value / 0);
        return answer * 10 + never.sizeHint()._0();
    }

    public static long powers(int first, int factor, int limit) {
        Successors<Integer> powers = Successors.successors(first > 0 ? Option.some(first) : Option.<Integer>none(),
                value -> value < limit ? Option.some(value * factor) : Option.none());
        long answer = powers.sizeHint()._0();
        answer = answer * 31 + powers.next().unwrapOr(-3);
        return powers.fold(answer, (sum, value) -> sum * 31 + value);
    }

    /** start and end of a range that was iterated, and map of a Bound. */
    public static long ends(int first, int last, int kind) {
        RangeI32 range = new RangeI32(first, last);
        range.next();
        range.nextBack();
        RangeU8 bytes = new RangeU8((byte) first, (byte) 200);
        bytes.next();
        long answer = (range.start() * 1000L + range.end()) * 1000 + bytes.start() * 300L + bytes.end();
        Bound<Integer> bound = kind == 0 ? Bound.included(first) : kind == 1 ? Bound.excluded(first) : Bound.unbounded();
        Bound<Integer> moved = bound.map(value -> value * 2 + last);
        BTreeSetI32 values = BTreeSetI32.new_();
        for (int index = -10; index < 50; index++) values.insert(index);
        Bound<Integer> open = Bound.unbounded();
        BTreeSetRange<Integer> within = values.range(new Tuple2<>(moved, open));
        return answer * 1000 + within.next().unwrapOr(-99);
    }
}
