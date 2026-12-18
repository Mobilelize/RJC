"""Cases for the order of iterator items (dev.rjc.runtime.support.ItemOrder): Iterator's cmp, partial_cmp, lt, le, gt, ge,
is_sorted, max and min on iterators whose items are unsigned integers carried in signed Java boxes, through the generic
iterator classes of the collections and the adapters that keep the items. No Java classes of its own: the functions are
the defaults of the Java Iterator interface (tools/generators/generate_iter.py, ORDERED).

Rust prints an unsigned item `as i32` (or i64), the Java value, so that the comparison of the two decides, not the printing.
A map's function returns a Java value: an int there is Rust's i32, also when it came from a u32 (the last cases).
"""

import generate_cases
from generate_cases import Case
import generate_families as families

TEST = families.TEST.with_name("RustOrderTest.java")
VECTORS = families.VECTORS.with_name("rust-order.tsv")
IT = "core::iter::Iterator::"

RUST_PRELUDE = r"""
use std::collections::{BTreeMap, BTreeSet, BinaryHeap, HashSet, LinkedList, VecDeque};
"""
HELPERS = r"""
    private static VecU32 u32s(int... all) {
        var vec = new VecU32();
        for (int one : all) vec.push(one);
        return vec;
    }

    private static VecI32 i32s(int... all) {
        var vec = new VecI32();
        for (int one : all) vec.push(one);
        return vec;
    }

    private static VecF64 f64s(double... all) {
        var vec = new VecF64();
        for (double one : all) vec.push(one);
        return vec;
    }

    private static VecDequeU16 u16s(char... all) {
        var deque = new VecDequeU16();
        for (char one : all) deque.pushBack(one);
        return deque;
    }

    private static BTreeMapU32<Integer> keyed(int... pairs) {
        var map = new BTreeMapU32<Integer>();
        for (int i = 0; i < pairs.length; i += 2) map.insert(pairs[i], pairs[i + 1]);
        return map;
    }

    private static BTreeSetU8 u8set(byte... all) {
        var set = new BTreeSetU8();
        for (byte one : all) set.insert(one);
        return set;
    }

    private static Tuple2<Bound<Long>, Bound<Long>> all() {
        return new Tuple2<>(Bound.unbounded(), Bound.unbounded());
    }
"""
BIG = "3_000_000_000u32"        # above i32::MAX: as a Java int it is negative
J_BIG = "(int) 3_000_000_000L"


def cases():
    found = [
        # A u32 vector's IntoIter behind adapters that keep the items.
        Case(IT + "max", "filter over IntoIter<u32>", f"format!(\"{{:?}}\", vec![{BIG}, 1, 7].into_iter().filter(|v| *v != 7).max().map(|v| v as i32))",
             f"return d(u32s({J_BIG}, 1, 7).intoIter().filter(v -> v != 7).max());"),
        Case(IT + "min", "take of rev of IntoIter<u32>", f"format!(\"{{:?}}\", vec![1u32, {BIG}, 9].into_iter().rev().take(2).min().map(|v| v as i32))",
             f"return d(u32s(1, {J_BIG}, 9).intoIter().rev().take(2L).min());"),
        Case(IT + "is_sorted", "skip(0) of IntoIter<u32>", f"format!(\"{{:?}} {{:?}}\", vec![1u32, {BIG}].into_iter().skip(0).is_sorted(), vec![{BIG}, 1].into_iter().fuse().is_sorted())",
             f"return d(u32s(1, {J_BIG}).intoIter().skip(0L).isSorted()) + \" \" + d(u32s({J_BIG}, 1).intoIter().fuse().isSorted());"),
        Case(IT + "cmp", "peekable of IntoIter<u32>", f"format!(\"{{:?}}\", vec![{BIG}].into_iter().peekable().cmp(vec![1u32]))",
             f"return d(u32s({J_BIG}).intoIter().peekable().cmp(u32s(1).intoIter()));"),
        # The generic iterator classes of collections of unsigned integers.
        Case(IT + "cmp", "keys of BTreeMap<u32, i32>", f"{{ let a = BTreeMap::from([(1u32, 0), ({BIG}, 0)]); let b = BTreeMap::from([(1u32, 0), (5, 0)]); format!(\"{{:?}} {{:?}}\", a.keys().cmp(b.keys()), b.keys().lt(a.keys())) }}",
             f"var a = keyed(1, 0, {J_BIG}, 0); var b = keyed(1, 0, 5, 0); return d(a.keys().cmp(b.keys())) + \" \" + d(b.keys().lt(a.keys()));"),
        Case(IT + "max", "iter of BTreeMap<u32, i32>", f"{{ let a = BTreeMap::from([(1u32, -4), ({BIG}, 6)]); format!(\"{{:?}}\", a.iter().max().map(|(k, v)| (*k as i32, *v))) }}",
             f"return d(keyed(1, -4, {J_BIG}, 6).iter().max());"),
        Case(IT + "max", "values of BTreeMap<u32, i32>", "{ let a = BTreeMap::from([(1u32, -4), (2, 6)]); format!(\"{:?}\", a.values().max()) }",
             "return d(keyed(1, -4, 2, 6).values().max());"),
        Case(IT + "is_sorted", "iter of BTreeSet<u8>", "format!(\"{:?} {:?}\", BTreeSet::from([200u8, 3]).iter().is_sorted(), BTreeSet::from([200u8, 3]).iter().step_by(1).max().map(|v| *v as i8))",
             "return d(u8set((byte) 200, (byte) 3).iter().isSorted()) + \" \" + d(u8set((byte) 200, (byte) 3).iter().stepBy(1L).max());"),
        Case(IT + "max", "iter of HashSet<u32>", f"format!(\"{{:?}}\", HashSet::from([{BIG}, 5]).iter().max().map(|v| *v as i32))",
             f"var set = new HashSetU32(); set.insert({J_BIG}); set.insert(5); return d(set.iter().max());"),
        Case(IT + "min", "iter of BinaryHeap<u8>", "format!(\"{:?}\", BinaryHeap::from([200u8, 3, 150]).iter().min().map(|v| *v as i8))",
             "var heap = new BinaryHeapU8(); heap.push((byte) 200); heap.push((byte) 3); heap.push((byte) 150); return d(heap.iter().min());"),
        Case(IT + "max", "iter of LinkedList<u64>", "format!(\"{:?}\", LinkedList::from([u64::MAX, 1]).iter().max().map(|v| *v as i64))",
             "var list = new LinkedListU64(); list.pushBack(-1L); list.pushBack(1L); return d(list.iter().max());"),
        Case(IT + "ge", "iter of VecDeque<u16>", "format!(\"{:?} {:?}\", VecDeque::from([40000u16, 1]).iter().ge(VecDeque::from([1u16]).iter()), VecDeque::from([40000u16, 1]).iter().rev().partial_cmp(VecDeque::from([1u16]).iter()))",
             "return d(u16s((char) 40000, (char) 1).iter().ge(u16s((char) 1).iter())) + \" \" + d(u16s((char) 40000, (char) 1).iter().rev().partialCmp(u16s((char) 1).iter()));"),
        Case(IT + "max", "drain of Vec<u32>", f"{{ let mut v = vec![1u32, {BIG}]; let m = v.drain(..).max(); format!(\"{{:?}}\", m.map(|v| v as i32)) }}",
             f"var v = u32s(1, {J_BIG}); return d(v.drain(all()).max());"),
        # Pairs: zip of u32 and i32, compared half by half.
        Case(IT + "max", "zip of IntoIter<u32> and IntoIter<i32>", f"format!(\"{{:?}}\", vec![1u32, {BIG}].into_iter().zip(vec![-1i32, -2]).max().map(|(a, b)| (a as i32, b)))",
             f"return d(u32s(1, {J_BIG}).intoIter().zip(i32s(-1, -2)).max());"),
        Case(IT + "lt", "enumerate of IntoIter<u32>", f"format!(\"{{:?}}\", vec![{BIG}].into_iter().enumerate().lt(vec![1u32].into_iter().enumerate()))",
             f"return d(u32s({J_BIG}).intoIter().enumerate().lt(u32s(1).intoIter().enumerate()));"),
        # Floats: partial orders only.
        Case(IT + "partial_cmp", "filter of IntoIter<f64> with NaN", "format!(\"{:?} {:?}\", vec![1.0f64, f64::NAN].into_iter().filter(|_| true).partial_cmp(vec![1.0f64, 2.0]), vec![1.0f64, f64::NAN].into_iter().skip(0).lt(vec![1.0f64, 2.0]))",
             "return d(f64s(1.0, Double.NaN).intoIter().filter(v -> true).partialCmp(f64s(1.0, 2.0).intoIter())) + \" \" + d(f64s(1.0, Double.NaN).intoIter().skip(0L).lt(f64s(1.0, 2.0).intoIter()));"),
        Case(IT + "is_sorted", "take of IntoIter<f64> with NaN", "format!(\"{:?}\", vec![1.0f64, f64::NAN, 2.0].into_iter().take(3).is_sorted())",
             "return d(f64s(1.0, Double.NaN, 2.0).intoIter().take(3L).isSorted());"),
        # Java values: what map's function returns is ordered as its Java type, as in native code, where it is that Rust type.
        Case(IT + "max", "map of IntoIter<u32> to its Java value", f"format!(\"{{:?}}\", vec![1u32, {BIG}].into_iter().map(|v| v as i32).max())",
             f"return d(u32s(1, {J_BIG}).intoIter().map(v -> v).max());"),
    ]
    return found


TABLE = generate_cases.Table(TEST, VECTORS, cases(), "The order of iterator items: unsigned sources through generic iterators (tools/generators/generate_order.py).",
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
