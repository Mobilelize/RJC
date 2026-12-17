package demo.nativejar.iterators;

import dev.rjc.runtime.Place;
import dev.rjc.rust.alloc.vec.VecI32;
import dev.rjc.rust.alloc.vec.VecU8;
import dev.rjc.rust.alloc.vec.VecU32;
import dev.rjc.rust.core.option.Option;
import dev.rjc.rust.core.result.Result;
import dev.rjc.rust.core.sync.atomic.AtomicBool;
import dev.rjc.rust.core.sync.atomic.AtomicI64;
import dev.rjc.rust.core.sync.atomic.AtomicOrdering;
import dev.rjc.rust.core.sync.atomic.AtomicU8;
import dev.rjc.rust.core.sync.atomic.AtomicU32;
import dev.rjc.rust.primitive.Char;
import dev.rjc.rust.primitive.I32;
import dev.rjc.rust.primitive.Tuple0;
import dev.rjc.rust.primitive.U8;

/** Native methods with try_fold and its relatives, a Peekable that changes its next item, and a &mut to a primitive. */
public final class TryFolds {
    private TryFolds() {}

    private static void fill(VecI32 values, int count) {
        for (int index = 0; index < count; index++) values.push(index * 37 % 23 - 5);
    }

    /** The sum, or none where it leaves the range of an i32. */
    public static long checkedSum(int count, int scale) {
        VecI32 values = new VecI32();
        fill(values, count);
        var items = values.asSlice().iter();
        Option<Integer> sum = items.tryFold(Option.some(scale), (total, value) -> I32.checkedMul(total, value).andThen(part -> I32.checkedAdd(part, scale)));
        long left = items.count();
        return sum.isSome() ? sum.unwrap() * 1000L + left : -left - 1;
    }

    public static long stopped(int count, int limit) {
        VecU32 values = new VecU32();
        for (int index = 0; index < count; index++) values.push(index * 3 - 2);
        var items = values.asSlice().iter();
        Result<Long, Integer> front = items.tryFold(Result.ok(1L), (total, value) -> value == limit ? Result.err(value) : Result.ok(total * 31 + value));
        Result<Long, Integer> back = items.tryRfold(Result.ok(2L), (total, value) -> value == limit + 6 ? Result.err(value) : Result.ok(total * 31 + value));
        long answer = front.isOk() ? front.unwrap() : front.unwrapErr();
        answer = answer * 31 + (back.isOk() ? back.unwrap() : back.unwrapErr());
        return answer * 31 + items.len();
    }

    public static long each(int count, int limit) {
        VecI32 values = new VecI32();
        fill(values, count);
        long seen = 0;
        var items = values.asSlice().iter();
        for (int turn = 0; turn < 2; turn++) {
            Option<Tuple0> done = items.tryForEach(Option.some(Tuple0.UNIT), value -> value > limit ? Option.none() : Option.some(Tuple0.UNIT));
            seen = seen * 100 + (done.isSome() ? 1 : 2) + items.len();
        }
        Option<Long> place = values.asSlice().iter().rposition(value -> value == limit);
        return seen * 1000 + place.unwrapOr(-1L);
    }

    /** Numbers and signs in the bytes of a text: each number is read by next_if_map. */
    public static long parse(int seed) {
        VecU8 text = new VecU8();
        for (int index = 0; index < 12; index++) text.push((byte) ((seed >>> index) % 3 == 0 ? '+' : '0' + (seed + index) % 10));
        var bytes = text.asSlice().iter().copied().peekable();
        long total = 0;
        while (bytes.peek().isSome()) {
            long number = 0;
            while (true) {
                Option<Integer> digit = bytes.nextIfMap(value -> U8.isAsciiDigit(value) ? Result.ok(value - '0') : Result.err(value));
                if (digit.isNone()) break;
                number = number * 10 + digit.unwrap();
            }
            total = total * 7 + number;
            while (bytes.nextIfEq((byte) '+').isSome()) total++;
        }
        return total;
    }

    public static long peeked(int count) {
        VecU32 values = new VecU32();
        for (int index = 0; index < count; index++) values.push(index - 2);
        var items = values.asSlice().iter().copied().peekable();
        long answer = 0;
        for (int turn = 0; turn < 4; turn++) {
            var next = items.peekMut();
            if (next.isSome()) {
                Place<Integer> place = next.unwrap();
                place.set(place.get() * 3);
            }
            Option<Integer> taken = items.nextIfMapMut(place -> {
                int value = place.get();
                place.set(value + 100);
                return value % 2 == 0 ? Option.some(value) : Option.none();
            });
            answer = answer * 31 + taken.unwrapOr(7);
            answer = answer * 31 + items.next().unwrapOr(9);
        }
        return answer;
    }

    public static long atomics(int value) {
        AtomicU32 word = AtomicU32.new_(value);
        Place<Integer> place = word.getMut();
        place.set(place.get() * 3 - 1);
        AtomicU8 small = AtomicU8.new_((byte) value);
        small.getMut().set((byte) (value + 200));
        AtomicI64 wide = AtomicI64.new_(value);
        long sum = wide.load(AtomicOrdering.Relaxed) + word.load(AtomicOrdering.Relaxed);
        wide.getMut().set(sum);
        AtomicBool flag = AtomicBool.new_(value > 3);
        Place<Boolean> held = flag.getMut();
        held.set(!held.get());
        return wide.load(AtomicOrdering.SeqCst) * 1000 + small.load(AtomicOrdering.SeqCst) * 2 + (flag.intoInner() ? 1 : 0);
    }

    public static long ascii(int letter) {
        Place<Byte> small = Place.holding((byte) letter);
        U8.makeAsciiUppercase(small);
        Place<Integer> wide = Place.holding(letter);
        Char.makeAsciiLowercase(wide);
        long answer = small.get() * 100000L + wide.get();
        Char.makeAsciiUppercase(wide);
        U8.makeAsciiLowercase(small);
        return (answer * 100000 + wide.get()) * 1000 + small.get();
    }
}
