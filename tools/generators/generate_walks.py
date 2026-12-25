"""Generate the iterator types of Rust's collections and core::ops::Bound, which their range functions take.

Each Rust iterator type (alloc::collections::vec_deque::Iter, btree_map::Keys, hash_set::Union, ...)
is one generic Java class over its item type, holding a dev.rjc.runtime.support.Ends: the front and back of
the sequence it walks. The class has Rust's next, and next_back and len where Rust implements
DoubleEndedIterator and ExactSizeIterator for the type (checked against rust-src 1.94.1:
vec_deque/{iter,drain}.rs, binary_heap/mod.rs, btree/{set,map}.rs, std hash/{set,map}.rs). Every
other iterator function comes from the Java Iterator interface of tools/generators/generate_iter.py. The
collection functions that return these iterators are rules of their own generators.

The tests walk each returned iterator from both ends in turn where Rust's type is double-ended,
from the front otherwise, and sort the items of a hash iterator, whose order Rust does not specify.

A range function takes Rust's RangeBounds; here the pair (Bound<T>, Bound<T>), which is one. The
usize range of VecDeque follows core::slice::range (core/src/slice/index.rs 908); the key range of
BTreeSet and BTreeMap panics as search_tree_for_bifurcation (btree/search.rs 108-121) does.

Called by tools/generate_families.py and the collection generators; no command line of its own.
"""

import re
from dataclasses import dataclass

import generate_families as families
import generate_iter

JAVA = families.JAVA
BOUND = "core::ops::Bound"
BOUND_TEST = families.TEST.with_name("RustBoundTest.java")
BOUND_VECTORS = families.VECTORS.with_name("rust-bound.tsv")
ITERATOR, DOUBLE_ENDED, EXACT = "core::iter::Iterator", "core::iter::DoubleEndedIterator", "core::iter::ExactSizeIterator"


@dataclass(frozen=True)
class Walk:
    module: str         # the Rust module, alloc::collections::vec_deque
    name: str           # the Rust type, Iter
    java: str           # the Java class, VecDequeIter
    item: str           # Rust's item: T, &T, K, &K, V, &V, (&K, &V), (K, V)
    double_ended: bool
    exact: bool
    # Rust's size_hint for the type: "exact" (the length left), "given" (0 and an upper bound the
    # collection supplies, as Rust's ExtractIf types do), "rust-default" (Rust has none of its own,
    # so (0, None)), or "pending" (Rust computes it from the inner iterators of a set operation,
    # which the Java class does not keep yet; the class has Rust's default and the tests skip it), or
    # "computed" (both bounds supplied by the walk that takes Rust's steps, SetWalk).
    hint: str = ""

    @property
    def hint_kind(self):
        if self.hint:
            return self.hint
        if not self.exact:
            raise ValueError(f"{self.path}: an iterator of unknown length needs a size_hint kind")
        return "exact"

    @property
    def path(self):
        return f"{self.module}::{self.name}"

    @property
    def keyed(self):
        """A map's iterator: generic in K and V."""
        return "K" in self.item or "V" in self.item

    @property
    def sorted(self):
        """Rust does not say in which order a hash table gives its items."""
        return self.module.startswith("std::collections::hash")

    def java_item(self, key="T", value="V"):
        def one(text):
            java = value if text.replace("&mut", "").replace("&", "") == "V" else key
            return f"Place<{java}>" if text.startswith("&mut") else java
        bare = self.item.replace(" ", "")
        if bare.startswith("("):
            first, second = bare[1:-1].split(",")
            return f"Tuple2<{one(first)}, {one(second)}>"
        return one(bare)

    def parameters(self):
        return "K, V" if self.keyed else "T"


DEQUE, HEAP = "alloc::collections::vec_deque", "alloc::collections::binary_heap"
BSET, BMAP = "alloc::collections::btree_set", "alloc::collections::btree_map"
HSET, HMAP = "std::collections::hash_set", "std::collections::hash_map"
LIST = "alloc::collections::linked_list"
VEC = "alloc::vec"
OPTION, RESULT = "core::option", "core::result"
WALKS = [
    Walk(DEQUE, "Iter", "VecDequeIter", "&T", True, True),
    Walk(DEQUE, "Drain", "VecDequeDrain", "T", True, True),
    Walk(DEQUE, "IterMut", "VecDequeIterMut", "&mut T", True, True),
    Walk(BMAP, "IterMut", "BTreeMapIterMut", "(&K, &mut V)", True, True),
    Walk(BMAP, "ValuesMut", "BTreeMapValuesMut", "&mut V", True, True),
    Walk(BMAP, "RangeMut", "BTreeMapRangeMut", "(&K, &mut V)", True, False, "rust-default"),
    Walk(HMAP, "IterMut", "HashMapIterMut", "(&K, &mut V)", False, True),
    Walk(HMAP, "ValuesMut", "HashMapValuesMut", "&mut V", False, True),
    Walk(HEAP, "Iter", "BinaryHeapIter", "&T", True, True),
    Walk(HEAP, "Drain", "BinaryHeapDrain", "T", True, True),
    Walk(BSET, "Iter", "BTreeSetIter", "&T", True, True),
    Walk(BSET, "Range", "BTreeSetRange", "&T", True, False, "rust-default"),
    *(Walk(BSET, name, "BTreeSet" + name, "&T", False, False, "computed") for name in ("Union", "Intersection", "Difference", "SymmetricDifference")),
    Walk(BMAP, "Iter", "BTreeMapIter", "(&K, &V)", True, True),
    Walk(BMAP, "Keys", "BTreeMapKeys", "&K", True, True),
    Walk(BMAP, "Values", "BTreeMapValues", "&V", True, True),
    Walk(BMAP, "IntoKeys", "BTreeMapIntoKeys", "K", True, True),
    Walk(BMAP, "IntoValues", "BTreeMapIntoValues", "V", True, True),
    Walk(BMAP, "Range", "BTreeMapRange", "(&K, &V)", True, False, "rust-default"),
    Walk(HSET, "Iter", "HashSetIter", "&T", False, True),
    Walk(HSET, "Drain", "HashSetDrain", "T", False, True),
    *(Walk(HSET, name, "HashSet" + name, "&T", False, False, "computed") for name in ("Union", "Intersection", "Difference", "SymmetricDifference")),
    Walk(HMAP, "Iter", "HashMapIter", "(&K, &V)", False, True),
    Walk(HMAP, "Keys", "HashMapKeys", "&K", False, True),
    Walk(HMAP, "Values", "HashMapValues", "&V", False, True),
    Walk(HMAP, "IntoKeys", "HashMapIntoKeys", "K", False, True),
    Walk(HMAP, "IntoValues", "HashMapIntoValues", "V", False, True),
    Walk(HMAP, "Drain", "HashMapDrain", "(K, V)", False, True),
    Walk(LIST, "Iter", "LinkedListIter", "&T", True, True),
    Walk(LIST, "IterMut", "LinkedListIterMut", "&mut T", True, True),
    Walk(LIST, "ExtractIf", "LinkedListExtractIf", "T", False, False, "given"),
    Walk(BSET, "ExtractIf", "BTreeSetExtractIf", "T", False, False, "given"),
    Walk(VEC, "Drain", "VecDrain", "T", True, True),
    Walk(VEC, "ExtractIf", "VecExtractIf", "T", False, False, "given"),
    Walk(VEC, "Splice", "VecSplice", "T", True, True),
    Walk(BMAP, "ExtractIf", "BTreeMapExtractIf", "(K, V)", False, False, "given"),
    Walk(HSET, "ExtractIf", "HashSetExtractIf", "T", False, False, "given"),
    Walk(HMAP, "ExtractIf", "HashMapExtractIf", "(K, V)", False, False, "given"),
    # Option and Result walk their one payload (rust-src 1.94.1 core/src/option.rs 2476-2600, result.rs 1975-2104),
    # each double-ended, of known length and TrustedLen.
    *(Walk(module, name, prefix + java, item, True, True) for module, prefix in ((OPTION, "Option"), (RESULT, "Result"))
      for name, java, item in (("Iter", "Iter", "&T"), ("IterMut", "IterMut", "&mut T"), ("IntoIter", "IntoIter", "T"))),
]
INTO_WALKS = {
    "VecDeque": Walk(DEQUE, "IntoIter", "VecDequeIntoIter", "T", True, True),
    "BinaryHeap": Walk(HEAP, "IntoIter", "BinaryHeapIntoIter", "T", True, True),
    "BTreeSet": Walk(BSET, "IntoIter", "BTreeSetIntoIter", "T", True, True),
    "BTreeMap": Walk(BMAP, "IntoIter", "BTreeMapIntoIter", "(K, V)", True, True),
    "HashSet": Walk(HSET, "IntoIter", "HashSetIntoIter", "T", False, True),
    "HashMap": Walk(HMAP, "IntoIter", "HashMapIntoIter", "(K, V)", False, True),
    "LinkedList": Walk(LIST, "IntoIter", "LinkedListIntoIter", "T", True, True),
}
WALKS += INTO_WALKS.values()
BY_PATH = {walk.path: walk for walk in WALKS}
INTO = "core::iter::IntoIterator::into_iter"
# The iterators Rust makes TrustedLen (vec_deque/iter.rs 222, iter_mut.rs 286, into_iter.rs 260;
# btree/map.rs 1632-2302; btree/set.rs 1803, 1850; vec/drain.rs 250), and of them the
# TrustedRandomAccess ones (vec_deque/iter.rs 226, iter_mut.rs 290).
TRUSTED_LEN = {f"{DEQUE}::{name}" for name in ("Iter", "IterMut", "IntoIter")} \
    | {f"{BMAP}::{name}" for name in ("Iter", "IterMut", "IntoIter", "Keys", "Values", "ValuesMut", "IntoKeys", "IntoValues")} \
    | {f"{BSET}::Iter", f"{BSET}::IntoIter", f"{VEC}::Drain"} \
    | {f"{module}::{name}" for module in (OPTION, RESULT) for name in ("Iter", "IterMut", "IntoIter")}
TRUSTED_RANDOM_ACCESS = {f"{DEQUE}::Iter", f"{DEQUE}::IterMut"}
# Iterators whose Rust struct is the collection itself, which a function of Rust's takes back:
# vec_deque::IntoIter { inner: VecDeque } (vec_deque/into_iter.rs 20-33), which VecDeque's from_iter
# returns as it stands (spec_from_iter.rs 31-37). The Java iterator keeps that collection.
WRAPPED = {f"{DEQUE}::IntoIter"}
# How each collection gives up its elements to into_iter. {C} carrier, {X} class.
INTO_BODIES = {
    # Rust's IntoIter holds the deque and pops it at either end (vec_deque/into_iter.rs 43-210).
    "VecDeque": """var inner = new {X}(0);
        inner.data = data;
        inner.head = head;
        inner.length = length;
        data = new {C}[0];
        head = 0;
        length = 0;
        return new VecDequeIntoIter<>(Ends.popping(() -> inner.popFront().unwrap(), () -> inner.popBack().unwrap(), () -> inner.length), inner);""",
    "BinaryHeap": """settle();
        {C}[] items = data;
        int count = length;
        data = new {C}[0];
        length = 0;
        return new BinaryHeapIntoIter<>(Ends.indexed(index -> items[index], 0, count));""",
    "BTreeSet": """var taken = set;
        set = taken.fresh();
        return new BTreeSetIntoIter<>(Ends.counted(taken.iterator(), taken.descendingIterator(), taken.size()));""",
    "BTreeMap": """var taken = take();
        return new BTreeMapIntoIter<>(Ends.counted(Ends.mapped(taken.entrySet().iterator(), {X}::entry),
            Ends.mapped(taken.descendingMap().entrySet().iterator(), {X}::entry), taken.size()));""",
    "HashSet": """var taken = set;
        set = set.fresh();
        return new HashSetIntoIter<>(Ends.counted(taken.iterator(), null, taken.size()));""",
    "HashMap": """var taken = map;
        map = map.fresh();
        return new HashMapIntoIter<>(Ends.counted(Ends.mapped(taken.entrySet().iterator(), {X}::entry), null, taken.size()));""",
    "LinkedList": """Node first = head, last = tail;
        long count = length;
        head = null;
        tail = null;
        length = 0;
        return new LinkedListIntoIter<>(Ends.counted(Ends.mapped(forward(first), node -> node.value), Ends.mapped(backward(last), node -> node.value), count));""",
}


def pairs(body):
    """A rule for an OrderedMap: its iterators make the pairs of key and value themselves, without an entry object before."""
    return re.sub(r"Ends\.mapped\((\w+(?:\.descendingMap\(\))?)\.entrySet\(\)\.iterator\(\), \{[BX]\}::entry\)", r"\1.pairs(Tuple2::new)", body)


def into_clause(short, t):
    """The IntoIterator a collection class implements."""
    walk = INTO_WALKS[short]
    if walk.keyed:
        return f" implements IntoIterator<Tuple2<{t.wrapper}, V>, {walk.java}<{t.wrapper}, V>>"
    return f" implements IntoIterator<{t.wrapper}, {walk.java}<{t.wrapper}>>"


class IntoIterMember:
    """IntoIterator::into_iter of one collection class: a trait function, so not a row of the
    collection's own functions; the shared test machinery runs it like one."""

    def __init__(self, member_class, t):
        self.member_class, self.t = member_class, t
        self.short = member_class.SHORT
        self.walk = INTO_WALKS[self.short]
        self.identifier = f"{self.short}<{t.rust}>::into_iter"

    def java(self):
        t, walk = self.t, self.walk
        own = f"{walk.java}<{t.wrapper}, V>" if walk.keyed else f"{walk.java}<{t.wrapper}>"
        rule = INTO_BODIES[self.short]
        body = (pairs(rule) if self.short == "BTreeMap" else rule).replace("{C}", t.carrier).replace("{X}", self.member_class.class_of(t))
        return (f"    /**\n     * {{@code {INTO}}} for {{@code {self.short}<{t.rust}>}}: the iterator that owns the elements.\n     */\n"
                f'    @Rust(value = "{INTO}", part = "{self.short}<{t.rust}>", adapted = "Rust moves the collection into the iterator; here it is left empty")\n'
                f"    @Override public {own} intoIter() {{\n        {body}\n    }}\n")

    def rust_cases(self):
        import generate_deque as deque
        t = self.t
        literal = lambda value: families.element_literal(t, value)
        rows = ", ".join(f'("{deque.state_text(t, s)}", {s[0]}usize, {s[1]}usize, &[{", ".join(literal(e) for e in s[2])}] as &[{t.rust}])'
                         for s in self.member_class.states_of(t, False))
        return (f"    for &(t_v, c_v, p_v, i_v) in &[{rows}] {{\n"
                f"        let out = catch_unwind(AssertUnwindSafe(|| {{\n"
                f"            let v = make_{self.short.lower()}::<{t.rust}>(c_v, p_v, i_v, {literal(deque.GUARD)});\n"
                f"            let r = v.into_iter();\n            {rust_format(self.walk, t)}\n"
                f"        }})).unwrap_or_else(|_| String::from(\"panic\"));\n"
                f"        println!(\"{self.identifier}\\t{{}}\\t{{}}\", t_v, out);\n    }}\n")

    def java_case(self):
        j = self.t.java_class
        return (f'            case "{self.identifier}" -> guard(() -> {{ {self.member_class.java_type_of(self.t)} v = make{j}(a[0]); '
                f"var r = v.intoIter(); return {java_format(self.walk)}; }});\n")


def walk_of(result_text):
    """The iterator a Rust result type names, or None. The snapshot writes a few result types by
    their short name (btree_map::RangeMut), which is then unique among the iterators here."""
    name = result_text.split("<")[0].strip()
    if name in BY_PATH:
        return BY_PATH[name]
    found = [walk for walk in WALKS if walk.name == name]
    return found[0] if len(found) == 1 else None


def walk_impls(walk, items):
    """The trait implementations of Rust's type that the Java class provides: Iterator, and
    DoubleEndedIterator and ExactSizeIterator where the class has next_back and len, FusedIterator
    (an Ends, once exhausted, stays exhausted) and TrustedLen where trustedLen() says true."""
    traits = [ITERATOR] + ([DOUBLE_ENDED] if walk.double_ended else []) + ([EXACT] if walk.exact else [])
    found = families.impl_ids(items, walk.path, traits, required=traits)
    found += families.impl_ids(items, walk.path, ["core::iter::FusedIterator"] + (["core::iter::TrustedLen"] if walk.path in TRUSTED_LEN else []))
    return found


def iterator_class(walk, items):
    params, item = walk.parameters(), walk.java_item("K" if walk.keyed else "T")
    own = f"{walk.java}<{params}>"
    interface = "DoubleEndedIterator" if walk.double_ended else "Iterator"
    part = f"{walk.module.rsplit('::', 1)[1]}::{walk.name}"

    def method(tag, declaration, body):
        return (f"    /**\n     * {{@code {tag}}} for {{@code {walk.path}}}.\n     */\n"
                f'    @Rust(value = "{tag}", part = "{part}")\n    {declaration} {{\n        {body}\n    }}\n')

    take = lambda end: (f"Object item = ends.{end}();\n        "
                        f"return item == Ends.NOTHING ? Option.none() : Option.some(({item}) item);")
    methods = [method(f"{ITERATOR}::next", f'@SuppressWarnings("unchecked")\n    @Override public Option<{item}> next()', take("front"))]
    if walk.double_ended:
        methods.append(method(f"{DOUBLE_ENDED}::next_back", f'@SuppressWarnings("unchecked")\n    @Override public Option<{item}> nextBack()', take("back")))
    if walk.exact:
        methods.append(method(f"{EXACT}::len", "public long len()", "return ends.remaining();"))
    hint = walk.hint_kind
    if hint == "exact":
        methods.append(method(f"{ITERATOR}::size_hint", "@Override public Tuple2<Long, Option<Long>> sizeHint()",
                              "return SizeHint.exact(ends.remaining());"))
    if hint == "given":
        methods.append(method(f"{ITERATOR}::size_hint", "@Override public Tuple2<Long, Option<Long>> sizeHint()",
                              "return SizeHint.of(0, Option.some(upper.getAsLong()));"))
    if hint == "computed":
        methods.append(method(f"{ITERATOR}::size_hint", "@Override public Tuple2<Long, Option<Long>> sizeHint()",
                              "return SizeHint.of(lower.getAsLong(), Option.some(upper.getAsLong()));"))
    if walk.path in TRUSTED_LEN:
        methods.append(generate_iter.trust_methods("true", "true" if walk.path in TRUSTED_RANDOM_ACCESS else None).lstrip("\n"))
    # The ends know the order of the collection's elements or keys (unsigned in a collection of u32): an item that is an
    # element or a key has it; a value has Java's; an entry pairs the two (generate_iter.ORDER_OF does the same for adapters).
    plain = re.sub(r"&(?:mut )?", "", walk.item).replace(" ", "")
    order = {"T": "ends.order()", "K": "ends.order()", "(K,V)": "ItemOrder.pair(ends.order(), ItemOrder.JAVA)"}.get(plain)
    if order:
        methods.append(f"""    /** The order of the items: the collection's order of its {'keys' if 'K' in plain else 'elements'}. Not a Rust function. */
    @Override public ItemOrder itemOrder() {{
        return {order};
    }}
""")
    methods.append(generate_iter.each_method(item, "return ends.each(step);").lstrip("\n"))
    wrapped = walk.path in WRAPPED
    if wrapped:
        methods.append("""    /**
     * The collection Rust's iterator is made of, which Rust's {@code from_iter} takes back as it
     * stands; null if the iterator was made over ends alone. Not a Rust function.
     */
    public Object origin() {
        return origin;
    }
""")
    given = hint == "given"
    computed = hint == "computed"
    field = ("\n    private final java.util.function.LongSupplier upper;" if given
             else "\n    private final java.util.function.LongSupplier lower;\n    private final java.util.function.LongSupplier upper;" if computed else "")
    parameter = (", java.util.function.LongSupplier upper" if given
                 else ", java.util.function.LongSupplier lower, java.util.function.LongSupplier upper" if computed else "")
    statement = ("\n        this.upper = upper;" if given else "\n        this.lower = lower;\n        this.upper = upper;" if computed else "")
    pending = ("\n *\n * <p>Rust's {@code size_hint} for this type is computed from the inner iterators of the set\n"
               " * operation, which this class does not keep yet: it has Iterator's default, {@code (0, None)}.") if hint == "pending" else ""
    kinds = (["double-ended"] if walk.double_ended else []) + (["of known length"] if walk.exact else [])
    return f"""{families.HEADER}package dev.rjc.rust;

import dev.rjc.runtime.support.Ends;
import dev.rjc.runtime.support.ItemOrder;
import dev.rjc.runtime.Option;
import dev.rjc.runtime.Place;
import dev.rjc.upstream.Rust;

/**
 * Rust's {{@code {walk.path}}}: an iterator{' ' + ' and '.join(kinds) if kinds else ''} whose items are Rust's
 * {{@code {walk.item}}}, here {{@code {item}}}. The collection function that returns it is in the
 * collection's class; the iterator reads the collection, which Rust does not let change meanwhile.{pending}
 */
{families.rust_tag([walk.path] + walk_impls(walk, items), "generic in the item: Java has no associated type, and a reference to an item is the item")}
public final class {own} implements {interface}<{item}, {own}> {{
    private final Ends<{item}> ends;{field}{"" if not wrapped else chr(10) + "    private final Object origin;"}

    /** The iterator over the given ends{" and the upper bound of size_hint" if given else " and the bounds of size_hint" if computed else ""}. Not a Rust function. */
    public {walk.java}(Ends<{item}> ends{parameter}) {{
        this.ends = ends;{statement}{"" if not wrapped else chr(10) + "        this.origin = null;"}
    }}
{"" if not wrapped else f"""
    /** The iterator over the given ends, which take the items of the given collection. Not a Rust function. */
    public {walk.java}(Ends<{item}> ends, Object origin) {{
        this.ends = ends;
        this.origin = origin;
    }}
"""}
{chr(10).join(methods)}}}
"""


def add_instances(rules):
    """Teach a translator the iterator types and Bound, for every element type."""
    rules.classes[BOUND] = rules.classes["Bound"] = "Bound"
    rules.classes["alloc::collections::TryReserveError"] = "TryReserveError"
    rules.places = True
    import generate_entries
    generate_entries.add_instances(rules)
    for t in families.ELEMENTS:
        # R is the pair of Bounds a range function takes, as the collection generators fix it.
        keys = f"(core::ops::Bound<{t.rust}>, core::ops::Bound<{t.rust}>)"
        for walk in WALKS:
            base = f"{t.rust}, V" if walk.keyed else t.rust
            java = f"{walk.java}<{t.wrapper}, V>" if walk.keyed else f"{walk.java}<{t.wrapper}>"
            for name in (walk.path, walk.name):
                for rest in ("", ", A", ", S", ", S, A", ", F, A", f", {keys}, F, A"):
                    rules.instances.setdefault(f"{name}<{base}{rest}>", java)
    return rules


# ---- tests: how a returned iterator is shown ----------------------------------------------------

RUST_HELPERS = """fn walk_both<I: DoubleEndedIterator>(mut it: I, f: impl Fn(I::Item) -> String) -> String {
    let mut out = Vec::new();
    let mut front = true;
    loop {
        match if front { it.next() } else { it.next_back() } {
            Some(item) => out.push(f(item)),
            None => break,
        }
        front = !front;
    }
    out.join(";")
}

fn walk_front<I: Iterator>(it: I, f: impl Fn(I::Item) -> String) -> String {
    it.map(f).collect::<Vec<_>>().join(";")
}

fn walk_sorted<I: Iterator>(it: I, f: impl Fn(I::Item) -> String) -> String {
    let mut out: Vec<String> = it.map(f).collect();
    out.sort();
    out.join(";")
}

"""


def rust_format(walk, t):
    """Rust that shows the iterator `r`: its length if Rust knows it, then its items as walked."""
    shown = lambda expression: families.rust_shown(t, expression)
    bare = walk.item.replace(" ", "")
    closure = {
        "&T": f"|x: &{t.rust}| {shown('*x')}", "T": f"|x: {t.rust}| {shown('x')}",
        "&K": f"|x: &{t.rust}| {shown('*x')}", "K": f"|x: {t.rust}| {shown('x')}",
        "&V": "|v: &i32| v.to_string()", "V": "|v: i32| v.to_string()",
        "(&K,&V)": f"|(k, v): (&{t.rust}, &i32)| format!(\"{{}}|{{}}\", {shown('*k')}, v)",
        "(K,V)": f"|(k, v): ({t.rust}, i32)| format!(\"{{}}|{{}}\", {shown('k')}, v)",
        # A place is shown, then written with 5, so the state after the call shows the write.
        "&mutT": f"|x: &mut {t.rust}| {{ let s = {shown('*x')}; *x = {families.element_literal(t, 5)}; s }}",
        "&mutV": "|v: &mut i32| { let s = v.to_string(); *v = 5; s }",
        "(&K,&mutV)": f"|(k, v): (&{t.rust}, &mut i32)| {{ let s = format!(\"{{}}|{{}}\", {shown('*k')}, v); *v = 5; s }}",
    }[bare]
    how = "walk_sorted" if walk.sorted else "walk_both" if walk.double_ended else "walk_front"
    if walk.exact:
        rest = f"{{ let n = r.len(); format!(\"{{}}:{{}}\", n, {how}(r, f)) }}"
    else:
        rest = f"{how}(r, f)"
    # size_hint first; where the order of items is known, also the first item and size_hint after it.
    if walk.hint_kind == "pending":
        return f"{{ let f = {closure}; {rest} }}"
    if walk.sorted:
        return f"{{ let f = {closure}; let h0 = r.size_hint(); format!(\"{{:?}}#{{}}\", h0, {rest}) }}"
    if walk.hint_kind == "computed":       # size_hint before every item and at the end
        return (f"{{ let f = {closure}; let mut r = r; let mut out = Vec::new(); loop {{ let h = r.size_hint(); "
                f"match r.next() {{ Some(x) => out.push(format!(\"{{:?}} {{}}\", h, f(x))), "
                f"None => {{ out.push(format!(\"{{:?}}\", h)); break; }} }} }} out.join(\";\") }}")
    return (f"{{ let f = {closure}; let mut r = r; let h0 = r.size_hint(); let first = r.next().map(f).unwrap_or_default(); "
            f"let h1 = r.size_hint(); format!(\"{{:?}} {{:?}}#{{}}#{{}}\", h0, h1, first, {rest}) }}")


def java_format(walk):
    how = "walkSorted" if walk.sorted else "walkBoth" if walk.double_ended else "walkFront"
    rest = f'r.len() + ":" + {how}(r)' if walk.exact else f"{how}(r)"
    if walk.hint_kind == "pending":
        return rest
    if walk.sorted:
        return f'SizeHint.debug(r.sizeHint()) + "#" + {rest}'
    if walk.hint_kind == "computed":
        return "hintedAll(r)"
    return f"hintedFirst(r) + {rest}"


JAVA_HELPERS = """
    /** A place is shown, then written with 5 of its own type, as the Rust program writes it. */
    @SuppressWarnings("unchecked")
    private static String shownPlace(dev.rjc.runtime.Place<?> place) {
        Object value = place.get();
        String text = show(value);
        Object five = value instanceof Integer ? (Object) 5 : value instanceof Long ? (Object) 5L
            : value instanceof Short ? (Object) (short) 5 : value instanceof Byte ? (Object) (byte) 5
            : value instanceof Character ? (Object) (char) 5 : value instanceof Float ? (Object) 5f : (Object) 5d;
        ((dev.rjc.runtime.Place<Object>) place).set(five);
        return text;
    }

    private static String walkBoth(DoubleEndedIterator<?, ?> items) {
        var out = new java.util.ArrayList<String>();
        for (boolean front = true; ; front = !front) {
            Option<?> item = front ? items.next() : items.nextBack();
            if (item.isNone()) break;
            out.add(show(item.unwrap()));
        }
        return String.join(";", out);
    }

    /** size_hint, the first item and size_hint after it, as the Rust program shows them. */
    private static String hintedFirst(Iterator<?, ?> items) {
        String before = SizeHint.debug(items.sizeHint());
        Option<?> first = items.next();
        String shown = first.isNone() ? "" : show(first.unwrap());
        return before + " " + SizeHint.debug(items.sizeHint()) + "#" + shown + "#";
    }

    /** size_hint before every item and at the end, as the Rust program shows them. */
    private static String hintedAll(Iterator<?, ?> items) {
        var out = new java.util.ArrayList<String>();
        while (true) {
            String hint = SizeHint.debug(items.sizeHint());
            Option<?> item = items.next();
            if (item.isNone()) {
                out.add(hint);
                break;
            }
            out.add(hint + " " + show(item.unwrap()));
        }
        return String.join(";", out);
    }

    private static String walkFront(Iterator<?, ?> items) {
        var out = new java.util.ArrayList<String>();
        for (Option<?> item = items.next(); item.isSome(); item = items.next()) out.add(show(item.unwrap()));
        return String.join(";", out);
    }

    private static String walkSorted(Iterator<?, ?> items) {
        var out = new java.util.ArrayList<String>();
        for (Option<?> item = items.next(); item.isSome(); item = items.next()) out.add(show(item.unwrap()));
        java.util.Collections.sort(out);
        return String.join(";", out);
    }

    private static Tuple2<Bound<Long>, Bound<Long>> sizes(String label) {
        String[] ends = label.split("_");
        return new Tuple2<>(sizeBound(ends[0]), sizeBound(ends[1]));
    }

    private static Bound<Long> sizeBound(String text) {
        if (text.equals("U")) return Bound.unbounded();
        long value = Long.parseLong(text.substring(1));
        return text.charAt(0) == 'I' ? Bound.included(value) : Bound.excluded(value);
    }
"""


def java_key_helpers(t):
    j, w = t.java_class, t.wrapper
    return f"""
    private static Tuple2<Bound<{w}>, Bound<{w}>> keys{j}(String label) {{
        String[] ends = label.split("_");
        return new Tuple2<>(keyBound{j}(ends[0]), keyBound{j}(ends[1]));
    }}

    private static Bound<{w}> keyBound{j}(String text) {{
        if (text.equals("U")) return Bound.unbounded();
        {w} value = {families.java_parse(t.carrier, "text.substring(1)")};
        return text.charAt(0) == 'I' ? Bound.included(value) : Bound.excluded(value);
    }}
"""


# Bounds as test labels: U unbounded, I included, E excluded; start_end.
SIZE_BOUNDS = [f"{start}_{end}" for start in ("U", "I1", "E1", "I3") for end in ("U", "E3", "I2", "I9")]
KEY_BOUNDS = [f"{start}_{end}" for start in ("U", "I2", "E2", "I4") for end in ("U", "I4", "E4", "E2")]


def rust_bound(text, literal):
    if text == "U":
        return "Bound::Unbounded"
    return f"Bound::{'Included' if text[0] == 'I' else 'Excluded'}({literal(int(text[1:]))})"


def rust_bounds(t=None):
    """(label, Rust tuple) rows for a usize range, or a key range of element type t."""
    literal = (lambda value: f"{value}usize") if t is None else (lambda value: families.element_literal(t, value))
    labels = SIZE_BOUNDS if t is None else KEY_BOUNDS
    return [(label, f"({rust_bound(label.split('_')[0], literal)}, {rust_bound(label.split('_')[1], literal)})") for label in labels]


# ---- core::ops::Bound -----------------------------------------------------------------------------

def bound_class():
    return f"""{families.HEADER}package dev.rjc.rust;

import dev.rjc.upstream.Rust;
import java.util.Comparator;
import java.util.function.Function;

/**
 * Rust's {{@code core::ops::Bound}}: one end of a range, one record per variant. The range functions
 * of the collections take a pair of them, which is one of Rust's {{@code RangeBounds}}.
 */
@Rust(value = "{BOUND}", adapted = "the payload is a non-null Java reference")
public sealed interface Bound<T> permits Bound.Included, Bound.Excluded, Bound.Unbounded {{
    /** {{@code core::ops::Bound::Included}}. */
    @Rust("#Included")
    record Included<T>(T value) implements Bound<T> {{
        @Override public String toString() {{
            return "Included(" + value + ")";
        }}
    }}

    /** {{@code core::ops::Bound::Excluded}}. */
    @Rust("#Excluded")
    record Excluded<T>(T value) implements Bound<T> {{
        @Override public String toString() {{
            return "Excluded(" + value + ")";
        }}
    }}

    /** {{@code core::ops::Bound::Unbounded}}. */
    @Rust("#Unbounded")
    record Unbounded<T>() implements Bound<T> {{
        @Override public String toString() {{
            return "Unbounded";
        }}
    }}

    static <T> Bound<T> included(T value) {{
        return new Included<>(value);
    }}

    static <T> Bound<T> excluded(T value) {{
        return new Excluded<>(value);
    }}

    static <T> Bound<T> unbounded() {{
        return new Unbounded<>();
    }}

    /** The value of an included or excluded bound, null for an unbounded one. Not a Rust function. */
    static <T> T endpoint(Bound<T> bound) {{
        return bound instanceof Included<T> included ? included.value()
            : bound instanceof Excluded<T> excluded ? excluded.value() : null;
    }}

    /**
     * Whether {{@code value}} lies after {{@code end}}, the end of a range: the test by which Rust's
     * BTree {{@code extract_if}} stops (btree/map.rs 2050-2055). It panics for no pair of bounds. Not
     * a Rust function.
     */
    static <T> boolean past(Bound<T> end, T value, Comparator<? super T> order) {{
        if (end instanceof Included<T> included) return order.compare(value, included.value()) > 0;
        if (end instanceof Excluded<T> excluded) return order.compare(value, excluded.value()) >= 0;
        return false;
    }}

    /**
     * Rust's {{@code core::slice::range}} for a slice of the given length: the half-open range
     * {{@code {{start, end}}}} the two bounds select, or a panic where Rust panics. Not a stable Rust function.
     */
    static long[] sliceRange(Bound<Long> start, Bound<Long> end, long length) {{
        long last;
        if (end instanceof Included<Long> included) {{
            if (Long.compareUnsigned(included.value(), length) >= 0) throw new Panic("range end index out of range for slice");
            last = included.value() + 1;
        }} else if (end instanceof Excluded<Long> excluded) {{
            if (Long.compareUnsigned(excluded.value(), length) > 0) throw new Panic("range end index out of range for slice");
            last = excluded.value();
        }} else {{
            last = length;
        }}
        long first;
        if (start instanceof Excluded<Long> excluded) {{
            if (Long.compareUnsigned(excluded.value(), last) >= 0) throw new Panic("slice index starts after its end");
            first = excluded.value() + 1;
        }} else if (start instanceof Included<Long> included) {{
            if (Long.compareUnsigned(included.value(), last) > 0) throw new Panic("slice index starts after its end");
            first = included.value();
        }} else {{
            first = 0;
        }}
        return new long[] {{first, last}};
    }}

    /**
     * {{@code core::ops::Bound::as_ref}}: {{@code impl<T> const fn(&self) -> Bound<&T>}}.
     */
    @Rust(value = "#as_ref", adapted = "a reference to the value is the value: the same bound")
    default Bound<T> asRef() {{
        return this;
    }}

    /**
     * {{@code core::ops::Bound::cloned}}: {{@code impl<T: Clone> const fn(self) -> Bound<T>}} of a {{@code Bound<&T>}}.
     */
    @Rust(value = "#cloned", adapted = "a reference to the value is the value: the same bound")
    default Bound<T> cloned() {{
        return this;
    }}

    /**
     * {{@code core::ops::Bound::map}}: {{@code impl<T> fn<U, F: FnOnce(T) -> U>(self, f: F) -> Bound<U>}}.
     */
    @Rust("#map")
    default <U> Bound<U> map(Function<T, U> f) {{
        return this instanceof Included<T> included ? included(f.apply(included.value()))
            : this instanceof Excluded<T> excluded ? excluded(f.apply(excluded.value())) : unbounded();
    }}
}}
"""


BOUND_VALUES = [("I3", "Bound::Included(3i32)", "Bound.included(3)"), ("E3", "Bound::Excluded(3i32)", "Bound.excluded(3)"),
                ("U", "Bound::<i32>::Unbounded", "Bound.<Integer>unbounded()")]
BOUND_CALLS = [("map", "b.map(|x| x * 2 + 1)", "b.map(x -> x * 2 + 1)"), ("as_ref", "b.as_ref()", "b.asRef()"),
               ("cloned", "b.as_ref().cloned()", "b.asRef().cloned()"), ("debug", "b", "b")]


def bound_program():
    lines = "".join(f'    {{ let b = {rust}; println!("Bound::{name}\\t{label}\\t{{:?}}", {call}); }}\n'
                    for name, call, _ in BOUND_CALLS for label, rust, _ in BOUND_VALUES)
    return "#![allow(clippy::all)]\nuse std::ops::Bound;\n\nfn main() {\n" + lines + "}\n"


def bound_test():
    values = "".join(f'            case "{label}" -> {java};\n' for label, _, java in BOUND_VALUES)
    calls = "".join(f'                    case "Bound::{name}" -> String.valueOf({java});\n' for name, _, java in BOUND_CALLS)
    return f"""{families.HEADER}package dev.rjc.rust;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

/** Compares Bound's functions and Debug text with what rustc's program printed in rust-bound.tsv. */
class RustBoundTest {{
    @Test void boundAgreesWithRust() throws Exception {{
        int cases = 0;
        try (var reader = new BufferedReader(new InputStreamReader(
                RustBoundTest.class.getResourceAsStream("rust-bound.tsv"), StandardCharsets.UTF_8))) {{
            for (String line = reader.readLine(); line != null; line = reader.readLine()) {{
                String[] fields = line.split("\\t", -1);
                Bound<Integer> b = bound(fields[1]);
                String actual = switch (fields[0]) {{
{calls}                    default -> throw new AssertionError(line);
                }};
                assertEquals(fields[2], actual, line);
                cases++;
            }}
        }}
        assertEquals({len(BOUND_VALUES) * len(BOUND_CALLS)}, cases);
    }}

    private static Bound<Integer> bound(String label) {{
        return switch (label) {{
{values}            default -> throw new AssertionError(label);
        }};
    }}
}}
"""


# Walk classes that are Rust's own iterator in native code. The Java class's type arguments are the
# Rust type's: T for the iterators of &T, K and V for a map's Iter, Keys and Values (whose Java
# classes keep both, as Rust's types do). The initial value of a local is the iterator's Default,
# an empty iteration (stable since 1.70 to 1.83, all before 1.94).
NATIVE_WALKS = {"VecDequeIter": "std::collections::vec_deque::Iter<'_, {0}>",
                "BinaryHeapIter": "std::collections::binary_heap::Iter<'_, {0}>",
                "BTreeSetIter": "std::collections::btree_set::Iter<'_, {0}>",
                "HashSetIter": "std::collections::hash_set::Iter<'_, {0}>",
                "LinkedListIter": "std::collections::linked_list::Iter<'_, {0}>",
                "BTreeSetRange": "std::collections::btree_set::Range<'_, {0}>",
                "BTreeMapRange": "std::collections::btree_map::Range<'_, {0}, {1}>",
                **{f"{prefix}{name}": f"std::collections::{module}::{name}<'_, {{0}}, {{1}}>"
                   for prefix, module in (("BTreeMap", "btree_map"), ("HashMap", "hash_map")) for name in ("Iter", "Keys", "Values")}}
# A Drain has no Default: only a borrow of a collection makes one. A local of it starts without a
# value (NativeIr.RustValue.ASSIGNED for its initial value), and rustc checks it is assigned before use, as javac does.
NATIVE_DRAINS = {"VecDrain": "std::vec::Drain<'_, {0}>",
                 "VecDequeDrain": "std::collections::vec_deque::Drain<'_, {0}>",
                 "BinaryHeapDrain": "std::collections::binary_heap::Drain<'_, {0}>",
                 "HashSetDrain": "std::collections::hash_set::Drain<'_, {0}>",
                 "HashMapDrain": "std::collections::hash_map::Drain<'_, {0}, {1}>"}
# The iterators of &mut: each item is a Place, or a pair with one. The element or key is left to
# rustc: Java names its carrier (Integer for a u32). A local of one starts unassigned.
NATIVE_PLACES = {"VecDequeIterMut": "std::collections::vec_deque::IterMut<'_, _>",
                 "LinkedListIterMut": "std::collections::linked_list::IterMut<'_, _>",
                 "BTreeMapRangeMut": "std::collections::btree_map::RangeMut<'_, _, {1}>",
                 "OptionIterMut": "core::option::IterMut<'_, {0}>", "ResultIterMut": "core::result::IterMut<'_, {0}>",
                 # Iter of a Copy payload: the same one item by value (generate_option.NATIVE).
                 "OptionIter": "core::option::IntoIter<{0}>", "ResultIter": "core::result::IntoIter<{0}>",
                 "OptionIntoIter": "core::option::IntoIter<{0}>", "ResultIntoIter": "core::result::IntoIter<{0}>",
                 **{f"{prefix}{name}": f"std::collections::{module}::{name}<'_, _, {{1}}>"
                    for prefix, module in (("BTreeMap", "btree_map"), ("HashMap", "hash_map")) for name in ("IterMut", "ValuesMut")}}
# The iterators of two sets. The element is left to rustc as above, and none has a Default.
NATIVE_COMBINED = {f"{prefix}{name}": f"std::collections::{module}::{name}<'_, _{hasher}>"
                   for prefix, module, hasher in (("BTreeSet", "btree_set", ""),
                                                  ("HashSet", "hash_set", ", std::collections::hash_map::RandomState"))
                   for name in ("Union", "Intersection", "Difference", "SymmetricDifference")}
# An ExtractIf holds the closure of extract_if, whose type only rustc knows: every type argument is
# inferred. It has no Default either.
NATIVE_EXTRACTS = {"VecExtractIf": "std::vec::ExtractIf<'_, _, _>",
                   "LinkedListExtractIf": "std::collections::linked_list::ExtractIf<'_, _, _>",
                   "HashSetExtractIf": "std::collections::hash_set::ExtractIf<'_, _, _>",
                   "HashMapExtractIf": "std::collections::hash_map::ExtractIf<'_, _, _, _>",
                   "BTreeSetExtractIf": "std::collections::btree_set::ExtractIf<'_, _, _, _>",
                   "BTreeMapExtractIf": "std::collections::btree_map::ExtractIf<'_, _, _, _, _>"}
# A collection's IntoIter, which owns the collection's elements; its local starts unassigned too.
NATIVE_INTO = {walk.java: f"std::collections::{walk.path.split('::')[-2]}::IntoIter<{{0}}{', {1}' if walk.item == '(K, V)' else ''}>"
               for walk in INTO_WALKS.values()}
# Map projections are owned walks. Rust infers the key type from the moved map, because Java's
# generic key names only its carrier. The shared iterator rows convert items at the point of use.
MAP_PROJECTIONS = {f"{walk.path}<K, V, A>": (walk, f"std::collections::{walk.module.rsplit('::', 1)[-1]}::{walk.name}")
                   for walk in WALKS if walk.name in ("IntoKeys", "IntoValues")}
# The elements that a splice removed, which the wrapper gives as their own iterator (generate_vec.splice_row).
NATIVE_INTO["VecSplice"] = "std::vec::IntoIter<{0}>"
NATIVE_INTO.update({walk.java: f"{path}<_, {{1}}>"
                    for walk, path in MAP_PROJECTIONS.values()})


def map_projection_row(member, map_type, projection):
    """Move the map into std's own IntoKeys or IntoValues."""
    _, iterator = projection
    element = member.t.rust
    rust_name = f"__rjc_{member.java_class.lower()}_{member.name}"
    source = families.wrapper(rust_name, ["V"], [f"a0: {map_type}<{element}, V>"],
                              f"{iterator}<{element}, V>", f"a0.{member.name}()", False)
    return families.Row(f"dev.rjc.rust.{member.java_class}", member.translation.name, 0, True, False,
                        rust_name, source, True)


# The collections whose intoIter() native code calls: Rust's IntoIterator::into_iter, which moves
# the collection, as Vec's does (generate_sources.py).
INTO_COLLECTIONS = re.compile(r"std::collections::(VecDeque|BinaryHeap|BTreeSet|HashSet|LinkedList|BTreeMap|HashMap)<")
INTO_WRAPPER = families.wrapper("__rjc_collection_into_iter", ["C: IntoIterator"], ["a0: C"], "C::IntoIter", "a0.into_iter()", False)


def into_rows(types):
    """intoIter() of every native collection class in `types` (Java class -> (Rust type, ...))."""
    names = sorted(java for java, (rust, *_) in types if INTO_COLLECTIONS.match(rust))
    return [families.Row(java, "intoIter", 0, True, False, "__rjc_collection_into_iter", INTO_WRAPPER if index == 0 else "", True)
            for index, java in enumerate(names)]


def native_types():
    return tuple((f"dev.rjc.rust.{java}", (rust, "Default::default()", "owned")) for java, rust in NATIVE_WALKS.items()) \
        + tuple((f"dev.rjc.rust.{java}", (rust, "<assigned before use>", "owned"))
                for java, rust in {**NATIVE_DRAINS, **NATIVE_PLACES, **NATIVE_COMBINED, **NATIVE_INTO, **NATIVE_EXTRACTS}.items())


def native_rows():
    """next, next_back where the walk is double-ended, and len: the functions the class declares, so
    javac names it as the owner of the call. The other Iterator functions are the interface's rows."""
    import generate_iter
    rows = []
    walks = {walk.java: walk for walk in WALKS}
    rules = {"next": generate_iter.NATIVE_ITERATOR["next"],
             "nextBack": generate_iter.NATIVE_DOUBLE_ENDED["nextBack"],
             "len": (0, False, ["I: ExactSizeIterator"], ["a0: &I"], "i64", "a0.len() as i64")}
    for java in [*NATIVE_WALKS, *NATIVE_DRAINS, *NATIVE_PLACES, *NATIVE_COMBINED, *NATIVE_INTO, *NATIVE_EXTRACTS]:
        walk = walks[java]
        for java_name, (parameters, moves, generics, inputs, result, body) in rules.items():
            if java_name == "nextBack" and not walk.double_ended or java_name == "len" and not walk.exact:
                continue
            name = f"__rjc_{java.lower()}_{java_name.lower()}"
            rows.append(families.Row(f"dev.rjc.rust.{java}", java_name, parameters, True, True, name,
                                     families.wrapper(name, generics, inputs, result, body, True), moves))
    return rows


class Generated:
    """The iterator classes and Bound, for tools/generate_families.py."""

    def __init__(self, items):
        for walk in WALKS:
            if walk.path not in items:
                raise ValueError(f"{walk.path} is not in the snapshot")
        self.files = {JAVA / f"{walk.java}.java": iterator_class(walk, items) for walk in WALKS}
        self.files[JAVA / "Bound.java"] = bound_class()
        self.files[BOUND_TEST] = bound_test()
        self.rust_types = {walk.java: walk.path for walk in WALKS}
        self.rust_types["Bound"] = BOUND
        # next, next_back, len, and size_hint where the class has Rust's own.
        self.count = sum(1 + walk.double_ended + walk.exact + (walk.hint_kind in ("exact", "given", "computed")) for walk in WALKS) + 3
        self.rules = len(WALKS) + 1
        self.classes = len(WALKS) + 1
        self.rows, self.types = native_rows(), native_types()

    def rust_program(self):
        return bound_program()
