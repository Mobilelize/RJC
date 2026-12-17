"""Generate the streams of std::io: the traits Read, Write, BufRead and Seek, the buffers, Cursor, the adapters and the pipes.

Source, rust-src 1.94.1: std/src/io/mod.rs, copy.rs, cursor.rs, impls.rs, util.rs, pipe.rs, stdio.rs and buffered/*.rs.

A trait is a Java interface with Rust's default functions, and takes its own type as Iterator does, so that take() and chain()
keep the type of the reader; a program writes a reader of its own by the one method read. What the defaults do is in
runtime/support/Streams.java. A buffer, a Cursor and an adapter are used in native code as Rust's own types; the streams of
the process and the pipes run on the JVM alone, each with its reason in `missing` or at its class.

A BufWriter writes out what it holds when Rust ends it. The JVM sees no such end: Mem.drop or intoInner ends it, and native
code must do so too (compiler: CountedHandles).

Called by tools/generate_families.py; it has no command line of its own.
"""

import re

import generate_cases
from generate_forms import Forms, result
import generate_families as families

JAVA = families.JAVA
TEST = families.TEST.with_name("RustStreamTest.java")
VECTORS = families.VECTORS.with_name("rust-stream.tsv")
HEAD = f"{families.HEADER}package dev.rjc.rust;\n\n"
TRAITS = {"Read": "Read", "Write": "Write", "BufRead": "BufRead", "Seek": "Seek"}
IO = Forms("std::io::", {**TRAITS, "SeekFrom": "SeekFrom", "Cursor": "Cursor", "BufReader": "BufReader", "BufWriter": "BufWriter", "LineWriter": "LineWriter", "IoChain": "Chain",
                         "IoTake": "Take", "IoBytes": "Bytes", "IoLines": "Lines", "IoSplit": "Split", "IoEmpty": "Empty", "IoSink": "Sink", "IoRepeat": "Repeat",
                         "IntoInnerError": "IntoInnerError", "WriterPanicked": "WriterPanicked", "PipeReader": "PipeReader", "PipeWriter": "PipeWriter", "Stdin": "Stdin",
                         "StdinLock": "StdinLock", "Stdout": "Stdout", "StdoutLock": "StdoutLock", "Stderr": "Stderr", "StderrLock": "StderrLock"})
MODULE = Forms("std::io::", {"Io": "Io"})
EQ, CLONE, NEXT, HINT = "core::cmp::PartialEq::eq", "core::clone::Clone::clone", "core::iter::Iterator::next", "core::iter::Iterator::size_hint"
OVERRIDE = "@Override public "
LONG, UNIT, SLICE = "Result<Long, IoError>", "Result<Tuple0, IoError>", "Result<SliceU8, IoError>"
OWN_READ = "std::io::Read::"
PIPE = "Rust's pipe is one of the system, which a child process may hold too; this one is in the memory of the process"
FORMATTED = {"#write_fmt": "takes format_args!, which Java has no form of: format the text and write its bytes"}
VECTORED = "reads or writes several slices by one call of the system; Java has no native form of IoSlice yet"


def traits():
    def add(java, name, declaration, body, native=None, **more):
        IO.add(java, f"std::io::{java}::{name}", declaration, body, native, visibility="" if body is None else "default ", generics=more.pop("generics", [f"S: std::io::{java}"]), **more)

    own = "a0: &mut S"
    add("Read", "read", f"{LONG} read(SliceMutU8 buf)", None, ([own, "a1: &mut [u8]"], result("i64"), "a0.read(a1).map(|n| n as i64)"))
    add("Read", "read_to_end", f"{LONG} readToEnd(VecU8 buf)", "return Streams.readToEnd(this, buf, -1);", ([own, "a1: &mut Vec<u8>"], result("i64"), "a0.read_to_end(a1).map(|n| n as i64)"))
    add("Read", "read_to_string", f"{LONG} readToString(RustString buf)", "Read<S> from = this;                     // Java 8 refuses a lambda with this in an interface\n        return Streams.appendTo(buf, bytes -> Streams.readToEnd(from, bytes, -1));",
        ([own, "a1: &mut String"], result("i64"), "a0.read_to_string(a1).map(|n| n as i64)"))
    add("Read", "read_exact", f"{UNIT} readExact(SliceMutU8 buf)", "return Streams.readExact(this, buf);", ([own, "a1: &mut [u8]"], result(), "a0.read_exact(a1)"))
    add("Read", "bytes", "IoBytes<S> bytes()", "return new IoBytes<>(self());", (["a0: S"], "std::io::Bytes<S>", "a0.bytes()"), moves=True, fallible=False)
    add("Read", "chain", "<R extends Read<R>> IoChain<S, R> chain(R next)", "return new IoChain<>(self(), next);", (["a0: S", "a1: R"], "std::io::Chain<S, R>", "a0.chain(a1)"),
        generics=["S: std::io::Read", "R: std::io::Read"], moves=True, fallible=False)
    add("Read", "take", "IoTake<S> take(long limit)", "return new IoTake<>(self(), limit);", (["a0: S", "a1: i64"], "std::io::Take<S>", "a0.take(a1 as u64)"), moves=True, fallible=False)
    add("Write", "write", f"{LONG} write(SliceU8 buf)", None, ([own, "a1: &[u8]"], result("i64"), "a0.write(a1).map(|n| n as i64)"))
    add("Write", "flush", f"{UNIT} flush()", None, ([own], result(), "a0.flush()"))
    add("Write", "write_all", f"{UNIT} writeAll(SliceU8 buf)", "return Streams.writeAll(this, buf);", ([own, "a1: &[u8]"], result(), "a0.write_all(a1)"))
    for java in ("Read", "Write"):
        add(java, "by_ref", "S byRef()", "return self();", ([own], "&mut S", "a0"), fallible=False)
        IO.plain(java, f"""
    /** This {java.lower()}er as its own type. Not a Rust function. */
    @SuppressWarnings("unchecked") default S self() {{
        return (S) this;
    }}
""")
    add("BufRead", "fill_buf", f"{SLICE} fillBuf()", None, ([own], result("&[u8]"), "a0.fill_buf()"))
    add("BufRead", "consume", "void consume(long amount)", None, ([own, "a1: i64"], "()", "a0.consume(a1 as usize)"))
    add("BufRead", "read_until", f"{LONG} readUntil(byte delim, VecU8 buf)", "return Streams.readUntil(this, delim, buf);",
        ([own, "a1: i8", "a2: &mut Vec<u8>"], result("i64"), "a0.read_until(a1 as u8, a2).map(|n| n as i64)"))
    add("BufRead", "skip_until", f"{LONG} skipUntil(byte delim)", "return Streams.readUntil(this, delim, null);", ([own, "a1: i8"], result("i64"), "a0.skip_until(a1 as u8).map(|n| n as i64)"))
    add("BufRead", "read_line", f"{LONG} readLine(RustString buf)", "BufRead<S> from = this;\n        return Streams.appendTo(buf, bytes -> Streams.readUntil(from, (byte) '\\n', bytes));",
        ([own, "a1: &mut String"], result("i64"), "a0.read_line(a1).map(|n| n as i64)"))
    add("BufRead", "split", "IoSplit<S> split(byte delim)", "return new IoSplit<>(self(), delim);", (["a0: S", "a1: i8"], "std::io::Split<S>", "a0.split(a1 as u8)"), moves=True, fallible=False)
    add("BufRead", "lines", "IoLines<S> lines()", "return new IoLines<>(self());", (["a0: S"], "std::io::Lines<S>", "a0.lines()"), moves=True, fallible=False)
    add("Seek", "seek", f"{LONG} seek(SeekFrom pos)", None, ([own, "a1: std::io::SeekFrom"], result("i64"), "a0.seek(a1).map(|n| n as i64)"))
    add("Seek", "rewind", f"{UNIT} rewind()", "var moved = seek(SeekFrom.start(0));\n        return moved.isErr() ? Streams.failed(moved) : Result.ok(Tuple0.UNIT);", ([own], result(), "a0.rewind()"))
    add("Seek", "stream_position", f"{LONG} streamPosition()", "return seek(SeekFrom.current(0));", ([own], result("i64"), "a0.stream_position().map(|n| n as i64)"))
    add("Seek", "seek_relative", f"{UNIT} seekRelative(long offset)", "var moved = seek(SeekFrom.current(offset));\n        return moved.isErr() ? Streams.failed(moved) : Result.ok(Tuple0.UNIT);",
        ([own, "a1: i64"], result(), "a0.seek_relative(a1)"))


def own(java, trait, name, declaration, body):
    """A function of a trait that the Rust type writes itself."""
    IO.add(java, f"std::io::{trait}::{name}", declaration, body, part=f"std::io::{IO.types[java]}", visibility=OVERRIDE)
    IO.same(java, trait, declaration.split("(")[0].split()[-1])


def both(java, java_type):
    """A type that reads and writes inherits by_ref and self twice: it says which."""
    IO.plain(java, f"""
    /** This value itself. Not a Rust function. */
    @Override public {java_type} self() {{
        return this;
    }}

    /** The value itself, as {{@code by_ref}} of {{@code Read}} and of {{@code Write}}. */
    @Override public {java_type} byRef() {{
        return this;
    }}
""")
    IO.same(java, "Read", "byRef")


def inner(java, rust, mutable=True, bound="T"):
    IO.add(java, "get_ref", "T getRef()", "return inner;", ([f"a0: &'a {rust}<T>"], "&'a T", "a0.get_ref()"), generics=["'a", bound], fallible=False)
    if mutable:
        IO.add(java, "get_mut", "T getMut()", "return inner;", ([f"a0: &'a mut {rust}<T>"], "&'a mut T", "a0.get_mut()"), generics=["'a", bound], fallible=False)


def cursor():
    add, rust = IO.add, "std::io::Cursor"
    add("SeekFrom", "Start", "static SeekFrom start(long n)", "return new SeekFrom(0, n);", (["a0: i64"], "std::io::SeekFrom", "std::io::SeekFrom::Start(a0 as u64)"), fallible=False)
    add("SeekFrom", "End", "static SeekFrom end(long n)", "return new SeekFrom(1, n);", (["a0: i64"], "std::io::SeekFrom", "std::io::SeekFrom::End(a0)"), fallible=False)
    add("SeekFrom", "Current", "static SeekFrom current(long n)", "return new SeekFrom(2, n);", (["a0: i64"], "std::io::SeekFrom", "std::io::SeekFrom::Current(a0)"), fallible=False)
    add("SeekFrom", EQ, "boolean eq(SeekFrom other)", "return equals(other);", (["a0: std::io::SeekFrom", "a1: std::io::SeekFrom"], "bool", "a0 == a1"), fallible=False)
    add("Cursor", "new", "Cursor(T inner)", "this.inner = Objects.requireNonNull(inner);", (["a0: T"], f"{rust}<T>", f"{rust}::new(a0)"), generics=["T"], moves=True, fallible=False)
    add("Cursor", "into_inner", "T intoInner()", "return inner;", ([f"a0: {rust}<T>"], "T", "a0.into_inner()"), generics=["T"], moves=True, fallible=False)
    inner("Cursor", rust)
    IO.same("VecU8", "Write", "write", "flush", "writeAll")          # its Java bodies are in generate_vec.py
    add("Cursor", "position", "long position()", "return pos;", ([f"a0: &{rust}<T>"], "i64", "a0.position() as i64"), generics=["T"], fallible=False)
    add("Cursor", "set_position", "void setPosition(long pos)", "this.pos = pos;", ([f"a0: &mut {rust}<T>", "a1: i64"], "()", "a0.set_position(a1 as u64)"), generics=["T"], fallible=False)
    add("Cursor", CLONE, "Cursor<T> clone()", "var made = new Cursor<>(Counted.cloned(inner));\n        made.pos = pos;\n        return made;",
        ([f"a0: &{rust}<T>"], f"{rust}<T>", "a0.clone()"), generics=["T: Clone"])
    own("Cursor", "Read", "read", f"{LONG} read(SliceMutU8 buf)", """SliceU8 rest = rest();
        int count = Math.min(rest.length, buf.length);
        System.arraycopy(rest.data, rest.offset, buf.data, buf.offset, count);
        pos += count;
        return Result.ok((long) count);""")
    own("Cursor", "Read", "read_exact", f"{UNIT} readExact(SliceMutU8 buf)", """SliceU8 rest = rest();
        if (rest.length < buf.length) {
            pos = whole().length;
            return Result.err(Streams.readExactEnd());
        }
        System.arraycopy(rest.data, rest.offset, buf.data, buf.offset, buf.length);
        pos += buf.length;
        return Result.ok(Tuple0.UNIT);""")
    own("Cursor", "Read", "read_to_end", f"{LONG} readToEnd(VecU8 buf)", """SliceU8 rest = rest();
        var grown = buf.tryReserve(rest.length);
        if (grown.isErr()) return Result.err(IoError.fromTryReserveError(grown.unwrapErr()));
        buf.extendFromSlice(rest);
        pos += rest.length;
        return Result.ok((long) rest.length);""")
    own("Cursor", "Read", "read_to_string", f"{LONG} readToString(RustString buf)", """SliceU8 rest = rest();
        var text = Str.fromUtf8(rest);
        if (text.isErr()) return Result.err(Streams.invalidUtf8());
        var grown = buf.tryReserve(rest.length);
        if (grown.isErr()) return Result.err(IoError.fromTryReserveError(grown.unwrapErr()));
        buf.pushStr(text.unwrap());
        pos += rest.length;
        return Result.ok((long) rest.length);""")
    own("Cursor", "BufRead", "fill_buf", f"{SLICE} fillBuf()", "return Result.ok(rest());")
    own("Cursor", "BufRead", "consume", "void consume(long amount)", "pos += amount;")
    own("Cursor", "Seek", "seek", f"{LONG} seek(SeekFrom to)", """long moved = to.isStart() ? to.offset() : Streams.moved(to.isEnd() ? whole().length : pos, to.offset());
        if (!to.isStart() && Streams.beyond(to.isEnd() ? whole().length : pos, to.offset())) {
            return Result.err(IoError.simple(ErrorKind.InvalidInput, "invalid seek to a negative or overflowing position"));
        }
        pos = moved;
        return Result.ok(pos);""")
    own("Cursor", "Seek", "stream_position", f"{LONG} streamPosition()", "return Result.ok(pos);")
    own("Cursor", "Write", "write", f"{LONG} write(SliceU8 buf)", """if (inner instanceof VecU8) return vector((VecU8) inner, buf);
        if (!(inner instanceof SliceMutU8)) throw new UnsupportedOperationException("a Cursor over " + inner.getClass().getSimpleName() + " is not Write: Rust does not compile this call");
        SliceU8 rest = rest();
        int count = Math.min(rest.length, buf.length);
        System.arraycopy(buf.data, buf.offset, rest.data, rest.offset, count);
        pos += count;
        return Result.ok((long) count);""")
    own("Cursor", "Write", "write_all", f"{UNIT} writeAll(SliceU8 buf)", """var written = write(buf);
        return written.isErr() ? Streams.failed(written) : written.unwrap() < buf.length ? Result.err(Streams.writeAllEnd()) : Result.ok(Tuple0.UNIT);""")
    own("Cursor", "Write", "flush", f"{UNIT} flush()", "return Result.ok(Tuple0.UNIT);")
    both("Cursor", "Cursor<T>")


READS = ("Read", "read", f"{LONG} read(SliceMutU8 buf)")


def buffers():
    add = IO.add
    reader, writer, line = "std::io::BufReader", "std::io::BufWriter", "std::io::LineWriter"
    add("BufReader", "new", "BufReader(T inner)", "this(Streams.BUFFER, inner);", (["a0: T"], f"{reader}<T>", f"{reader}::new(a0)"), generics=["T: std::io::Read"], moves=True)
    add("BufReader", "with_capacity", "BufReader(long capacity, T inner)", "this.inner = Objects.requireNonNull(inner);\n        buf = new byte[Streams.size(capacity)];",
        (["a0: i64", "a1: T"], f"{reader}<T>", f"{reader}::with_capacity(a0 as usize, a1)"), generics=["T: std::io::Read"], moves=True, adapted="a second constructor stands for with_capacity")
    inner("BufReader", reader)
    add("BufReader", "buffer", "SliceU8 buffer()", "return new SliceU8(buf, pos, filled - pos);", ([f"a0: &{reader}<T>"], "&[u8]", "a0.buffer()"), generics=["T"], fallible=False)
    add("BufReader", "capacity", "long capacity()", "return buf.length;", ([f"a0: &{reader}<T>"], "i64", "a0.capacity() as i64"), generics=["T"], fallible=False)
    add("BufReader", "into_inner", "T intoInner()", "return inner;", ([f"a0: {reader}<T>"], "T", "a0.into_inner()"), generics=["T"], moves=True, fallible=False)
    own("BufReader", "Read", "read", f"{LONG} read(SliceMutU8 to)", """if (pos == filled && to.length >= buf.length) {
            pos = filled = 0;
            return inner.read(to);
        }
        var available = fillBuf();
        if (available.isErr()) return Streams.failed(available);
        int count = Math.min(filled - pos, to.length);
        System.arraycopy(buf, pos, to.data, to.offset, count);
        pos += count;
        return Result.ok((long) count);""")
    own("BufReader", "Read", "read_exact", f"{UNIT} readExact(SliceMutU8 to)", """if (filled - pos < to.length) return Streams.readExact(this, to);
        System.arraycopy(buf, pos, to.data, to.offset, to.length);
        pos += to.length;
        return Result.ok(Tuple0.UNIT);""")
    own("BufReader", "Read", "read_to_end", f"{LONG} readToEnd(VecU8 to)", """SliceU8 held = buffer();
        var grown = to.tryReserve(held.length);
        if (grown.isErr()) return Result.err(IoError.fromTryReserveError(grown.unwrapErr()));
        to.extendFromSlice(held);
        pos = filled = 0;
        var read = inner.readToEnd(to);
        return read.isErr() ? read : Result.ok(held.length + read.unwrap());""")
    own("BufReader", "Read", "read_to_string", f"{LONG} readToString(RustString to)", """if (to.isEmpty()) return Streams.appendTo(to, this::readToEnd);
        var bytes = new VecU8();
        var read = readToEnd(bytes);
        if (read.isErr()) return read;
        var text = Str.fromUtf8(bytes.asSlice());
        if (text.isErr()) return Result.err(Streams.invalidUtf8());
        to.pushStr(text.unwrap());
        return Result.ok(bytes.len());""")
    own("BufReader", "BufRead", "fill_buf", f"{SLICE} fillBuf()", """if (pos >= filled) {
            pos = filled = 0;
            var read = inner.read(new SliceMutU8(buf, 0, buf.length));
            if (read.isErr()) return Streams.failed(read);
            filled = Streams.size(read.unwrap());
        }
        return Result.ok(buffer());""")
    own("BufReader", "BufRead", "consume", "void consume(long amount)", "pos = amount < 0 || amount > filled - pos ? filled : pos + (int) amount;")
    own("BufReader", "Seek", "seek", f"{LONG} seek(SeekFrom to)", """Seek below = Streams.seek(inner);
        long remainder = filled - pos;
        Result<Long, IoError> moved;
        if (to.isCurrent() && to.offset() < Long.MIN_VALUE + remainder) {
            moved = below.seek(SeekFrom.current(-remainder));
            if (moved.isErr()) return moved;
            pos = filled = 0;
            moved = below.seek(to);
        } else {
            moved = below.seek(to.isCurrent() ? SeekFrom.current(to.offset() - remainder) : to);
        }
        if (moved.isOk()) pos = filled = 0;
        return moved;""")
    own("BufReader", "Seek", "stream_position", f"{LONG} streamPosition()", """var below = Streams.seek(inner).streamPosition();
        if (below.isErr()) return below;
        if (Long.compareUnsigned(below.unwrap(), filled - pos) < 0) throw new Panic("overflow when subtracting remaining buffer size from inner stream position");
        return Result.ok(below.unwrap() - (filled - pos));""")
    IO.add("BufReader", ("seek_relative", "std::io::Seek::seek_relative"), f"{UNIT} seekRelative(long offset)", """if (offset < 0 ? offset != Long.MIN_VALUE && pos >= -offset : offset <= filled - pos) {
            pos += (int) offset;
            return Result.ok(Tuple0.UNIT);
        }
        var moved = seek(SeekFrom.current(offset));
        return moved.isErr() ? Streams.failed(moved) : Result.ok(Tuple0.UNIT);""", visibility=OVERRIDE)
    IO.same("BufReader", "Seek", "seekRelative")

    add("BufWriter", "new", "BufWriter(T inner)", "this(Streams.BUFFER, inner);", (["a0: T"], f"{writer}<T>", f"{writer}::new(a0)"), generics=["T: std::io::Write"], moves=True)
    add("BufWriter", "with_capacity", "BufWriter(long capacity, T inner)", "this.inner = Objects.requireNonNull(inner);\n        buf = new byte[Streams.size(capacity)];",
        (["a0: i64", "a1: T"], f"{writer}<T>", f"{writer}::with_capacity(a0 as usize, a1)"), generics=["T: std::io::Write"], moves=True, adapted="a second constructor stands for with_capacity")
    add("BufWriter", "into_inner", "Result<T, IntoInnerError<BufWriter<T>>> intoInner()", "var flushed = flushBuffer();\n        return flushed.isErr() ? Result.err(new IntoInnerError<>(this, flushed.unwrapErr())) : Result.ok(given());",
        ([f"a0: {writer}<T>"], f"core::result::Result<T, std::io::IntoInnerError<{writer}<T>>>", "a0.into_inner()"), generics=["T: std::io::Write"], moves=True)
    add("BufWriter", "into_parts", "Tuple2<T, Result<VecU8, WriterPanicked>> intoParts()",
        "var held = VecU8.over(buf, length);\n        return new Tuple2<>(given(), panicked ? Result.err(new WriterPanicked(held)) : Result.ok(held));",
        ([f"a0: {writer}<T>"], "(T, core::result::Result<Vec<u8>, std::io::WriterPanicked>)", "a0.into_parts()"), generics=["T: std::io::Write"], moves=True)
    inner("BufWriter", writer, bound="T: std::io::Write")
    add("BufWriter", "buffer", "SliceU8 buffer()", "return new SliceU8(buf, 0, length);", ([f"a0: &{writer}<T>"], "&[u8]", "a0.buffer()"), generics=["T: std::io::Write"], fallible=False)
    add("BufWriter", "capacity", "long capacity()", "return buf.length;", ([f"a0: &{writer}<T>"], "i64", "a0.capacity() as i64"), generics=["T: std::io::Write"], fallible=False)
    for name, kind, small, through, done in (("write", LONG, "Result.ok((long) from.length)", "inner.write(from)", ""), ("write_all", UNIT, "Result.ok(Tuple0.UNIT)", "inner.writeAll(from)", "")):
        own("BufWriter", "Write", name, f"{kind} {'write' if name == 'write' else 'writeAll'}(SliceU8 from)", f"""if (from.length > buf.length - length) {{
            var flushed = flushBuffer();
            if (flushed.isErr()) return Streams.failed(flushed);
        }}
        if (from.length >= buf.length) {{
            panicked = true;
            var written = {through};
            panicked = false;
            return written;
        }}
        hold(from);
        return {small};""")
    own("BufWriter", "Write", "flush", f"{UNIT} flush()", "var flushed = flushBuffer();\n        return flushed.isErr() ? flushed : inner.flush();")
    own("BufWriter", "Seek", "seek", f"{LONG} seek(SeekFrom to)", "var flushed = flushBuffer();\n        return flushed.isErr() ? Streams.failed(flushed) : Streams.seek(inner).seek(to);")

    add("LineWriter", "new", "LineWriter(T inner)", "this(1024, inner);", (["a0: T"], f"{line}<T>", f"{line}::new(a0)"), generics=["T: std::io::Write"], moves=True)
    add("LineWriter", "with_capacity", "LineWriter(long capacity, T inner)", "this(new BufWriter<>(capacity, inner));",
        (["a0: i64", "a1: T"], f"{line}<T>", f"{line}::with_capacity(a0 as usize, a1)"), generics=["T: std::io::Write"], moves=True, adapted="a second constructor stands for with_capacity")
    add("LineWriter", "get_ref", "T getRef()", "return buffer.getRef();", ([f"a0: &'a {line}<T>"], "&'a T", "a0.get_ref()"), generics=["'a", "T: std::io::Write"], fallible=False)
    add("LineWriter", "get_mut", "T getMut()", "return buffer.getMut();", ([f"a0: &'a mut {line}<T>"], "&'a mut T", "a0.get_mut()"), generics=["'a", "T: std::io::Write"], fallible=False)
    add("LineWriter", "into_inner", "Result<T, IntoInnerError<LineWriter<T>>> intoInner()", "return buffer.intoInner().mapErr(error -> new IntoInnerError<>(this, error.intoError()));",
        ([f"a0: {line}<T>"], f"core::result::Result<T, std::io::IntoInnerError<{line}<T>>>", "a0.into_inner()"), generics=["T: std::io::Write"], moves=True)
    own("LineWriter", "Write", "write", f"{LONG} write(SliceU8 from)", """int lines = lines(from.data, from.offset, from.length);
        var flushed = lines == 0 ? completed() : buffer.flushBuffer();
        if (flushed.isErr()) return Streams.failed(flushed);
        if (lines == 0) return buffer.write(from);
        var written = buffer.getMut().write(new SliceU8(from.data, from.offset, lines));
        if (written.isErr() || written.unwrap() == 0) return written;
        int done = (int) (long) written.unwrap(), room = (int) buffer.capacity(), tail;
        if (done >= lines) {
            tail = from.length - done;
            if (tail >= room) return written;
        } else if (lines - done <= room) {
            tail = lines - done;
        } else {
            tail = lines(from.data, from.offset + done, room);
            if (tail == 0) tail = room;
        }
        return Result.ok((long) done + buffer.room(new SliceU8(from.data, from.offset + done, tail)));""")
    own("LineWriter", "Write", "write_all", f"{UNIT} writeAll(SliceU8 from)", """int lines = lines(from.data, from.offset, from.length);
        var before = new SliceU8(from.data, from.offset, lines);
        Result<Tuple0, IoError> written;
        if (lines == 0) {
            written = completed();
        } else if (buffer.buffer().length == 0) {
            written = buffer.getMut().writeAll(before);
        } else {
            written = buffer.writeAll(before);
            if (written.isOk()) written = buffer.flushBuffer();
        }
        return written.isErr() ? written : buffer.writeAll(new SliceU8(from.data, from.offset + lines, from.length - lines));""")
    own("LineWriter", "Write", "flush", f"{UNIT} flush()", "return buffer.flush();")

    error = "std::io::IntoInnerError"
    add("IntoInnerError", "error", "IoError error()", "return error;", ([f"a0: &'a {error}<W>"], "&'a std::io::Error", "a0.error()"), generics=["'a", "W"], fallible=False)
    add("IntoInnerError", "into_inner", "W intoInner()", "return writer;", ([f"a0: {error}<W>"], "W", "a0.into_inner()"), generics=["W"], moves=True, fallible=False)
    add("IntoInnerError", "into_error", "IoError intoError()", "return error;", ([f"a0: {error}<W>"], "std::io::Error", "a0.into_error()"), generics=["W"], moves=True, fallible=False)
    add("IntoInnerError", "into_parts", "Tuple2<IoError, W> intoParts()", "return new Tuple2<>(error, writer);", ([f"a0: {error}<W>"], "(std::io::Error, W)", "a0.into_parts()"),
        generics=["W"], moves=True, fallible=False)
    add("WriterPanicked", "into_inner", "VecU8 intoInner()", "return buf;", (["a0: std::io::WriterPanicked"], "Vec<u8>", "a0.into_inner()"), moves=True, fallible=False)


def adapters():
    add, chain, take = IO.add, "std::io::Chain", "std::io::Take"
    add("IoChain", "into_inner", "Tuple2<T, U> intoInner()", "return new Tuple2<>(first, second);", ([f"a0: {chain}<T, U>"], "(T, U)", "a0.into_inner()"), generics=["T", "U"], moves=True, fallible=False)
    add("IoChain", ("get_ref", "get_mut"), "Tuple2<T, U> getRef()", "return new Tuple2<>(first, second);", adapted="Rust lends both readers; a Java tuple holds the readers themselves")
    own("IoChain", "Read", "read", f"{LONG} read(SliceMutU8 buf)", """if (!doneFirst) {
            var read = first.read(buf);
            if (read.isErr() || read.unwrap() != 0 || buf.length == 0) return read;
            doneFirst = true;
        }
        return second.read(buf);""")
    own("IoChain", "Read", "read_to_end", f"{LONG} readToEnd(VecU8 buf)", """long count = 0;
        if (!doneFirst) {
            var read = first.readToEnd(buf);
            if (read.isErr()) return read;
            count = read.unwrap();
            doneFirst = true;
        }
        var read = second.readToEnd(buf);
        return read.isErr() ? read : Result.ok(count + read.unwrap());""")
    own("IoChain", "BufRead", "fill_buf", f"{SLICE} fillBuf()", """if (!doneFirst) {
            var filled = buffered(first).fillBuf();
            if (filled.isErr() || filled.unwrap().length != 0) return filled;
            doneFirst = true;
        }
        return buffered(second).fillBuf();""")
    own("IoChain", "BufRead", "consume", "void consume(long amount)", "buffered(doneFirst ? second : first).consume(amount);")
    own("IoChain", "BufRead", "read_until", f"{LONG} readUntil(byte delim, VecU8 buf)", """long count = 0;
        if (!doneFirst) {
            var read = buffered(first).readUntil(delim, buf);
            if (read.isErr()) return read;
            count = read.unwrap();
            if (count != 0 && buf.array()[(int) buf.len() - 1] == delim) return read;
            doneFirst = true;
        }
        var read = buffered(second).readUntil(delim, buf);
        return read.isErr() ? read : Result.ok(count + read.unwrap());""")

    add("IoTake", "limit", "long limit()", "return limit;", ([f"a0: &{take}<T>"], "i64", "a0.limit() as i64"), generics=["T"], fallible=False)
    add("IoTake", "set_limit", "void setLimit(long limit)", "len = limit;\n        this.limit = limit;", ([f"a0: &mut {take}<T>", "a1: i64"], "()", "a0.set_limit(a1 as u64)"), generics=["T"], fallible=False)
    add("IoTake", "into_inner", "T intoInner()", "return inner;", ([f"a0: {take}<T>"], "T", "a0.into_inner()"), generics=["T"], moves=True, fallible=False)
    inner("IoTake", take)
    own("IoTake", "Read", "read", f"{LONG} read(SliceMutU8 buf)", """if (limit == 0) return Result.ok(0L);
        int most = Long.compareUnsigned(buf.length, limit) < 0 ? buf.length : (int) limit;
        var read = inner.read(new SliceMutU8(buf.data, buf.offset, most));
        if (read.isErr()) return read;
        if (Long.compareUnsigned(read.unwrap(), limit) > 0) throw new Panic("number of read bytes exceeds limit");
        limit -= read.unwrap();
        return read;""")
    own("IoTake", "BufRead", "fill_buf", f"{SLICE} fillBuf()", """if (limit == 0) return Result.ok(SliceU8.of());
        var filled = IoChain.buffered(inner).fillBuf();
        if (filled.isErr()) return filled;
        SliceU8 bytes = filled.unwrap();
        return Long.compareUnsigned(bytes.length, limit) <= 0 ? filled : Result.ok(new SliceU8(bytes.data, bytes.offset, (int) limit));""")
    own("IoTake", "BufRead", "consume", "void consume(long amount)", """long used = Long.compareUnsigned(amount, limit) < 0 ? amount : limit;
        limit -= used;
        IoChain.buffered(inner).consume(used);""")
    own("IoTake", "Seek", "seek", f"{LONG} seek(SeekFrom to)", """long at = len - limit, base = to.isEnd() ? len : at, next = to.isStart() ? to.offset() : Streams.moved(base, to.offset());
        if (!to.isStart() && Streams.beyond(base, to.offset()) || Long.compareUnsigned(next, len) > 0) return Result.err(IoError.from(ErrorKind.InvalidInput));
        while (next != len - limit) {
            at = len - limit;
            // The way may be longer than one signed step.
            boolean forward = Long.compareUnsigned(next, at) > 0, far = forward ? next - at < 0 : next - at >= 0;
            long offset = far ? forward ? Long.MAX_VALUE : Long.MIN_VALUE : next - at;
            var moved = Streams.seek(inner).seekRelative(offset);
            if (moved.isErr()) return Streams.failed(moved);
            limit -= offset;
        }
        return Result.ok(next);""")
    own("IoTake", "Seek", "stream_position", f"{LONG} streamPosition()", "return Result.ok(len - limit);")
    own("IoTake", "Seek", "seek_relative", f"{UNIT} seekRelative(long offset)", """long at = len - limit;
        if (Streams.beyond(at, offset) || Long.compareUnsigned(Streams.moved(at, offset), len) > 0) return Result.err(IoError.from(ErrorKind.InvalidInput));
        var moved = Streams.seek(inner).seekRelative(offset);
        if (moved.isOk()) limit -= offset;
        return moved;""")

    item = "Java has no associated type: the item type is the first type argument of Iterator"
    for java, kind, body in (("IoBytes", "Byte", """byte[] one = new byte[1];
        while (true) {
            var read = inner.read(new SliceMutU8(one, 0, 1));
            if (Streams.interrupted(read)) continue;
            if (read.isErr()) return Option.some(Streams.failed(read));
            return read.unwrap() == 0 ? Option.none() : Option.some(Result.ok(one[0]));
        }"""), ("IoSplit", "VecU8", """var part = new VecU8();
        var read = inner.readUntil(delim, part);
        if (read.isErr()) return Option.some(Streams.failed(read));
        if (read.unwrap() == 0) return Option.none();
        if (part.array()[(int) part.len() - 1] == delim) part.pop();
        return Option.some(Result.ok(part));"""), ("IoLines", "RustString", """var line = new RustString();
        var read = inner.readLine(line);
        if (read.isErr()) return Option.some(Streams.failed(read));
        if (read.unwrap() == 0) return Option.none();
        int end = (int) line.len();
        if (line.array()[end - 1] == '\\n') {
            end--;
            if (end > 0 && line.array()[end - 1] == '\\r') end--;
            line.hold(line.array(), end);
        }
        return Option.some(Result.ok(line));""")):
        IO.add(java, NEXT, f"Option<Result<{kind}, IoError>> next()", body, part=f"std::io::{IO.types[java]}", visibility=OVERRIDE)
        IO.rows.append(families.Row(f"dev.rjc.rust.{java}", "next", 0, True, True, "__rjc_str_iter_next", "", False))
        if java == "IoBytes":
            IO.add(java, HINT, "Tuple2<Long, Option<Long>> sizeHint()", "return SizeHint.of(Streams.least(inner), Streams.most(inner));", part="std::io::Bytes", visibility=OVERRIDE)


def simple():
    add = IO.add
    none = f"return Result.ok(Tuple0.UNIT);"
    own("IoEmpty", "Read", "read", f"{LONG} read(SliceMutU8 buf)", "return Result.ok(0L);")
    own("IoEmpty", "Read", "read_exact", f"{UNIT} readExact(SliceMutU8 buf)", "return buf.length != 0 ? Result.err(Streams.readExactEnd()) : Result.ok(Tuple0.UNIT);")
    own("IoEmpty", "Read", "read_to_end", f"{LONG} readToEnd(VecU8 buf)", "return Result.ok(0L);")
    own("IoEmpty", "Read", "read_to_string", f"{LONG} readToString(RustString buf)", "return Result.ok(0L);")
    own("IoEmpty", "BufRead", "fill_buf", f"{SLICE} fillBuf()", "return Result.ok(SliceU8.of());")
    own("IoEmpty", "BufRead", "consume", "void consume(long amount)", "// There is nothing to consume.")
    own("IoEmpty", "Seek", "seek", f"{LONG} seek(SeekFrom pos)", "return Result.ok(0L);")
    for java in ("IoEmpty", "IoSink"):
        own(java, "Write", "write", f"{LONG} write(SliceU8 buf)", "return Result.ok((long) buf.length);")
        own(java, "Write", "write_all", f"{UNIT} writeAll(SliceU8 buf)", none)
        own(java, "Write", "flush", f"{UNIT} flush()", none)
    both("IoEmpty", "IoEmpty")
    fill = "Arrays.fill(buf.data, buf.offset, buf.offset + buf.length, value);\n        return Result.ok(%s);"
    own("IoRepeat", "Read", "read", f"{LONG} read(SliceMutU8 buf)", fill % "(long) buf.length")
    own("IoRepeat", "Read", "read_exact", f"{UNIT} readExact(SliceMutU8 buf)", fill % "Tuple0.UNIT")
    own("IoRepeat", "Read", "read_to_end", f"{LONG} readToEnd(VecU8 buf)", "return Result.err(IoError.from(ErrorKind.OutOfMemory));")
    own("IoRepeat", "Read", "read_to_string", f"{LONG} readToString(RustString buf)", "return Result.err(IoError.from(ErrorKind.OutOfMemory));")

    own("PipeReader", "Read", "read", f"{LONG} read(SliceMutU8 buf)", "return open().read(buf);")
    own("PipeWriter", "Write", "write", f"{LONG} write(SliceU8 buf)", "return open().write(buf);")
    own("PipeWriter", "Write", "flush", f"{UNIT} flush()", none)
    for java, reader in (("PipeReader", "true"), ("PipeWriter", "false")):
        add(java, "try_clone", f"Result<{java}, IoError> tryClone()", f"open().cloned({reader});\n        return Result.ok(new {java}(open()));")

    own("Stdin", "Read", "read", f"{LONG} read(SliceMutU8 buf)", "return lock().read(buf);")
    own("Stdin", "Read", "read_to_end", f"{LONG} readToEnd(VecU8 buf)", "return lock().readToEnd(buf);")
    own("Stdin", "Read", "read_to_string", f"{LONG} readToString(RustString buf)", "return lock().readToString(buf);")
    own("Stdin", "Read", "read_exact", f"{UNIT} readExact(SliceMutU8 buf)", "return lock().readExact(buf);")
    add("Stdin", "read_line", f"{LONG} readLine(RustString buf)", "return lock().readLine(buf);")
    add("Stdin", "lines", "IoLines<StdinLock> lines()", "return lock().lines();")
    unlocked = "Rust's guard keeps other threads out until it ends; Java sees no such end, so that here each call alone is whole"
    add("Stdin", "lock", "StdinLock lock()", "return StdinLock.ONLY;", adapted=unlocked)
    for name, declaration, call in (("read", f"{LONG} read(SliceMutU8 buf)", "read(buf)"), ("read_to_end", f"{LONG} readToEnd(VecU8 buf)", "readToEnd(buf)"),
                                    ("read_to_string", f"{LONG} readToString(RustString buf)", "readToString(buf)"), ("read_exact", f"{UNIT} readExact(SliceMutU8 buf)", "readExact(buf)")):
        own("StdinLock", "Read", name, declaration, f"synchronized (input) {{\n            return input.{call};\n        }}")
    own("StdinLock", "BufRead", "fill_buf", f"{SLICE} fillBuf()", "synchronized (input) {\n            return input.fillBuf();\n        }")
    own("StdinLock", "BufRead", "consume", "void consume(long amount)", "synchronized (input) {\n            input.consume(amount);\n        }")
    own("StdinLock", "BufRead", "read_until", f"{LONG} readUntil(byte delim, VecU8 buf)", "synchronized (input) {\n            return input.readUntil(delim, buf);\n        }")
    own("StdinLock", "BufRead", "read_line", f"{LONG} readLine(RustString buf)", "synchronized (input) {\n            return input.readLine(buf);\n        }")
    for java, stream in (("Stdout", "out"), ("Stderr", "err")):
        for name in (java, f"{java}Lock"):
            own(name, "Write", "write", f"{LONG} write(SliceU8 buf)", f"System.{stream}.write(buf.data, buf.offset, buf.length);\n        return Result.ok((long) buf.length);")
            own(name, "Write", "flush", f"{UNIT} flush()", f"System.{stream}.flush();\n        return Result.ok(Tuple0.UNIT);")
        add(java, "lock", f"{java}Lock lock()", f"return new {java}Lock();", adapted=unlocked)


def module():
    def add(java, name, *arguments, **more):
        MODULE.add(java, f"std::io::{name}", *arguments, **more)

    add("Io", "copy", f"static <R extends Read<R>, W extends Write<W>> {LONG} copy(R reader, W writer)", "return Streams.copy(reader, writer);",
        (["a0: &mut R", "a1: &mut W"], result("i64"), "std::io::copy(a0, a1).map(|n| n as i64)"), generics=["R: std::io::Read", "W: std::io::Write"])
    add("Io", "empty", "static IoEmpty empty()", "return new IoEmpty();", ([], "std::io::Empty", "std::io::empty()"), fallible=False)
    add("Io", "sink", "static IoSink sink()", "return new IoSink();", ([], "std::io::Sink", "std::io::sink()"), fallible=False)
    add("Io", "repeat", "static IoRepeat repeat(byte value)", "return new IoRepeat(value);", (["a0: i8"], "std::io::Repeat", "std::io::repeat(a0 as u8)"), fallible=False)
    add("Io", "read_to_string", "static <R extends Read<R>> Result<RustString, IoError> readToString(R reader)",
        "var text = new RustString();\n        var read = reader.readToString(text);\n        return read.isErr() ? Streams.failed(read) : Result.ok(text);",
        (["a0: R"], result("String"), "std::io::read_to_string(a0)"), generics=["R: std::io::Read"], moves=True)
    add("Io", "pipe", "static Result<Tuple2<PipeReader, PipeWriter>, IoError> pipe()", "var bytes = new PipeBuffer();\n        return Result.ok(new Tuple2<>(new PipeReader(bytes), new PipeWriter(bytes)));", adapted=PIPE)
    add("Io", "stdin", "static Stdin stdin()", "return new Stdin();")
    add("Io", "stdout", "static Stdout stdout()", "return new Stdout();")
    add("Io", "stderr", "static Stderr stderr()", "return new Stderr();")


# Vec<u8> is Write: the functions that generate_vec.py puts into VecU8, and how the streams reach its array.
def vector_members():
    def member(name, declaration, body):
        return generate_cases.Member((f"std::io::Write::{name}",), OVERRIDE + declaration, body, part="Vec<u8>").java()

    return member("write", f"{LONG} write(SliceU8 buf)", "extendFromSlice(buf);\n        return Result.ok((long) buf.length);") \
        + member("write_all", f"{UNIT} writeAll(SliceU8 buf)", "extendFromSlice(buf);\n        return Result.ok(Tuple0.UNIT);") \
        + member("flush", f"{UNIT} flush()", "return Result.ok(Tuple0.UNIT);") + """    /** A vector over an array that is not copied: the array has its capacity. Not a Rust function. */
    public static VecU8 over(byte[] data, int length) {
        VecU8 made = new VecU8(0);
        made.data = data;
        made.length = length;
        return made;
    }

    /** The array itself, as long as the capacity. Not a Rust function. */
    public byte[] array() {
        return data;
    }

    /** Sets the length after something wrote into the array. Not a Rust function. */
    public void filled(int length) {
        this.length = length;
    }

"""


STRING_MEMBERS = """    /** The array itself, as long as the capacity. Not a Rust function. */
    public byte[] array() {
        return data;
    }

    /** Takes an array of UTF-8 as its own. Not a Rust function. */
    public void hold(byte[] data, int length) {
        this.data = data;
        this.length = length;
    }

"""

traits()
cursor()
buffers()
adapters()
simple()
module()


# ---- classes -------------------------------------------------------------------------------------------------

IMPORTS = """import dev.rjc.runtime.Option;
import dev.rjc.runtime.Result;
import dev.rjc.runtime.support.Counted;
import dev.rjc.runtime.support.PipeBuffer;
import dev.rjc.runtime.support.Streams;
import dev.rjc.upstream.Rust;
import java.util.Arrays;
import java.util.Objects;
"""


def imports(text):
    """Of IMPORTS the lines whose class the text names."""
    import re
    return "".join(f"{line}\n" for line in IMPORTS.splitlines() if re.search(rf"\b{line[:-1].rsplit('.', 1)[1]}\b", text))


def debug(text):
    return f"    /** As Rust's {{@code Debug}} prints it. */\n    @Override public String toString() {{\n        return {text};\n    }}\n"


def classes(items):
    # What holds a reader or a writer, which ends with it as in Rust: a File inside is closed.
    holds = {**dict.fromkeys(("BufReader", "IoTake", "IoBytes", "IoLines", "IoSplit"), ("inner",)), "IoChain": ("first", "second"), "IntoInnerError": ("writer",)}

    def made(java, about, head, fields="", more="", forms=IO, traits=(), missing=None, adapted=""):
        rust = forms.rust(java)
        if java in holds:
            head += (", " if " implements " in head else " implements ") + "Counted"
            more += "\n    /** The end of what this holds, as {@link Mem#drop} calls it. */\n    @Override public void dropped() {\n" + "".join(f"        Counted.drop({field});\n" for field in holds[java]) + "    }\n"
        tag = families.rust_tag([rust] + families.impl_ids(items, rust, traits, required=traits), adapted=adapted, missing=missing)
        text = f"""
/**
{"".join(f" * {line}".rstrip() + chr(10) for line in about.strip().splitlines())} */
{tag}
public {head} {{
{fields}{forms.body(java)}
{more and chr(10) + more}}}
"""
        letter = {"BufReader": "R", "BufWriter": "W", "LineWriter": "W"}.get(java)         # Rust's name of the parameter
        return HEAD + imports(text) + (re.sub(r"\bT\b", letter, text) if letter else text)

    read, write, buffered, seek = "std::io::Read", "std::io::Write", "std::io::BufRead", "std::io::Seek"
    many = {"#read_vectored": VECTORED}
    gather = {"#write_vectored": VECTORED, **FORMATTED}
    found = {
        "Read": made("Read", """Rust's {@code std::io::Read}: what bytes are read from. {@code S} is the type of the reader itself, as with {@link Iterator}.

<p>A class of the program is a reader by its method {@link #read}: {@code class Slow implements Read<Slow>}. A {@code &[u8]} is one in Rust and grows
shorter as it is read; a Java slice does not change, so {@code new Cursor<>(slice)} stands for it.""", "interface Read<S extends Read<S>>", missing=many),
        "Write": made("Write", """Rust's {@code std::io::Write}: what bytes are written to. {@code S} is the type of the writer itself, as with {@link Iterator}.

<p>A class of the program is a writer by its methods {@link #write} and {@link #flush}. A {@code &mut [u8]} is one in Rust and grows shorter as it is
written; a Java slice does not change, so {@code new Cursor<>(slice)} stands for it.""", "interface Write<S extends Write<S>>", missing=gather),
        "BufRead": made("BufRead", "Rust's {@code std::io::BufRead}: a reader with a buffer, from which lines are read.", "interface BufRead<S extends BufRead<S>> extends Read<S>"),
        "Seek": made("Seek", "Rust's {@code std::io::Seek}: a stream with a position that moves.", "interface Seek"),
        "SeekFrom": made("SeekFrom", "Rust's {@code std::io::SeekFrom}: where a stream moves to: a position, or a distance from the end or from where it is.", "final class SeekFrom",
                         "    private final int kind;\n    private final long offset;\n\n    private SeekFrom(int kind, long offset) {\n        this.kind = kind;\n        this.offset = offset;\n    }\n\n"
                         + "".join(f"    /** Not a Rust function. */\n    public boolean is{name}() {{\n        return kind == {kind};\n    }}\n\n" for kind, name in enumerate(("Start", "End", "Current")))
                         + "    /** The number. Not a Rust function. */\n    public long offset() {\n        return offset;\n    }\n\n",
                         """    @Override public boolean equals(Object other) {
        return other instanceof SeekFrom && ((SeekFrom) other).kind == kind && ((SeekFrom) other).offset == offset;
    }

    @Override public int hashCode() {
        return Long.hashCode(offset) * 31 + kind;
    }

""" + debug('kind == 0 ? "Start(" + Long.toUnsignedString(offset) + ")" : (kind == 1 ? "End(" : "Current(") + offset + ")"'),
                         traits=("core::cmp::PartialEq", "core::cmp::Eq", "core::marker::Copy", "core::clone::Clone")),
        "Cursor": made("Cursor", """Rust's {@code std::io::Cursor}: bytes in memory with a position, read and written as a file is. {@code T} is a {@link VecU8}, which grows as it is
written, a {@link SliceMutU8}, which does not, or a {@link SliceU8}, which is only read.""", "final class Cursor<T> implements BufRead<Cursor<T>>, Write<Cursor<T>>, Seek",
                       "    private final T inner;\n    private long pos;\n\n", """    private SliceU8 whole() {
        if (inner instanceof VecU8) return ((VecU8) inner).asSlice();
        if (inner instanceof SliceU8) return (SliceU8) inner;
        if (inner instanceof SliceMutU8) return ((SliceMutU8) inner).shared();
        throw new UnsupportedOperationException("a Cursor over " + inner.getClass().getName() + " has no bytes here");
    }

    private SliceU8 rest() {
        SliceU8 whole = whole();
        int from = Long.compareUnsigned(pos, whole.length) < 0 ? (int) pos : whole.length;
        return new SliceU8(whole.data, whole.offset + from, whole.length - from);
    }

    private Result<Long, IoError> vector(VecU8 bytes, SliceU8 buf) {
        // A position that no Java array has fails as one beyond every vector of Rust does: by a Panic of the growth.
        int at = Streams.size(pos), end = Streams.size(pos + buf.length), length = (int) bytes.len();
        if (end > bytes.capacity()) bytes.reserve(end - length);
        if (at > length) Arrays.fill(bytes.array(), length, at, (byte) 0);
        System.arraycopy(buf.data, buf.offset, bytes.array(), at, buf.length);
        bytes.filled(Math.max(Math.max(at, length), end));
        pos = end;
        return Result.ok((long) buf.length);
    }

    @Override public boolean equals(Object other) {
        return other instanceof Cursor && ((Cursor<?>) other).pos == pos && ((Cursor<?>) other).inner.equals(inner);
    }

    @Override public int hashCode() {
        return inner.hashCode() * 31 + Long.hashCode(pos);
    }

""" + debug('"Cursor { inner: " + inner + ", pos: " + Long.toUnsignedString(pos) + " }"'), traits=(read, buffered, seek, write), missing={"#write_vectored": VECTORED}),
        "BufReader": made("BufReader", """Rust's {@code std::io::BufReader}: reads a file or another reader in large pieces, and gives them in small ones.

<p>It is {@link Seek} if the reader inside is; Rust does not compile a call of these functions otherwise, and Java throws.""",
                          "final class BufReader<T extends Read<T>> implements BufRead<BufReader<T>>, Seek", "    private final T inner;\n    private final byte[] buf;\n    private int pos, filled;\n\n",
                          debug('"BufReader { reader: " + inner + ", buffer: " + (filled - pos) + "/" + buf.length + " }"'), traits=(read, buffered, seek)),
        "BufWriter": made("BufWriter", """Rust's {@code std::io::BufWriter}: gathers small writes and passes them on in large ones.

<p>Rust writes out what is left when the variable ends. The JVM sees no such end: call {@link #flush}, {@link #intoInner} or {@link Mem#drop}, or the last bytes are
lost. Native code that forgets it does not compile. It is {@link Seek} if the writer inside is.""", "final class BufWriter<T extends Write<T>> implements Write<BufWriter<T>>, Seek, Counted",
                          "    private final T inner;\n    private byte[] buf;\n    private int length;\n    private boolean panicked, gone;\n\n", """    private T given() {
        gone = true;
        buf = new byte[0];
        length = 0;
        return inner;
    }

    private void hold(SliceU8 from) {
        System.arraycopy(from.data, from.offset, buf, length, from.length);
        length += from.length;
    }

    /** {@code write_to_buf}: holds as much as there is room for. Not a public function of Rust. */
    long room(SliceU8 from) {
        int count = Math.min(buf.length - length, from.length);
        hold(new SliceU8(from.data, from.offset, count));
        return count;
    }

    /** {@code flush_buf}: passes on what is held, and keeps what the writer does not take. Not a public function of Rust. */
    Result<Tuple0, IoError> flushBuffer() {
        int written = 0;
        try {
            while (written < length) {
                panicked = true;
                var passed = inner.write(new SliceU8(buf, written, length - written));
                panicked = false;
                if (passed.isOk()) {
                    if (passed.unwrap() == 0) return Result.err(IoError.simple(ErrorKind.WriteZero, "failed to write the buffered data"));
                    written += (int) (long) passed.unwrap();
                } else if (!Streams.interrupted(passed)) {
                    return Streams.failed(passed);
                }
            }
            return Result.ok(Tuple0.UNIT);
        } finally {
            if (written > 0) {
                length -= written;
                System.arraycopy(buf, written, buf, 0, length);
            }
        }
    }

    /** {@code BufferedWriterSpec::copy_from}: reads straight into the buffer. Not a public function of Rust. */
    public <R extends Read<R>> Result<Long, IoError> copyFrom(R from) {
        long total = 0;
        while (true) {
            if (buf.length - length >= Streams.BUFFER) {
                var read = from.read(new SliceMutU8(buf, length, buf.length - length));
                if (Streams.interrupted(read)) continue;
                if (read.isErr()) return read;
                if (read.unwrap() == 0) return Result.ok(total);
                total += read.unwrap();
                length += (int) (long) read.unwrap();
            } else {
                var flushed = flushBuffer();
                if (flushed.isErr()) return Streams.failed(flushed);
            }
        }
    }

    /** The end of this writer: what it holds is written, an error is lost as in Rust, and the writer inside ends. */
    @Override public void dropped() {
        if (gone) return;
        gone = true;
        if (!panicked) flushBuffer();
        Counted.drop(inner);
    }

""" + debug('"BufWriter { writer: " + inner + ", buffer: " + length + "/" + buf.length + " }"'), traits=(write, seek, "core::ops::Drop"), missing={"#write_vectored": VECTORED}),
        "LineWriter": made("LineWriter", """Rust's {@code std::io::LineWriter}: gathers what is written until a line ends.

<p>Rust writes out what is left when the variable ends. The JVM sees no such end: call {@link #flush}, {@link #intoInner} or {@link Mem#drop}. Native code that
forgets it does not compile.""", "final class LineWriter<T extends Write<T>> implements Write<LineWriter<T>>, Counted",
                           "    private final BufWriter<T> buffer;\n\n    private LineWriter(BufWriter<T> buffer) {\n        this.buffer = buffer;\n    }\n\n", """    /** The length of the lines that are complete, the last line end included. */
    private static int lines(byte[] bytes, int from, int length) {
        for (int index = from + length - 1; index >= from; index--) if (bytes[index] == '\\n') return index - from + 1;
        return 0;
    }

    /** {@code flush_if_completed_line}. */
    private Result<Tuple0, IoError> completed() {
        SliceU8 held = buffer.buffer();
        return held.length > 0 && held.data[held.length - 1] == '\\n' ? buffer.flushBuffer() : Result.ok(Tuple0.UNIT);
    }

    /** The end of this writer, as of {@link BufWriter}. */
    @Override public void dropped() {
        buffer.dropped();
    }

""" + debug('"LineWriter { writer: " + buffer.getRef() + ", buffer: " + buffer.buffer().length + "/" + buffer.capacity() + ", .. }"'), traits=(write,), missing={"#write_vectored": VECTORED, **FORMATTED}),
        "IoChain": made("IoChain", "Rust's {@code std::io::Chain}, which {@link Read#chain} makes: one reader after another. It is {@link BufRead} if both are.",
                        "final class IoChain<T extends Read<T>, U extends Read<U>> implements BufRead<IoChain<T, U>>",
                        "    private final T first;\n    private final U second;\n    private boolean doneFirst;\n\n    IoChain(T first, U second) {\n        this.first = first;\n        this.second = second;\n    }\n\n",
                        """    /** A reader where Rust has a function only if it is BufRead. */
    static BufRead<?> buffered(Object reader) {
        if (reader instanceof BufRead) return (BufRead<?>) reader;
        throw new UnsupportedOperationException(reader.getClass().getName() + " is not BufRead: Rust does not compile this call");
    }

""" + debug('"Chain { first: " + first + ", second: " + second + ", done_first: " + doneFirst + " }"'), traits=(read, buffered)),
        "IoTake": made("IoTake", "Rust's {@code std::io::Take}, which {@link Read#take} makes: a reader that ends after a number of bytes. It is {@link BufRead} and {@link Seek} if the reader inside is.",
                       "final class IoTake<T extends Read<T>> implements BufRead<IoTake<T>>, Seek",
                       "    private final T inner;\n    private long len, limit;\n\n    IoTake(T inner, long limit) {\n        this.inner = inner;\n        len = limit;\n        this.limit = limit;\n    }\n\n",
                       debug('"Take { inner: " + inner + ", len: " + Long.toUnsignedString(len) + ", limit: " + Long.toUnsignedString(limit) + " }"'), traits=(read, buffered, seek)),
        **{java: made(java, about, f"final class {java}<T extends {bound}<T>> implements Iterator<Result<{kind}, IoError>, {java}<T>>", fields, debug(text),
                      traits=("core::iter::Iterator",), adapted="Java has no associated type: the item type is the first type argument of Iterator")
           for java, bound, kind, about, fields, text in (
               ("IoBytes", "Read", "Byte", "Rust's {@code std::io::Bytes}, which {@link Read#bytes} makes: the bytes one by one, each read by a call of its own.",
                "    private final T inner;\n\n    IoBytes(T inner) {\n        this.inner = inner;\n    }\n\n", '"Bytes { inner: " + inner + " }"'),
               ("IoSplit", "BufRead", "VecU8", "Rust's {@code std::io::Split}, which {@link BufRead#split} makes: the parts between a byte, without it.",
                "    private final T inner;\n    private final byte delim;\n\n    IoSplit(T inner, byte delim) {\n        this.inner = inner;\n        this.delim = delim;\n    }\n\n",
                '"Split { buf: " + inner + ", delim: " + (delim & 0xff) + " }"'),
               ("IoLines", "BufRead", "RustString", "Rust's {@code std::io::Lines}, which {@link BufRead#lines} makes: the lines, without their ends.",
                "    private final T inner;\n\n    IoLines(T inner) {\n        this.inner = inner;\n    }\n\n", '"Lines { buf: " + inner + " }"'))},
        "IoEmpty": made("IoEmpty", "Rust's {@code std::io::Empty}, which {@link Io#empty} makes: nothing to read, and what is written is lost.",
                        "final class IoEmpty implements BufRead<IoEmpty>, Write<IoEmpty>, Seek", "    IoEmpty() {}\n\n", debug('"Empty"'), traits=(read, buffered, seek, write)),
        "IoSink": made("IoSink", "Rust's {@code std::io::Sink}, which {@link Io#sink} makes: what is written is lost.", "final class IoSink implements Write<IoSink>", "    IoSink() {}\n\n", debug('"Sink"'), traits=(write,)),
        "IoRepeat": made("IoRepeat", "Rust's {@code std::io::Repeat}, which {@link Io#repeat} makes: one byte without end.", "final class IoRepeat implements Read<IoRepeat>",
                         "    private final byte value;\n\n    IoRepeat(byte value) {\n        this.value = value;\n    }\n\n", debug('"Repeat { .. }"'), traits=(read,)),
        "IntoInnerError": made("IntoInnerError", "Rust's {@code std::io::IntoInnerError}: the writer that could not be emptied, and why.", "final class IntoInnerError<W>",
                               "    private final W writer;\n    private final IoError error;\n\n    IntoInnerError(W writer, IoError error) {\n        this.writer = writer;\n        this.error = error;\n    }\n\n",
                               "    /** As Rust's {@code Display} prints it. */\n    @Override public String toString() {\n        return error.toString();\n    }\n", traits=("core::fmt::Display",)),
        "WriterPanicked": made("WriterPanicked", "Rust's {@code std::io::WriterPanicked}: what a {@link BufWriter} held when its writer panicked; some of it may have been written.", "final class WriterPanicked",
                               "    private final VecU8 buf;\n\n    WriterPanicked(VecU8 buf) {\n        this.buf = buf;\n    }\n\n",
                               "    /** As Rust's {@code Display} prints it. */\n    @Override public String toString() {\n        return \"BufWriter inner writer panicked, what data remains unwritten is not known\";\n    }\n",
                               traits=("core::fmt::Display",)),
        **{java: made(java, f"Rust's {{@code std::io::{java}}}: the end of a pipe that {verb}. {{@link Io#pipe}} makes both.\n\n<p>{PIPE}. Rust closes an end with its variable;\nhere {{@link Mem#drop}} does: {fate}.\nNative code has no form of it, as a forgotten end would let a read wait for ever.",
                      f"final class {java} implements {bound}<{java}>, Counted", f"    private PipeBuffer bytes;\n\n    {java}(PipeBuffer bytes) {{\n        this.bytes = bytes;\n    }}\n\n", f"""    private PipeBuffer open() {{
        if (bytes == null) throw new Panic("this {java} was dropped");
        return bytes;
    }}

    /** The end of this end of the pipe. */
    @Override public void dropped() {{
        open().dropped({reader});
        bytes = null;
    }}
""", traits=(trait,)) for java, verb, bound, trait, reader, fate in (
               ("PipeReader", "reads", "Read", read, "true", "a write into a pipe that nobody reads is an error"),
               ("PipeWriter", "writes", "Write", write, "false", "a read ends when every writer is gone"))},
        "Stdin": made("Stdin", "Rust's {@code std::io::Stdin}, which {@link Io#stdin} gives: the input of the process, {@code System.in}, with one buffer for the whole program.\n\n<p>Native code has no form of it: the input belongs to the JVM, and a second buffer would take bytes that the first one misses.",
                      "final class Stdin implements Read<Stdin>", "    Stdin() {}\n\n", traits=(read,)),
        "StdinLock": made("StdinLock", "Rust's {@code std::io::StdinLock}, which {@link Stdin#lock} gives: the input of the process with its buffer.", "final class StdinLock implements BufRead<StdinLock>", """    static final StdinLock ONLY = new StdinLock();

    private final BufReader<Input> input = new BufReader<>(new Input());

    private StdinLock() {}

    /** System.in as it is at each read. */
    private static final class Input implements Read<Input> {
        @Override public Result<Long, IoError> read(SliceMutU8 buf) {
            try {
                return Result.ok((long) Math.max(System.in.read(buf.data, buf.offset, buf.length), 0));
            } catch (java.io.IOException failed) {
                return Result.err(IoError.other(failed));
            }
        }
    }

""", traits=(read, buffered)),
        **{name: made(name, f"Rust's {{@code std::io::{name}}}, which {link} gives: {what}, {{@code System.{stream}}}.\n\n<p>Java's stream keeps its errors to itself, so no write fails here. Native code has no form of it: the stream belongs to the JVM,\nand two buffers would mix up what they write.",
                      f"final class {name} implements Write<{name}>", f"    {name}() {{}}\n\n", traits=(write,), missing=FORMATTED if not name.endswith("Lock") else None)
           for java, what, stream in (("Stdout", "the output of the process", "out"), ("Stderr", "the error output of the process", "err"))
           for name, link in ((java, f"{{@link Io#{java.lower()}}}"), (f"{java}Lock", f"{{@link {java}#lock}}"))},
    }
    body = f"""
/** The functions of Rust's module {{@code std::io}}. */
public final class Io {{
    private Io() {{}}

{MODULE.body("Io")}
}}
"""
    found["Io"] = HEAD + imports(body) + body
    return found


# ---- native forms ------------------------------------------------------------------------------------------

LATER = "<assigned before use>"
NATIVE_TYPES = tuple((f"dev.rjc.rust.{java}", (rust, initial, access)) for java, rust, initial, access in (
    ("SeekFrom", "std::io::SeekFrom", "std::io::SeekFrom::Start(0)", "copy"), ("Cursor", "std::io::Cursor<{0}>", LATER, "owned"), ("BufReader", "std::io::BufReader<{0}>", LATER, "owned"),
    ("BufWriter", "std::io::BufWriter<{0}>", LATER, "owned"), ("LineWriter", "std::io::LineWriter<{0}>", LATER, "owned"), ("IoChain", "std::io::Chain<{0}, {1}>", LATER, "owned"),
    ("IoTake", "std::io::Take<{0}>", LATER, "owned"), ("IoBytes", "std::io::Bytes<{0}>", LATER, "owned"), ("IoLines", "std::io::Lines<{0}>", LATER, "owned"),
    ("IoSplit", "std::io::Split<{0}>", LATER, "owned"), ("IoEmpty", "std::io::Empty", "std::io::empty()", "owned"), ("IoSink", "std::io::Sink", "std::io::sink()", "owned"),
    ("IoRepeat", "std::io::Repeat", LATER, "owned"), ("IntoInnerError", "std::io::IntoInnerError<{0}>", LATER, "owned"), ("WriterPanicked", "std::io::WriterPanicked", LATER, "owned")))
# An item of IoBytes is a Java byte; the items of IoLines and IoSplit are themselves.
ITEM_IMPLS = """impl RjcItem for Result<u8, std::io::Error> { type Java = Result<i8, std::io::Error>; #[inline] fn java(self) -> Self::Java { self.map(|byte| byte as i8) } }
impl RjcItem for Result<Vec<u8>, std::io::Error> { type Java = Self; #[inline] fn java(self) -> Self { self } }
impl RjcItem for Result<String, std::io::Error> { type Java = Self; #[inline] fn java(self) -> Self { self } }
"""


# ---- tests ---------------------------------------------------------------------------------------------------

from generate_stream_cases import HELPERS, RUST_PRELUDE, cases      # noqa: E402  the table alone, as it is long

TABLE = generate_cases.Table(TEST, VECTORS, cases(), "Runs the streams of std::io (tools/generators/generate_stream.py).", rust_prelude=RUST_PRELUDE, java_helpers=HELPERS, system="Windows")


class Generated:
    """What tools/generate_families.py needs."""

    def __init__(self, items):
        everything = IO.members + MODULE.members
        generate_cases.check_usable(items, [member for member in everything if not member.ids[0].startswith("std::io::SeekFrom::")])
        texts = classes(items)
        self.vectors = VECTORS
        self.files = {TEST: TABLE.test_class(), **{JAVA / f"{name}.java": text for name, text in texts.items()}}
        self.rust_types = {**{java: IO.rust(java) for java in IO.types}, "Io": "std::io::Io"}
        self.count = self.rules = len(everything)
        self.classes = len(texts)
        self.rows, self.types = IO.rows + MODULE.rows, NATIVE_TYPES

    def rust_program(self):
        return TABLE.rust_programs()
