package dev.rjc.runtime.support;

import dev.rjc.rust.alloc.string.RustString;
import dev.rjc.rust.alloc.vec.VecU8;
import dev.rjc.rust.core.option.Option;
import dev.rjc.rust.core.result.Result;
import dev.rjc.rust.core.str.Utf8Error;
import dev.rjc.rust.primitive.Tuple0;
import dev.rjc.rust.primitive.slice.SliceMutU8;
import dev.rjc.rust.primitive.slice.SliceU8;
import dev.rjc.rust.std.io.BufRead;
import dev.rjc.rust.std.io.BufReader;
import dev.rjc.rust.std.io.BufWriter;
import dev.rjc.rust.std.io.Cursor;
import dev.rjc.rust.std.io.ErrorKind;
import dev.rjc.rust.std.io.IoChain;
import dev.rjc.rust.std.io.IoEmpty;
import dev.rjc.rust.std.io.IoError;
import dev.rjc.rust.std.io.IoRepeat;
import dev.rjc.rust.std.io.IoTake;
import dev.rjc.rust.std.io.Read;
import dev.rjc.rust.std.io.Seek;
import dev.rjc.rust.std.io.Write;
import java.util.function.Function;

/**
 * What the traits of Rust's {@code std::io} do by default, and what several of its types share. Each function follows the
 * Rust function that its comment names (rust-src 1.94.1, std/src/io), the sizes of its reads included: a reader of the
 * program sees them. Not a Rust item.
 */
public final class Streams {
    /** Rust's {@code DEFAULT_BUF_SIZE}. */
    public static final int BUFFER = 8 * 1024;
    private static final int PROBE = 32;

    private Streams() {}

    /** {@code Error::INVALID_UTF8}. */
    public static IoError invalidUtf8() {
        return IoError.simple(ErrorKind.InvalidData, "stream did not contain valid UTF-8");
    }

    /** {@code Error::READ_EXACT_EOF}. */
    public static IoError readExactEnd() {
        return IoError.simple(ErrorKind.UnexpectedEof, "failed to fill whole buffer");
    }

    /** {@code Error::WRITE_ALL_EOF}. */
    public static IoError writeAllEnd() {
        return IoError.simple(ErrorKind.WriteZero, "failed to write whole buffer");
    }

    /** Whether a read or write was interrupted, so that it is tried again. */
    public static boolean interrupted(Result<?, IoError> result) {
        return result.isErr() && result.err().unwrap().kind() == ErrorKind.Interrupted;
    }

    /** The error of a result, as a result of another type. */
    public static <T> Result<T, IoError> failed(Result<?, IoError> result) {
        return Result.err(result.err().unwrap());
    }

    /** A length of Rust, a usize, that is an index of a Java array. */
    public static int size(long length) {
        if (length < 0 || length > Integer.MAX_VALUE - 8) throw new dev.rjc.rust.Panic("capacity overflow");
        return (int) length;
    }

    /** {@code u64::checked_add_signed}, without its check. */
    public static long moved(long base, long offset) {
        return base + offset;
    }

    /** Whether {@code u64::checked_add_signed} is None. */
    public static boolean beyond(long base, long offset) {
        int order = Long.compareUnsigned(base + offset, base);
        return offset < 0 ? order > 0 : order < 0;
    }

    /** {@code default_read_exact}. */
    public static <S extends Read<S>> Result<Tuple0, IoError> readExact(Read<S> from, SliceMutU8 buf) {
        int done = 0;
        while (done < buf.length) {
            Result<Long, IoError> read = from.read(new SliceMutU8(buf.data, buf.offset + done, buf.length - done));
            if (read.isOk()) {
                long count = read.unwrap();
                if (count == 0) return Result.err(readExactEnd());
                if (count < 0 || count > buf.length - done) throw new dev.rjc.rust.Panic("range start index " + count + " out of range for slice of length " + (buf.length - done));
                done += (int) count;
            } else if (!interrupted(read)) {
                return failed(read);
            }
        }
        return Result.ok(Tuple0.UNIT);
    }

    /** {@code default_write_all}. */
    public static <S extends Write<S>> Result<Tuple0, IoError> writeAll(Write<S> to, SliceU8 buf) {
        int done = 0;
        while (done < buf.length) {
            Result<Long, IoError> written = to.write(new SliceU8(buf.data, buf.offset + done, buf.length - done));
            if (written.isOk()) {
                long count = written.unwrap();
                if (count == 0) return Result.err(writeAllEnd());
                if (count < 0 || count > buf.length - done) throw new dev.rjc.rust.Panic("range start index " + count + " out of range for slice of length " + (buf.length - done));
                done += (int) count;
            } else if (!interrupted(written)) {
                return failed(written);
            }
        }
        return Result.ok(Tuple0.UNIT);
    }

    /** Reads once into the room of a vector from its end on; -1 is an error, which is then in {@code failure}. */
    private static <S extends Read<S>> Result<Long, IoError> once(Read<S> from, SliceMutU8 buf) {
        while (true) {
            Result<Long, IoError> read = from.read(buf);
            if (interrupted(read)) continue;
            if (read.isOk() && Long.compareUnsigned(read.unwrap(), buf.length) > 0) throw new dev.rjc.rust.Panic("a reader returned more than the size of its buffer");
            return read;
        }
    }

    private static <S extends Read<S>> Result<Long, IoError> probe(Read<S> from, VecU8 buf) {
        byte[] small = new byte[PROBE];
        Result<Long, IoError> read = once(from, new SliceMutU8(small, 0, PROBE));
        if (read.isOk()) buf.extendFromSlice(new SliceU8(small, 0, (int) (long) read.unwrap()));
        return read;
    }

    /** {@code default_read_to_end}; a hint below zero is none. */
    public static <S extends Read<S>> Result<Long, IoError> readToEnd(Read<S> from, VecU8 buf, long hint) {
        long start = buf.len(), room = buf.capacity();
        long most = hint < 0 ? BUFFER : (hint + 1024 + BUFFER - 1) / BUFFER * BUFFER;
        if (hint <= 0 && buf.capacity() - buf.len() < PROBE) {
            Result<Long, IoError> read = probe(from, buf);
            if (read.isErr() || read.unwrap() == 0) return read;
        }
        while (true) {
            if (buf.len() == buf.capacity() && buf.capacity() == room) {
                Result<Long, IoError> read = probe(from, buf);
                if (read.isErr()) return read;
                if (read.unwrap() == 0) return Result.ok(buf.len() - start);
            }
            if (buf.len() == buf.capacity()) {
                var grown = buf.tryReserve(PROBE);
                if (grown.isErr()) return Result.err(IoError.fromTryReserveError(grown.err().unwrap()));
            }
            int length = (int) buf.len(), count = (int) Math.min(buf.capacity() - length, most);
            Result<Long, IoError> read = once(from, new SliceMutU8(buf.array(), length, count));
            if (read.isErr()) return read;
            int bytes = (int) (long) read.unwrap();
            if (bytes == 0) return Result.ok(buf.len() - start);
            buf.filled(length + bytes);
            if (hint < 0 && count >= most && bytes == count) most *= 2;
        }
    }

    /** {@code append_to_string}: the bytes that a function adds to a text stay only if they are UTF-8. */
    public static Result<Long, IoError> appendTo(RustString text, Function<VecU8, Result<Long, IoError>> read) {
        int before = (int) text.len(), kept = before;
        VecU8 bytes = VecU8.over(text.array(), before);
        try {
            Result<Long, IoError> result = read.apply(bytes);
            if (Utf8Error.check(bytes.array(), before, (int) bytes.len()) == null) {
                kept = (int) bytes.len();
            } else if (result.isOk()) {
                result = Result.err(invalidUtf8());
            }
            return result;
        } finally {
            text.hold(bytes.array(), kept);
        }
    }

    private static int find(SliceU8 bytes, byte wanted) {
        for (int index = bytes.offset; index < bytes.offset + bytes.length; index++) if (bytes.data[index] == wanted) return index - bytes.offset;
        return -1;
    }

    /**
     * Rust's {@code read_line}. Nearly every line lies in the buffer as a whole and goes straight into the text. Only for RJC's own
     * readers: they do not read again for a second {@code fillBuf}, which a reader of the program would see.
     */
    public static <S extends BufRead<S>> Result<Long, IoError> readLine(BufRead<S> from, RustString text) {
        if (from instanceof BufReader || from instanceof Cursor) {
            Result<SliceU8, IoError> filled = from.fillBuf();
            if (filled.isOk()) {
                SliceU8 available = filled.unwrap();
                if (available.length == 0) return Result.ok(0L);
                byte[] data = available.data;
                int at = available.offset, end = at + available.length, all = 0;
                while (at < end && data[at] != '\n') all |= data[at++];          // negative: not only ASCII
                int used = at < end ? at + 1 - available.offset : 0;
                if (used > 0 && (all >= 0 || Utf8Error.check(data, available.offset, at + 1) == null)) {
                    int length = (int) text.len();
                    text.reserve(used);
                    System.arraycopy(data, available.offset, text.array(), length, used);
                    text.hold(text.array(), length + used);
                    from.consume(used);
                    return Result.ok((long) used);
                }
            } else if (!interrupted(filled)) {
                return failed(filled);
            }
        }
        return appendTo(text, bytes -> readUntil(from, (byte) '\n', bytes));
    }

    /** {@code read_until}, and {@code skip_until} where nothing keeps the bytes. */
    public static <S extends BufRead<S>> Result<Long, IoError> readUntil(BufRead<S> from, byte wanted, VecU8 buf) {
        long read = 0;
        while (true) {
            Result<SliceU8, IoError> filled = from.fillBuf();
            if (interrupted(filled)) continue;
            if (filled.isErr()) return failed(filled);
            SliceU8 available = filled.unwrap();
            int at = find(available, wanted), used = at < 0 ? available.length : at + 1;
            if (buf != null) buf.extendFromSlice(new SliceU8(available.data, available.offset, used));
            from.consume(used);
            read += used;
            if (at >= 0 || used == 0) return Result.ok(read);
        }
    }

    /** {@code io::copy}. */
    public static <R extends Read<R>, W extends Write<W>> Result<Long, IoError> copy(R from, W to) {
        long reads = from instanceof BufReader ? ((BufReader<?>) from).capacity() : 0;
        long writes = to instanceof BufWriter ? ((BufWriter<?>) to).capacity() : to instanceof VecU8 ? Math.max(BUFFER, ((VecU8) to).capacity() - ((VecU8) to).len()) : 0;
        if (reads >= BUFFER && reads >= writes) return drained((BufReader<?>) from, to);
        if (to instanceof VecU8) return from.readToEnd((VecU8) to);
        if (to instanceof BufWriter && writes >= BUFFER) return ((BufWriter<?>) to).copyFrom(from);
        byte[] buffer = new byte[BUFFER];
        long length = 0;
        while (true) {
            Result<Long, IoError> read = once(from, new SliceMutU8(buffer, 0, BUFFER));
            if (read.isErr()) return read;
            int count = (int) (long) read.unwrap();
            if (count == 0) return Result.ok(length);
            length += count;
            Result<Tuple0, IoError> written = to.writeAll(new SliceU8(buffer, 0, count));
            if (written.isErr()) return failed(written);
        }
    }

    private static <W extends Write<W>> Result<Long, IoError> drained(BufReader<?> from, W to) {
        long length = 0;
        while (true) {
            Result<SliceU8, IoError> filled = from.fillBuf();
            if (interrupted(filled)) continue;
            if (filled.isErr()) return failed(filled);
            SliceU8 bytes = filled.unwrap();
            if (bytes.length == 0) return Result.ok(length);
            Result<Tuple0, IoError> written = to.writeAll(bytes);
            if (written.isErr()) return failed(written);
            length += bytes.length;
            from.consume(bytes.length);
        }
    }

    /** {@code SizeHint::lower_bound}: how many bytes a reader has at least. */
    public static long least(Object reader) {
        if (reader instanceof IoRepeat) return -1;
        if (reader instanceof BufReader) return least(((BufReader<?>) reader).getRef()) + ((BufReader<?>) reader).buffer().len();
        if (reader instanceof IoChain) return least(((IoChain<?, ?>) reader).getRef()._0()) + least(((IoChain<?, ?>) reader).getRef()._1());
        if (!(reader instanceof IoTake)) return 0;
        long inner = least(((IoTake<?>) reader).getRef()), limit = ((IoTake<?>) reader).limit();
        return Long.compareUnsigned(inner, limit) < 0 ? inner : limit;
    }

    /** {@code SizeHint::upper_bound}. */
    public static Option<Long> most(Object reader) {
        if (reader instanceof IoEmpty) return Option.some(0L);
        if (reader instanceof BufReader) return sum(most(((BufReader<?>) reader).getRef()), Option.some(((BufReader<?>) reader).buffer().len()));
        if (reader instanceof IoChain) return sum(most(((IoChain<?, ?>) reader).getRef()._0()), most(((IoChain<?, ?>) reader).getRef()._1()));
        if (!(reader instanceof IoTake)) return Option.none();
        Option<Long> inner = most(((IoTake<?>) reader).getRef());
        long limit = ((IoTake<?>) reader).limit();
        return inner.isSome() && Long.compareUnsigned(inner.unwrap(), limit) < 0 ? inner : Option.some(limit);
    }

    private static Option<Long> sum(Option<Long> first, Option<Long> second) {
        if (first.isNone() || second.isNone()) return Option.none();
        long sum = first.unwrap() + second.unwrap();
        return Long.compareUnsigned(sum, first.unwrap()) < 0 ? Option.none() : Option.some(sum);
    }

    /** The reader or writer inside another, where Rust has a function only if that one is {@code Seek}. */
    public static Seek seek(Object inner) {
        if (inner instanceof Seek) return (Seek) inner;
        throw new UnsupportedOperationException(inner.getClass().getName() + " is not Seek: Rust does not compile this call");
    }
}
