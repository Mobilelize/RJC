package demo.nativejar.values;

import dev.rjc.rust.alloc.collections.TryReserveError;
import dev.rjc.rust.alloc.vec.VecI32;
import dev.rjc.rust.core.num.ParseIntError;
import dev.rjc.rust.core.option.Option;
import dev.rjc.rust.core.result.Result;
import dev.rjc.rust.primitive.I32;
import dev.rjc.rust.primitive.Tuple0;
import dev.rjc.rust.std.io.ErrorKind;
import dev.rjc.rust.std.io.IoError;

/** Native methods with Rust's io::Error: a code of the system, a kind, or a kind with an error inside. */
public final class ErrorForms {
    private ErrorForms() {}

    /** The kind of a code, which depends on the system. */
    public static int kindOf(int code) {
        IoError error = IoError.fromRawOsError(code);
        Option<Integer> raw = error.rawOsError();
        return error.kind().variant() * 10 + (raw.isSome() && raw.unwrap() == code ? 1 : 0);
    }

    public static int halves(int number) {
        Result<Integer, IoError> made = Result.ok(number / 2);
        if (number < 0) made = Result.err(new IoError(ErrorKind.InvalidInput, "a negative number"));
        if (number % 2 == 1) made = Result.err(IoError.from(ErrorKind.InvalidData));
        if (made.isOk()) return made.unwrap();
        IoError error = made.unwrapErr();
        if (error.kind().eq(ErrorKind.InvalidInput)) return -1;
        return error.kind().cmp(ErrorKind.TimedOut).isLt() ? -2 : -3;
    }

    /** An error of the library goes in and comes out by its class. */
    public static int inside(String text) {
        Result<Integer, ParseIntError> parsed = I32.fromStr(text);
        if (parsed.isOk()) return parsed.unwrap();
        IoError error = IoError.other(parsed.unwrapErr());
        int seen = error.kind().variant();
        Result<ParseIntError, IoError> found = error.downcast(ParseIntError.class);
        return -(seen * 10 + found.unwrap().kind().variant());
    }

    /** Another type than the one inside gives the error back. */
    public static int other(int code) {
        IoError back = IoError.fromRawOsError(code).downcast(ParseIntError.class).unwrapErr();
        return back.rawOsError().unwrap();
    }

    public static int memory(long size) {
        VecI32 items = new VecI32();
        Result<Tuple0, TryReserveError> made = items.tryReserve(size);
        if (made.isOk()) return -1;
        return IoError.fromTryReserveError(made.unwrapErr()).kind().variant();
    }
}
