package dev.rjc.runtime.support;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.rjc.rust.core.iter.Iterator;
import dev.rjc.rust.core.ops.range.RangeI32;
import dev.rjc.rust.core.ops.range.RangeU8;
import dev.rjc.rust.core.option.Option;
import dev.rjc.rust.primitive.slice.SliceI32;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.function.Function;
import java.util.function.Predicate;
import org.junit.jupiter.api.Test;

/** Iterator.each gives what next() gives, in the same order of calls, and stops at the same place. */
class IteratorEachTest {
    /** The chains; each writes what its functions are called with into the log. */
    private static LinkedHashMap<String, Function<List<Object>, Iterator<?, ?>>> chains(int length) {
        int[] data = new int[length];
        for (int index = 0; index < length; index++) data[index] = index * 7 % 11;
        var slice = SliceI32.of(data);
        var chains = new LinkedHashMap<String, Function<List<Object>, Iterator<?, ?>>>();
        chains.put("iter", log -> slice.iter());
        chains.put("range", log -> new RangeI32(-2, length));
        chains.put("empty range", log -> new RangeI32(5, 2));
        chains.put("last of i32", log -> new RangeI32(Integer.MAX_VALUE - length, Integer.MAX_VALUE));
        chains.put("range of u8", log -> new RangeU8((byte) 120, (byte) (120 + length)));
        chains.put("map", log -> slice.iter().map(item -> { log.add(item); return item + 1L; }));
        chains.put("filter", log -> slice.iter().filter(item -> { log.add(item); return item % 3 != 0; }));
        chains.put("filterMap", log -> slice.iter().filterMap(item -> { log.add(item); return item % 2 == 0 ? Option.some("m" + item) : Option.none(); }));
        chains.put("enumerate", log -> slice.iter().enumerate());
        chains.put("enumerate of filter", log -> slice.iter().filter(item -> item > 3).enumerate().map(pair -> pair._0() * 100 + pair._1()));
        for (long skipped : new long[] {0, 1, 3, 100}) chains.put("skip " + skipped, log -> slice.iter().map(item -> { log.add(item); return item; }).skip(skipped));
        // The shorter one first and second; both functions are logged, as Zip takes one item more from the first.
        for (long other : new long[] {0, 2, 100}) {
            chains.put("zip " + other, log -> slice.iter().inspect(log::add).zip(new RangeI32(0, 50).inspect(item -> log.add("b" + item)).take(other)));
        }
        chains.put("windows", log -> slice.windows(3).map(part -> part.index(0) * 100 + part.index(2)));
        chains.put("chunks", log -> slice.chunks(4).map(part -> part.len() * 100 + part.index(0)));
        chains.put("chunksMut", log -> dev.rjc.rust.primitive.slice.SliceMutI32.of(data).chunksMut(4).map(part -> part.len() * 100 + part.index(0)));
        chains.put("flatMap", log -> slice.iter().flatMap(item -> { log.add(item); return new RangeI32(0, item % 4).map(place -> item * 10 + place); }));
        chains.put("chain", log -> slice.iter().chain(slice.iter().skip(2)).map(item -> item ^ 5));
        chains.put("take", log -> slice.iter().map(item -> { log.add(item); return item; }).take(3));
        chains.put("deep", log -> slice.iter().enumerate().filter(pair -> pair._0() % 2 == 0).map(pair -> pair._1()).zip(slice.iter().skip(1)).skip(1));
        return chains;
    }

    /** Some items one way, then the rest by next(): what was given, what the functions saw, and the size hint between. */
    private static List<Object> run(Iterator<?, ?> items, List<Object> log, int stop, boolean each) {
        if (each) {
            boolean ended = items.each(new Predicate<Object>() {
                int left = stop;

                @Override public boolean test(Object item) {
                    log.add("item " + item);
                    return --left > 0;
                }
            });
            log.add(ended);
        } else {
            boolean ended = false;
            for (int left = stop; ; ) {
                Option<?> item = items.next();
                if (item.isNone()) {
                    ended = true;
                    break;
                }
                log.add("item " + item.unwrap());
                if (--left <= 0) break;
            }
            log.add(ended);
        }
        log.add(items.sizeHint().toString());
        for (Option<?> item = items.next(); item.isSome(); item = items.next()) log.add("then " + item.unwrap());
        return log;
    }

    @Test void eachIsTheLoopOverNext() {
        for (int length : new int[] {0, 1, 2, 5, 12}) {
            var chains = chains(length);
            for (String name : chains.keySet()) {
                for (int stop = 1; stop < 30; stop++) {
                    var byNext = new ArrayList<Object>();
                    var byEach = new ArrayList<Object>();
                    assertEquals(run(chains.get(name).apply(byNext), byNext, stop, false),
                            run(chains.get(name).apply(byEach), byEach, stop, true), name + " of " + length + ", stop at " + stop);
                }
            }
        }
    }

    /** An item taken from the back before, so that FlatMap holds an iterator at each end. */
    @Test void flatMapReadsBothEnds() {
        for (int stop = 1; stop < 14; stop++) {
            var logs = List.of(new ArrayList<Object>(), new ArrayList<Object>());
            for (int form = 0; form < 2; form++) {
                var items = new RangeI32(0, 4).flatMap(group -> new RangeI32(0, 3).map(place -> group * 10 + place));
                logs.get(form).add(items.next().unwrap());
                logs.get(form).add(items.nextBack().unwrap());
                run(items, logs.get(form), stop, form == 1);
            }
            assertEquals(logs.get(0), logs.get(1), "stop at " + stop);
        }
    }

    /** A function that throws leaves the iterator after the item it was given. */
    @Test void anExceptionLeavesTheRest() {
        var items = new RangeI32(0, 6);
        assertThrows(ArithmeticException.class, () -> items.map(item -> 6 / (item - 2)).forEach(item -> { }));
        assertEquals(3, items.next().unwrap());
        assertEquals(2L, items.count());
        assertEquals(0L, items.count());
    }
}
