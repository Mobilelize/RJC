"""Generate Rust's get_disjoint_mut: N mutable borrows into one slice or one HashMap at once.

rust-src 1.94.1 core/src/slice/mod.rs 4998 (`slice::get_disjoint_mut`), 5470-5487
(`get_disjoint_check_valid`: for each index in order, IndexOutOfBounds if it is not in bounds, then
OverlappingIndices if it overlaps an earlier one), 5505-5521 (`GetDisjointMutError` and its Display),
5567-5605 (the index types: usize, Range<usize>, RangeInclusive<usize>). hashbrown 0.16.1
src/raw/mod.rs 1313-1330 (std's HashMap::get_disjoint_mut, std/src/collections/hash/map.rs 1134):
every key is looked up first, then two keys that found the same bucket panic with "duplicate keys
found"; a key that is absent gives None, as often as it is repeated.

Java form. Rust's `[I; N]` argument is a Java varargs array, and its `[&mut T; N]` result a Java
array: of Places for elements and map values (D-2026-12-09-20), of SliceMut views for ranges. The
const generic N is the array's length. Each index type is one overload of the same Java name,
tagged with its instance (`::<usize>`).

Also Rust's accessors of the ranges the overloads take: Range's public fields start and end, and
RangeInclusive's start, end and into_inner (core/src/ops/range.rs).

Called by tools/generate_families.py and the slice, hash and source generators; no command line of
its own.
"""

import generate_cases
from generate_cases import Case
import generate_families as families

TEST = families.TEST.with_name("RustDisjointTest.java")
VECTORS = families.VECTORS.with_name("rust-disjoint.tsv")
SLICE_ITEM = "slice::get_disjoint_mut"
MAP_ITEM = "std::collections::HashMap::get_disjoint_mut"
ERROR = "core::slice::GetDisjointMutError"
ARRAY = "Rust's [I; N] is a Java varargs array and [&mut T; N] a Java array, whose length is N"

ERROR_CLASS = f"""{families.HEADER}package dev.rjc.rust;

import dev.rjc.upstream.Rust;

/**
 * Rust's {{@code {ERROR}}}: why {{@code get_disjoint_mut}} refused its indices (rust-src 1.94.1
 * core/src/slice/mod.rs 5505-5521). The constants are in Rust's declaration order; {{@code toString}}
 * is Rust's Debug text.
 */
@Rust("{ERROR}")
public enum GetDisjointMutError {{
    /** {{@code {ERROR}::IndexOutOfBounds}}. */
    @Rust("#IndexOutOfBounds")
    IndexOutOfBounds,
    /** {{@code {ERROR}::OverlappingIndices}}. */
    @Rust("#OverlappingIndices")
    OverlappingIndices;

    /** Rust's Display text (mod.rs 5515-5521). Not a Rust function: the text that Display::fmt writes. */
    public String display() {{
        return this == IndexOutOfBounds ? "an index is out of bounds" : "there were overlapping indices";
    }}
}}
"""

# Index type -> (Java parameter class, the instance tag, in bounds, overlapping with `other`, the view).
# The bounds and the overlap are Rust's GetDisjointMutIndex (mod.rs 5567-5605), unsigned.
LT = "Long.compareUnsigned({a}, {b}) < 0"
LE = "Long.compareUnsigned({a}, {b}) <= 0"
INDEXES = {
    "usize": ("long", "::<usize>", LT.format(a="i", b="length"), "i == other"),
    "Range<usize>": ("RangeUSize", "::<Range<usize>>",
                     f"{LE.format(a='i.start()', b='i.end()')} && {LE.format(a='i.end()', b='length')}",
                     f"{LT.format(a='i.start()', b='other.end()')} && {LT.format(a='other.start()', b='i.end()')}"),
    "RangeInclusive<usize>": ("RangeInclusiveUSize", "::<RangeInclusive<usize>>",
                              f"{LE.format(a='i.start()', b='i.end()')} && {LT.format(a='i.end()', b='length')}",
                              f"{LE.format(a='i.start()', b='other.end()')} && {LE.format(a='other.start()', b='i.end()')}"),
}


def slice_members(t, mut_class):
    """The three overloads in the class of &mut [t]."""
    out = []
    for index, (java, instance, bounds, overlapping) in INDEXES.items():
        if java == "long":
            result, made = f"Place<{t.wrapper}>[]", "new Place[indices.length]"
            view = "int at = offset + (int) indices[n];\n            views[n] = Place.of(() -> data[at], value -> data[at] = value);"
        else:
            result, made = f"{mut_class}[]", f"new {mut_class}[indices.length]"
            # The slice Rust's SliceIndex gives: start..end, start..=end (an exhausted one from end + 1).
            start = "indices[n].start()" if java == "RangeUSize" else "(indices[n].exhausted() ? indices[n].end() + 1 : indices[n].start())"
            end = "indices[n].end()" if java == "RangeUSize" else "indices[n].end() + 1"
            view = f"int from = (int) {start};\n            views[n] = new {mut_class}(data, offset + from, (int) {end} - from);"
        out.append(f"""    /**
     * {{@code {SLICE_ITEM}}} with {{@code {index}}} indices: N mutable views at once, or the first
     * {{@code GetDisjointMutError}} in Rust's order.
     */
    @Rust(value = "{SLICE_ITEM}", part = "&mut [{t.rust}]", instance = "{instance}", adapted = "{ARRAY}")
    @SuppressWarnings("unchecked")
    public Result<{result}, GetDisjointMutError> getDisjointMut({java}... indices) {{
        for (int n = 0; n < indices.length; n++) {{
            {java} i = indices[n];
            if (!({bounds})) return Result.err(GetDisjointMutError.IndexOutOfBounds);
            for (int m = 0; m < n; m++) {{
                {java} other = indices[m];
                if ({overlapping}) return Result.err(GetDisjointMutError.OverlappingIndices);
            }}
        }}
        {result} views = {made};
        for (int n = 0; n < indices.length; n++) {{
            {view}
        }}
        return Result.ok(views);
    }}
""")
    return "\n" + "\n".join(out)


def map_members(t):
    """HashMap<t, V>::get_disjoint_mut: hashbrown looks every key up, then panics on two present equal keys."""
    return f"""
    /**
     * {{@code {MAP_ITEM}}}: a Place for the value of each key, or None for an absent key; two equal
     * keys that are present panic, as hashbrown does.
     */
    @Rust(value = "#get_disjoint_mut", part = "HashMap<{t.rust}>", adapted = "{ARRAY}")
    @SuppressWarnings("unchecked")
    public Option<Place<V>>[] getDisjointMut({t.carrier}... ks) {{
        boolean[] found = new boolean[ks.length];
        for (int n = 0; n < ks.length; n++) {{
            found[n] = map.containsKey(ks[n]);
            for (int m = 0; m < n; m++) if (found[n] && found[m] && ks[m] == ks[n]) throw new Panic("duplicate keys found");
        }}
        Option<Place<V>>[] places = new Option[ks.length];
        for (int n = 0; n < ks.length; n++) {{
            {t.wrapper} k = ks[n];
            places[n] = found[n] ? Option.some(Place.of(() -> map.get(k), value -> map.put(k, value))) : Option.none();
        }}
        return places;
    }}
"""


def range_members(t, inclusive):
    """Rust's accessors of Range (its public fields) and of RangeInclusive."""
    c, w = t.carrier, t.wrapper
    if not inclusive:
        return f"""
    /** Rust's public field {{@code start}}, which Java reads through a method. */
    @Rust(value = "#start", adapted = "a public field in Rust; the range is its own iterator here, so the field is read through a method")
    public {c} start() {{
        return start;
    }}

    /** Rust's public field {{@code end}}, which Java reads through a method. */
    @Rust(value = "#end", adapted = "a public field in Rust; the range is its own iterator here, so the field is read through a method")
    public {c} end() {{
        return end;
    }}
"""
    return f"""
    /**
     * {{@code core::ops::RangeInclusive::start}}: the start as given, also once the range is exhausted.
     */
    @Rust("#start")
    public {c} start() {{
        return start;
    }}

    /**
     * {{@code core::ops::RangeInclusive::end}}: the end as given, also once the range is exhausted.
     */
    @Rust("#end")
    public {c} end() {{
        return end;
    }}

    /**
     * {{@code core::ops::RangeInclusive::into_inner}}: (start, end), whether or not the range is exhausted.
     */
    @Rust(value = "#into_inner", adapted = "Rust moves the range; here it stays as it was")
    public Tuple2<{w}, {w}> intoInner() {{
        return new Tuple2<>(start, end);
    }}

    /** Whether the last value was taken: Rust's private field, which its slice index reads. Not a Rust function. */
    public boolean exhausted() {{
        return exhausted;
    }}
"""


# ---- native form --------------------------------------------------------------------------------
#
# The Java varargs are Rust's [I; N], and the result is Rust's [&mut T; N]: a local of the array,
# whose elements the compiler reads by index (RustRegionSource.ARRAYS). A function that takes
# varargs is named with its element type, because the three overloads have one parameter each.

def native_rows():
    rows, written = [], set()

    def add(owner, java_name, rust, source):
        rows.append(families.Row(f"dev.rjc.rust.{owner}", java_name, 1, True, True, rust, "" if rust in written else source, "rest"))
        written.add(rust)

    refused = f"core::result::Result<[{{0}}; N], {ERROR}>"
    for t in families.ELEMENTS:
        owner = f"SliceMut{t.java_class}"
        add(owner, "getDisjointMut<long>", "__rjc_slice_disjoint_places", families.wrapper(
            "__rjc_slice_disjoint_places", ["'a", "T", "const N: usize"], ["a0: &'a mut [T]", "a1: [i64; N]"],
            refused.format("<&'a mut T as RjcItem>::Java"),
            "a0.get_disjoint_mut(a1.map(|index| index as usize)).map(|places| places.map(|place| RjcItem::java(place)))", True)
            .replace(", JavaFault> {", ", JavaFault> where &'a mut T: RjcItem {", 1))
        for java, kind in (("RangeUSize", "Range"), ("RangeInclusiveUSize", "RangeInclusive")):
            rust = f"__rjc_slice_disjoint_{kind.lower()}"
            add(owner, f"getDisjointMut<{java}>", rust, families.wrapper(
                rust, ["T", "const N: usize"], ["a0: &mut [T]", f"a1: [core::ops::{kind}<usize>; N]"],
                refused.format("&mut [T]"), "a0.get_disjoint_mut(a1)", True))
    for t in families.INTEGERS:
        rust = f"__rjc_hashmap_disjoint_{t.rust}"
        carrier = families.carrier_type(families.rust_signature.parse_type(t.rust))
        add(families_map(t), f"getDisjointMut<{t.carrier}>", rust, families.wrapper(
            rust, ["V", "const N: usize"], [f"a0: &mut std::collections::HashMap<{t.rust}, V>", f"a1: [{carrier}; N]"],
            "[Option<&mut V>; N]", f"{{ let keys = a1.map(|key| key as {t.rust}); a0.get_disjoint_mut(keys.each_ref()) }}"
            if carrier != t.rust else "a0.get_disjoint_mut(a1.each_ref())", True))
    rows.append(families.Row("dev.rjc.rust.GetDisjointMutError", "display", 0, True, False, "__rjc_disjoint_error_display", families.wrapper(
        "__rjc_disjoint_error_display", [], [f"a0: {ERROR}"], "&'static str",
        f"match a0 {{ {ERROR}::IndexOutOfBounds => \"an index is out of bounds\", {ERROR}::OverlappingIndices => \"there were overlapping indices\" }}", False)))
    for name in ("IndexOutOfBounds", "OverlappingIndices"):
        rust = f"__rjc_disjoint_error_{name.lower()}"
        rows.append(families.Row("dev.rjc.rust.GetDisjointMutError", name, -1, False, False, rust,
                                 families.wrapper(rust, [], [], ERROR, f"{ERROR}::{name}", False)))
    return rows


# Clone but not Copy, as ParseIntError: rustc refuses a second use of a moved error.
NATIVE_TYPES = (("dev.rjc.rust.GetDisjointMutError", (ERROR, f"{ERROR}::IndexOutOfBounds", "copy")),)


# ---- tests --------------------------------------------------------------------------------------

DATA = [1, 2, 3, 4, 5]
USIZE_CASES = [[], [0], [1, 3], [3, 1, 4], [0, 5], [2, 2], [4, 9, 4], [1, 1, 9]]
RANGE_CASES = [[], [(0, 2)], [(0, 2), (2, 5)], [(1, 3), (2, 4)], [(3, 3), (2, 4)], [(4, 6)], [(3, 2)], [(0, 0), (0, 0)]]
INCLUSIVE_CASES = [[], [(0, 1)], [(0, 1), (2, 4)], [(1, 2), (2, 3)], [(4, 4)], [(4, 5)], [(3, 2)], [(0, 0), (1, 1), (0, 4)]]
MAP_KEYS = [[], [1], [1, 3], [3, 1, 9], [9, 9], [1, 1], [2, 9, 2]]


def cases():
    found = []
    for t in families.ELEMENTS:
        lit, jv = (lambda value, t=t: families.element_literal(t, value)), (lambda value, t=t: families.element_java(t, value))
        source = ", ".join(lit(value) for value in DATA)
        java_source = ", ".join(f"({t.carrier}) {jv(value)}" for value in DATA)
        writes = ", ".join(lit(40 + 10 * n) for n in range(3))
        java_writes = ", ".join(f"({t.carrier}) {jv(40 + 10 * n)}" for n in range(3))
        mut = f"SliceMut{t.java_class}"
        prefix = f"let mut v = [{source}]; let w = [{writes}]; "
        java_prefix = f"var v = {mut}.of({java_source}); {t.carrier}[] w = {{{java_writes}}}; "
        for indices in USIZE_CASES:
            label = f"{t.rust} usize [{','.join(map(str, indices))}]"
            array = ", ".join(f"{index}usize" for index in indices)
            found.append(Case(SLICE_ITEM, label,
                              prefix + f"let a: [usize; {len(indices)}] = [{array}]; let r = match v.get_disjoint_mut(a) {{ "
                              f"Ok(ps) => {{ let n = ps.len(); for (k, p) in ps.into_iter().enumerate() {{ *p = w[k]; }} format!(\"Ok({{}})\", n) }} "
                              f"Err(e) => format!(\"Err({{:?}})\", e) }}; format!(\"{{}} {{:?}}\", r, v)",
                              java_prefix + f"var r = v.getDisjointMut(new long[] {{{', '.join(f'{index}L' for index in indices)}}}); String s; "
                              f"if (r.isOk()) {{ var ps = r.unwrap(); for (int k = 0; k < ps.length; k++) ps[k].set(w[k]); s = \"Ok(\" + ps.length + \")\"; }} "
                              f"else s = \"Err(\" + r.unwrapErr() + \")\"; return s + \" \" + v;"))
        for kind, java_range, rust_op, ranges in (("Range", "RangeUSize", "..", RANGE_CASES),
                                                  ("RangeInclusive", "RangeInclusiveUSize", "..=", INCLUSIVE_CASES)):
            for spans in ranges:
                label = f"{t.rust} {kind} [{','.join(f'{a}{rust_op}{b}' for a, b in spans)}]"
                array = ", ".join(f"{a}usize{rust_op}{b}usize" for a, b in spans)
                java_array = ", ".join(f"new {java_range}({a}L, {b}L)" for a, b in spans)
                found.append(Case(SLICE_ITEM, label,
                                  prefix + f"let a: [core::ops::{kind}<usize>; {len(spans)}] = [{array}]; let r = match v.get_disjoint_mut(a) {{ "
                                  f"Ok(ps) => {{ let n: Vec<usize> = ps.iter().map(|p| p.len()).collect(); "
                                  f"for (k, p) in ps.into_iter().enumerate() {{ for x in p.iter_mut() {{ *x = w[k]; }} }} format!(\"Ok({{:?}})\", n) }} "
                                  f"Err(e) => format!(\"Err({{:?}})\", e) }}; format!(\"{{}} {{:?}}\", r, v)",
                                  java_prefix + f"var r = v.getDisjointMut(new {java_range}[] {{{java_array}}}); String s; "
                                  f"if (r.isOk()) {{ var ps = r.unwrap(); var n = new java.util.ArrayList<String>(); "
                                  f"for (int k = 0; k < ps.length; k++) {{ n.add(String.valueOf(ps[k].length)); for (long i = 0; i < ps[k].length; i++) ps[k].set(i, w[k]); }} "
                                  f"s = \"Ok([\" + String.join(\", \", n) + \"])\"; }} "
                                  f"else s = \"Err(\" + r.unwrapErr() + \")\"; return s + \" \" + v;"))
    for t in families.INTEGERS:
        for keys in MAP_KEYS:
            label = f"{t.rust} [{','.join(map(str, keys))}]"
            array = ", ".join(f"&{families.rust_literal(t, key)}" for key in keys)
            found.append(Case(MAP_ITEM, label,
                              f"let mut m: std::collections::HashMap<{t.rust}, i32> = [(1 as {t.rust}, 10), (2, 20), (3, 30)].into_iter().collect(); "
                              f"let a: [&{t.rust}; {len(keys)}] = [{array}]; "
                              f"let r: Vec<Option<i32>> = m.get_disjoint_mut(a).into_iter().map(|p| p.map(|x| {{ *x += 5; *x }})).collect(); "
                              f"let mut e: Vec<_> = m.into_iter().collect(); e.sort(); format!(\"{{:?}} {{:?}}\", r, e)",
                              f"var m = {families_map(t)}.<Integer>new_(); m.insert(({t.carrier}) 1, 10); m.insert(({t.carrier}) 2, 20); m.insert(({t.carrier}) 3, 30); "
                              f"var ps = m.getDisjointMut(new {t.carrier}[] {{{', '.join(f'({t.carrier}) {key}' for key in keys)}}}); "
                              f"var r = new java.util.ArrayList<String>(); for (var p : ps) r.add(d(p.map(x -> {{ x.set(x.get() + 5); return x.get(); }}))); "
                              f"return \"[\" + String.join(\", \", r) + \"] \" + sortedPairs(m.sorted());"))
    for label, start, end in (("3..=5", 3, 5), ("5..=3", 5, 3)):
        found.append(Case("core::ops::RangeInclusive::into_inner", label,
                          f"let mut r = {start}usize..={end}; let a = (*r.start(), *r.end()); r.next(); r.next(); r.next(); "
                          f"format!(\"{{:?}} {{:?}} {{:?}}\", a, (*r.start(), *r.end()), r.into_inner())",
                          f"var r = new RangeInclusiveUSize({start}L, {end}L); var a = new Tuple2<>(r.start(), r.end()); r.next(); r.next(); r.next(); "
                          f"return d(a) + \" \" + d(new Tuple2<>(r.start(), r.end())) + \" \" + d(r.intoInner());"))
    return found


def families_map(t):
    return "HashMap" + t.java_class     # generate_hash.map_class_name, which imports this module


JAVA_HELPERS = """
    /** {k: v, ...} in key order, as Rust's sorted Vec<(K, V)> prints it: [(k, v), ...]. */
    private static String sortedPairs(String sorted) {
        String inner = sorted.substring(1, sorted.length() - 1);
        if (inner.isEmpty()) return "[]";
        var out = new java.util.ArrayList<String>();
        for (String pair : inner.split(", ")) out.add("(" + pair.replace(": ", ", ") + ")");
        return "[" + String.join(", ", out) + "]";
    }
"""

def table():
    return generate_cases.Table(TEST, VECTORS, cases(), "Runs get_disjoint_mut of the slices and of HashMap, and RangeInclusive's accessors (tools/generators/generate_disjoint.py).",
                                java_helpers=JAVA_HELPERS)


class Generated:
    """What tools/generate_families.py needs: the error class, the test and the Rust program."""

    def __init__(self, items):
        for identifier in (SLICE_ITEM, MAP_ITEM, ERROR, "core::ops::RangeInclusive::into_inner"):
            if not families.usable(items, identifier) and items.get(identifier, {}).get("kind") != "enum":
                raise ValueError(f"{identifier} is not stable on every packaged target")
        self.table = table()
        self.files = {families.JAVA / "GetDisjointMutError.java": ERROR_CLASS, TEST: self.table.test_class()}
        self.rust_types = {"GetDisjointMutError": ERROR}
        self.rows, self.types = native_rows(), NATIVE_TYPES

    def rust_program(self):
        return self.table.rust_programs()
