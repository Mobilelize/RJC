package demo.nativejar.values;

import dev.rjc.runtime.Place;
import dev.rjc.rust.alloc.boxed.Box;
import dev.rjc.rust.alloc.rc.Rc;
import dev.rjc.rust.alloc.vec.VecI32;
import dev.rjc.rust.core.mem.Mem;
import dev.rjc.rust.core.option.Option;
import dev.rjc.rust.core.result.Result;
import dev.rjc.rust.core.task.Poll;

/** Native methods with Rust's Box, one value on the heap, and Poll, a value that may not be there yet. */
public final class BoxForms {
    private BoxForms() {}

    /** A box is read, written and copied with its value. */
    public static long boxed(int value) {
        Box<Integer> first = new Box<>(value);
        Box<Integer> second = first.clone();
        first.set(first.get() * 2 + 1);
        Place<Integer> inside = second.asMut();
        inside.set(inside.get() - 1);
        long seen = (first.eq(second) ? 1 : 0) + (first.cmp(second).isGt() ? 2 : 0);
        return seen * 10000 + first.get() * 100L + second.intoInner();
    }

    /** A list in a box: it changes in its place, and is taken out. */
    public static long list(int count) {
        Box<VecI32> held = Box.from(new VecI32());
        for (int index = 0; index < count; index++) held.asMut().get().push(index * 3);
        long sum = held.asRef().asSlice().iter().fold(0L, (total, value) -> total * 2 + value);
        VecI32 taken = held.intoInner();
        taken.push(1);
        return sum * 10 + taken.len();
    }

    /** The end of a box ends the handle in it. */
    public static long counted(int value) {
        Rc<Integer> shared = new Rc<>(value);
        Box<Rc<Integer>> box = new Box<>(shared.clone());
        long seen = Rc.strongCount(shared);
        Mem.drop(box);
        return seen * 10 + Rc.strongCount(shared);
    }

    /** Steps that answer "not yet" until the work is done. */
    public static long polled(int rounds) {
        long seen = 0;
        for (int round = 0; round < 4; round++) {
            Poll<Integer> answer = step(round, rounds);
            Poll<Long> more = answer.map(value -> value * 10L);
            seen = seen * 10 + (answer.isReady() ? 1 : 0) + (more.isPending() ? 2 : 0) + more.readyValue().unwrapOr(0L);
        }
        return seen;
    }

    private static Poll<Integer> step(int round, int rounds) {
        return round < rounds ? Poll.pending() : Poll.ready(round + rounds);
    }

    public static long results(int value) {
        Poll<Result<Integer, Integer>> answer = value > 4 ? Poll.ready(Result.ok(value)) : value > 0 ? Poll.ready(Result.err(value)) : Poll.pending();
        Poll<Result<Integer, Integer>> changed = Poll.mapErr(Poll.mapOk(answer, held -> held + 1), error -> -error);
        Poll<Option<Result<Integer, Integer>>> item = value > 1 ? Poll.ready(Option.some(Result.ok(value))) : Poll.ready(Option.none());
        Poll<Option<Result<Integer, Integer>>> next = Poll.mapErrOption(Poll.mapOkOption(item, held -> held * 7), error -> error);
        long first = changed.isReady() ? changed.readyValue().unwrap().unwrapOr(99) : -1;
        Option<Result<Integer, Integer>> inner = next.readyValue().unwrap();
        return first * 1000 + (inner.isSome() ? inner.unwrap().unwrapOr(0) : 1);
    }
}
