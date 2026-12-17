"""The test cases of the streams of std::io. tools/generators/generate_stream.py uses them.

A Script is a reader and a writer that a case describes by a text, the same in both languages: "abc" gives these bytes, `!` is
an interruption, `?` an error, `.` an end (a read of nothing), and a number in a writer's script is how many bytes it takes.
It writes down the size of every buffer that it is given, which shows how the functions of Rust read and write.
"""

from generate_cases import Case

RUST_PRELUDE = r"""use std::io::{self, BufRead, BufReader, BufWriter, Cursor, ErrorKind, LineWriter, Read, Seek, SeekFrom, Write};
use std::collections::VecDeque;

struct Script { steps: VecDeque<String>, log: String, got: Vec<u8> }

fn script(text: &str) -> Script {
    Script { steps: text.split(',').filter(|s| !s.is_empty()).map(String::from).collect(), log: String::new(), got: Vec::new() }
}

impl Script {
    fn refused(&self, step: &str) -> Option<io::Error> {
        match step {
            "!" => Some(ErrorKind::Interrupted.into()),
            "?" => Some(io::Error::new(ErrorKind::Other, "refused")),
            "#" => panic!("script"),
            _ => None,
        }
    }
    fn seen(&self) -> String { format!("{}| {}", self.log, q(&String::from_utf8_lossy(&self.got))) }
}

impl Read for Script {
    fn read(&mut self, buf: &mut [u8]) -> io::Result<usize> {
        self.log += &format!("{} ", buf.len());
        let Some(step) = self.steps.pop_front() else { return Ok(0) };
        if let Some(error) = self.refused(&step) { return Err(error); }
        if step == "." { return Ok(0); }
        let bytes = step.as_bytes();
        let count = bytes.len().min(buf.len());
        buf[..count].copy_from_slice(&bytes[..count]);
        if count < bytes.len() { self.steps.push_front(String::from_utf8(bytes[count..].to_vec()).unwrap()); }
        Ok(count)
    }
}

impl Write for Script {
    fn write(&mut self, buf: &[u8]) -> io::Result<usize> {
        self.log += &format!("{} ", buf.len());
        let count = match self.steps.pop_front() {
            Some(step) => match self.refused(&step) { Some(error) => return Err(error), None => step.parse::<usize>().unwrap().min(buf.len()) },
            None => buf.len(),
        };
        self.got.extend_from_slice(&buf[..count]);
        Ok(count)
    }
    fn flush(&mut self) -> io::Result<()> { self.log += "f "; Ok(()) }
}

fn e<T: std::fmt::Debug>(result: io::Result<T>) -> String {
    match result { Ok(value) => format!("{value:?}"), Err(error) => format!("<{:?} {error}>", error.kind()) }
}

/// A text on one line.
fn q(text: &str) -> String { text.replace('\n', "/").replace('\r', "~") }

fn bytes(text: &str) -> Vec<u8> { text.as_bytes().to_vec() }

/// The same steps on a Cursor, whatever it is over.
fn walk<T: AsRef<[u8]>>(mut c: Cursor<T>) -> String {
    let mut out = String::new();
    let mut two = [0u8; 2];
    for to in [SeekFrom::Start(1), SeekFrom::End(-2), SeekFrom::Current(1), SeekFrom::Current(5), SeekFrom::Current(-50), SeekFrom::End(i64::MIN), SeekFrom::Start(u64::MAX), SeekFrom::Current(1), SeekFrom::Start(0)] {
        out += &e(c.seek(to));
        out += &format!(" {} {} {:?} ", e(c.read(&mut two)), c.position(), two);
    }
    let mut text = String::from("x");
    out += &format!("{} {} {} ", e(c.read_line(&mut text)), q(&text), c.position());
    let mut rest = Vec::new();
    out += &format!("{} {rest:?} {} ", e(c.read_to_end(&mut rest)), c.position());
    c.set_position(1);
    out += &format!("{} {:?} {} ", e(c.read_exact(&mut [0u8; 3])), e(c.fill_buf().map(|b| b.len())), c.position());
    c.set_position(0);
    out += &format!("{} {} ", e(c.read_exact(&mut [0u8; 300])), c.position());
    c.rewind().unwrap();
    out += &format!("{} {} {}", e(c.read_to_string(&mut text)), text.len(), e(c.stream_position()));
    out
}

"""

HELPERS = r"""
    /** The reader and writer that a case describes. */
    static final class Script implements Read<Script>, Write<Script> {
        final java.util.ArrayDeque<String> steps = new java.util.ArrayDeque<>();
        final StringBuilder log = new StringBuilder();
        final VecU8 got = new VecU8();

        private Result<Long, IoError> refused(String step) {
            if (step.equals("!")) return Result.err(IoError.from(ErrorKind.Interrupted));
            if (step.equals("?")) return Result.err(new IoError(ErrorKind.Other, "refused"));
            if (step.equals("#")) throw new Panic("script");
            return null;
        }

        @Override public Result<Long, IoError> read(SliceMutU8 buf) {
            log.append(buf.len()).append(' ');
            String step = steps.poll();
            if (step == null) return Result.ok(0L);
            if (refused(step) != null) return refused(step);
            if (step.equals(".")) return Result.ok(0L);
            byte[] bytes = step.getBytes(StandardCharsets.ISO_8859_1);
            int count = Math.min(bytes.length, buf.length);
            System.arraycopy(bytes, 0, buf.data, buf.offset, count);
            if (count < bytes.length) steps.addFirst(step.substring(count));
            return Result.ok((long) count);
        }

        @Override public Result<Long, IoError> write(SliceU8 buf) {
            log.append(buf.len()).append(' ');
            String step = steps.poll();
            if (step != null && refused(step) != null) return refused(step);
            int count = step == null ? buf.length : Math.min(Integer.parseInt(step), buf.length);
            got.extendFromSlice(new SliceU8(buf.data, buf.offset, count));
            return Result.ok((long) count);
        }

        @Override public Result<Tuple0, IoError> flush() {
            log.append("f ");
            return Result.ok(Tuple0.UNIT);
        }

        @Override public Script self() {
            return this;
        }

        @Override public Script byRef() {
            return this;
        }

        String seen() {
            return log + "| " + q(Str.fromUtf8(got.asSlice()).unwrap());
        }
    }

    private static Script script(String text) {
        var made = new Script();
        for (String step : text.split(",")) if (!step.isEmpty()) made.steps.add(step);
        return made;
    }

    /** A text on one line. */
    private static String q(String text) {
        return text.replace('\n', '/').replace('\r', '~');
    }

    private static String q(RustString text) {
        return q(text.asStr());
    }

    private static String e(Result<?, IoError> result) {
        if (result.isOk() && result.unwrap() instanceof RustString) return '"' + ((RustString) result.unwrap()).asStr().replace("\n", "\\n").replace("\r", "\\r") + '"';
        if (result.isOk() && result.unwrap() instanceof Byte) return String.valueOf((Byte) result.unwrap() & 0xff);
        return result.isOk() ? result.unwrap() == Tuple0.UNIT ? "()" : d(result.unwrap()) : "<" + result.unwrapErr().kind().name() + " " + result.unwrapErr() + ">";
    }

    private static VecU8 bytes(String text) {
        return Str.asBytes(text).toVec();
    }

    private static SliceU8 lent(String text) {
        return Str.asBytes(text);
    }

    private static SliceMutU8 room(int size) {
        return SliceMutU8.of(new byte[size]);
    }

    private static String dropped(Object value) {
        dev.rjc.rust.Mem.drop(value);
        return "";
    }

    private static <T> String walk(Cursor<T> c) {
        var out = new StringBuilder();
        var two = room(2);
        for (var to : new SeekFrom[] {SeekFrom.start(1), SeekFrom.end(-2), SeekFrom.current(1), SeekFrom.current(5), SeekFrom.current(-50), SeekFrom.end(Long.MIN_VALUE), SeekFrom.start(-1), SeekFrom.current(1), SeekFrom.start(0)}) {
            out.append(u(c.seek(to)));
            out.append(" ").append(e(c.read(two))).append(" ").append(Long.toUnsignedString(c.position())).append(" ").append(two).append(" ");
        }
        var text = Str.toOwned("x");
        out.append(e(c.readLine(text))).append(" ").append(q(text)).append(" ").append(c.position()).append(" ");
        var rest = new VecU8();
        out.append(e(c.readToEnd(rest))).append(" ").append(rest).append(" ").append(c.position()).append(" ");
        c.setPosition(1);
        out.append(e(c.readExact(room(3)))).append(" \"").append(e(c.fillBuf().map(b -> b.len()))).append("\" ").append(c.position()).append(" ");
        c.setPosition(0);
        out.append(e(c.readExact(room(300)))).append(" ").append(c.position()).append(" ");
        c.rewind().unwrap();
        return out.append(e(c.readToString(text))).append(" ").append(text.len()).append(" ").append(e(c.streamPosition())).toString();
    }

    private static String u(Result<Long, IoError> result) {
        return result.isOk() ? Long.toUnsignedString(result.unwrap()) : e(result);
    }
"""

READ, WRITE, BUFREAD, SEEK = ("std::io::Read::", "std::io::Write::", "std::io::BufRead::", "std::io::Seek::")
TEXTS = ("abc,de", "", "!,ab,!,c", "ab,?,c", "a,.,b", "hello world this is longer than thirty two bytes of text,and more", "x" * 70, "a" * 31 + "," + "b" * 33 + ",c", "\\n,a\\nb,\\r\\n,end", "#")
WRITES = ("", "2,1", "!,3,!", "1,?", "0", "#")


def cases():
    found = []

    def add(item, label, rust, java):
        found.append(Case(item, label, rust, java))

    for index, text in enumerate(TEXTS):
        for start, room in (("", 0), ("xy", 0), ("", 40), ("xy", 100), ("", 9000)):
            add(READ + "read_to_end", f"{index} {start} {room}",
                f'let mut r = script("{text}"); let mut v = Vec::with_capacity({room}); v.extend_from_slice(b"{start}"); format!("{{}} {{v:?}} {{}} {{}}", e(r.read_to_end(&mut v)), v.capacity(), r.log)',
                f'var r = script("{text}"); var v = VecU8.withCapacity({room}); v.extendFromSlice(lent("{start}")); return e(r.readToEnd(v)) + " " + v + " " + v.capacity() + " " + r.log;')
            add(READ + "read_to_string", f"{index} {start} {room}",
                f'let mut r = script("{text}"); let mut v = String::with_capacity({room}); v.push_str("{start}"); format!("{{}} {{}} {{}} {{}}", e(r.read_to_string(&mut v)), q(&v), v.capacity(), r.log)',
                f'var r = script("{text}"); var v = RustString.withCapacity({room}); v.pushStr("{start}"); return e(r.readToString(v)) + " " + q(v) + " " + v.capacity() + " " + r.log;')
        add(READ + "read_exact", f"{index}", f'let mut r = script("{text}"); let mut b = [0u8; 4]; format!("{{}} {{b:?}} {{}}", e(r.read_exact(&mut b)), r.log)',
            f'var r = script("{text}"); var b = room(4); return e(r.readExact(b)) + " " + b + " " + r.log;')
        add(READ + "bytes", f"{index}", f'script("{text}").bytes().take(5).map(e).collect::<Vec<_>>().join(" ")',
            f'var out = new StringBuilder(); var it = script("{text}").bytes(); for (int i = 0; i < 5; i++) {{ var n = it.next(); if (n.isNone()) break; out.append(i == 0 ? "" : " ").append(e(n.unwrap())); }} return out.toString();')
        add(READ + "take", f"{index}", f'let mut t = script("{text}").take(4); let mut v = Vec::new(); let a = e(t.read_to_end(&mut v)); t.set_limit(2); let b = e(t.read(&mut [0u8; 9])); format!("{{a}} {{v:?}} {{b}} {{}} {{}}", t.limit(), t.into_inner().log)',
            f'var t = script("{text}").take(4); var v = new VecU8(); var a = e(t.readToEnd(v)); t.setLimit(2); var b = e(t.read(room(9))); return a + " " + v + " " + b + " " + t.limit() + " " + t.intoInner().log;')
        for size in (1, 3, 16, 8192):
            make, jmake = f'BufReader::with_capacity({size}, script("{text}"))', f'new BufReader<>({size}, script("{text}"))'
            add("std::io::BufReader::with_capacity", f"lines {index} {size}",
                f'let mut r = {make}; let mut out = String::new(); for l in r.by_ref().lines().take(6) {{ out += &e(l); out += " "; }} format!("{{out}}{{}} {{:?}}", r.get_ref().log, r.buffer())',
                f'var r = {jmake}; String out = ""; var it = r.lines(); for (int i = 0; i < 6; i++) {{ var l = it.next(); if (l.isNone()) break; out += e(l.unwrap()) + " "; }} return out + r.getRef().log + " " + r.buffer();')
            add("std::io::BufReader::buffer", f"{index} {size}",
                f'let mut r = {make}; let mut b = [0u8; 2]; let mut out = e(r.read(&mut b)); out += &format!("{{:?}} ", r.buffer()); out += &e(r.read_exact(&mut b)); out += &format!(" {{}}", r.buffer().len()); let mut v = bytes("_"); out += &e(r.read_to_end(&mut v)); '
                f'let mut s = String::from("+"); out += &e(r.read_to_string(&mut s)); format!("{{out}} {{v:?}} {{}} {{}} {{}} {{}}", q(&s), r.capacity(), v.capacity(), r.into_inner().log)',
                f'var r = {jmake}; var b = room(2); String out = e(r.read(b)); out += r.buffer() + " " + e(r.readExact(b)) + " " + r.buffer().len(); var v = bytes("_"); out += e(r.readToEnd(v)); '
                f'var s = Str.toOwned("+"); out += e(r.readToString(s)); return out + " " + v + " " + q(s) + " " + r.capacity() + " " + v.capacity() + " " + r.intoInner().log;')
        add(BUFREAD + "read_until", f"{index}", f'let mut r = BufReader::with_capacity(4, script("{text}")); let mut v = bytes("-"); let a = e(r.read_until(b\'e\', &mut v)); let b = e(r.skip_until(b\'l\')); let mut s = String::from("-"); let c = e(r.read_line(&mut s)); '
            'format!("{a} {b} {c} {v:?} {} {} {}", q(&s), s.capacity(), r.get_ref().log)',
            f'var r = new BufReader<>(4, script("{text}")); var v = bytes("-"); var a = e(r.readUntil((byte) \'e\', v)); var b = e(r.skipUntil((byte) \'l\')); var s = Str.toOwned("-"); var c = e(r.readLine(s)); '
            'return a + " " + b + " " + c + " " + v + " " + q(s) + " " + s.capacity() + " " + r.getRef().log;')
        add(BUFREAD + "split", f"{index}", f'BufReader::new(script("{text}")).split(b\'e\').take(5).map(e).collect::<Vec<_>>().join(" ")',
            f'var out = new StringBuilder(); var it = new BufReader<>(script("{text}")).split((byte) \'e\'); for (int i = 0; i < 5; i++) {{ var n = it.next(); if (n.isNone()) break; out.append(i == 0 ? "" : " ").append(e(n.unwrap())); }} return out.toString();')
        add(READ + "chain", f"{index}", f'let mut c = script("{text}").chain(script("{text}")); let mut v = Vec::new(); let a = e(c.read(&mut [])); let b = e(c.read(&mut [0u8; 2])); let d = e(c.read_to_end(&mut v)); let f = e(c.read_to_end(&mut v)); let (x, y) = c.into_inner(); '
            'format!("{a} {b} {d} {f} {v:?} {} {}", x.log, y.log)',
            f'var c = script("{text}").chain(script("{text}")); var v = new VecU8(); var a = e(c.read(room(0))); var b = e(c.read(room(2))); var d = e(c.readToEnd(v)); var f = e(c.readToEnd(v)); var both = c.intoInner(); '
            'return a + " " + b + " " + d + " " + f + " " + v + " " + both._0().log + " " + both._1().log;')
        for second, sink in enumerate(WRITES):
            add("std::io::copy", f"{index} {second}", f'let mut r = script("{text}"); let mut w = script("{sink}"); format!("{{}} {{}} {{}}", e(io::copy(&mut r, &mut w)), r.log, w.seen())',
                f'var r = script("{text}"); var w = script("{sink}"); return e(Io.copy(r, w)) + " " + r.log + " " + w.seen();')
        for size, other in ((8192, 100), (9000, 8192), (100, 8192), (8192, 9000)):
            add("std::io::copy", f"{index} buffers {size} {other}", f'let mut r = BufReader::with_capacity({size}, script("{text}")); let mut w = BufWriter::with_capacity({other}, script("2")); '
                'let a = e(io::copy(&mut r, &mut w)); format!("{a} {} {} {}", r.get_ref().log, w.buffer().len(), w.get_ref().seen())',
                f'var r = new BufReader<>({size}, script("{text}")); var w = new BufWriter<>({other}, script("2")); var a = e(Io.copy(r, w)); return a + " " + r.getRef().log + " " + w.buffer().len() + " " + w.getRef().seen();')
        add("std::io::copy", f"{index} into a Vec", f'let mut r = script("{text}"); let mut v = bytes("ab"); format!("{{}} {{}} {{}} {{}}", e(io::copy(&mut r, &mut v)), r.log, v.len(), v.capacity())',
            f'var r = script("{text}"); var v = bytes("ab"); return e(Io.copy(r, v)) + " " + r.log + " " + v.len() + " " + v.capacity();')
        add("std::io::read_to_string", f"{index}", f'e(io::read_to_string(script("{text}")))', f'var s = Io.readToString(script("{text}")); return e(s);')

    for second, sink in enumerate(WRITES):
        add(WRITE + "write_all", f"{second}", f'let mut w = script("{sink}"); format!("{{}} {{}}", e(w.write_all(b"abcde")), w.seen())', f'var w = script("{sink}"); return e(w.writeAll(lent("abcde"))) + " " + w.seen();')
        for size in (0, 3, 5, 100):
            for number, parts in enumerate((("ab", "c", "d", "efgh", "i"), ("abcdef", "g"), ("ab\\n", "c", "d\\ne", "\\n", "long line\\nand the rest"), ("\\na", "bc\\n", ""))):
                rust = " ".join(f'out += &e(w.{"write" if step % 2 else "write_all"}(b"{part}")); out += &format!("{{}} ", SHOWN);' for step, part in enumerate(parts))
                java = " ".join(f'out += e(w.{"write" if step % 2 else "writeAll"}(lent("{part}"))); out += SHOWN + " ";' for step, part in enumerate(parts))
                for kind in ("BufWriter", "LineWriter"):
                    shown = ("w.buffer().len()", "w.buffer().len()") if kind == "BufWriter" else ("w.get_ref().log", "w.getRef().log")
                    make, jmake = f'let mut w = {kind}::with_capacity({size}, script("{sink}")); let mut out = String::new(); ', f'var w = new {kind}<>({size}, script("{sink}")); String out = ""; '
                    add(f"std::io::{kind}::with_capacity", f"{second} {size} {number}",
                        make + rust.replace("SHOWN", shown[0]) + f' match w.into_inner() {{ Ok(s) => out += &s.seen(), Err(x) => {{ out += &format!("{{x}} {{}}", x.error().kind() == ErrorKind::WriteZero); let (_, w) = x.into_parts(); out += &w.get_ref().seen(); }} }} out',
                        jmake + java.replace("SHOWN", shown[1]) + ' var x = w.intoInner(); if (x.isOk()) return out + x.unwrap().seen(); var y = x.unwrapErr(); return out + y + " " + (y.error().kind() == ErrorKind.WriteZero) + y.intoParts()._1().getRef().seen();')
    add("std::io::BufWriter::into_parts", "panicked", 'let mut w = BufWriter::with_capacity(4, script("#")); w.write_all(b"abc").unwrap(); let p = catch_unwind(AssertUnwindSafe(|| w.flush())).is_err(); let (s, b) = w.into_parts(); let b = b.unwrap_err(); '
        'let n = b.to_string(); format!("{p} {} {n} {:?}", s.seen(), b.into_inner())',
        'var w = new BufWriter<>(4, script("#")); w.writeAll(lent("abc")).unwrap(); boolean p = false; try { w.flush(); } catch (Panic panic) { p = true; } var parts = w.intoParts(); var b = parts._1().unwrapErr(); '
        'return p + " " + parts._0().seen() + " " + b + " " + b.intoInner();')
    add("std::io::BufWriter::into_parts", "held", 'let mut w = BufWriter::new(Vec::new()); w.write_all(b"abc").unwrap(); let c = w.capacity(); let (v, b) = w.into_parts(); let b = b.unwrap(); format!("{c} {v:?} {b:?} {}", b.capacity())',
        'var w = new BufWriter<>(new VecU8()); w.writeAll(lent("abc")).unwrap(); long c = w.capacity(); var parts = w.intoParts(); var b = parts._1().unwrap(); return c + " " + parts._0() + " " + b + " " + b.capacity();')
    for kind in ("BufWriter", "LineWriter"):
        add("core::ops::Drop::drop", f"{kind}", f'let mut s = script("2"); let mut w = {kind}::new(&mut s); w.write_all(b"ab\\ncde").unwrap(); drop(w); s.seen()',
            f'var s = script("2"); var w = new {kind}<>(s); w.writeAll(lent("ab\\ncde")).unwrap(); return dropped(w) + s.seen();')
    add("std::io::LineWriter::new", "lines", 'let mut w = LineWriter::new(Vec::new()); w.write_all(b"a").unwrap(); let x = w.get_ref().len(); w.write_all(b"b\\nc").unwrap(); w.get_mut().push(1); format!("{x} {:?} {:?}", w.get_ref().clone(), w.into_inner().unwrap())',
        'var w = new LineWriter<>(new VecU8()); w.writeAll(lent("a")).unwrap(); long x = w.getRef().len(); w.writeAll(lent("b\\nc")).unwrap(); w.getMut().push((byte) 1); return x + " " + w.getRef().clone() + " " + w.intoInner().unwrap();')

    for index, text in enumerate(("ab\\ncd\\u{e9}f", "", "a", "x" * 400)):
        java_text = text.replace("\\u{e9}", "\\u00e9")
        add(SEEK + "seek", f"a Cursor over a Vec {index}", f'walk(Cursor::new(bytes("{text}")))', f'return walk(new Cursor<>(bytes("{java_text}")));')
        add(SEEK + "seek", f"a Cursor over a slice {index}", f'walk(Cursor::new("{text}".as_bytes()))', f'return walk(new Cursor<>(lent("{java_text}")));')
    add("std::io::Cursor::new", "not UTF-8", 'let mut c = Cursor::new(vec![97u8, 255, 98]); let mut s = String::from("s"); format!("{} {} {} {s} {}", e(c.read_line(&mut s)), e(c.seek(SeekFrom::Start(0))), e(c.read_to_string(&mut s)), c.position())',
        'var c = new Cursor<>(SliceU8.of((byte) 97, (byte) 255, (byte) 98)); var s = Str.toOwned("s"); return e(c.readLine(s)) + " " + e(c.seek(SeekFrom.start(0))) + " " + e(c.readToString(s)) + " " + s.asStr() + " " + c.position();')
    for at in (0, 2, 5, 9):
        for room in (0, 20):
            add("std::io::Cursor::set_position", f"writes into a Vec at {at} {room}", f'let mut v = Vec::with_capacity({room}); v.extend_from_slice(b"hello"); let mut c = Cursor::new(v); c.set_position({at}); let a = e(c.write(b"AB")); let b = e(c.write_all(b"cd")); '
                'let g = format!("{a} {b} {} {:?} {}", c.position(), c.get_ref().clone(), e(c.flush())); format!("{g} {}", c.into_inner().capacity())',
                f'var v = VecU8.withCapacity({room}); v.extendFromSlice(lent("hello")); var c = new Cursor<>(v); c.setPosition({at}); var a = e(c.write(lent("AB"))); var b = e(c.writeAll(lent("cd"))); '
                'return a + " " + b + " " + c.position() + " " + c.getRef() + " " + e(c.flush()) + " " + c.intoInner().capacity();')
        add("std::io::Cursor::set_position", f"writes into a slice at {at}", f'let mut v = bytes("hello"); let mut c = Cursor::new(&mut v[..]); c.set_position({at}); let a = e(c.write(b"AB")); let b = e(c.write_all(b"cde")); let p = c.position(); format!("{{a}} {{b}} {{p}} {{v:?}}")',
            f'var v = bytes("hello"); var c = new Cursor<>(v.asMutSlice()); c.setPosition({at}); var a = e(c.write(lent("AB"))); var b = e(c.writeAll(lent("cde"))); return a + " " + b + " " + c.position() + " " + v;')
    add("core::clone::Clone::clone", "Cursor", 'let mut c = Cursor::new(bytes("abc")); c.set_position(1); let mut d = c.clone(); d.write_all(b"x").unwrap(); format!("{c:?} {d:?} {}", c == d)',
        'var c = new Cursor<>(bytes("abc")); c.setPosition(1); var d = c.clone(); d.writeAll(lent("x")).unwrap(); return c + " " + d + " " + c.equals(d);')

    for index, steps in enumerate(("r3 c2 c-3 c9 p s0 e-1 c-99", "r1 q1 q-1 q5 p q-99 q99 p", "r2 m p r2 p", "s50 r2 p q-49 r2 p")):
        rust, java = "", ""
        for step in steps.split():
            kind, number = step[0], step[1:]
            call = {"r": (f"r.read(&mut b[..{number or 0}])", f"r.read(new SliceMutU8(b.data, 0, {number or 0}))"), "c": (f"r.seek(SeekFrom::Current({number}))", f"r.seek(SeekFrom.current({number}))"),
                    "s": (f"r.seek(SeekFrom::Start({number}))", f"r.seek(SeekFrom.start({number}))"), "e": (f"r.seek(SeekFrom::End({number}))", f"r.seek(SeekFrom.end({number}))"),
                    "q": (f"r.seek_relative({number})", f"r.seekRelative({number})"), "p": ("r.stream_position()", "r.streamPosition()"), "m": ("r.seek(SeekFrom::Current(i64::MIN))", "r.seek(SeekFrom.current(Long.MIN_VALUE))")}[kind]
            rust += f'out += &format!("{{}} {{:?}} {{}}, ", e({call[0]}), HELD, r.get_ref().position()); '
            java += f'out += e({call[1]}) + " " + HELD + " " + r.getRef().position() + ", "; '
        for size in (4, 100):
            add("std::io::BufReader::seek_relative", f"{index} {size}", f'let mut r = BufReader::with_capacity({size}, Cursor::new(bytes("0123456789"))); let mut b = [0u8; 9]; let mut out = String::new(); ' + rust.replace("HELD", "r.buffer()") + "out",
                f'var r = new BufReader<>({size}, new Cursor<>(bytes("0123456789"))); var b = room(9); String out = ""; ' + java.replace("HELD", "r.buffer()") + "return out;")
        add("std::io::Take::set_limit", f"moves {index}", 'let mut r = Cursor::new(bytes("0123456789")).take(7); let mut b = [0u8; 9]; let mut out = String::new(); ' + rust.replace("HELD", "r.limit()") + "out",
            'var r = new Cursor<>(bytes("0123456789")).take(7); var b = room(9); String out = ""; ' + java.replace("HELD", "r.limit()") + "return out;")
    add("std::io::BufWriter::get_ref", "moves", 'let mut w = BufWriter::new(Cursor::new(bytes("0123456789"))); w.write_all(b"ab").unwrap(); let a = e(w.seek(SeekFrom::Current(3))); w.write_all(b"cd").unwrap(); let b = e(w.stream_position()); format!("{a} {b} {:?}", w.get_ref())',
        'var w = new BufWriter<>(new Cursor<>(bytes("0123456789"))); w.writeAll(lent("ab")).unwrap(); var a = e(w.seek(SeekFrom.current(3))); w.writeAll(lent("cd")).unwrap(); var b = e(w.streamPosition()); return a + " " + b + " " + w.getRef();')
    for left, right in (("a\\nb", "c\\nd"), ("ab", ""), ("", "x"), ("a\\n", "b")):
        add(READ + "chain", f"lines {left.encode().hex()} {right}".replace("\\", "/"), f'let mut c = Cursor::new(bytes("{left}")).chain(Cursor::new(bytes("{right}"))); let h = c.by_ref().bytes().size_hint(); let mut s = String::new(); let a = e(c.read_line(&mut s)); let b = e(c.read_line(&mut s)); '
            'let f = e(c.fill_buf().map(|b| b.len())); c.consume(1); format!("{h:?} {a} {b} {f} {} {} {}", s.len(), c.get_ref().0.position(), c.get_ref().1.position())',
            f'var c = new Cursor<>(bytes("{left}")).chain(new Cursor<>(bytes("{right}"))); var h = c.bytes().sizeHint(); var s = new RustString(); var a = e(c.readLine(s)); var b = e(c.readLine(s)); '
            'var f = e(c.fillBuf().map(x -> x.len())); c.consume(1); return "(" + h._0() + ", " + d(h._1()) + ") " + a + " " + b + " " + f + " " + s.len() + " " + c.getRef()._0().position() + " " + c.getRef()._1().position();')
    add("core::iter::Iterator::size_hint", "IoBytes", 'let mut r = BufReader::new(io::repeat(1).take(50)); r.read(&mut [0u8; 8]).unwrap(); let a = r.by_ref().bytes().size_hint(); let b = io::repeat(1).bytes().size_hint(); let c = io::empty().bytes().size_hint(); '
        'let d = io::empty().chain(io::empty()).take(9).bytes().size_hint(); let f = io::repeat(2).take(10).chain(script("a").take(3)).bytes().size_hint(); format!("{a:?} {b:?} {c:?} {d:?} {f:?}")',
        'var r = new BufReader<>(Io.repeat((byte) 1).take(50)); r.read(room(8)).unwrap(); var all = java.util.Arrays.asList(r.bytes().sizeHint(), Io.repeat((byte) 1).bytes().sizeHint(), Io.empty().bytes().sizeHint(), '
        'Io.empty().chain(Io.empty()).take(9).bytes().sizeHint(), Io.repeat((byte) 2).take(10).chain(script("a").take(3)).bytes().sizeHint()); String out = ""; '
        'for (var h : all) out += (out.isEmpty() ? "" : " ") + "(" + Long.toUnsignedString(h._0()) + ", " + d(h._1()) + ")"; return out;')
    add("std::io::empty", "all", 'let mut x = io::empty(); let mut v = bytes("a"); format!("{} {} {} {} {} {} {:?}", e(x.read(&mut [0u8; 3])), e(x.read_exact(&mut [0u8; 1])), e(x.read_to_end(&mut v)), e(x.seek(SeekFrom::End(-5))), e(x.write(b"abc")), e(x.write_all(b"abc")), io::sink())',
        'var x = Io.empty(); var v = bytes("a"); return e(x.read(room(3))) + " " + e(x.readExact(room(1))) + " " + e(x.readToEnd(v)) + " " + e(x.seek(SeekFrom.end(-5))) + " " + e(x.write(lent("abc"))) + " " + e(x.writeAll(lent("abc"))) + " " + Io.sink();')
    add("std::io::repeat", "all", 'let mut x = io::repeat(7); let mut b = [0u8; 3]; format!("{} {b:?} {} {} {x:?}", e(x.read(&mut b)), e(x.read_to_end(&mut Vec::new())), e(x.read_to_string(&mut String::new())))'.replace("{b:?} {} {} {x:?}\", e(x.read(&mut b))", "{} {} {x:?}\", {let a = e(x.read(&mut b)); format!(\"{a} {b:?}\")}"),
        'var x = Io.repeat((byte) 7); var b = room(3); return e(x.read(b)) + " " + b + " " + e(x.readToEnd(new VecU8())) + " " + e(x.readToString(new RustString())) + " " + x;')
    add("std::io::sink", "all", 'let mut x = io::sink(); format!("{} {} {}", e(x.write(b"abc")), e(x.write_all(b"abc")), e(x.flush()))', 'var x = Io.sink(); return e(x.write(lent("abc"))) + " " + e(x.writeAll(lent("abc"))) + " " + e(x.flush());')
    add("std::io::pipe", "Windows both ends", 'let (mut r, mut w) = io::pipe().unwrap(); w.write_all(b"abc").unwrap(); let mut x = w.try_clone().unwrap(); drop(w); x.write_all(b"de").unwrap(); drop(x); let a = e(io::read_to_string(&mut r)); let b = e(r.read(&mut [0u8; 3])); let (r, mut w) = io::pipe().unwrap(); '
        'drop(r.try_clone().unwrap()); let c = e(w.write(b"x")); drop(r); let d = w.write(b"y").unwrap_err(); format!("{a} {b} {c} {:?} {:?}", d.kind(), d.raw_os_error())',
        'var p = Io.pipe().unwrap(); var r = p._0(); var w = p._1(); w.writeAll(lent("abc")).unwrap(); var x = w.tryClone().unwrap(); dropped(w); x.writeAll(lent("de")).unwrap(); dropped(x); var s = Io.readToString(r).unwrap(); var b = e(r.read(room(3))); p = Io.pipe().unwrap(); r = p._0(); w = p._1(); '
        'dropped(r.tryClone().unwrap()); var c = e(w.write(lent("x"))); dropped(r); var y = w.write(lent("y")).unwrapErr(); return "\\"" + s.asStr() + "\\" " + b + " " + c + " " + y.kind().name() + " " + d(y.rawOsError());')
    add("std::io::pipe", "two threads", 'let (mut r, mut w) = io::pipe().unwrap(); let t = std::thread::spawn(move || { for i in 0..200_000u32 { w.write_all(&[i as u8]).unwrap(); } }); let mut v = Vec::new(); r.read_to_end(&mut v).unwrap(); t.join().unwrap(); '
        'format!("{} {}", v.len(), v.iter().enumerate().all(|(i, b)| i as u8 == *b))',
        'var p = Io.pipe().unwrap(); var t = new Thread(() -> { for (int i = 0; i < 200_000; i++) p._1().writeAll(SliceU8.of((byte) i)).unwrap(); dropped(p._1()); }); t.start(); var v = new VecU8(); p._0().readToEnd(v).unwrap(); '
        'boolean same = true; for (int i = 0; i < v.len(); i++) same &= v.asSlice().index(i) == (byte) i; return v.len() + " " + same;')
    add(WRITE + "write", "a Vec", 'let mut v = bytes("a"); let a = e(v.write(b"bc")); let b = e(v.write_all(b"d")); format!("{a} {b} {} {v:?} {}", e(v.flush()), v.capacity())',
        'var v = bytes("a"); var a = e(v.write(lent("bc"))); var b = e(v.writeAll(lent("d"))); return a + " " + b + " " + e(v.flush()) + " " + v + " " + v.capacity();')
    add("std::io::SeekFrom::Start", "shown", 'format!("{:?} {:?} {:?} {} {}", SeekFrom::Start(u64::MAX), SeekFrom::End(-1), SeekFrom::Current(2), SeekFrom::End(1) == SeekFrom::Current(1), SeekFrom::End(1) == SeekFrom::End(1))',
        'return SeekFrom.start(-1) + " " + SeekFrom.end(-1) + " " + SeekFrom.current(2) + " " + SeekFrom.end(1).eq(SeekFrom.current(1)) + " " + SeekFrom.end(1).eq(SeekFrom.end(1));')
    return found
