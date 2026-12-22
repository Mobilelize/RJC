"""The test cases of core::fmt. tools/generators/generate_fmt.py uses them.

Each case prints in Rust and in Java with the same format text, so that one list serves both.
"""

from generate_cases import Case

RUST_PRELUDE = r"""
use std::{fmt, fmt::{Debug, Display, Formatter, Write}, cell::{Cell, OnceCell, RefCell}, rc::Rc, sync::{Mutex, RwLock, OnceLock, Arc}, collections::{BTreeMap, BTreeSet, LinkedList, VecDeque}, time::Duration, ops::Bound};
struct Point(i32, f64);
impl Debug for Point { fn fmt(&self, f: &mut Formatter<'_>) -> fmt::Result { f.debug_struct("Point").field("x", &self.0).field("y", &self.1).finish() } }
impl Display for Point { fn fmt(&self, f: &mut Formatter<'_>) -> fmt::Result { write!(f, "({}, {:.1})", self.0, self.1) } }
struct Line(Point, Option<Point>, &'static str);
impl Debug for Line { fn fmt(&self, f: &mut Formatter<'_>) -> fmt::Result { f.debug_struct("Line").field("from", &self.0).field("to", &self.1).field("name", &self.2).finish_non_exhaustive() } }
struct Full { left: usize, text: String }
impl Write for Full { fn write_str(&mut self, s: &str) -> fmt::Result { if s.len() > self.left { return Err(fmt::Error); } self.left -= s.len(); self.text += s; Ok(()) } }
#[derive(Debug)] #[allow(dead_code)] struct Pt { x: i32, y: f32, name: &'static str, inner: Option<Tiny> }
#[derive(Debug)] #[allow(dead_code)] struct Tiny { seen: bool }
fn show(f: impl Fn(&mut Formatter<'_>) -> fmt::Result) -> String { let v = fmt::from_fn(f); format!("{v:?}|{v:#?}") }

"""
HELPERS = r"""
    record Pt(int x, float y, String name, Option<Tiny> inner) {}

    record Tiny(boolean seen) {}

    static final class Point implements Debug, Display {
        final int x;
        final double y;

        Point(int x, double y) {
            this.x = x;
            this.y = y;
        }

        @Override public Result<Tuple0, FmtError> debug(Formatter f) {
            return f.debugStruct("Point").field("x", x).field("y", y).finish();
        }

        @Override public Result<Tuple0, FmtError> display(Formatter f) {
            return f.writeFmt("({}, {:.1})", x, y);
        }
    }

    static final class Line implements Debug {
        final Point from;
        final Option<Point> to;
        final String name;

        Line(Point from, Option<Point> to, String name) {
            this.from = from;
            this.to = to;
            this.name = name;
        }

        @Override public Result<Tuple0, FmtError> debug(Formatter f) {
            return f.debugStruct("Line").field("from", from).field("to", to).field("name", name).finishNonExhaustive();
        }
    }

    /** A writer with room for some bytes. */
    static final class Full implements FmtWrite {
        private int left;
        private final StringBuilder text = new StringBuilder();

        Full(int left) {
            this.left = left;
        }

        @Override public Result<Tuple0, FmtError> writeStr(String s) {
            if (s.length() > left) return Result.err(new FmtError());
            left -= s.length();
            text.append(s);
            return Result.ok(Tuple0.UNIT);
        }
    }

    private static String show(java.util.function.Function<Formatter, Result<Tuple0, FmtError>> f) {
        return Fmt.debug(Fmt.fromFn(f)) + "|" + Fmt.debugPretty(Fmt.fromFn(f));
    }

    private static String f(String text, Object... values) {
        return Fmt.format(text, values).toString().replace("\n", "\\n");
    }
"""
FORMAT = "alloc::fmt::format"
# (format text, Rust arguments, Java arguments)
NUMBERS = [(spec, value, java) for spec in ("{}", "{:?}", "{:5}", "{:<5}|", "{:^6}|", "{:*^+7}", "{:05}", "{:+}", "{:#05?}", "{:+06}") for value, java in (("7i32", "7"), ("-42i32", "-42"))]
NUMBERS += [(spec, value, java) for spec in ("{:x}", "{:#X}", "{:o}", "{:#b}", "{:#010x}", "{:x?}", "{:#X?}", "{:>#8x}") for value, java in (("255i32", "255"), ("-2i8", "(byte) -2"), ("10i64", "10L"))]
NUMBERS += [(spec, f"{value}f64", java) for spec in ("{}", "{:?}", "{:.0}", "{:.2}", "{:.3?}", "{:8.1}|", "{:<8.1}|", "{:+08.2}", "{:e}", "{:.1E}", "{:08}") for value, java in
            (("0.5", "0.5"), ("2.5", "2.5"), ("-0.125", "-0.125"), ("1e21", "1e21"), ("1.5e-7", "1.5e-7"), ("100.0", "100.0"), ("0.0", "0.0"), ("-0.0", "-0.0"))]
NUMBERS += [(spec, value, java) for spec in ("{}", "{:?}", "{:06}", "{:+}", "{:.2}", "{:e}", "{:+6.1?}|") for value, java in (("f64::NAN", "Double.NaN"), ("f64::INFINITY", "Double.POSITIVE_INFINITY"), ("f64::NEG_INFINITY", "Double.NEGATIVE_INFINITY"))]
NUMBERS += [(spec, value, java) for spec in ("{}", "{:?}", "{:.9}", "{:e}") for value, java in (("0.1f32", "0.1f"), ("16777216f32", "16777216f"), ("1e-10f32", "1e-10f"))]
NUMBERS += [(spec, value, java) for spec in ("{:e}", "{:.2e}", "{:+E}") for value, java in (("1500i32", "1500"), ("-12345i64", "-12345L"), ("0i32", "0"))]
TEXTS = [(spec, value, value) for spec in ("{}", "{:?}", "{:6}|", "{:>6}|", "{:^7}|", "{:-<6}", "{:.2}", "{:é>5.1}|", "{:#?}", "{:06}|") for value in ('"abc"', '"é\\n\\"\'"', '""')]
TEXTS += [(spec, value, value) for spec in ("{}", "{:?}", "{:6}|", "{:>6?}|", "{:.1}") for value in ("true", "false")]
TEXTS += [("a{{b}}{}", "1", "1"), ("{1} {0} {1}", "1, 2", "1, 2"), ("{} {0} {}", "1, 2", "1, 2"), ("{:1$}|{:.*}|", "7, 2, 1.23456f64", "7, 2, 1.23456"), ("{:>1$.2$}|", "1.5f64, 8, 3", "1.5, 8, 3"), ("{0:?} {0:>1$}", '"x", 3', '"x", 3'), ("{:1$}|", "7, 70000usize", "7, 70000"), ("{:.*}|", "70000usize, 1.5f64", "70000, 1.5"), ("{:}", "5", "5"), ("{ }", "5", "5")]

I32, F32, U8 = "SliceI32.of(1, -2).toVec()", "SliceF32.of(0.1f, 1e20f).toVec()", "SliceU8.of((byte) 255, (byte) 0).toVec()"
VALUES = [("vec![1i32, -2]", I32), ("vec![0.1f32, 1e20]", F32), ("vec![255u8, 0]", U8), ("Vec::<i32>::new()", "new VecI32()"), ("&[1i32, 2][..]", "SliceI32.of(1, 2)"),
          ("Some(5)", "Option.some(5)"), ("None::<i32>", "Option.none()"), ("Ok::<_, ()>(Some(\"a\"))", "Result.ok(Option.some(\"a\"))"), ("Err::<(), _>(1.5f64)", "Result.err(1.5)"),
          ("(1i32, \"x\")", "new Tuple2<>(1, \"x\")"), ("((), true)", "new Tuple2<>(Tuple0.UNIT, true)"), ("Point(1, 2.5)", "new Point(1, 2.5)"), ("Pt { x: -3, y: 0.5, name: \"p\", inner: Some(Tiny { seen: true }) }", "new Pt(-3, 0.5f, \"p\", Option.some(new Tiny(true)))"),
          ("Line(Point(1, 2.0), Some(Point(3, -0.5)), \"l\")", "new Line(new Point(1, 2.0), Option.some(new Point(3, -0.5)), \"l\")"),
          ("BTreeMap::from([(1i32, -5i32), (2, 6)])", "mapped()"), ("BTreeMap::from([(1i32, Some(\"a, b\"))])", "named()"), ("BTreeSet::from([3i32, 4])", "set(3, 4)"),
          ("VecDeque::from([1i32, 2])", "deque(1, 2)"), ("Rc::new(Cell::new(4))", "new Rc<>(new Cell<>(4))"),
          ("RefCell::new(\"t\")", "new RefCell<>(\"t\")"), ("Mutex::new(1)", "new Mutex<>(1)"), ("RwLock::new(Some(1))", "new RwLock<>(Option.some(1))"), ("OnceCell::<i32>::new()", "new OnceCell<Integer>()"),
          ("OnceLock::from(3)", "OnceLock.from(3)"), ("std::num::Wrapping(3i32)", "new WrappingI32(3)"), ("1i32..4", "new RangeI32(1, 4)"), ("Bound::Included(2)", "Bound.included(2)"),
          ("std::cmp::Ordering::Less", "Ordering.Less"), ("Duration::from_nanos(1_500_000)", "Duration.fromNanos(1_500_000L)"), ("Duration::new(3, 0)", "new Duration(3L, 0)"),
          ("String::from(\"a\\tb\")", "Str.toOwned(\"a\\tb\")"), ("std::path::Path::new(\"a/b\")", "new Path(\"a/b\")"), ("std::net::Ipv4Addr::LOCALHOST", "Ipv4Addr.LOCALHOST"),
          ("\"[::1]:80\".parse::<std::net::SocketAddr>().unwrap()", "SocketAddr.fromStr(\"[::1]:80\").unwrap()"), ("std::ffi::CString::new(\"a, b\").unwrap()", "CString.tryNew(\"a, b\").unwrap()")]
ERRORS = [("\"x\".parse::<i32>().unwrap_err()", "I32.fromStr(\"x\").unwrapErr()"), ("\"\".parse::<f64>().unwrap_err()", "F64.fromStr(\"\").unwrapErr()"), ("\"\".parse::<bool>().unwrap_err()", "Bool.fromStr(\"\").unwrapErr()"),
          ("\"ab\".parse::<char>().unwrap_err()", "Char.fromStr(\"ab\").unwrapErr()"), ("u8::try_from(300i32).unwrap_err()", "U8.tryFromI32(300).unwrapErr()"),
          ("\"x\".parse::<std::net::Ipv4Addr>().unwrap_err()", "Ipv4Addr.fromStr(\"x\").unwrapErr()"), ("\"x\".parse::<std::net::SocketAddrV6>().unwrap_err()", "SocketAddrV6.fromStr(\"x\").unwrapErr()"),
          ("std::str::from_utf8(&[97, 255]).unwrap_err()", "Str.fromUtf8(SliceU8.of((byte) 97, (byte) 255)).unwrapErr()"), ("std::ffi::CString::new(\"a\\0\").unwrap_err()", "CString.tryNew(\"a\\0\").unwrapErr()"),
          ("std::ffi::CStr::from_bytes_with_nul(&[0, 1]).unwrap_err()", "CStr.fromBytesWithNul(SliceU8.of((byte) 0, (byte) 1)).unwrapErr()"), ("std::ffi::CStr::from_bytes_until_nul(&[1]).unwrap_err()", "CStr.fromBytesUntilNul(SliceU8.of((byte) 1)).unwrapErr()"),
          ("std::io::Error::from(std::io::ErrorKind::NotFound)", "IoError.from(ErrorKind.NotFound)"), ("std::io::Error::new(std::io::ErrorKind::Other, \"why\")", "new IoError(ErrorKind.Other, \"why\")"), ("fmt::Error", "new FmtError()"),
          ("std::sync::mpsc::RecvError", "RecvError.INSTANCE"), ("std::sync::mpsc::TryRecvError::Empty", "TryRecvError.Empty"), ("std::sync::mpsc::SendError(1)", "new SendError<>(1)"),
          ("std::alloc::Layout::from_size_align(1, 3).unwrap_err()", "Layout.fromSizeAlign(1, 3).unwrapErr()"), ("Duration::try_from_secs_f64(-1.0).unwrap_err()", "Duration.tryFromSecsF64(-1.0).unwrapErr()"),
          ("std::path::Path::new(\"a\").strip_prefix(\"b\").unwrap_err()", "new Path(\"a\").stripPrefix(\"b\").unwrapErr()")]
JAVA_VALUES = [("[1i32, 2]", "new int[] {1, 2}"), ("[\"a\", \"b\"]", "java.util.Arrays.asList(\"a\", \"b\")"), ("[[1.5f32], [2.0]]", "(Object) new float[][] {{1.5f}, {2}}"), ("BTreeSet::from([7])", "java.util.Collections.singleton(7)"),
               ("BTreeMap::from([(\"k\", [1])])", "java.util.Collections.singletonMap(\"k\", new int[] {1})")]
BUILT = [
    ("DebugStruct::field", "two fields", 'f.debug_struct("P").field("a", &1).field("b", &Some("x")).finish()', 'f.debugStruct("P").field("a", 1).field("b", Option.some("x")).finish()'),
    ("DebugStruct::finish", "no field", 'f.debug_struct("P").finish()', 'f.debugStruct("P").finish()'),
    ("DebugStruct::finish_non_exhaustive", "a field", 'f.debug_struct("P").field("a", &1).finish_non_exhaustive()', 'f.debugStruct("P").field("a", 1).finishNonExhaustive()'),
    ("DebugStruct::finish_non_exhaustive", "no field", 'f.debug_struct("P").finish_non_exhaustive()', 'f.debugStruct("P").finishNonExhaustive()'),
    ("DebugTuple::field", "two fields", 'f.debug_tuple("T").field(&1).field(&Some(-2)).finish()', 'f.debugTuple("T").field(1).field(Option.some(-2)).finish()'),
    ("DebugTuple::finish", "one without a name", 'f.debug_tuple("").field(&1).finish()', 'f.debugTuple("").field(1).finish()'),
    ("DebugTuple::finish", "no field", 'f.debug_tuple("T").finish()', 'f.debugTuple("T").finish()'),
    ("DebugTuple::finish_non_exhaustive", "a field", 'f.debug_tuple("T").field(&1).finish_non_exhaustive()', 'f.debugTuple("T").field(1).finishNonExhaustive()'),
    ("DebugTuple::finish_non_exhaustive", "no field", 'f.debug_tuple("T").finish_non_exhaustive()', 'f.debugTuple("T").finishNonExhaustive()'),
    ("DebugMap::entry", "two", 'f.debug_map().entry(&"a", &1).entry(&2, &[1, 2]).finish()', 'f.debugMap().entry("a", 1).entry(2, new int[] {1, 2}).finish()'),
    ("DebugMap::key", "then value", 'f.debug_map().key(&Point(1, 2.0)).value(&1).finish()', 'f.debugMap().key(new Point(1, 2.0)).value(1).finish()'),
    ("DebugMap::entries", "of a map", "f.debug_map().entries(BTreeMap::from([(1i32, -5i32), (2, 6)])).finish()", "f.debugMap().entries(mapped().intoIter()).finish()"),
    ("DebugMap::finish", "no entry", "f.debug_map().finish()", "f.debugMap().finish()"),
    ("DebugMap::finish_non_exhaustive", "an entry", "f.debug_map().entry(&1, &2).finish_non_exhaustive()", "f.debugMap().entry(1, 2).finishNonExhaustive()"),
    ("DebugMap::finish_non_exhaustive", "no entry", "f.debug_map().finish_non_exhaustive()", "f.debugMap().finishNonExhaustive()"),
    ("DebugMap::key", "two", "f.debug_map().key(&1).key(&2).finish()", "f.debugMap().key(1).key(2).finish()"),
    ("DebugMap::value", "before a key", "f.debug_map().value(&1).finish()", "f.debugMap().value(1).finish()"),
    ("DebugMap::finish", "a key without a value", "f.debug_map().key(&1).finish()", "f.debugMap().key(1).finish()"),
]
for kind in ("List", "Set"):
    low = kind.lower()
    BUILT += [(f"Debug{kind}::entry", "two", f'f.debug_{low}().entry(&1).entry(&"a").finish()', f'f.debug{kind}().entry(1).entry("a").finish()'),
              (f"Debug{kind}::entries", "of a Vec", f"f.debug_{low}().entries(vec![1, -2]).entry(&0).finish()", f"f.debug{kind}().entries({I32}.intoIter()).entry(0).finish()"),
              (f"Debug{kind}::finish", "no entry", f"f.debug_{low}().finish()", f"f.debug{kind}().finish()"),
              (f"Debug{kind}::finish_non_exhaustive", "an entry", f"f.debug_{low}().entry(&1).finish_non_exhaustive()", f"f.debug{kind}().entry(1).finishNonExhaustive()"),
              (f"Debug{kind}::finish_non_exhaustive", "no entry", f"f.debug_{low}().finish_non_exhaustive()", f"f.debug{kind}().finishNonExhaustive()")]


def cases():
    found, seen = [], set()

    def add(item, label, rust, java):
        label = label.translate(str.maketrans('|{}"', "/<>'", "\\\t"))
        if (item, label) not in seen:
            seen.add((item, label))
            found.append(Case(item, label, rust, java))

    def quoted(spec, java=False):
        return '"' + spec.replace("|", "!").replace('"', '\\"') + '"'

    for spec, rust, java in NUMBERS + TEXTS:
        add(FORMAT, f"{spec} of {rust}", f"format!({quoted(spec)}, {rust}).replace('\\n', \"\\\\n\")", f"return f({quoted(spec)}, {java});")
    for spec in ("{:?}", "{:#?}", "{:4?}"):
        for rust, java in VALUES + ERRORS + JAVA_VALUES:
            add("core::fmt::Debug::fmt", f"{spec} of {rust}", f"format!({quoted(spec)}, {rust}).replace('\\n', \"\\\\n\")", f"return f({quoted(spec)}, {java});")
    for spec, rust, java in (("{:.1?}", "vec![0.1f32, 1e20]", F32), ("{:.2?}", "Point(1, 2.5)", "new Point(1, 2.5)"), ("{:x?}", "vec![255u8, 0]", U8), ("{:#04X?}", "vec![1i32, -2]", I32), ("{:+?}", "Some(5)", "Option.some(5)"),
                             ("{:02x?}", "vec![255u8, 0]", U8), ("{:.2?}", "Duration::from_nanos(1_234_567)", "Duration.fromNanos(1_234_567L)"), ("{:.1?}", "Duration::from_nanos(1_250)", "Duration.fromNanos(1_250L)"),
                             ("{:>9.0?}|", "Duration::from_millis(1_500)", "Duration.fromMillis(1_500L)"), ("{:+?}", "Duration::ZERO", "Duration.ZERO"), ("{:>14?}|", "std::net::Ipv4Addr::LOCALHOST", "Ipv4Addr.LOCALHOST"),
                             ("{:?} {:?}", "'a', '\\''", "Fmt.ofChar('a'), Fmt.ofChar('\\'')"), ("{:3}|{}", "'é', u32::MAX", "Fmt.ofChar('é'), Fmt.unsigned(-1)")):
        add("core::fmt::Debug::fmt", f"{spec} of {rust}", f"format!({quoted(spec)}, {rust}).replace('\\n', \"\\\\n\")", f"return f({quoted(spec)}, {java});")
    for rust, java in ERRORS + [("Point(3, 0.25)", "new Point(3, 0.25)"), ("Rc::new(Box::new(5))", "new Rc<>(new Box<>(5))"), ("std::num::Wrapping(-3i32)", "new WrappingI32(-3)"), ("std::net::Ipv4Addr::LOCALHOST", "Ipv4Addr.LOCALHOST")]:
        add("core::fmt::Display::fmt", rust, f'format!("{{}}", {rust})', f'return f("{{}}", {java});')
    for name, label, rust, java in BUILT:
        add(f"core::fmt::{name}", label, f"show(|f| {rust}).replace('\\n', \"\\\\n\")", f'return show(f -> {java}).replace("\\n", "\\\\n");')
        if label in ("two fields", "two") and "key" not in name:
            # The writer is full after each number of bytes: what has been written and whether finish says so.
            add(f"core::fmt::{name}", f"{label} into a full writer", f"let v = fmt::from_fn(|f| {rust}); let mut s = String::new(); for n in 0..40 {{ let mut w = Full {{ left: n, text: String::new() }}; let r = write!(w, \"{{v:?}}\").is_ok(); let mut p = Full {{ left: n, text: String::new() }}; let q = write!(p, \"{{v:#?}}\").is_ok(); s += &format!(\"{{}}{{}}{{}}{{}};\", w.text, r, p.text, q); }} s.replace('\\n', \"\\\\n\")",
                f'var s = new StringBuilder(); for (int n = 0; n < 40; n++) {{ var w = new Full(n); var r = w.writeFmt("{{:?}}", Fmt.fromFn(f -> {java})).isOk(); var p = new Full(n); var q = p.writeFmt("{{:#?}}", Fmt.fromFn(f -> {java})).isOk(); s.append(w.text).append(r).append(p.text).append(q).append(\';\'); }} return s.toString().replace("\\n", "\\\\n");')

    S = "core::fmt::Formatter::"
    asks = ('fmt::from_fn(|f| { let t = format!("{:?} {:?} {:?} {:?} {} {} {} {}", f.width(), f.precision(), f.fill(), f.align(), f.alternate(), f.sign_plus(), f.sign_minus(), f.sign_aware_zero_pad()); f.write_str(&t) })',
            'Fmt.fromFn(f -> f.writeStr(Fmt.format("{:?} {:?} {:?} {:?} {} {} {} {}", f.width(), f.precision(), Fmt.ofChar(f.fill()), f.align(), f.alternate(), f.signPlus(), f.signMinus(), f.signAwareZeroPad()).toString()))')
    for spec, item in (("{}", "width"), ("{:*<+#08.3?}", "precision"), ("{:^-5}", "align"), ("{:>0}", "fill"), ("{:.0}", "alternate"), ("{:#}", "sign_plus"), ("{:-}", "sign_minus"), ("{:00}", "sign_aware_zero_pad")):
        add(S + item, f"all of {spec}", f"format!({quoted(spec)}, {asks[0]})", f"return f({quoted(spec)}, {asks[1]});")
    for spec in ("{}", "{:6}|", "{:>6.2}|", "{:*^7}", "{:.0}"):
        add(S + "pad", spec, f'format!({quoted(spec)}, fmt::from_fn(|f| f.pad("aé😀")))', f'return f({quoted(spec)}, Fmt.fromFn(f -> f.pad("aé😀")));')
    for spec in ("{}", "{:#}", "{:+#8}", "{:#08}", "{:<#7}|", "{:+03}"):
        for sign in ("true", "false"):
            add(S + "pad_integral", f"{spec} {sign}", f'format!({quoted(spec)}, fmt::from_fn(|f| f.pad_integral({sign}, "0q", "12")))', f'return f({quoted(spec)}, Fmt.fromFn(f -> f.padIntegral({sign}, "0q", "12")));')
    add(S + "write_str", "and write_char, write_fmt", 'format!("{:9}", fmt::from_fn(|f| { f.write_str("a")?; f.write_char(\'é\')?; f.write_fmt(format_args!("{:3}", 1)) }))',
        'return f("{:9}", Fmt.fromFn(f -> f.writeStr("a").andThen(x -> f.writeChar(\'é\')).andThen(x -> f.writeFmt("{:3}", 1))));')
    add("core::fmt::write", "into a String", 'let mut s = String::from("x"); let a = fmt::write(&mut s, format_args!("{}-{:?}", 1, "y")).is_ok(); s.write_char(\'z\'); write!(s, "{}", 2); format!("{a} {s}")',
        'var s = Str.toOwned("x"); var a = Fmt.write(FmtWrite.to(s), "{}-{:?}", 1, "y").isOk(); FmtWrite.to(s).writeChar(\'z\'); FmtWrite.to(s).writeFmt("{}", 2); return a + " " + s;')
    add("core::fmt::from_fn", "an error", 'let r = std::panic::catch_unwind(|| format!("{}", fmt::from_fn(|_| Err(fmt::Error)))).unwrap_err(); r.downcast_ref::<String>().cloned().unwrap()',
        'try { return f("{}", Fmt.fromFn(f -> Result.err(new FmtError()))); } catch (Panic p) { return p.getMessage(); }')
    add("core::cmp::PartialEq::eq", "Error", "(fmt::Error == fmt::Error).to_string()", 'return "" + new FmtError().eq(new FmtError());')
    add("core::fmt::Debug::fmt", "borrowed and locked", 'let c = RefCell::new(1); let b = c.borrow_mut(); let m = Arc::new(Mutex::new(1)); let g = m.lock().unwrap(); let o: Mutex<i32> = Mutex::new(2); format!("{c:?} {o:#?}").replace(\'\\n\', "\\\\n")',
        'var c = new RefCell<>(1); var b = c.borrowMut(); var o = new Mutex<>(2); return f("{:?} {:#?}", c, o);')
    return found


HELPERS += """
    private static BTreeMapI32<Integer> mapped() {
        var map = new BTreeMapI32<Integer>();
        map.insert(1, -5);
        map.insert(2, 6);
        return map;
    }

    private static BTreeMapI32<Option<String>> named() {
        var map = new BTreeMapI32<Option<String>>();
        map.insert(1, Option.some("a, b"));
        return map;
    }

    private static BTreeSetI32 set(int... all) {
        var set = new BTreeSetI32();
        for (int one : all) set.insert(one);
        return set;
    }

    private static VecDequeI32 deque(int... all) {
        var deque = new VecDequeI32();
        for (int one : all) deque.pushBack(one);
        return deque;
    }
"""
