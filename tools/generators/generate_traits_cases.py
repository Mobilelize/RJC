"""Cases for tools/generators/generate_traits.py: three values of each type, every pair of them through every function of
PartialEq, PartialOrd, Ord and Clone that the type has. No Java classes of its own."""

import generate_cases
from generate_cases import Case
import generate_families as families

TEST = families.TEST.with_name("RustTraitsTest.java")
VECTORS = families.VECTORS.with_name("rust-traits.tsv")
EQ, PARTIAL, ORD, CLONE, DEFAULT = ("core::cmp::PartialEq::ne", "core::cmp::PartialOrd::lt", "core::cmp::Ord::cmp", "core::clone::Clone::clone", "core::default::Default::default")

RUST_PRELUDE = r"""
use std::{collections::*, ffi::CString, io::ErrorKind, net::*, path::PathBuf, rc::Rc, sync::Arc, time::{Duration, SystemTime}, ffi::OsString};
"""
HELPERS = r"""
    private static VecI32 vec(int... all) {
        var made = new VecI32();
        for (int one : all) made.push(one);
        return made;
    }

    private static VecU8 bytes(int... all) {
        var made = new VecU8();
        for (int one : all) made.push((byte) one);
        return made;
    }

    private static VecF64 floats(double... all) {
        var made = new VecF64();
        for (double one : all) made.push(one);
        return made;
    }

    /** A deque that wraps around its buffer. */
    private static VecDequeU32 deque(int... all) {
        var made = new VecDequeU32();
        for (int i = 0; i < 3; i++) made.pushBack(i);
        for (int i = 0; i < 3; i++) made.popFront();
        for (int one : all) made.pushBack(one);
        return made;
    }

    private static LinkedListU8 list(int... all) {
        var made = new LinkedListU8();
        for (int one : all) made.pushBack((byte) one);
        return made;
    }

    private static BTreeSetU64 ordered(long... all) {
        var made = new BTreeSetU64();
        for (long one : all) made.insert(one);
        return made;
    }

    private static HashSetI32 hashed(int... all) {
        var made = new HashSetI32();
        for (int one : all) made.insert(one);
        return made;
    }

    private static BTreeMapU32<Option<Integer>> tree(int... pairs) {
        var made = new BTreeMapU32<Option<Integer>>();
        for (int i = 0; i < pairs.length; i += 2) made.insert(pairs[i], pairs[i + 1] == 0 ? Option.none() : Option.some(pairs[i + 1]));
        return made;
    }

    private static HashMapI32<VecI32> table(int... pairs) {
        var made = new HashMapI32<VecI32>();
        for (int i = 0; i < pairs.length; i += 2) made.insert(pairs[i], vec(pairs[i + 1]));
        return made;
    }

    private static RustString text(String text) {
        var made = new RustString();
        made.pushStr(text);
        return made;
    }
"""
BIG = "(int) 3_000_000_000L"
# (Java type, Rust values, Java values, how much: "eq", "partial" or "ord"; "ord-" is ord without max, min and clamp)
TYPES = [
    ("VecI32", ("vec![1i32, 2]", "vec![1, 2, -3]", "vec![]"), ("vec(1, 2)", "vec(1, 2, -3)", "vec()"), "ord"),
    ("VecU8", ("vec![200u8]", "vec![3, 4]", "vec![200, 1]"), ("bytes(200)", "bytes(3, 4)", "bytes(200, 1)"), "ord"),
    ("VecF64", ("vec![1.0f64, f64::NAN]", "vec![1.0, 2.0]", "vec![-0.0]"), ("floats(1, Double.NaN)", "floats(1, 2)", "floats(-0.0)"), "partial"),
    ("VecDequeU32", ("VecDeque::from([3_000_000_000u32, 5, 6, 7])", "VecDeque::from([1])", "VecDeque::from([1, 0])"), (f"deque({BIG}, 5, 6, 7)", "deque(1)", "deque(1, 0)"), "ord"),
    ("LinkedListU8", ("LinkedList::from([200u8, 1])", "LinkedList::from([3])", "LinkedList::from([])"), ("list(200, 1)", "list(3)", "list()"), "ord"),
    ("BTreeSetU64", ("BTreeSet::from([u64::MAX, 2])", "BTreeSet::from([2, 3])", "BTreeSet::from([])"), ("ordered(-1, 2)", "ordered(2, 3)", "ordered()"), "ord"),
    ("HashSetI32", ("HashSet::from([1, 2, 3])", "HashSet::from([3, 2, 1, 1])", "HashSet::from([1, 2, 4])"), ("hashed(1, 2, 3)", "hashed(3, 2, 1, 1)", "hashed(1, 2, 4)"), "eq"),
    ("BTreeMapU32<Option<Integer>>", ("BTreeMap::from([(3_000_000_000u32, Some(1)), (1, None)])", "BTreeMap::from([(1, None), (2, Some(9))])", "BTreeMap::from([(1, Some(-5))])"),
     (f"tree({BIG}, 1, 1, 0)", "tree(1, 0, 2, 9)", "tree(1, -5)"), "ord-"),
    ("HashMapI32<VecI32>", ("HashMap::from([(1, vec![4]), (2, vec![5])])", "HashMap::from([(2, vec![5]), (1, vec![4])])", "HashMap::from([(1, vec![4]), (2, vec![6])])"),
     ("table(1, 4, 2, 5)", "table(2, 5, 1, 4)", "table(1, 4, 2, 6)"), "eq"),
    ("RustString", ('String::from("caf\\u{e9}")', 'String::from("cafz")', 'String::from("\\u{ffff}")'), ('text("caf\\u00e9")', 'text("cafz")', 'text("\\uffff")'), "ord"),
    ("Option<Integer>", ("Some(-1)", "None", "Some(7)"), ("Option.some(-1)", "Option.<Integer>none()", "Option.some(7)"), "ord"),
    ("Option<VecI32>", ("Some(vec![1])", "Some(vec![1, 0])", "None"), ("Option.some(vec(1))", "Option.some(vec(1, 0))", "Option.<VecI32>none()"), "ord"),
    ("Option<Double>", ("Some(f64::NAN)", "Some(1.5)", "None"), ("Option.some(Double.NaN)", "Option.some(1.5)", "Option.<Double>none()"), "partial"),
    ("Result<Integer, String>", ('Ok::<i32, &str>(5)', 'Err("a")', 'Err("b")'), ("Result.<Integer, String>ok(5)", 'Result.<Integer, String>err("a")', 'Result.<Integer, String>err("b")'), "ord"),
    ("Duration", ("Duration::new(5, 1)", "Duration::new(5, 0)", "Duration::MAX"), ("new Duration(5L, 1)", "new Duration(5L, 0)", "Duration.MAX"), "ord"),
    ("SystemTime", ("SystemTime::UNIX_EPOCH", "SystemTime::UNIX_EPOCH + Duration::from_secs(1)", "SystemTime::UNIX_EPOCH - Duration::from_secs(1)"),
     ("SystemTime.UNIX_EPOCH", "SystemTime.UNIX_EPOCH.add(Duration.fromSecs(1L))", "SystemTime.UNIX_EPOCH.sub(Duration.fromSecs(1L))"), "ord"),
    ("Ipv4Addr", ("Ipv4Addr::new(200, 0, 0, 1)", "Ipv4Addr::LOCALHOST", "Ipv4Addr::UNSPECIFIED"), ("new Ipv4Addr((byte) 200, (byte) 0, (byte) 0, (byte) 1)", "Ipv4Addr.LOCALHOST", "Ipv4Addr.UNSPECIFIED"), "ord"),
    ("IpAddr", ("IpAddr::V4(Ipv4Addr::LOCALHOST)", "IpAddr::V6(Ipv6Addr::LOCALHOST)", "IpAddr::V4(Ipv4Addr::BROADCAST)"),
     ("new IpAddr.V4(Ipv4Addr.LOCALHOST)", "new IpAddr.V6(Ipv6Addr.LOCALHOST)", "new IpAddr.V4(Ipv4Addr.BROADCAST)"), "ord"),
    ("ErrorKind", ("ErrorKind::NotFound", "ErrorKind::Other", "ErrorKind::TimedOut"), ("ErrorKind.NotFound", "ErrorKind.Other", "ErrorKind.TimedOut"), "ord"),
    ("OsString", ('OsString::from("a")', 'OsString::from("B")', 'OsString::from("")'), ('OsString.from("a")', 'OsString.from("B")', 'OsString.from("")'), "ord"),
    ("PathBuf", ('PathBuf::from("a/b")', 'PathBuf::from("a//b")', 'PathBuf::from("a")'), ('PathBuf.from("a/b")', 'PathBuf.from("a//b")', 'PathBuf.from("a")'), "ord"),
    ("Rc<Integer>", ("Rc::new(1)", "Rc::new(1)", "Rc::new(-2)"), ("new Rc<>(1)", "new Rc<>(1)", "new Rc<>(-2)"), "ord-"),
    ("Arc<Double>", ("Arc::new(f64::NAN)", "Arc::new(1.0)", "Arc::new(2.0)"), ("new Arc<>(Double.NaN)", "new Arc<>(1.0)", "new Arc<>(2.0)"), "partial"),
    ("Box<VecI32>", ("Box::new(vec![1])", "Box::new(vec![1, 2])", "Box::new(vec![])"), ("new Box<>(vec(1))", "new Box<>(vec(1, 2))", "new Box<>(vec())"), "ord-"),
]


def pairs(item, label, java, rust_values, java_values, rust_parts, java_parts):
    rust = " ".join(["{}"] * len(rust_parts))
    rust = (f"let v = |i: i32| match i {{ 0 => {rust_values[0]}, 1 => {rust_values[1]}, _ => {rust_values[2]} }}; let mut out = String::new(); "
            f"for i in 0..3 {{ for j in 0..3 {{ let (a, b) = (v(i), v(j)); out += &format!(\"{' '.join(['{:?}'] * len(rust_parts))};\", {', '.join(rust_parts)}); }} }} out")
    code = ' + " " + '.join(f"d({part})" for part in java_parts)
    return Case(item, label, rust, f"java.util.function.IntFunction<{java}> v = i -> i == 0 ? {java_values[0]} : i == 1 ? {java_values[1]} : {java_values[2]}; var out = new StringBuilder(); "
                f"for (int i = 0; i < 3; i++) for (int j = 0; j < 3; j++) {{ var a = v.apply(i); var b = v.apply(j); out.append({code}).append(';'); }} return out.toString();")


def cases():
    found = []
    for java, rust, values, level in TYPES:
        label = java.replace("<", " of ").replace(">", "")
        # A Rust Copy type without a Java clone: the value is its own copy.
        copied = "a" if java in ("Ipv4Addr", "IpAddr", "ErrorKind") else "a.clone()"
        found.append(pairs(EQ, label, java, rust, values, ["a == b", "a != b", "a.clone() == b"], ["a.eq(b)", "a.ne(b)", f"{copied}.eq(b)"]))
        if level != "eq":
            found.append(pairs(PARTIAL, label, java, rust, values, ["a.partial_cmp(&b)", "a < b", "a <= b", "a > b", "a >= b"],
                               ["a.partialCmp(b)", "a.lt(b)", "a.le(b)", "a.gt(b)", "a.ge(b)"]))
        if level.startswith("ord"):
            rust_parts, java_parts = ["a.cmp(&b)"], ["a.cmp(b)"]
            if level == "ord":
                rust_parts += ["v(i).max(v(j)) == a", "v(i).min(v(j)) == a", "std::panic::catch_unwind(|| v(1).clamp(v(i), v(j)) == v(1)).unwrap_or(false)"]
                java_parts += ["v.apply(i).max(v.apply(j)).eq(a)", "v.apply(i).min(v.apply(j)).eq(a)", "a.cmp(b) == Ordering.Greater ? false : v.apply(1).clamp(a, b).eq(v.apply(1))"]
            found.append(pairs(ORD, label, java, rust, values, rust_parts, java_parts))
    found += [
        Case(CLONE, "independent copies", "let mut a = vec![1, 2]; let b = a.clone(); a.push(3); let mut m = BTreeMap::from([(1u32, vec![4])]); let n = m.clone(); m.get_mut(&1).unwrap().push(5); format!(\"{b:?} {m:?} {n:?}\")",
             "var a = vec(1, 2); var b = a.clone(); a.push(3); var m = new BTreeMapU32<VecI32>(); m.insert(1, vec(4)); var n = m.clone(); m.getMut(1).unwrap().get().push(5); return b + \" \" + m + \" \" + n;"),
        Case(CLONE, "capacity of the copies", "let mut a = VecDeque::with_capacity(50); a.push_back(1u32); let mut h = HashMap::new(); for i in 0..20 { h.insert(i, i); } for i in 0..19 { h.remove(&i); } let mut s = String::with_capacity(90); s.push('a'); "
             "format!(\"{} {} {}\", a.clone().capacity(), h.clone().capacity() == h.capacity(), s.clone().capacity())",
             "var a = VecDequeU32.withCapacity(50L); a.pushBack(1); var h = new HashMapI32<Integer>(); for (int i = 0; i < 20; i++) h.insert(i, i); for (int i = 0; i < 19; i++) h.remove(i); var s = RustString.withCapacity(90L); s.push('a'); "
             "return a.clone().capacity() + \" \" + (h.clone().capacity() == h.capacity()) + \" \" + s.clone().capacity();"),
        Case(CLONE, "counts in a map", "let r = Rc::new(1); let m = BTreeMap::from([(1u32, r.clone())]); let n = m.clone(); let o = Some(r.clone()).clone(); let c = Rc::strong_count(&r); format!(\"{c} {}\", n.len() + o.iter().count())",
             "var r = new Rc<>(1); var m = new BTreeMapU32<Rc<Integer>>(); m.insert(1, r.clone()); var n = m.clone(); var first = Option.some(r.clone()); var o = first.clone(); dev.rjc.rust.Mem.drop(first); long c = Rc.strongCount(r); return c + \" \" + (n.len() + (o.isSome() ? 1 : 0));"),
        Case(CLONE, "heap", "let mut h = BinaryHeap::from([3u8, 200, 5]); let mut c = h.clone(); h.pop(); format!(\"{:?} {} {}\", c.pop().map(|v| v as i8), c.len(), h.len())",
             "var h = new BinaryHeapU8(); h.push((byte) 3); h.push((byte) 200); h.push((byte) 5); var c = h.clone(); h.pop(); return d(c.pop()) + \" \" + c.len() + \" \" + h.len();"),
        Case(DEFAULT, "collections", "format!(\"{:?} {:?} {:?} {:?} {:?}\", VecDeque::<u32>::default(), BTreeMap::<u32, i32>::default(), HashSet::<i32>::default().len(), String::default(), Option::<i32>::default())",
             "return VecDequeU32.default_() + \" \" + BTreeMapU32.<Integer>default_() + \" \" + HashSetI32.default_().len() + \" \\\"\" + RustString.default_() + \"\\\" \" + d(Option.<Integer>default_());"),
        Case("core::cmp::Ord::clamp", "min above max", "format!(\"{:?}\", Duration::ZERO.clamp(Duration::MAX, Duration::ZERO))", "return d(Duration.ZERO.clamp(Duration.MAX, Duration.ZERO));"),
        Case("core::cmp::Ord::max", "max of Options from a filter", "let v = vec![Some(3), None, Some(9)]; format!(\"{:?} {:?}\", v.iter().max(), v.iter().fold(None, |a: Option<i32>, b| a.max(*b)))",
             "var v = java.util.Arrays.asList(Option.some(3), Option.<Integer>none(), Option.some(9)); Option<Integer> most = Option.none(); for (var one : v) most = most.max(one); return \"Some(\" + d(most) + \") \" + d(most);"),
    ]
    return found


TABLE = generate_cases.Table(TEST, VECTORS, cases(), "Clone, Default, PartialEq, PartialOrd and Ord of the library classes (tools/generators/generate_traits.py).",
                             rust_prelude=RUST_PRELUDE, java_helpers=HELPERS)


class Generated:
    """What tools/generate_families.py needs: a table, no classes."""

    def __init__(self, items):
        self.vectors = VECTORS
        self.files = {TEST: TABLE.test_class()}
        self.rust_types = {}
        self.count = self.rules = self.classes = 0
        self.rows, self.types = [], ()

    def rust_program(self):
        return TABLE.rust_programs()
