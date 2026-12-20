"""Generate core::hash and std::hash: Hash, Hasher, DefaultHasher, RandomState.

Source, rust-src 1.94.1: core/src/hash/mod.rs, core/src/hash/sip.rs, std/src/hash/random.rs. What each type writes is in
dev.rjc.runtime.support.hash.Hashes, SipHash in Sip13 beside it: DefaultHasher::new() has fixed keys, so the hashes are Rust's.
(generate_hash.py is HashMap and HashSet.)
"""

import generate_cases
from generate_cases import Case, Member
import generate_families as families

JAVA = families.JAVA
TEST = families.TEST.with_name("RustHashTest.java")
VECTORS = families.VECTORS.with_name("rust-hash.tsv")
TYPES = {"Hash": "core::hash::Hash", "Hasher": "core::hash::Hasher", "DefaultHasher": "std::hash::DefaultHasher", "RandomState": "std::hash::RandomState"}
HASHER, HASH, DEFAULT = TYPES["Hasher"], TYPES["Hash"], TYPES["DefaultHasher"]
# Rust's integer -> (Java method, Java type, bytes)
INTEGERS = {"u8": ("writeU8", "byte", 1), "u16": ("writeU16", "char", 2), "u32": ("writeU32", "int", 4), "u64": ("writeU64", "long", 8), "usize": ("writeUsize", "long", 8),
            "i8": ("writeI8", "byte", 1), "i16": ("writeI16", "short", 2), "i32": ("writeI32", "int", 4), "i64": ("writeI64", "long", 8), "isize": ("writeIsize", "long", 8)}
CARRIED = {"byte": "i8", "char": "u16", "short": "i16", "int": "i32", "long": "i64"}
ANY = "a Java value of any type: the library writes what Rust's type writes; a class of the program implements Hash"


def members():
    made = {java: [] for java in TYPES}
    made["Hash"] = [Member((f"{HASH}::hash",), "public static <H extends Hasher> void hash(Object value, H state)", "dev.rjc.runtime.support.hash.Hashes.hash(value, state);", ANY)]
    for rust, (name, carrier, size) in INTEGERS.items():
        value = {"byte": "i", "char": "(byte) i, (byte) (i >>> 8)"}.get(carrier) or ", ".join(f"(byte) {f'(i >>> {8 * at})' if at else 'i'}" for at in range(size))
        made["Hasher"].append(Member((f"{HASHER}::write_{rust}",), f"default void {name}({carrier} i)", f"write(SliceU8.of({value}));"))
        made["DefaultHasher"].append(Member((f"{HASHER}::write_{rust}",), f"@Override public void {name}({carrier} i)", f"state.write(i, {size});", "", DEFAULT))
    for rust, wide in (("u128", "U128"), ("i128", "I128")):
        made["Hasher"].append(Member((f"{HASHER}::write_{rust}",), f"default void write{wide}({wide} i)", "writeU64(i.low());\n        writeU64(i.high());"))
    made["DefaultHasher"] += [
        Member((f"{DEFAULT}::new",), "public DefaultHasher()", "this(0, 0);"),
        Member(("core::default::Default::default",), "public static DefaultHasher default_()", "return new DefaultHasher();", "", DEFAULT),
        Member((f"{HASHER}::finish",), "@Override public long finish()", "return state.finish();", "", DEFAULT),
        Member((f"{HASHER}::write",), "@Override public void write(SliceU8 bytes)", "for (long at = 0, end = bytes.len(); at < end; at++) state.write(bytes.get(at).unwrap(), 1);", "", DEFAULT),
        Member(("core::clone::Clone::clone",), "@Override public DefaultHasher clone()", "return new DefaultHasher(state.clone());", "", DEFAULT),
    ]
    state = TYPES["RandomState"]
    made["RandomState"] = [
        Member((f"{state}::new",), "public RandomState()", "this(KEYS.get()[0]++, KEYS.get()[1]);"),
        Member(("core::default::Default::default",), "public static RandomState default_()", "return new RandomState();", "", state),
        Member(("core::hash::BuildHasher::build_hasher",), "public DefaultHasher buildHasher()", "return new DefaultHasher(key0, key1);", "", state),
        Member(("core::hash::BuildHasher::hash_one",), "public long hashOne(Object x)", "var hasher = buildHasher();\n        Hash.hash(x, hasher);\n        return hasher.finish();", ANY, state),
        Member(("core::clone::Clone::clone",), "@Override public RandomState clone()", "return new RandomState(key0, key1);", "", state),
    ]
    return made


MEMBERS = members()
DECLARATIONS = {
    "Hash": ("public interface Hash", "a value that can be hashed. A class of the program implements {@link #hash(Hasher)} and writes the parts that its equality compares.", f"""    /**
     * {{@code {HASH}::hash}}.
     */
    @Rust(value = "{HASH}::hash", part = "Self", adapted = "any hasher, by its interface, where Rust's function is generic")
    void hash(Hasher state);

"""),
    "Hasher": ("public interface Hasher", "a hash in the making. A class of the program gives {@link #finish} and {@link #write}; each integer is written as its bytes, the lowest first.", f"""    /**
     * {{@code {HASHER}::finish}}.
     */
    @Rust("{HASHER}::finish")
    long finish();

    /**
     * {{@code {HASHER}::write}}.
     */
    @Rust("{HASHER}::write")
    void write(SliceU8 bytes);

"""),
    "DefaultHasher": ("public final class DefaultHasher implements Hasher, Cloneable", "the hasher of HashMap, SipHash-1-3. Made by itself it has fixed keys, so equal values have one hash in every run, that of Rust 1.94.1.",
                      """    private final dev.rjc.runtime.support.hash.Sip13 state;

    DefaultHasher(long key0, long key1) {
        this(new dev.rjc.runtime.support.hash.Sip13(key0, key1));
    }

    private DefaultHasher(dev.rjc.runtime.support.hash.Sip13 state) {
        this.state = state;
    }

"""),
    "RandomState": ("public final class RandomState implements Cloneable", "makes hashers with random keys: the same for one state, others for another.",
                    """    /** As Rust: random once in each thread, then counted up. */
    private static final ThreadLocal<long[]> KEYS = ThreadLocal.withInitial(() -> {
        var random = new java.security.SecureRandom();
        return new long[] {random.nextLong(), random.nextLong()};
    });

    private final long key0;
    private final long key1;

    private RandomState(long key0, long key1) {
        this.key0 = key0;
        this.key1 = key1;
    }

"""),
}


def classes():
    made = {}
    for java, path in TYPES.items():
        head, about, first = DECLARATIONS[java]
        text = "".join(member.java() for member in MEMBERS[java]).rstrip("\n")
        if "interface" in head:
            text = text.replace("    public static ", "    static ")
        made[java] = f"""{families.HEADER}package dev.rjc.rust;

import dev.rjc.upstream.Rust;

/**
 * Rust's {{@code {path}}}: {about}
 */
@Rust("{path}")
{head} {{
{first}{text}
}}
"""
    return made


def rows():
    made = []

    def add(java, name, count, receiver, generics, inputs, result, body, moves=False):
        rust = f"__rjc_{java.lower()}_{name.lower().strip('<>')}"
        made.append(families.Row(f"dev.rjc.rust.{java}", name, count, receiver, True, rust, families.wrapper(rust, generics, inputs, result, body, True), moves))

    hasher = "std::hash::DefaultHasher"
    add("Hash", "hash", 2, False, ["Shown: core::hash::Hash"], ["a0: Shown", f"a1: &mut {hasher}"], "()", "core::hash::Hash::hash(&a0, a1)")
    add("DefaultHasher", "<init>", 0, False, [], [], hasher, f"{hasher}::new()")
    add("DefaultHasher", "default_", 0, False, [], [], hasher, f"{hasher}::default()")
    add("DefaultHasher", "clone", 0, True, [], [f"a0: &{hasher}"], hasher, "a0.clone()")
    add("DefaultHasher", "finish", 0, True, [], [f"a0: &{hasher}"], "i64", "core::hash::Hasher::finish(a0) as i64")
    add("DefaultHasher", "write", 1, True, [], [f"a0: &mut {hasher}", "a1: &[u8]"], "()", "core::hash::Hasher::write(a0, a1)")
    for rust, (name, carrier, _) in INTEGERS.items():
        add("DefaultHasher", name, 1, True, [], [f"a0: &mut {hasher}", f"a1: {CARRIED[carrier]}"], "()", f"core::hash::Hasher::write_{rust}(a0, a1 as {rust})")
    state = "std::hash::RandomState"
    add("RandomState", "<init>", 0, False, [], [], state, f"{state}::new()")
    add("RandomState", "default_", 0, False, [], [], state, f"{state}::default()")
    add("RandomState", "clone", 0, True, [], [f"a0: &{state}"], state, "a0.clone()")
    add("RandomState", "buildHasher", 0, True, [], [f"a0: &{state}"], hasher, "core::hash::BuildHasher::build_hasher(a0)")
    add("RandomState", "hashOne", 1, True, ["Shown: core::hash::Hash"], [f"a0: &{state}", "a1: Shown"], "i64", "core::hash::BuildHasher::hash_one(a0, &a1) as i64")
    return made


VALUES = [
    ("i32", "-7i32", "-7"), ("i64", "i64::MIN", "Long.MIN_VALUE"), ("u32 above i32", "3_000_000_000u32", "(int) 3_000_000_000L"), ("i8", "-1i8", "(byte) -1"), ("u16", "65535u16", "(char) 65535"), ("i16", "-2i16", "(short) -2"),
    ("bool", "true", "true"), ("str", '"caf\\u{e9}"', '"caf\\u00e9"'), ("empty str", '""', '""'), ("String", 'String::from("a longer text than one word")', 'text("a longer text than one word")'),
    ("unit", "()", "Tuple0.UNIT"), ("pair", '(1i32, "a")', 'new Tuple2<>(1, "a")'), ("triple", "(1i8, 2i64, false)", "new Tuple3<>((byte) 1, 2L, false)"),
    ("None", "None::<i32>", "Option.<Integer>none()"), ("Some", "Some(5i32)", "Option.some(5)"), ("Ok", "Ok::<i32, i32>(5)", "Result.<Integer, Integer>ok(5)"), ("Err", 'Err::<i32, &str>("x")', 'Result.<Integer, String>err("x")'),
    ("Ordering", "std::cmp::Ordering::Less", "Ordering.Less"), ("Ordering greater", "std::cmp::Ordering::Greater", "Ordering.Greater"), ("Bound", "std::ops::Bound::Excluded(3i32)", "Bound.excluded(3)"), ("Unbounded", "std::ops::Bound::<i32>::Unbounded", "Bound.<Integer>unbounded()"),
    ("Poll", "std::task::Poll::Ready(3i32)", "Poll.ready(3)"), ("ControlFlow", "std::ops::ControlFlow::<i32, i32>::Break(3)", "ControlFlow.<Integer, Integer>break_(3)"),
    ("Vec", "vec![1i32, 2, 3]", "vec(1, 2, 3)"), ("empty Vec", "Vec::<i32>::new()", "vec()"), ("slice", "&[1i32, 2, 3][1..]", "vec(1, 2, 3).asSlice().splitAt(1L)._1()"), ("VecDeque", "VecDeque::from([1u8, 200])", "deque()"),
    ("LinkedList", "LinkedList::from([1i64, -2])", "list()"), ("BTreeSet", "BTreeSet::from([3u32, 1])", "set()"), ("BTreeMap", "BTreeMap::from([(1i32, vec![1i32]), (2, vec![])])", "map()"),
    ("Box", "Box::new(7i32)", "new Box<>(7)"), ("Rc of Vec", "Rc::new(vec![7i32])", "new Rc<>(vec(7))"), ("Duration", "Duration::new(5, 6)", "new Duration(5L, 6)"),
    ("Ipv4Addr", "Ipv4Addr::new(1, 2, 3, 250)", "new Ipv4Addr((byte) 1, (byte) 2, (byte) 3, (byte) 250)"), ("Ipv6Addr", "Ipv6Addr::LOCALHOST", "Ipv6Addr.LOCALHOST"), ("IpAddr", "IpAddr::V4(Ipv4Addr::LOCALHOST)", "new IpAddr.V4(Ipv4Addr.LOCALHOST)"),
    ("SocketAddr", "SocketAddr::from(([127, 0, 0, 1], 80))", "new SocketAddr.V4(new SocketAddrV4(Ipv4Addr.LOCALHOST, (char) 80))"), ("SocketAddrV6", "SocketAddrV6::new(Ipv6Addr::LOCALHOST, 80, 5, 6)", "new SocketAddrV6(Ipv6Addr.LOCALHOST, (char) 80, 5, 6)"),
    ("i128", "-5i128", "I128.ofParts(-1L, -5L)"), ("derived", "Pt { x: 1, name: \"p\", inner: Some(Tiny { seen: true }) }", 'new Pt(1, "p", Option.some(new Tiny(true)))'), ("by hand", "Hand(4, 9)", "new Hand(4, 9)"),
]
PRELUDE = r"""
use std::{collections::*, hash::*, net::*, rc::Rc, time::Duration};
#[derive(Hash)] struct Pt { x: i32, name: &'static str, inner: Option<Tiny> }
#[derive(Hash)] struct Tiny { seen: bool }
struct Hand(i32, i32);
impl Hash for Hand { fn hash<H: Hasher>(&self, state: &mut H) { self.0.hash(state); } }
struct Log(Vec<u8>);
impl Hasher for Log { fn write(&mut self, bytes: &[u8]) { self.0.extend_from_slice(bytes); self.0.push(b'|'); } fn finish(&self) -> u64 { self.0.len() as u64 } }
fn h(value: impl Hash) -> String { let mut state = DefaultHasher::new(); value.hash(&mut state); let first = state.finish(); value.hash(&mut state); format!("{} {}", first as i64, state.finish() as i64) }
"""
HELPERS = r"""
    record Pt(int x, String name, Option<Tiny> inner) {}

    record Tiny(boolean seen) {}

    /** Hashes the first number alone. */
    static final class Hand implements Hash {
        final int first;
        final int second;

        Hand(int first, int second) {
            this.first = first;
            this.second = second;
        }

        @Override public void hash(Hasher state) {
            Hash.hash(first, state);
        }
    }

    /** A hasher of the program: keeps what is written. */
    static final class Log implements Hasher {
        final StringBuilder bytes = new StringBuilder();
        long count;

        @Override public void write(SliceU8 given) {
            for (long at = 0; at < given.len(); at++) bytes.append(given.get(at).unwrap() & 0xff).append(' ');
            bytes.append("| ");
            count += given.len() + 1;
        }

        @Override public long finish() {
            return count;
        }
    }

    private static String h(Object value) {
        var state = new DefaultHasher();
        Hash.hash(value, state);
        long first = state.finish();
        Hash.hash(value, state);
        return first + " " + state.finish();
    }

    private static RustString text(String text) {
        var made = new RustString();
        made.pushStr(text);
        return made;
    }

    private static VecI32 vec(int... all) {
        var vec = new VecI32();
        for (int one : all) vec.push(one);
        return vec;
    }

    private static VecDequeU8 deque() {
        var made = new VecDequeU8();
        made.pushBack((byte) 1);
        made.pushBack((byte) 200);
        return made;
    }

    private static LinkedListI64 list() {
        var made = new LinkedListI64();
        made.pushBack(1L);
        made.pushBack(-2L);
        return made;
    }

    private static BTreeSetU32 set() {
        var made = new BTreeSetU32();
        made.insert(3);
        made.insert(1);
        return made;
    }

    private static BTreeMapI32<VecI32> map() {
        var made = new BTreeMapI32<VecI32>();
        made.insert(1, vec(1));
        made.insert(2, vec());
        return made;
    }
"""


def cases():
    found = [Case(f"{HASH}::hash", label, f"h({rust})", f"return h({java});") for label, rust, java in VALUES]
    writes = " ".join(f"s.write_{rust}(7 as {rust}); out += &format!(\"{{}} \", s.finish() as i64);" for rust in INTEGERS)
    java = " ".join(f"s.{name}(({carrier}) 7); out += s.finish() + \" \";" for name, carrier, _ in INTEGERS.values())
    logged = " ".join(f"s.write_{rust}(-2i64 as {rust});" for rust in INTEGERS)
    java_logged = " ".join(f"s.{name}(({carrier}) -2);" for name, carrier, _ in INTEGERS.values())
    found += [
        Case(f"{HASHER}::write_u8", "each integer", f"let mut s = DefaultHasher::new(); let mut out = String::new(); {writes} out", f"var s = new DefaultHasher(); var out = \"\"; {java} return out;"),
        Case(f"{HASHER}::write", "every length to 20", "let mut out = String::new(); for n in 0..20u8 { let mut s = DefaultHasher::new(); let all: Vec<u8> = (0..n).map(|b| b.wrapping_mul(37)).collect(); s.write(&all[..n as usize / 3]); s.write(&all[n as usize / 3..]); out += &format!(\"{} \", s.finish() as i64); } out",
             "var out = \"\"; for (int n = 0; n < 20; n++) { var s = new DefaultHasher(); var all = new byte[n]; for (int b = 0; b < n; b++) all[b] = (byte) (b * 37); s.write(SliceU8.of(java.util.Arrays.copyOf(all, n / 3))); s.write(SliceU8.of(java.util.Arrays.copyOfRange(all, n / 3, n))); out += s.finish() + \" \"; } return out;"),
        Case(f"{HASHER}::write_i32", "a hasher of the program", f"let mut s = Log(vec![]); {logged} 5i32.hash(&mut s); (1u8, true).hash(&mut s); s.finish().to_string()",
             f"var s = new Log(); {java_logged} Hash.hash(5, s); Hash.hash(new Tuple2<>((byte) 1, true), s); return String.valueOf(s.finish());"),
        Case(f"{DEFAULT}::new", "a clone", "let mut s = DefaultHasher::new(); s.write_u8(1); let t = s.clone(); s.write_u8(2); format!(\"{} {}\", s.finish() as i64, t.finish() as i64)", "var s = new DefaultHasher(); s.writeU8((byte) 1); var t = s.clone(); s.writeU8((byte) 2); return s.finish() + \" \" + t.finish();"),
        Case("std::hash::RandomState::new", "one state, one hash", "let s = RandomState::new(); let t = RandomState::new(); let mut b = s.build_hasher(); 5i32.hash(&mut b); format!(\"{} {} {} {}\", s.hash_one(5i32) == s.hash_one(5i32), s.hash_one(5i32) == t.hash_one(5i32), s.clone().hash_one(5i32) == b.finish(), s.hash_one(5i32) == s.hash_one(6i32))",
             "var s = new RandomState(); var t = new RandomState(); var b = s.buildHasher(); Hash.hash(5, b); return (s.hashOne(5) == s.hashOne(5)) + \" \" + (s.hashOne(5) == t.hashOne(5)) + \" \" + (s.clone().hashOne(5) == b.finish()) + \" \" + (s.hashOne(5) == s.hashOne(6));"),
    ]
    return found


TABLE = generate_cases.Table(TEST, VECTORS, cases(), "Hashes by Hash, DefaultHasher and RandomState (tools/generators/generate_hashing.py).", rust_prelude=PRELUDE, java_helpers=HELPERS)


class Generated:
    """What tools/generate_families.py needs."""

    def __init__(self, items):
        everything = [member for group in MEMBERS.values() for member in group]
        generate_cases.check_usable(items, everything)
        self.vectors = VECTORS
        self.files = {TEST: TABLE.test_class(), **{JAVA / f"{java}.java": text for java, text in classes().items()}}
        self.rust_types = dict(TYPES)
        self.count = self.rules = len(everything)
        self.classes = len(TYPES)
        self.rows = rows()
        self.types = tuple((f"dev.rjc.rust.{java}", (TYPES[java], f"{TYPES[java]}::new()", "owned")) for java in ("DefaultHasher", "RandomState"))

    def rust_program(self):
        return TABLE.rust_programs()
