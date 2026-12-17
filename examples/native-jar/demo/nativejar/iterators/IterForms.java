package demo.nativejar.iterators;

import dev.rjc.rust.alloc.vec.VecI32;
import dev.rjc.rust.core.iter.adapters.Take;
import dev.rjc.rust.core.ops.range.RangeI32;
import dev.rjc.rust.core.option.Option;
import dev.rjc.rust.core.result.Result;

/** Native methods with Rust's by_ref, flat_map, and the sum, product and collect of Options and Results. */
public final class IterForms {
    private IterForms() {}

    /** Takes a part of an iterator, then goes on with the same iterator. */
    public static long parts(int count, int first, int limit) {
        RangeI32 values = new RangeI32(0, count);
        long head = values.byRef().take(first).fold(0L, (total, value) -> total * 31 + value);
        long below = values.byRef().takeWhile(value -> value < limit).count();
        Take<Integer, RangeI32> two = values.byRef().take(2);
        long pair = two.next().unwrapOr(-1) * 100 + two.next().unwrapOr(-1);
        VecI32 one = VecI32.fromIter(values.byRef().take(1));
        long rest = values.fold(one.len(), (total, value) -> total * 31 + value);
        return ((head * 31 + below) * 31 + pair) * 31 + rest;
    }

    private static int third(RangeI32 values) {
        return values.byRef().skip(2).next().unwrapOr(-5);
    }

    /** A helper reads a part of the caller's iterator. */
    public static long lent(int count) {
        RangeI32 values = new RangeI32(0, count);
        long first = third(values);
        long second = third(values);
        return (first * 100 + second) * 100 + values.count();
    }

    public static long flat(int count, int step) {
        long ranges = new RangeI32(0, count).flatMap(value -> new RangeI32(value, value + step)).fold(7L, (total, value) -> total * 31 + value);
        long nested = new RangeI32(1, count).flatMap(value -> new RangeI32(0, value).map(inner -> inner * value + step))
                .fold(7L, (total, value) -> total * 31 + value);
        var lists = new RangeI32(0, count).flatMap(value -> {
            VecI32 made = new VecI32();
            for (int index = 0; index < value % 4; index++) made.push(value * 10 + index);
            return made;
        });
        long listed = lists.next().unwrapOr(-3);
        while (true) {
            Option<Integer> next = lists.next();
            if (next.isNone()) break;
            listed = listed * 31 + next.unwrap();
        }
        return (ranges * 31 + nested) * 31 + listed;
    }

    /** None or an Err ends the iteration, and is the answer. */
    public static long sums(int count, int bad) {
        Option<Integer> sum = Option.sum(new RangeI32(1, count).map(value -> value == bad ? Option.<Integer>none() : Option.some(value * 3)),
                values -> values.fold(0, (total, value) -> total + value));
        Result<Long, Integer> product = Result.product(
                new RangeI32(1, count).map(value -> value == bad ? Result.<Integer, Integer>err(value + 50) : Result.<Integer, Integer>ok(value)),
                values -> values.fold(1L, (total, value) -> total * value));
        Option<VecI32> all = Option.fromIter(new RangeI32(0, count).map(value -> value == bad ? Option.<Integer>none() : Option.some(value)),
                values -> VecI32.fromIter(values));
        long answer = sum.unwrapOr(-1) * 1000L + product.mapOrElse(error -> (long) -error, value -> value);
        return answer * 1000 + (all.isSome() ? all.unwrap().len() : 77);
    }
}
