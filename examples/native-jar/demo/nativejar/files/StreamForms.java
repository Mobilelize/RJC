package demo.nativejar.files;

import dev.rjc.rust.alloc.string.RustString;
import dev.rjc.rust.alloc.vec.VecU8;
import dev.rjc.rust.core.mem.Mem;
import dev.rjc.rust.core.option.Option;
import dev.rjc.rust.core.result.Result;
import dev.rjc.rust.primitive.I32;
import dev.rjc.rust.primitive.Str;
import dev.rjc.rust.primitive.slice.SliceMutU8;
import dev.rjc.rust.primitive.slice.SliceU8;
import dev.rjc.rust.std.io.BufReader;
import dev.rjc.rust.std.io.BufWriter;
import dev.rjc.rust.std.io.Cursor;
import dev.rjc.rust.std.io.Io;
import dev.rjc.rust.std.io.IoError;
import dev.rjc.rust.std.io.IoLines;
import dev.rjc.rust.std.io.LineWriter;
import dev.rjc.rust.std.io.SeekFrom;

/** Rust's readers and writers in native code, over bytes in memory. */
public final class StreamForms {
    private StreamForms() {}

    /** The sum of the numbers, one in each line; a line that is none counts as 1000. */
    public static long sum(SliceU8 text) {
        IoLines<Cursor<SliceU8>> lines = new Cursor<>(text).lines();
        long sum = 0;
        for (Option<Result<RustString, IoError>> line = lines.next(); line.isSome(); line = lines.next()) {
            RustString one = line.unwrap().unwrap();
            sum += I32.fromStr(one.asStr()).unwrapOr(1000);
        }
        return sum;
    }

    /** Copies through small buffers and gives the number of bytes. */
    public static long through(SliceU8 from, SliceMutU8 to, long room) {
        BufReader<Cursor<SliceU8>> reader = new BufReader<>(room, new Cursor<>(from));
        BufWriter<VecU8> writer = new BufWriter<>(room, new VecU8());
        long count = Io.copy(reader, writer).unwrap();
        VecU8 bytes = writer.intoInner().unwrap();
        for (long index = 0; index < bytes.len(); index++) to.set(index, bytes.asSlice().index(index));
        return count;
    }

    public static int seeks(SliceU8 from) {
        Cursor<SliceU8> cursor = new Cursor<>(from);
        cursor.seek(SeekFrom.end(-2)).unwrap();
        VecU8 rest = new VecU8();
        cursor.readToEnd(rest).unwrap();
        boolean failed = cursor.seek(SeekFrom.current(-100)).isErr();
        cursor.setPosition(1);
        VecU8 some = new VecU8();
        long taken = cursor.byRef().take(2).readToEnd(some).unwrap();
        return (int) (rest.len() * 100 + taken * 10 + cursor.position()) * (failed ? 1 : -1) + some.asSlice().index(0);
    }

    public static long lines(int count) {
        LineWriter<VecU8> writer = new LineWriter<>(new VecU8());
        for (int index = 0; index < count; index++) writer.writeAll(Str.asBytes(index % 3 == 0 ? "end\n" : "go ")).unwrap();
        long there = writer.getRef().len();
        writer.flush().unwrap();
        long all = writer.getRef().len();
        Mem.drop(writer);
        return there * 1000 + all;
    }
}
