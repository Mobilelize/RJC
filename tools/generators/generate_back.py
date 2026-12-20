"""Cases for the adapters walked from the back (tools/generators/generate_iter.py, NEXT_BACK): every double-ended adapter
alone and every pair that Rust allows. No Java classes of its own.

One case walks one chain over several arrays with several mixes of next, next_back, nth and nth_back, also past the end.
Its text has every item, the size_hint after each step and the order in which the closures were called.
"""

import generate_cases
from generate_cases import Case
import generate_families as families

TEST = families.TEST.with_name("RustBackTest.java")
VECTORS = families.VECTORS.with_name("rust-back.tsv")
NEXT_BACK = "core::iter::DoubleEndedIterator::next_back"

RUST_PRELUDE = r"""
use std::{cell::RefCell, fmt::Debug};
thread_local! { static LOG: RefCell<String> = RefCell::new(String::new()); }
fn seen(v: i32) -> i32 { LOG.with(|log| *log.borrow_mut() += &format!("<{v}>")); v }
fn flat(v: i32) -> Vec<i32> { seen(v); (0..v.rem_euclid(3)).map(|i| v * 10 + i).collect() }
fn peeked<I: Iterator>(it: I) -> std::iter::Peekable<I> { let mut it = it.peekable(); it.peek(); it }
const ARRAYS: [&[i32]; 5] = [&[], &[5], &[1, 2], &[4, 1, 2], &[3, 1, 2, 2, 7, -4, 6]];
const STEPS: [&str; 6] = ["BBBBBBBBB", "FBFBFBFBFB", "BBFFFFFFFB", "NBFNB", "nNFB", "FFFFFFFFFB"];
fn walks<I: DoubleEndedIterator>(make: impl Fn(&'static [i32]) -> I) -> String where I::Item: Debug {
    let mut out = String::new();
    for array in ARRAYS { for steps in STEPS {
        let mut it = make(array);
        for step in steps.chars() {
            let item = match step { 'F' => it.next(), 'B' => it.next_back(), 'n' => it.nth(1), _ => it.nth_back(1) };
            out += &format!("{item:?}{:?};", it.size_hint());
        }
    } }
    out + &LOG.with(|log| std::mem::take(&mut *log.borrow_mut()))
}
"""
HELPERS = r"""
    private static final StringBuilder LOG = new StringBuilder();
    private static final int[][] ARRAYS = {{}, {5}, {1, 2}, {4, 1, 2}, {3, 1, 2, 2, 7, -4, 6}};
    private static final String[] STEPS = {"BBBBBBBBB", "FBFBFBFBFB", "BBFFFFFFFB", "NBFNB", "nNFB", "FFFFFFFFFB"};

    private static int seen(int v) {
        LOG.append('<').append(v).append('>');
        return v;
    }

    private static VecI32 vec(int... all) {
        var vec = new VecI32();
        for (int one : all) vec.push(one);
        return vec;
    }

    private static VecI32 flat(int v) {
        seen(v);
        var vec = new VecI32();
        for (int i = 0; i < Math.floorMod(v, 3); i++) vec.push(v * 10 + i);
        return vec;
    }

    private static <T, I extends Iterator<T, I>> Peekable<T, I> peeked(I it) {
        Peekable<T, I> made = it.peekable();
        made.peek();
        return made;
    }

    private static String walks(java.util.function.Function<int[], DoubleEndedIterator<?, ?>> make) {
        LOG.setLength(0);
        var out = new StringBuilder();
        for (int[] array : ARRAYS) {
            for (String steps : STEPS) {
                DoubleEndedIterator<?, ?> it = make.apply(array);
                for (char step : steps.toCharArray()) {
                    Option<?> item = step == 'F' ? it.next() : step == 'B' ? it.nextBack() : step == 'n' ? it.nth(1L) : it.nthBack(1L);
                    out.append(d(item)).append(d(it.sizeHint())).append(';');
                }
            }
        }
        return out.append(LOG).toString();
    }
"""

# (name, Rust, Java with @ for the chain so far, needs an exact length, keeps it, "i32" items only)
STEPS = [
    ("map", ".map(|v| seen(v) * 3)", "@.map(v -> seen(v) * 3)", False, True, True),
    ("filter", ".filter(|v| seen(*v) % 2 != 0)", "@.filter(v -> seen(v) % 2 != 0)", False, False, True),
    ("filter_map", ".filter_map(|v| if seen(v) > 1 { Some(v - 1) } else { None })",
     "@.filterMap(v -> seen(v) > 1 ? Option.some(v - 1) : Option.<Integer>none())", False, False, True),
    ("inspect", ".inspect(|v| { seen(*v); })", "@.inspect(v -> seen(v))", False, True, True),
    ("fuse", ".fuse()", "@.fuse()", False, True, False),
    ("peekable", ".peekable()", "@.peekable()", False, True, False),
    ("peeked", None, "peeked(@)", False, True, False),
    ("chain", ".chain(vec![9, 8])", "@.chain(vec(9, 8))", False, False, True),
    ("enumerate", ".enumerate()", "@.enumerate()", True, True, False),
    ("skip", ".skip(2)", "@.skip(2L)", True, True, False),
    ("take", ".take(3)", "@.take(3L)", True, True, False),
    ("step_by", ".step_by(2)", "@.stepBy(2L)", True, True, False),
    ("flat_map", ".flat_map(flat)", "@.flatMap(v -> flat(v))", False, False, True),
    ("flatten", ".map(flat).flatten()", "Iterator.flatten(@.map(v -> flat(v)))", False, False, True),
    ("rev", ".rev()", "@.rev()", False, True, False),
]


def cases():
    found = [Case(NEXT_BACK, name, f"walks(|d| {rust})", f"return walks(d -> {java});")
             for name, rust, java in (("copied", "d.iter().copied()", "vec(d).intoIter().copied()"),
                                      ("cloned", "d.iter().cloned()", "vec(d).intoIter().cloned()"))]
    for chain in [[step] for step in STEPS] + [[first, second] for first in STEPS for second in STEPS]:
        rust, java, exact, plain = "d.to_vec().into_iter()", "vec(d).intoIter()", True, True
        for name, rust_step, java_step, needs, keeps, numbers in chain:
            if needs and not exact or numbers and not plain:
                break
            rust = f"peeked({rust})" if rust_step is None else rust + rust_step
            java = java_step.replace("@", java)
            exact, plain = exact and keeps, plain and name != "enumerate"
        else:
            found.append(Case(NEXT_BACK, " then ".join(step[0] for step in chain), f"walks(|d| {rust})", f"return walks(d -> {java});"))
    return found


TABLE = generate_cases.Table(TEST, VECTORS, cases(), "The adapters of iterators walked from both ends (tools/generators/generate_back.py).",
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
