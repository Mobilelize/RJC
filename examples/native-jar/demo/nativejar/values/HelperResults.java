package demo.nativejar.values;

import dev.rjc.rust.alloc.boxed.Box;
import dev.rjc.rust.alloc.vec.VecI32;
import dev.rjc.rust.core.num.ParseIntError;
import dev.rjc.rust.core.option.Option;
import dev.rjc.rust.core.result.Result;
import dev.rjc.rust.primitive.I32;
import dev.rjc.rust.primitive.Str;
import dev.rjc.rust.primitive.Tuple2;
import dev.rjc.rust.std.io.ErrorKind;
import dev.rjc.rust.std.io.IoError;

/** Native methods whose helper methods give back values that own something: a Result with an error, a vector, a box. */
public final class HelperResults {
    private HelperResults() {}

    private static Result<Integer, IoError> half(int number) {
        if (number < 0) return Result.err(new IoError(ErrorKind.InvalidInput, "a negative number"));
        return number % 2 == 1 ? Result.err(IoError.from(ErrorKind.InvalidData)) : Result.ok(number / 2);
    }

    /** Passes an error on, as Rust's {@code ?} does. */
    private static Result<Integer, IoError> quarter(int number) {
        Result<Integer, IoError> first = half(number);
        if (first.isErr()) return first;
        return half(first.unwrap());
    }

    public static int quarters(int number) {
        Result<Integer, IoError> made = quarter(number);
        if (made.isOk()) return made.unwrap();
        return -1 - made.unwrapErr().kind().variant();
    }

    private static Result<Integer, IoError> parse(String text) {
        Result<Integer, ParseIntError> number = I32.fromStr(text);
        if (number.isOk()) return Result.ok(number.unwrap());
        ParseIntError error = number.unwrapErr();
        return Result.err(new IoError(ErrorKind.InvalidData, error));
    }

    public static int parsed(String text) {
        Result<Integer, IoError> made = parse(text);
        if (made.isOk()) return made.unwrap();
        return -made.unwrapErr().downcast(ParseIntError.class).unwrap().kind().variant();
    }

    private static VecI32 upTo(int count) {
        VecI32 values = new VecI32();
        for (int value = 0; value < count; value++) values.push(value);
        return values;
    }

    private static int total(VecI32 values) {
        int sum = 0;
        while (values.len() > 0) sum += values.pop().unwrap();
        return sum;
    }

    private static VecI32 longer(int left, int right) {
        VecI32 first = upTo(left);
        VecI32 second = upTo(right);
        return (first.len() > second.len() ? first : second);
    }

    public static int vectors(int count) {
        VecI32 kept = upTo(count);
        kept.push(100);
        upTo(3);
        return total(kept) * 100 + total(upTo(count + 1)) * 10 + (int) longer(count, 2).len();
    }

    private static Option<VecI32> some(int count) {
        return count == 0 ? Option.none() : Option.some(upTo(count));
    }

    private static Tuple2<VecI32, Box<Integer>> both(int count) {
        return new Tuple2<>(upTo(count), new Box<>(count));
    }

    public static long nested(int count) {
        Option<VecI32> made = some(count);
        long seen = made.isSome() ? made.unwrap().len() : -1;
        Tuple2<VecI32, Box<Integer>> pair = both(count);
        return seen * 100 + pair._0().len() * 10 + pair._1().get();
    }

    private static String name(int code) {
        if (code == 0) return "none";
        return code < 0 ? "negative" : "positive";
    }

    private static String first(String text, String other) {
        int space = Str.isEmpty(text) ? 0 : 1;
        return space == 1 ? text : other;
    }

    private static Result<String, IoError> checked(String text) {
        return Str.isEmpty(text) ? Result.err(IoError.other("no text")) : Result.ok(text);
    }

    public static String texts(int code, String text) {
        if (code == 2) return first(text, name(code));
        Result<String, IoError> made = checked(text);
        if (made.isErr()) return name(made.unwrapErr().kind().variant());
        return code == 1 ? made.unwrap() : name(code);
    }
}
