package demo.nativejar.values;

import dev.rjc.rust.alloc.rc.Rc;
import dev.rjc.rust.alloc.string.RustString;
import dev.rjc.rust.alloc.vec.VecI32;
import dev.rjc.rust.core.fmt.Alignment;
import dev.rjc.rust.core.fmt.DebugMap;
import dev.rjc.rust.core.fmt.DebugStruct;
import dev.rjc.rust.core.fmt.Fmt;
import dev.rjc.rust.core.fmt.FmtError;
import dev.rjc.rust.core.fmt.Formatter;
import dev.rjc.rust.core.option.Option;
import dev.rjc.rust.core.result.Result;
import dev.rjc.rust.primitive.Str;
import dev.rjc.rust.primitive.Tuple0;
import dev.rjc.rust.primitive.slice.SliceI32;

/** The builders of core::fmt in native code. */
public final class Printing {
    private Printing() {}

    /** The length and a byte of a text, which a Java caller gets as a number. */
    private static long sum(RustString text) {
        long sum = text.len() * 100000;
        for (int i = 0; i < text.len(); i++) sum += text.asBytes().get(i).unwrap() * (i % 7 + 1);
        return sum;
    }

    /** A helper that prints into the formatter it is given. */
    private static Result<Tuple0, FmtError> point(Formatter f, int x, double y) {
        return f.debugStruct("Point").field("x", x).field("y", y).finish();
    }

    public static long struct(int x, double y, String name) {
        RustString plain = Fmt.debug(Fmt.fromFn(f -> point(f, x, y)));
        RustString pretty = Fmt.debugPretty(Fmt.fromFn(f -> f.debugStruct("Line").field("from", Fmt.fromFn(g -> point(g, x, y))).field("name", name).finishNonExhaustive()));
        return sum(plain) * 31 + sum(pretty);
    }

    public static long tuple(int x, String text) {
        return sum(Fmt.debug(Fmt.fromFn(f -> f.debugTuple("").field(x).finish()))) + sum(Fmt.debugPretty(Fmt.fromFn(f -> f.debugTuple("T").field(Option.some(text)).field(x > 2).finishNonExhaustive())));
    }

    public static long list(SliceI32 values) {
        return sum(Fmt.debug(Fmt.fromFn(f -> f.debugList().entries(values.toVec().intoIter()).entry(0.5f).finish())))
                + sum(Fmt.debugPretty(Fmt.fromFn(f -> f.debugSet().entry(values).finish())));
    }

    /** A builder in a local, used in a loop. */
    public static long map(int count) {
        return sum(Fmt.debugPretty(Fmt.fromFn(f -> {
            DebugMap map = f.debugMap();
            for (int i = 0; i < count; i++) map.entry(i, i * i);
            map.key("last");
            map.value(count);
            return map.finish();
        })));
    }

    /** Throws the Panic of Rust: a key without its value. */
    public static long half(int x) {
        return sum(Fmt.debug(Fmt.fromFn(f -> f.debugMap().key(x).finish())));
    }

    public static long asks(String text) {
        return sum(Fmt.display(Fmt.fromFn(f -> {
            if (f.alternate() || f.width().isSome() || f.align().isSome() || f.fill() != ' ') return Result.err(new FmtError());
            DebugStruct struct = f.debugStruct(text);
            if (Str.len(text) > 2) struct.field("left", Alignment.Left);
            return struct.finish();
        })));
    }

    public static long values(SliceI32 slice, double number) {
        VecI32 vec = slice.toVec();
        Rc<Integer> shared = new Rc<>(5);
        long all = sum(Fmt.debugPretty(vec)) + sum(Fmt.debug(shared)) + sum(Fmt.display(number)) + sum(Fmt.debug(number));
        return all + Rc.strongCount(shared) + vec.len();
    }

    public static long padded(String text, int x) {
        return sum(Fmt.display(Fmt.fromFn(f -> f.pad(text)))) + sum(Fmt.display(Fmt.fromFn(f -> f.padIntegral(x >= 0, "0x", "12")))) + sum(Fmt.display(Fmt.fromFn(f -> f.writeStr(text).andThen(u -> f.writeChar('!')))));
    }

    /** A constant format text: Rust's format! in native code. */
    public static long formatted(int x, double y, String text) {
        VecI32 vec = SliceI32.of(x, -x).toVec();
        RustString all = Fmt.format("{:>5}|{:<+8.2}|{:?}|{:#x}|{:e}|{{{}}}|{1:08.3}|{2:^9}|{:#?}", x, y, text, x, y, vec.len(), vec);
        RustString inner = Fmt.debug(Fmt.fromFn(f -> f.writeFmt("<{:?} {}>", Option.some(x), text)));
        return sum(all) * 7 + sum(inner) + vec.len();
    }

    /** A width and a precision from values: Java integers, Rust's usize; below 0 or above 65535 it panics, as Rust does. */
    public static long counted(double y, int width, long precision) {
        RustString all = Fmt.format("{:.*}|{1:2$}|{1:>2$.0$}|{1:^2$?}|{1:.3$}", precision, y, width, (byte) 2);
        RustString inner = Fmt.debug(Fmt.fromFn(f -> f.writeFmt("[{:>1$}]", "w", width)));
        return sum(all) * 7 + sum(inner);
    }
}
