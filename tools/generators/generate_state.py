"""Generate the hashers a HashMap or HashSet can be made with: with_hasher, with_capacity_and_hasher and FastState.

Rust names the hasher in the map's type (HashMap<K, V, S>). In Java it is no part of the type, so native code
holds every map as HashMap<K, V, RjcState>. In a library that names no FastState that is RandomState itself, Rust's
own type (PLAIN). In one that does, it is one of the two, read again for each hash (SUPPORT): that makes the maps of
the default hasher up to a quarter slower, docs/BENCHMARK-RESULTS.md. The compiler adds the one it needs.

FastState is RJC's own. For each integer it multiplies (hash ^ value) by an odd constant to 128 bits and folds the
two halves with xor; the first hash is random for each state. hashbrown takes the group from the low bits and its
tag from the high seven, and both depend on every bit of the key that way. The folded multiplication is a known
method (wyhash, foldhash); nothing was copied from either.
"""

import re

import generate_cases
from generate_cases import Case
import generate_families as families

JAVA = families.JAVA
TEST = families.TEST.with_name("RustStateTest.java")
VECTORS = families.VECTORS.with_name("rust-state.tsv")
PATHS = {"HashMap": "std::collections::HashMap", "HashSet": "std::collections::HashSet"}
STATES = {"RandomState": "RandomState", "FastState": "FastState"}
ADAPTED = "the hasher is no part of the Java type: RandomState, or RJC's FastState; the JVM's own table does not use it"


def members(kind, t):
    """The Java members of one class, HashMap or HashSet of a primitive; the class they are in names `kind` + t."""
    name = kind + t.java_class
    generics, own = ("<V> ", f"{name}<V>") if kind == "HashMap" else ("", name)
    text = ""
    for rust, method, first, made in (("with_hasher", "withHasher", "", f"new {own}()"),
                                      ("with_capacity_and_hasher", "withCapacityAndHasher", "long capacity, ", "withCapacity(capacity)")):
        for state in STATES:
            text += f"""
    /**
     * {{@code {PATHS[kind]}::{rust}}}, with a {state}.
     * <p>{ADAPTED}.
     */
    @Rust(value = "#{rust}", part = "{kind}<{t.rust}>", adapted = "{ADAPTED}")
    public static {generics}{own} {method}({first}{state} hashBuilder) {{
        java.util.Objects.requireNonNull(hashBuilder);
        return {made};
    }}
"""
    return text


FAST_STATE = f"""{families.HEADER}package dev.rjc.rust;

/**
 * Makes a hasher that is faster than {{@link RandomState}}'s, for the native form of a HashMap or HashSet:
 * {{@code HashMapI32.withHasher(new FastState())}}. RJC's own, not a type of Rust's library.
 *
 * <p>Each state starts from its own random number, but the hash is no protection against someone who chooses the keys
 * to make them collide. Keep the default where keys come from outside, such as from the network. The maps on the JVM
 * accept it and work as before.
 */
public final class FastState {{
    public FastState() {{
    }}
}}
"""

UNSIGNED = ("u8", "u16", "u32", "u64", "usize")
ALIASES = """#[allow(dead_code)]
type RjcHashMap<K, V> = std::collections::HashMap<K, V, RjcState>;
#[allow(dead_code)]
type RjcHashSet<T> = std::collections::HashSet<T, RjcState>;
"""
PLAIN = """/// The hasher of every map: Rust's own, as nothing here names another.
#[allow(dead_code)]
type RjcState = std::hash::RandomState;
""" + ALIASES
SUPPORT = """/// The hasher of a map, which its Java class does not name: Rust's own, or RJC's FastState (tools/generators/generate_state.py).
#[allow(dead_code)]
#[derive(Clone)]
enum RjcState { Random(std::hash::RandomState), Fast(RjcFastState) }
""" + ALIASES + """impl Default for RjcState { #[inline] fn default() -> Self { RjcState::Random(std::hash::RandomState::new()) } }
impl From<std::hash::RandomState> for RjcState { #[inline] fn from(state: std::hash::RandomState) -> Self { RjcState::Random(state) } }
impl From<RjcFastState> for RjcState { #[inline] fn from(state: RjcFastState) -> Self { RjcState::Fast(state) } }
impl std::hash::BuildHasher for RjcState {
    type Hasher = RjcHasher;
    #[inline]
    fn build_hasher(&self) -> RjcHasher {
        match self { RjcState::Random(state) => RjcHasher::Random(state.build_hasher()), RjcState::Fast(state) => RjcHasher::Fast(state.0) }
    }
}
/// A random first hash; see FastState.java for what it does not protect against.
#[allow(dead_code)]
#[derive(Clone, Copy)]
struct RjcFastState(u64);
#[allow(dead_code)]
impl RjcFastState { fn new() -> Self { RjcFastState(std::hash::BuildHasher::hash_one(&std::hash::RandomState::new(), 0_u8)) } }
#[allow(dead_code)]
enum RjcHasher { Random(std::hash::DefaultHasher), Fast(u64) }
#[inline]
fn __rjc_fold(hash: u64, value: u64) -> u64 {
    let wide = u128::from(hash ^ value) * 0x9E37_79B9_7F4A_7C15_u128;
    wide as u64 ^ (wide >> 64) as u64
}
impl std::hash::Hasher for RjcHasher {
    #[inline]
    fn finish(&self) -> u64 { match self { RjcHasher::Random(hasher) => hasher.finish(), RjcHasher::Fast(hash) => *hash } }
    #[inline]
    fn write(&mut self, bytes: &[u8]) {
        match self {
            RjcHasher::Random(hasher) => hasher.write(bytes),
            RjcHasher::Fast(hash) => {
                for part in bytes.chunks(8) {
                    let mut word = [0_u8; 8];
                    word[..part.len()].copy_from_slice(part);
                    *hash = __rjc_fold(*hash, u64::from_le_bytes(word));
                }
                *hash = __rjc_fold(*hash, bytes.len() as u64);
            }
        }
    }
""" + "".join(f"""    #[inline]
    fn write_{rust}(&mut self, value: {rust}) {{
        match self {{ RjcHasher::Random(hasher) => hasher.write_{rust}(value), RjcHasher::Fast(hash) => *hash = __rjc_fold(*hash, value as u64) }}
    }}
""" for rust in UNSIGNED) + "}\n"

NEW = re.compile(r"std::collections::(Hash(?:Map|Set))(::<[^()]*?>)?::new\(\)")


def native(rust):
    """Rust source or a type with std's maps of the default hasher as those of RjcState. What follows /* std */ stays std's."""
    if " RjcState " in rust:
        return rust
    rust = NEW.sub(lambda found: f"Rjc{found[1]}{found[2] or ''}::default()", rust)
    rust = re.sub(r"(?<!/\* std \*/)std::collections::(Hash(?:Map|Set))\b", r"Rjc\1", rust)
    return rust.replace("/* std */", "").replace("std::collections::hash_map::RandomState", "RjcState")


def rows():
    made = [families.Row("dev.rjc.rust.FastState", "<state>", -2, False, False, "RjcState", SUPPORT),
            families.Row("dev.rjc.rust.FastState", "<plain>", -2, False, False, "RjcPlainState", PLAIN),
            families.Row("dev.rjc.rust.FastState", "<init>", 0, False, False, "RjcFastState::new", "")]
    for kind in PATHS:
        for t in families.ELEMENTS:
            if families.is_float(t):
                continue
            generics, entry = (["V"], f"({t.rust}, V)") if kind == "HashMap" else ([], t.rust)
            own = f"std::collections::{kind}<{t.rust}{', V' if generics else ''}>"
            prefix, java = f"__rjc_{(kind + t.java_class).lower()}", f"dev.rjc.rust.{kind}{t.java_class}"
            into = "S: Into<RjcState>"
            made.append(families.Row(java, "withHasher", 1, False, False, f"{prefix}_with_hasher", families.wrapper(
                f"{prefix}_with_hasher", generics + [into], ["a0: S"], own, f"std::collections::{kind}::with_hasher(a0.into())", False), True))
            made.append(families.Row(java, "withCapacityAndHasher", 2, False, True, f"{prefix}_with_capacity_and_hasher",
                f"#[inline]\nfn {prefix}_with_capacity_and_hasher<{', '.join(generics + [into])}>(a0: i64, a1: S) -> Result<{own}, JavaFault> {{\n"
                f"    let mut made: {own} = std::collections::{kind}::with_hasher(a1.into());\n"
                f"    __rjc_reserved::<{entry}>(0, a0 as usize, made.try_reserve(a0 as usize))?;\n    Ok(made)\n}}\n", True))
    return made


def cases():
    made = []
    for state in STATES:
        made += [
            Case(f"{PATHS['HashMap']}::with_hasher", state, "let mut m = HashMap::<i32, i32>::with_hasher(RandomState::new()); let c = m.capacity(); m.insert(-5, 1); m.insert(-5, 2); m.insert(7, 3); format!(\"{} {} {:?} {:?}\", c, m.len(), m.get(&-5), m.get(&8))",
                 f"var m = HashMapI32.<Integer>withHasher(new {state}()); long c = m.capacity(); m.insert(-5, 1); m.insert(-5, 2); m.insert(7, 3); return c + \" \" + m.len() + \" \" + d(m.get(-5)) + \" \" + d(m.get(8));"),
            Case(f"{PATHS['HashMap']}::with_capacity_and_hasher", state, "let m = HashMap::<u8, i32>::with_capacity_and_hasher(20, RandomState::new()); format!(\"{} {}\", m.capacity(), m.len())",
                 f"var m = HashMapU8.<Integer>withCapacityAndHasher(20L, new {state}()); return m.capacity() + \" \" + m.len();"),
            Case(f"{PATHS['HashSet']}::with_hasher", state, "let mut m = HashSet::<i64>::with_hasher(RandomState::new()); let c = m.capacity(); let n = m.insert(i64::MIN); format!(\"{} {} {} {}\", c, n, m.insert(i64::MIN), m.contains(&0))",
                 f"var m = HashSetI64.withHasher(new {state}()); long c = m.capacity(); boolean n = m.insert(Long.MIN_VALUE); return c + \" \" + n + \" \" + m.insert(Long.MIN_VALUE) + \" \" + m.contains(0L);"),
            Case(f"{PATHS['HashSet']}::with_capacity_and_hasher", state, "let m = HashSet::<u16>::with_capacity_and_hasher(3, RandomState::new()); format!(\"{} {}\", m.capacity(), m.is_empty())",
                 f"var m = HashSetU16.withCapacityAndHasher(3L, new {state}()); return m.capacity() + \" \" + m.isEmpty();"),
        ]
    return made


TABLE = generate_cases.Table(TEST, VECTORS, cases(), "Maps and sets made with a hasher (tools/generators/generate_state.py).",
                             rust_prelude="use std::{collections::{HashMap, HashSet}, hash::RandomState};\n\n")


class Generated:
    """What tools/generate_families.py needs."""

    def __init__(self, items):
        for path in PATHS.values():
            for name in ("with_hasher", "with_capacity_and_hasher"):
                if not families.usable(items, f"{path}::{name}"):
                    raise ValueError(f"{path}::{name} is not a stable function on every packaged target")
        self.vectors = VECTORS
        self.files = {TEST: TABLE.test_class(), JAVA / "FastState.java": FAST_STATE}
        self.rust_types = {"FastState": ""}
        self.count, self.rules, self.classes = 40, 2, 1
        self.rows = rows()
        self.types = (("dev.rjc.rust.FastState", ("RjcFastState", "RjcFastState::new()", "copy")),)

    def rust_program(self):
        return TABLE.rust_programs()
