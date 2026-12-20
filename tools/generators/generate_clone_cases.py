"""Cases for Clone of the iterators (generate_traits.cloned_iterators) and Iterator::cycle. Each iterator takes a step or two, is
cloned, and both are walked to the end, the copy last, so that a place they shared by mistake shows. No Java classes of its own."""

import generate_back
import generate_cases
from generate_cases import Case
import generate_families as families

TEST = families.TEST.with_name("RustCloneTest.java")
VECTORS = families.VECTORS.with_name("rust-clone.tsv")
CLONE, CYCLE = "core::clone::Clone::clone", "core::iter::Iterator::cycle"

RUST_PRELUDE = r"""
use std::{collections::*, fmt::Debug};
fn seen(v: i32) -> i32 { v }
fn flat(v: i32) -> Vec<i32> { (0..v.rem_euclid(3)).map(|i| v * 10 + i).collect() }
fn peeked<I: Iterator>(it: I) -> std::iter::Peekable<I> { let mut it = it.peekable(); it.peek(); it }
const ARRAYS: [&[i32]; 4] = [&[], &[5], &[4, 1, 2], &[3, 1, 2, 2, 7, -4, 6]];
fn rest<I: Iterator>(mut it: I) -> String where I::Item: Debug { let mut out = format!("{:?}", it.size_hint()); while let Some(v) = it.next() { out += &format!("{v:?},"); } out }
fn twice<I: Iterator + Clone>(make: impl Fn(&'static [i32]) -> I) -> String where I::Item: Debug {
    let mut out = String::new();
    for array in ARRAYS { for steps in 0..3 { let mut it = make(array); for _ in 0..steps { it.next(); } let copy = it.clone(); out += &format!("{}|{};", rest(it), rest(copy.clone())); } }
    out
}
fn round<I: Iterator + Clone>(make: impl Fn(&'static [i32]) -> I) -> String where I::Item: Debug {
    let mut out = String::new();
    for array in ARRAYS { let mut it = make(array).cycle(); out += &format!("{:?}", it.size_hint()); for _ in 0..9 { out += &format!("{:?}", it.next()); } let mut copy = it.clone(); it.next(); out += &format!("{:?}{:?};", copy.next(), it.next()); }
    out
}
fn sorted<I: Iterator + Clone>(mut it: I) -> String where I::Item: Ord + Debug { it.next(); let copy = it.clone(); let mut a: Vec<_> = it.collect(); let mut b: Vec<_> = copy.collect(); a.sort(); b.sort(); format!("{} {}", a == b, a.len()) }
"""
HELPERS = r"""
    private static final int[][] ARRAYS = {{}, {5}, {4, 1, 2}, {3, 1, 2, 2, 7, -4, 6}};

    private static int seen(int v) {
        return v;
    }

    private static VecI32 vec(int... all) {
        var vec = new VecI32();
        for (int one : all) vec.push(one);
        return vec;
    }

    private static LinkedListI32 linked(int[] array) {
        var list = new LinkedListI32();
        for (int one : array) list.pushBack(one);
        return list;
    }

    private static VecI32 flat(int v) {
        var vec = new VecI32();
        for (int i = 0; i < Math.floorMod(v, 3); i++) vec.push(v * 10 + i);
        return vec;
    }

    private static <T, I extends Iterator<T, I>> Peekable<T, I> peeked(I it) {
        Peekable<T, I> made = it.peekable();
        made.peek();
        return made;
    }

    private static BTreeMapU32<VecI32> map(int[] array) {
        var map = new BTreeMapU32<VecI32>();
        for (int one : array) map.insert(one & 7, vec(one));
        return map;
    }

    private static <S extends Iterator<?, ?>> S copy(S it) {
        return dev.rjc.runtime.support.RustClone.of(it);
    }

    private static String rest(Iterator<?, ?> it) {
        var out = new StringBuilder(d(it.sizeHint()));
        for (Option<?> v = it.next(); v.isSome(); v = it.next()) out.append(d(v.unwrap())).append(',');
        return out.toString();
    }

    private static String twice(java.util.function.Function<int[], Iterator<?, ?>> make) {
        var out = new StringBuilder();
        for (int[] array : ARRAYS) {
            for (int steps = 0; steps < 3; steps++) {
                Iterator<?, ?> it = make.apply(array);
                for (int i = 0; i < steps; i++) it.next();
                Iterator<?, ?> copy = copy(it);
                out.append(rest(it)).append('|').append(rest(copy(copy))).append(';');
            }
        }
        return out.toString().replace("\n", "\\n").replace("\t", "\\t");
    }

    private static String round(java.util.function.Function<int[], Iterator<?, ?>> make) {
        var out = new StringBuilder();
        for (int[] array : ARRAYS) {
            Iterator<?, ?> it = make.apply(array).cycle();
            out.append(hint(it));
            for (int i = 0; i < 9; i++) out.append(d(it.next()));
            Iterator<?, ?> copy = copy(it);
            it.next();
            out.append(d(copy.next())).append(d(it.next())).append(';');
        }
        return out.toString();
    }

    /** With usize::MAX as Rust writes it. */
    private static String hint(Iterator<?, ?> it) {
        return "(" + Long.toUnsignedString(it.sizeHint()._0()) + ", " + d(it.sizeHint()._1()) + ")";
    }

    private static String sorted(Iterator<?, ?> it) {
        it.next();
        Iterator<?, ?> copy = copy(it);
        var a = new java.util.TreeSet<String>();
        var b = new java.util.TreeSet<String>();
        for (Option<?> v = it.next(); v.isSome(); v = it.next()) a.add(d(v.unwrap()));
        for (Option<?> v = copy.next(); v.isSome(); v = copy.next()) b.add(d(v.unwrap()));
        return a.equals(b) + " " + a.size();
    }
"""
MORE = [    # steps that have no back, so generate_back leaves them out
    ("scan", ".scan(0, |s, v| { *s += v; if *s > 9 { None } else { Some(*s) } })", "@.scan(0, (s, v) -> { s.set(s.get() + v); return s.get() > 9 ? Option.<Integer>none() : Option.some(s.get()); })", False, False, True),
    ("take_while", ".take_while(|v| *v < 7)", "@.takeWhile(v -> v < 7)", False, False, True),
    ("skip_while", ".skip_while(|v| *v > 2)", "@.skipWhile(v -> v > 2)", False, False, True),
    ("map_while", ".map_while(|v| if v < 7 { Some(v * 2) } else { None })", "@.mapWhile(v -> v < 7 ? Option.some(v * 2) : Option.<Integer>none())", False, False, True),
    ("zip", ".zip(vec![7, 8, 9])", "@.zip(vec(7, 8, 9))", False, False, False),
    ("cycle", ".cycle().take(8)", "@.cycle().take(8L)", False, False, False),
]
# name, Rust of the array d, Java of it
SOURCES = [
    ("slice", "d.iter()", "vec(d).asSlice().iter()"),
    ("windows", "d.windows(2)", "vec(d).asSlice().windows(2L).map(w -> w.toVec())"), ("chunks", "d.chunks(2)", "vec(d).asSlice().chunks(2L).map(w -> w.toVec())"),
    ("chunks_exact", "d.chunks_exact(2)", "vec(d).asSlice().chunksExact(2L).map(w -> w.toVec())"), ("rchunks", "d.rchunks(2)", "vec(d).asSlice().rchunks(2L).map(w -> w.toVec())"),
    ("range", "0..d.len() as i32", "new RangeI32(0, d.length)"),
    ("once", "std::iter::once(d.len() as i32)", "Once.once(d.length)"), ("empty", "std::iter::empty::<i32>()", "Empty.<Integer>empty()"), ("repeat_n", "std::iter::repeat_n(5, d.len())", "RepeatN.repeatN(5, (long) d.length)"),
    ("successors", "std::iter::successors(d.first().copied(), |v| if *v < 40 { Some(v * 2 + 1) } else { None }).take(9)", "Successors.successors(d.length == 0 ? Option.<Integer>none() : Option.some(d[0]), v -> v < 40 ? Option.some(v * 2 + 1) : Option.<Integer>none()).take(9L)"),
    ("option", "d.first().copied().into_iter()", "(d.length == 0 ? Option.<Integer>none() : Option.some(d[0])).intoIter()"),
    ("btree_map iter", "Box::leak(Box::new(map(d))).iter()", "map(d).iter()"), ("btree_map keys", "Box::leak(Box::new(map(d))).keys()", "map(d).keys()"),
    ("btree_map values", "Box::leak(Box::new(map(d))).values()", "map(d).values()"), ("btree_map range", "Box::leak(Box::new(map(d))).range(2..)", "map(d).range(new Tuple2<>(Bound.included(2), Bound.<Integer>unbounded()))"),
    ("vec_deque into_iter", "VecDeque::from(d.to_vec()).into_iter()", "VecDequeI32.fromIter(vec(d).intoIter()).intoIter()"),
    ("linked_list into_iter", "d.iter().copied().collect::<LinkedList<i32>>().into_iter()", "linked(d).intoIter()"),
    ("peekable of values", "Box::leak(Box::new(map(d))).values().peekable()", "map(d).values().peekable()"),
]
TEXT = "a bé, ça  va\\n\\tx,y,"
TEXTS = [("chars", "chars()", "chars(t)"), ("char_indices", "char_indices()", "charIndices(t)"), ("bytes", "bytes().map(|b| b as i8)", "bytes(t)"), ("lines", "lines()", "lines(t)"), ("split", "split(',')", "split(t, \",\")"),
         ("split_whitespace", "split_whitespace()", "splitWhitespace(t)"), ("splitn", "splitn(3, ',')", "splitn(t, 3L, \",\")"), ("matches", "matches('a')", "matches(t, \"a\")"), ("match_indices", "match_indices('a')", "matchIndices(t, \"a\")"),
         ("rsplit", "rsplit(',')", "rsplit(t, \",\")"), ("split_inclusive", "split_inclusive(',')", "splitInclusive(t, \",\")")]


def cases():
    found = []
    steps = generate_back.STEPS + MORE
    chains = [[step] for step in steps] + [[first, second] for first in steps for second in steps if first[0] in ("map", "peeked", "flat_map", "chain", "scan", "cycle") or second[0] in ("flatten", "cycle")]
    for chain in chains:
        rust, java, exact, plain = "d.to_vec().into_iter()", "vec(d).intoIter()", True, True
        ends, name = True, " then ".join(step[0] for step in chain)
        for step, rust_step, java_step, needs, keeps, numbers in chain:
            if numbers and not plain or step == "rev" and (not ends or not exact and any(one[0] in ("skip", "take", "enumerate", "step_by") for one in chain)) or needs and not exact and step == "rev":
                break
            rust = f"peeked({rust})" if rust_step is None else rust + rust_step
            java = java_step.replace("@", java)
            ends = ends and step not in [more[0] for more in MORE]
            exact, plain = exact and keeps, plain and step not in ("enumerate", "zip")
        else:
            found.append(Case(CLONE, name, f"twice(|d| {rust})", f"return twice(d -> {java});"))
            if len(chain) == 1:
                found.append(Case(CYCLE, name, f"round(|d| {rust})", f"return round(d -> {java});"))
    for name, rust, java in SOURCES:
        found.append(Case(CLONE, name, f"twice(|d| {rust})", f"return twice(d -> {java});"))
        found.append(Case(CYCLE, name, f"round(|d| {rust})", f"return round(d -> {java});"))
    for name, rust, java in TEXTS:
        shown = "v as i32" if name == "chars" else "(v.0, v.1 as i32)" if name == "char_indices" else "v"
        found.append(Case(CLONE, "str " + name, f'let t = "{TEXT}"; twice(|_| t.{rust}.map(|v| {shown}))', f'String t = "{TEXT}"; return twice(d -> Str.{java}.map(v -> v));'))
    found += [
        Case(CLONE, "hash_map iter", "let m: HashMap<i32, i32> = (0..20).map(|i| (i, i * i)).collect(); sorted(m.iter())", "var m = new HashMapI32<Integer>(); for (int i = 0; i < 20; i++) m.insert(i, i * i); return sorted(m.iter());"),
        Case(CLONE, "hash_set iter", "let m: HashSet<i32> = (0..20).collect(); sorted(m.iter())", "var m = new HashSetI32(); for (int i = 0; i < 20; i++) m.insert(i); return sorted(m.iter());"),
        Case(CLONE, "into_iter then from_iter", "let mut it = VecDeque::from([1, 2, 3]).into_iter(); it.next(); let copy = it.clone(); format!(\"{:?} {:?}\", VecDeque::from_iter(it), VecDeque::from_iter(copy))",
             "var deque = new VecDequeI32(); deque.pushBack(1); deque.pushBack(2); deque.pushBack(3); var it = deque.intoIter(); it.next(); var copy = it.clone(); return VecDequeI32.fromIter(it) + \" \" + VecDequeI32.fromIter(copy);"),
        Case(CLONE, "into_iter's own buffer", "let mut it = vec![1, 2, 3].into_iter(); let mut copy = it.clone(); it.as_mut_slice()[0] = 9; format!(\"{:?} {:?}\", it.next(), copy.next())",
             "var it = vec(1, 2, 3).intoIter(); var copy = it.clone(); it.asMutSlice().set(0L, 9); return d(it.next()) + \" \" + d(copy.next());"),
    ]
    return found


TABLE = generate_cases.Table(TEST, VECTORS, cases(), "Copies of iterators, and cycle (tools/generators/generate_clone_cases.py).",
                             rust_prelude=RUST_PRELUDE + "fn map(d: &[i32]) -> BTreeMap<u32, Vec<i32>> { d.iter().map(|v| ((*v & 7) as u32, vec![*v])).collect() }\n", java_helpers=HELPERS)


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
