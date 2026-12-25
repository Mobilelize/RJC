"""Generate Rust's slice [T] for every integer element type, with tests against real Rust.

A Rust slice is only ever used behind a reference, so there are two Java classes per element type:
SliceI32 is `&[i32]` and SliceMutI32 is `&mut [i32]`. Both are views of a range of a Java array.
A function that takes `&self` is in both classes, because Rust lets a `&mut [T]` be used where a
`&[T]` is expected; a function that takes `&mut self` is only in the mutable class. A rule gives
the Java body once; the generator applies it to every element type.

Called by tools/generate_families.py; it has no command line of its own.
"""

import itertools
from dataclasses import dataclass

import generate_arrays
import generate_disjoint
import generate_families as families
import generate_iter
import generate_sources
import generate_vec
import rust_signature

# Not provided yet: name -> what it waits for (written into each slice class's @Rust(missing)).
MISSING = {"#element_offset": "compares the address of the element with the slice's (core/src/slice/mod.rs 5049); "
                             "a Java element is a value with no address",
           "#into_vec": "takes a Box<[T]>, which has no Java class: a Vec owns its elements, and toVec copies a slice"}
NOT_NATIVE = {}

JAVA = families.JAVA
TEST = families.TEST.with_name("RustSliceTest.java")
VECTORS = families.VECTORS.with_name("rust-slice.tsv")
SLICE = "slice"
ITER = "core::slice::Iter"
# Functions of a trait that the slice implements; the other rules are functions of the slice itself.
TRAIT = {"index": "core::ops::Index::index", "index_mut": "core::ops::IndexMut::index_mut",
         "eq": "core::cmp::PartialEq::eq", "ne": "core::cmp::PartialEq::ne"}
EQUALITY = ("eq", "ne")


def shared_class(integer):
    return "Slice" + integer.java_class


def mut_class(integer):
    return "SliceMut" + integer.java_class


def iter_class(integer):
    return "Iter" + integer.java_class


def slices():
    """Element type -> (class of &[T], class of &mut [T]), for the signature translator."""
    return {integer.rust: (shared_class(integer), mut_class(integer)) for integer in families.ELEMENTS}


def panic(message):
    return f'throw new Panic("{message}")'


def unsigned_sort(t):
    """Arrays.sort orders the signed carrier; flipping the sign bit before and after gives the unsigned order."""
    if t.signed or t.carrier == "char":
        return "Arrays.sort(data, offset, offset + length);"
    flip = ("for (int index = offset; index < offset + length; index++) "
            f"data[index] ^= {t.wrapper}.MIN_VALUE;")
    return f"{flip}\n        Arrays.sort(data, offset, offset + length);\n        {flip}"


def arrays_body(arrays, view, last):
    """as_chunks, or as_rchunks (last: the elements left over come first)."""
    rest, whole = ("offset", "offset + length - count * size") if last else ("offset + count * size", "offset")
    parts = [f"new {arrays}(data, {whole}, count, size)", f"new {view}(data, {rest}, length - count * size)"]
    return f"""if (n == 0) {panic('chunk size must be non-zero')};
        int size = SubSlice.size(n);
        int count = length / size;
        return new Tuple2<>({', '.join(reversed(parts) if last else parts)});"""


def end_body(view, at, skipped, result):
    """split_off_first and split_off_last: the element, and the slice without it in the place."""
    return f"""{view} slice = self.get();
        if (slice.length == 0) return Option.none();
        int at = {at};
        self.set(new {view}(slice.data, slice.offset + {skipped}, slice.length - 1));
        return {result};"""


def split_off_body(view):
    return f"""Bound<Long> start = range._0(), end = range._1();
        long at;
        if (start instanceof Bound.Unbounded && end instanceof Bound.Excluded) {{
            at = Bound.endpoint(end);
        }} else if (start instanceof Bound.Unbounded && end instanceof Bound.Included) {{
            at = Bound.endpoint(end) + 1;
            if (at == 0) return Option.none();
        }} else if (start instanceof Bound.Included && end instanceof Bound.Unbounded) {{
            at = Bound.endpoint(start);
        }} else {{
            {panic('split_off takes a range with one end: a.., ..b or ..=b')};
        }}
        {view} slice = self.get();
        if (Long.compareUnsigned(at, slice.length) > 0) return Option.none();
        var front = new {view}(slice.data, slice.offset, (int) at);
        var back = new {view}(slice.data, slice.offset + (int) at, slice.length - (int) at);
        boolean first = start instanceof Bound.Unbounded;
        self.set(first ? back : front);
        return Option.some(first ? front : back);"""


def select_body(sorted_by):
    """Rust leaves the elements on each side in no stated order; sorting them all is one such order."""
    return f"""if (Long.compareUnsigned(index, length) >= 0) {panic('partition_at_index index greater than length of slice')};
        {sorted_by};
        int at = offset + (int) index;
        return new Tuple3<>(new {{M}}(data, offset, (int) index), Place.<{{W}}>of(() -> data[at], value -> data[at] = value),
            new {{M}}(data, at + 1, length - (int) index - 1));"""


# Rust function -> rule(element type) giving the Java body. {C} is the element carrier, {S} the
# class of &[T], {M} the class of &mut [T], {I} the class of the iterator.
SHARED_RULES = {
    "len": lambda t: "return length;",
    "is_empty": lambda t: "return length == 0;",
    "first": lambda t: "return length == 0 ? Option.none() : Option.some(data[offset]);",
    "last": lambda t: "return length == 0 ? Option.none() : Option.some(data[offset + length - 1]);",
    "get": lambda t: "return Long.compareUnsigned(index, length) < 0 ? Option.some(data[offset + (int) index]) : Option.none();",
    "index": lambda t: f"""if (Long.compareUnsigned(index, length) >= 0) {panic('index out of bounds')};
        return data[offset + (int) index];""",
    "iter": lambda t: "return new {I}(data, offset, offset + length);",
    "contains": lambda t: """for (int index = 0; index < length; index++) {
            if (data[offset + index] == x) return true;
        }
        return false;""",
    "starts_with": lambda t: """if (needle.length > length) return false;
        for (int index = 0; index < needle.length; index++) {
            if (data[offset + index] != needle.data[needle.offset + index]) return false;
        }
        return true;""",
    "ends_with": lambda t: """if (needle.length > length) return false;
        for (int index = 0; index < needle.length; index++) {
            if (data[offset + length - needle.length + index] != needle.data[needle.offset + index]) return false;
        }
        return true;""",
    "is_sorted": lambda t: f"""for (int index = 1; index < length; index++) {{
            if ({t.compare('data[offset + index - 1]', 'data[offset + index]')} > 0) return false;
        }}
        return true;""",
    # impl PartialEq<[U]> for [T] (core/src/slice/cmp.rs 12 and 110 at 1.91.0): the lengths, then
    # the elements in order. Java's != on two floats is Rust's, so a NaN equals nothing.
    "eq": lambda t: """if (other.length != length) return false;
        for (int index = 0; index < length; index++) {
            if (data[offset + index] != other.data[other.offset + index]) return false;
        }
        return true;""",
    "ne": lambda t: "return !eq(other);",
    "split_at": lambda t: f"""if (Long.compareUnsigned(mid, length) > 0) {panic('mid > len')};
        return new Tuple2<>(new {{S}}(data, offset, (int) mid), new {{S}}(data, offset + (int) mid, length - (int) mid));""",
    "split_at_checked": lambda t: """if (Long.compareUnsigned(mid, length) > 0) return Option.none();
        return Option.some(new Tuple2<>(new {S}(data, offset, (int) mid), new {S}(data, offset + (int) mid, length - (int) mid)));""",
    # Rust's binary_search_by (core/src/slice/mod.rs 2970-3000 at 1.94.1): halve without an early
    # exit, keep base unless the middle is greater, then decide at base. Which of several equal
    # elements it finds follows from this, so the steps are Rust's.
    "binary_search": lambda t: f"""if (length == 0) return Result.err(0L);
        int size = length, base = 0;
        while (size > 1) {{
            int half = size / 2;
            int mid = base + half;
            if ({t.compare('data[offset + mid]', 'x')} <= 0) base = mid;
            size -= half;
        }}
        int order = {t.compare('data[offset + base]', 'x')};
        if (order == 0) return Result.ok((long) base);
        return Result.err((long) (base + (order < 0 ? 1 : 0)));""",
    "split_first": lambda t: "return length == 0 ? Option.none() : Option.some(new Tuple2<>(data[offset], new {S}(data, offset + 1, length - 1)));",
    "split_last": lambda t: "return length == 0 ? Option.none() : Option.some(new Tuple2<>(data[offset + length - 1], new {S}(data, offset, length - 1)));",
    "strip_prefix": lambda t: """if (!startsWith(prefix)) return Option.none();
        return Option.some(new {S}(data, offset + prefix.length, length - prefix.length));""",
    "strip_suffix": lambda t: """if (!endsWith(suffix)) return Option.none();
        return Option.some(new {S}(data, offset, length - suffix.length));""",
    # core/src/slice/mod.rs 1396 and 1443 at 1.94.1: the whole arrays of N elements, and the rest.
    "as_chunks": lambda t: arrays_body("{A}", "{S}", False),
    "as_rchunks": lambda t: arrays_body("{A}", "{S}", True),
    # core/src/slice/mod.rs 4695-4900: the receiver is a &mut to the slice reference, a Place here.
    "split_off": lambda t: split_off_body("{S}"),
    "split_off_first": lambda t: end_body("{S}", "slice.offset", 1, "Option.some(slice.data[at])"),
    "split_off_last": lambda t: end_body("{S}", "slice.offset + slice.length - 1", 0, "Option.some(slice.data[at])"),
    # Functions of [u8] only. Rust's ASCII whitespace is \t \n \x0C \r and space, not \x0B.
    "is_ascii": lambda t: """for (int index = 0; index < length; index++) {
            if (data[offset + index] < 0) return false;
        }
        return true;""",
    "eq_ignore_ascii_case": lambda t: """if (other.length != length) return false;
        for (int index = 0; index < length; index++) {
            if (asciiLower(data[offset + index]) != asciiLower(other.data[other.offset + index])) return false;
        }
        return true;""",
    "trim_ascii_start": lambda t: """int start = 0;
        while (start < length && asciiSpace(data[offset + start])) start++;
        return new {S}(data, offset + start, length - start);""",
    "trim_ascii_end": lambda t: """int end = length;
        while (end > 0 && asciiSpace(data[offset + end - 1])) end--;
        return new {S}(data, offset, end);""",
    "trim_ascii": lambda t: "return trimAsciiStart().trimAsciiEnd();",
    # Closures (rust-src 1.94.1 core/src/slice/mod.rs): binary_search_by 2970, by_key 3071 and
    # partition_point 4643 are the same search; is_sorted_by 4560 calls compare on each pair in order.
    "binary_search_by": lambda t: """if (length == 0) return Result.err(0L);
        int size = length, base = 0;
        while (size > 1) {
            int half = size / 2;
            int mid = base + half;
            if (f.apply(data[offset + mid]) != Ordering.Greater) base = mid;
            size -= half;
        }
        Ordering order = f.apply(data[offset + base]);
        if (order == Ordering.Equal) return Result.ok((long) base);
        return Result.err((long) (base + (order == Ordering.Less ? 1 : 0)));""",
    "binary_search_by_key": lambda t: """return binarySearchBy(k -> {
            int order = f.apply(k).compareTo(b);
            return order < 0 ? Ordering.Less : order > 0 ? Ordering.Greater : Ordering.Equal;
        });""",
    "partition_point": lambda t: """Result<Long, Long> found = binarySearchBy(x -> pred.test(x) ? Ordering.Less : Ordering.Greater);
        return found.isOk() ? found.ok().unwrap() : found.err().unwrap();""",
    "is_sorted_by": lambda t: """for (int index = 1; index < length; index++) {
            if (!compare.test(data[offset + index - 1], data[offset + index])) return false;
        }
        return true;""",
    "is_sorted_by_key": lambda t: "return iter().isSortedByKey(f);",
    # Fixed-size chunks (core/src/slice/mod.rs at 1.94.1): as_array 850 (len == N), first_chunk 327
    # (len >= N), last_chunk 509, split_first_chunk 387 (split_at_checked(N)), split_last_chunk 447.
    # Rust's const N is the argument n; the &[T; N] is a view of n elements.
    "as_array": lambda t: "return (long) length == n ? Option.some(new {S}(data, offset, length)) : Option.none();",
    "first_chunk": lambda t: "return Long.compareUnsigned(length, n) < 0 ? Option.none() : Option.some(new {S}(data, offset, (int) n));",
    "last_chunk": lambda t: "return Long.compareUnsigned(length, n) < 0 ? Option.none() : Option.some(new {S}(data, offset + length - (int) n, (int) n));",
    "split_first_chunk": lambda t: """if (Long.compareUnsigned(length, n) < 0) return Option.none();
        return Option.some(new Tuple2<>(new {S}(data, offset, (int) n), new {S}(data, offset + (int) n, length - (int) n)));""",
    "split_last_chunk": lambda t: """if (Long.compareUnsigned(length, n) < 0) return Option.none();
        return Option.some(new Tuple2<>(new {S}(data, offset, length - (int) n), new {S}(data, offset + length - (int) n, (int) n)));""",
    # alloc/src/slice.rs at 1.94.1: to_vec (372) copies into Vec::with_capacity(len); repeat (507)
    # returns Vec::new() for n == 0, else reserves len * n ("capacity overflow" past usize) and copies.
    "to_vec": lambda t: """{V} vector = {V}.withCapacity(length);
        vector.extendFromSlice(this);
        return vector;""",
    "repeat": lambda t: f"""if (n == 0) return new {{V}}();
        if (length != 0 && Long.compareUnsigned(n, Long.divideUnsigned(-1L, length)) > 0) {panic('capacity overflow')};
        {{V}} vector = {{V}}.withCapacity(length * n);
        for (long copy = 0; Long.compareUnsigned(copy, n) < 0 && length != 0; copy++) vector.extendFromSlice(this);
        return vector;""",
    # alloc/src/slice.rs 638 and 659: to_vec, then make_ascii_uppercase / make_ascii_lowercase.
    "to_ascii_uppercase": lambda t: """{C}[] copy = Arrays.copyOfRange(data, offset, offset + length);
        new {M}(copy, 0, length).makeAsciiUppercase();
        return new {S}(copy, 0, length).toVec();""",
    "to_ascii_lowercase": lambda t: """{C}[] copy = Arrays.copyOfRange(data, offset, offset + length);
        new {M}(copy, 0, length).makeAsciiLowercase();
        return new {S}(copy, 0, length).toVec();""",
}
# Functions that only some element types have: Rust implements them on [u8] alone.
ONLY = {name: ("u8",) for name in ("is_ascii", "eq_ignore_ascii_case", "trim_ascii_start", "trim_ascii_end", "trim_ascii",
                                   "make_ascii_lowercase", "make_ascii_uppercase", "to_ascii_uppercase", "to_ascii_lowercase")}
ASCII_HELPERS = """
    private static byte asciiLower(byte value) {
        return value >= 'A' && value <= 'Z' ? (byte) (value + 32) : value;
    }

    private static boolean asciiSpace(byte value) {
        return value == '\\t' || value == '\\n' || value == 0x0C || value == '\\r' || value == ' ';
    }
"""
PLACE_AT = "Option.some(Place.<{W}>of(() -> slice.data[at], value -> slice.data[at] = value))"
MUT_RULES = {
    "index_mut": lambda t: f"""if (Long.compareUnsigned(index, length) >= 0) {panic('index out of bounds')};
        data[offset + (int) index] = value;""",
    "swap": lambda t: f"""if (Long.compareUnsigned(a, length) >= 0 || Long.compareUnsigned(b, length) >= 0) {panic('index out of bounds')};
        {{C}} value = data[offset + (int) a];
        data[offset + (int) a] = data[offset + (int) b];
        data[offset + (int) b] = value;""",
    "reverse": lambda t: """for (int low = offset, high = offset + length - 1; low < high; low++, high--) {
            {C} value = data[low];
            data[low] = data[high];
            data[high] = value;
        }""",
    "fill": lambda t: "Arrays.fill(data, offset, offset + length, value);",
    "rotate_left": lambda t: f"""if (Long.compareUnsigned(mid, length) > 0) {panic('mid > len')};
        {{C}}[] rotated = new {{C}}[length];
        System.arraycopy(data, offset + (int) mid, rotated, 0, length - (int) mid);
        System.arraycopy(data, offset, rotated, length - (int) mid, (int) mid);
        System.arraycopy(rotated, 0, data, offset, length);""",
    "rotate_right": lambda t: f"""if (Long.compareUnsigned(k, length) > 0) {panic('k > len')};
        {{C}}[] rotated = new {{C}}[length];
        System.arraycopy(data, offset + length - (int) k, rotated, 0, (int) k);
        System.arraycopy(data, offset, rotated, (int) k, length - (int) k);
        System.arraycopy(rotated, 0, data, offset, length);""",
    "copy_from_slice": lambda t: f"""if (src.length != length) {panic('source slice length does not match destination slice length')};
        System.arraycopy(src.data, src.offset, data, offset, length);""",
    "sort_unstable": unsigned_sort,
    "split_at_mut": lambda t: f"""if (Long.compareUnsigned(mid, length) > 0) {panic('mid > len')};
        return new Tuple2<>(new {{M}}(data, offset, (int) mid), new {{M}}(data, offset + (int) mid, length - (int) mid));""",
    "split_at_mut_checked": lambda t: """if (Long.compareUnsigned(mid, length) > 0) return Option.none();
        return Option.some(new Tuple2<>(new {M}(data, offset, (int) mid), new {M}(data, offset + (int) mid, length - (int) mid)));""",
    # core/src/slice/mod.rs 4210 and 5386 at 1.94.1.
    "swap_with_slice": lambda t: f"""if (other.length != length) {panic('destination and source slices have different lengths')};
        for (int index = 0; index < length; index++) {{
            {{C}} value = data[offset + index];
            data[offset + index] = other.data[other.offset + index];
            other.data[other.offset + index] = value;
        }}""",
    "clone_from_slice": lambda t: f"""if (src.length != length) {panic('destination and source slices have different lengths')};
        System.arraycopy(src.data, src.offset, data, offset, length);""",
    # Rust's unstable sort leaves equal elements in an order it does not specify; this one keeps
    # them in place (a stable sort), which is one such order.
    "sort_unstable_by": lambda t: """{W}[] boxed = new {W}[length];
        for (int index = 0; index < length; index++) boxed[index] = data[offset + index];
        Arrays.sort(boxed, (a, b) -> {
            Ordering order = compare.apply(a, b);
            return order == Ordering.Less ? -1 : order == Ordering.Greater ? 1 : 0;
        });
        for (int index = 0; index < length; index++) data[offset + index] = boxed[index];""",
    "sort_unstable_by_key": lambda t: """{W}[] boxed = new {W}[length];
        for (int index = 0; index < length; index++) boxed[index] = data[offset + index];
        Arrays.sort(boxed, (a, b) -> f.apply(a).compareTo(f.apply(b)));
        for (int index = 0; index < length; index++) data[offset + index] = boxed[index];""",
    "fill_with": lambda t: "for (int index = offset; index < offset + length; index++) data[index] = f.get();",
    # The &mut forms of the fixed-size chunks (core/src/slice/mod.rs 357, 870, 539, 417, 477).
    "as_mut_array": lambda t: "return (long) length == n ? Option.some(new {M}(data, offset, length)) : Option.none();",
    "first_chunk_mut": lambda t: "return Long.compareUnsigned(length, n) < 0 ? Option.none() : Option.some(new {M}(data, offset, (int) n));",
    "last_chunk_mut": lambda t: "return Long.compareUnsigned(length, n) < 0 ? Option.none() : Option.some(new {M}(data, offset + length - (int) n, (int) n));",
    "split_first_chunk_mut": lambda t: """if (Long.compareUnsigned(length, n) < 0) return Option.none();
        return Option.some(new Tuple2<>(new {M}(data, offset, (int) n), new {M}(data, offset + (int) n, length - (int) n)));""",
    "split_last_chunk_mut": lambda t: """if (Long.compareUnsigned(length, n) < 0) return Option.none();
        return Option.some(new Tuple2<>(new {M}(data, offset, length - (int) n), new {M}(data, offset + length - (int) n, (int) n)));""",
    # alloc/src/slice.rs 131 and 247: a stable sort; for these elements equal ones are alike, and
    # Java's sort of objects is stable, so the keyed order is Rust's.
    "sort": unsigned_sort,
    "sort_by_key": lambda t: """{W}[] boxed = new {W}[length];
        for (int index = 0; index < length; index++) boxed[index] = data[offset + index];
        Arrays.sort(boxed, (a, b) -> f.apply(a).compareTo(f.apply(b)));
        for (int index = 0; index < length; index++) data[offset + index] = boxed[index];""",
    "as_chunks_mut": lambda t: arrays_body("{B}", "{M}", False),
    "as_rchunks_mut": lambda t: arrays_body("{B}", "{M}", True),
    "split_off_mut": lambda t: split_off_body("{M}"),
    "split_off_first_mut": lambda t: end_body("{M}", "slice.offset", 1, PLACE_AT),
    "split_off_last_mut": lambda t: end_body("{M}", "slice.offset + slice.length - 1", 0, PLACE_AT),
    "get_mut": lambda t: """if (Long.compareUnsigned(index, length) >= 0) return Option.none();
        int at = offset + (int) index;
        return Option.some(Place.<{W}>of(() -> data[at], value -> data[at] = value));""",
    "select_nth_unstable": lambda t: select_body("sortUnstable()"),
    "select_nth_unstable_by": lambda t: select_body("sortUnstableBy(compare)"),
    "select_nth_unstable_by_key": lambda t: select_body("sortUnstableByKey(f)"),
    # A &mut T into the slice is a Place over the element (core/src/slice/mod.rs first_mut, last_mut,
    # split_first_mut, split_last_mut at 1.94.1).
    "first_mut": lambda t: """if (length == 0) return Option.none();
        return Option.some(Place.<{W}>of(() -> data[offset], value -> data[offset] = value));""",
    "last_mut": lambda t: """if (length == 0) return Option.none();
        int last = offset + length - 1;
        return Option.some(Place.<{W}>of(() -> data[last], value -> data[last] = value));""",
    "split_first_mut": lambda t: """if (length == 0) return Option.none();
        return Option.some(new Tuple2<>(Place.<{W}>of(() -> data[offset], value -> data[offset] = value), new {M}(data, offset + 1, length - 1)));""",
    "split_last_mut": lambda t: """if (length == 0) return Option.none();
        int last = offset + length - 1;
        return Option.some(new Tuple2<>(Place.<{W}>of(() -> data[last], value -> data[last] = value), new {M}(data, offset, length - 1)));""",
    "make_ascii_lowercase": lambda t: """for (int index = offset; index < offset + length; index++) {
            if (data[index] >= 'A' && data[index] <= 'Z') data[index] += 32;
        }""",
    "make_ascii_uppercase": lambda t: """for (int index = offset; index < offset + length; index++) {
            if (data[index] >= 'a' && data[index] <= 'z') data[index] -= 32;
        }""",
}
# Functions with Rust's `const N: usize`: Java has no const generics, so N is the argument n (a
# compile-time constant in native code, which calls the function with ::<N>). Rust name -> the
# Java result, {S} and {M} as in the rules: an array [T; N] is a view of N elements.
CONST_N = {
    "as_array": "Option<{S}>", "first_chunk": "Option<{S}>", "last_chunk": "Option<{S}>",
    "split_first_chunk": "Option<Tuple2<{S}, {S}>>", "split_last_chunk": "Option<Tuple2<{S}, {S}>>",
    "as_mut_array": "Option<{M}>", "first_chunk_mut": "Option<{M}>", "last_chunk_mut": "Option<{M}>",
    "split_first_chunk_mut": "Option<Tuple2<{M}, {M}>>", "split_last_chunk_mut": "Option<Tuple2<{M}, {M}>>",
    "as_chunks": "Tuple2<{A}, {S}>", "as_rchunks": "Tuple2<{S}, {A}>",
    "as_chunks_mut": "Tuple2<{B}, {M}>", "as_rchunks_mut": "Tuple2<{M}, {B}>", "array_windows": "ArrayWindows<{S}>",
}
# Functions whose receiver is `self: &mut &'a Self` or `self: &mut &'a mut Self`: they shorten the
# reference itself. The Java function is static and takes the Place that holds the view, as
# Option.take does. Rust name -> the Java result.
PLACED = {"split_off": "Option<{S}>", "split_off_first": "Option<{W}>", "split_off_last": "Option<{W}>",
          "split_off_mut": "Option<{M}>", "split_off_first_mut": "Option<Place<{W}>>", "split_off_last_mut": "Option<Place<{W}>>"}
SHARED_ONLY = ("split_off", "split_off_first", "split_off_last")       # a &mut &mut [T] is no &mut &[T]
PLACED_NOTE = "the view is an immutable object; the &mut to the reference is the Place that holds it"
RANGE_NOTE = PLACED_NOTE + "; the range is a pair of bounds, and one that is no OneSidedRange is a Panic"
ARRAYS_NOTE = "Rust's const N is the argument n, a compile-time constant in native code"
SELECT_NOTE = ("the &mut T is a Place over the element; Rust leaves both sides in no stated order: "
               "the JVM body sorts them, native code has Rust's order")
CONST_NOTE = ("Rust's const N is the argument n, which native code needs as a compile-time constant; "
              "the array [T; N] is a view of n elements")
# The N of the test cases: each is its own Rust call, ::<N>.
CONST_SIZES = [0, 1, 2, 3, 5]
# A Java method stands for one instance of a generic Rust function: `<[i32]>::get::<usize>`,
# `<[i32] as Index<usize>>::index`. The types that follow (I::Output, Self::Output) come from the
# snapshot's implementation rows, through rust_signature.fixed_types.
CHOSEN = {"get": "::<usize>", "get_mut": "::<usize>", "index": "Index<usize>", "index_mut": "IndexMut<usize>"}
PATTERNS = ("strip_prefix", "strip_suffix")
ADAPTED = {
    "eq": "Rust compares with any slice whose elements compare; here with a slice of the same elements",
    "ne": "Rust compares with any slice whose elements compare; here with a slice of the same elements",
    "strip_prefix": "Rust takes any SlicePattern; here a slice of the same elements",
    "strip_suffix": "Rust takes any SlicePattern; here a slice of the same elements",
    "get": "the element is a reference in Rust, returned by value",
    "index": "the element is a reference in Rust, returned by value",
    "index_mut": "set(index, value) is slice[index] = value: Java has no assignment through a returned reference",
    **{name: CONST_NOTE for name in CONST_N},
    **{name: ARRAYS_NOTE for name in ("as_chunks", "as_rchunks", "as_chunks_mut", "as_rchunks_mut")},
    **{name: PLACED_NOTE for name in PLACED},
    "split_off": RANGE_NOTE,
    "split_off_mut": RANGE_NOTE,
    **{name: SELECT_NOTE for name in ("select_nth_unstable", "select_nth_unstable_by", "select_nth_unstable_by_key")},
    "get_mut": "the &mut T is a Place over the element: Java has no reference into an array",
    "first_mut": "the &mut T is a Place over the element: Java has no reference into an array",
    "last_mut": "the &mut T is a Place over the element: Java has no reference into an array",
    "split_first_mut": "the &mut T is a Place over the element: Java has no reference into an array",
    "split_last_mut": "the &mut T is a Place over the element: Java has no reference into an array",
}

# Test inputs: the elements of the slice. Each slice is the middle of a longer array, so that a
# function which reads or writes outside its range is caught.
STATES = [[], [5], [1, 2, 3], [3, 1, 2, 2], [7, 7, 9, 4, 1]]
FLOAT_STATES = [["NaN", 1, -0.0, 0.0], [1, 2, "NaN"], [-0.0, 0.0, 1.5]]
# Functions of T: Ord. A float has no total order, so its slice and iterator classes do not have them.
ORD_ONLY = {"sort", "sort_unstable", "select_nth_unstable", "binary_search", "core::iter::Iterator::max", "core::iter::Iterator::min"}


# For [u8]: ASCII letters, Rust's whitespace (9 10 12 13 32), 11 (not whitespace) and bytes past ASCII.
ASCII_STATES = [[32, 72, 105, 33, 10], [9, 104, 73, 11], [200, 65, 122, 32], [12, 13, 32]]
ASCII_OTHERS = [[32, 104, 73, 33, 10], [72, 105], [200, 97, 90, 32]]


def states(element):
    return STATES + (FLOAT_STATES if families.is_float(element) else []) + (ASCII_STATES if element.rust == "u8" else [])


def others(element):
    return OTHERS + (ASCII_OTHERS if element.rust == "u8" else [])


def provided(element, name):
    return not (families.is_float(element) and name in ORD_ONLY) and element.rust in ONLY.get(name, (element.rust,))

SIZES = [0, 1, 2, 3, 5, 9]
OTHERS = [[], [3], [1, 2], [2, 2], [1, 2, 3], [4, 5, 6, 7]]
GUARD = 9


def text(values):
    return ";".join("NaN" if value == "NaN" else str(value) for value in values)


class Member:
    """One Rust slice function for one element type, in the shared or the mutable class."""

    def __init__(self, integer, name, items, rules, mutable_class):
        self.integer, self.name, self.mutable_class = integer, name, mutable_class
        self.mutating = name in MUT_RULES
        self.java_class = mut_class(integer) if mutable_class else shared_class(integer)
        self.reference = f"&mut [{integer.rust}]" if mutable_class else f"&[{integer.rust}]"
        self.instance = f"[{integer.rust}]"
        self.identifier = f"{self.instance}::{name}"
        self.path = TRAIT.get(name, f"{SLICE}::{name}")
        self.item = items[self.path]
        self.chosen = CHOSEN.get(name, "")
        self.fixed = rust_signature.fixed_types(items, self.path, self.item, SLICE if name in TRAIT else "", self.instance, self.chosen) or {}
        if name in PATTERNS:
            # Rust takes any SlicePattern; the pattern here is a slice of the same elements.
            self.fixed = dict(self.fixed, **{"&P": f"&[{integer.rust}]"})
        if name == "index_mut":
            # Rust returns a &mut to the element, which the caller assigns through.
            self.translation = rust_signature.Translation(name="set", parameters=[("index", "long"), ("value", integer.carrier)])
        elif name in PLACED:
            self.translation = rust_signature.Translation(
                name=rust_signature.java_name(name), static=True, result=self.fill(PLACED[name]),
                parameters=[("self", f"Place<{self.java_class}>")] + [("range", "Tuple2<Bound<Long>, Bound<Long>>")] * self.ranged())
        elif name == "get_mut":
            # The fixed I::Output would read as the element itself, without the &mut around it.
            self.translation = rust_signature.Translation(name="getMut", parameters=[("index", "long")], result=f"Option<Place<{integer.wrapper}>>")
        elif name in CONST_N:
            result = self.fill(CONST_N[name])
            self.translation = rust_signature.Translation(name=rust_signature.java_name(name), parameters=[("n", "long")], result=result)
        elif name in EQUALITY:
            # The trait's parameter is &Rhs; a view stands for the reference, so it is the class of the receiver.
            self.translation = rust_signature.Translation(name=name, parameters=[("other", self.java_class)], result="boolean")
        else:
            self.translation = rules.translate(self.path, self.item, self.instance, self.java_class,
                                               SLICE if name in TRAIT else "", self.fixed)
        if self.translation.reasons:
            raise ValueError(f"{self.identifier} has no Java signature: {'; '.join(self.translation.reasons)}")
        if name in PATTERNS:
            self.translation.type_parameters = [kind for kind in self.translation.type_parameters if kind.split()[0] != "P"]
        self.signature = rust_signature.parse(self.item["signature"])

    def ranged(self):
        """Whether a function of PLACED takes a range besides the receiver."""
        return self.name in ("split_off", "split_off_mut")

    def fill(self, body):
        return body.replace("{C}", self.integer.carrier).replace("{W}", self.integer.wrapper).replace("{S}", shared_class(self.integer)) \
            .replace("{M}", mut_class(self.integer)).replace("{I}", iter_class(self.integer)) \
            .replace("{V}", generate_vec.class_name(self.integer)).replace("{A}", generate_arrays.arrays_class(self.integer)) \
            .replace("{B}", generate_arrays.arrays_mut_class(self.integer))

    def java(self):
        if self.mutable_class and not self.mutating:
            # The same function on the shared view: Rust reborrows a &mut [T] as a &[T] for it.
            arguments = ", ".join(name for name, _ in self.translation.parameters)
            if self.name in EQUALITY:
                arguments += ".shared()"
            body = f"return shared().{self.translation.name}({arguments});"
        else:
            body = self.fill((MUT_RULES if self.mutating else SHARED_RULES)[self.name](self.integer))
        adapted = (f', instance = "{self.chosen}"' if self.chosen else "")             + (f', adapted = "{ADAPTED[self.name]}"' if self.name in ADAPTED else "")
        tag = self.path if self.name in TRAIT else f"#{self.name}"
        return (f"    /**\n     * {{@code {self.path}}}: {{@code {self.item['signature']}}}.\n     */\n"
                f"    @Rust(value = \"{tag}\", part = \"{self.reference}\"{adapted})\n"
                f"    public {self.translation.java(self.java_class)} {{\n        {body}\n    }}\n")

    # -- inputs after the receiver: (kind, name) --

    def inputs(self):
        if self.name == "index_mut":
            return [("size", "a1"), ("element", "a2", False)]
        if self.name in EQUALITY:
            return [("mutslice" if self.mutable_class else "slice", "a1")]
        if self.name in CONST_N:
            return [("const", "a1")]
        if self.name in PLACED:
            return [("closure", "a1", "range")] * self.ranged()
        inputs = []
        for index, (_, kind) in enumerate(self.signature.parameters):
            name = f"a{index + 1}"
            if kind.text == "usize" or kind.text in self.fixed and kind.text != "&P":
                inputs.append(("size", name))
            elif kind.text in ("T", "&T"):
                inputs.append(("element", name, kind.text == "&T"))
            elif kind.text in ("&[T]", "&[u8]", "&P"):
                inputs.append(("slice", name))
            elif kind.text == "&mut [T]":
                inputs.append(("mutslice", name))
            elif kind.text in ("F", "P", "&B"):
                inputs.append(("closure", name, self.signature.parameters[index][0]))
            else:
                raise ValueError(f"{self.identifier}: no test values for a parameter of type {kind.text}")
        return inputs

    def result_kind(self):
        result = self.signature.result
        if self.name == "index_mut" or result is None:
            return None
        return result.text.replace("I::Output", "T").replace("Self::Output", "T")

    def call(self, receiver, arguments, const=None):
        """The Rust call, for the test program and for native code; const: Rust's N."""
        if const is not None:
            return f"<[{self.integer.rust}]>::{self.name}::<{const}>({', '.join([receiver] + arguments)})"
        if self.name in PLACED:
            # Only in the test program: what the function returns, and the reference afterwards.
            shown = 'format!("{:?}", part)' if self.ranged() else families.rust_shown(self.integer, "*part")
            write = f"*part = {families.element_literal(self.integer, 4)}; " if self.mutating and not self.ranged() else ""
            return (f"{{ let mut rest: {self.reference} = {receiver}; let got = match <[{self.integer.rust}]>::{self.name}({', '.join(['&mut rest'] + arguments)}) "
                    f'{{ Some(part) => {{ let shown = {shown}; {write}shown }} None => String::from("none") }}; format!("{{}}|{{:?}}", got, rest) }}')
        if self.name == "index_mut":
            return f"*core::ops::IndexMut::index_mut({receiver}, {arguments[0]}) = {arguments[1]}"
        if self.name == "index":
            return f"core::ops::Index::index(&*{receiver}, {arguments[0]})"
        if self.name in EQUALITY:
            return f"core::cmp::PartialEq::{self.name}(&*{receiver}, &*{arguments[0]})"
        return f"<[{self.integer.rust}]>::{self.name}({', '.join([receiver] + arguments)})"

    # -- test cases --

    def closures(self, parameter):
        """Test closures for a parameter: (label, Rust, Java). Each is a pure function of the
        element values, the same in both languages, by the element type's own order."""
        t = self.integer
        floating = families.is_float(t)
        lit, java = (lambda value: families.element_literal(t, value)), (lambda value: families.element_java(t, value))
        order = lambda expression: (f"{{ int c = {expression}; return c < 0 ? Ordering.Less : c > 0 ? Ordering.Greater : Ordering.Equal; }}")

        def toward(value):
            if floating:
                return (f"x -> x < {java(value)} ? Ordering.Less : x > {java(value)} ? Ordering.Greater : "
                        f"x == {java(value)} ? Ordering.Equal : Ordering.Less")
            return "x -> " + order(t.compare("x", java(value)))

        less = (lambda left, right: f"{left} < {right}") if floating else (lambda left, right: f"{t.compare(left, right)} < 0")
        # The key is the element's value as text (a char as its code point), so keys order differently from values.
        key = ("|x: &T| (*x as u32).to_string()" if t.rust == "char" else "|x: &T| format!(\"{:?}\", x)",f"x -> String.valueOf({generate_vec.shown(t, 'x')})")
        made = "char::from(n as u8)" if t.rust == "char" else "n as T"
        options = {
            ("binary_search_by", "f"): [(f"to{value}", f"|x: &T| x.partial_cmp(&{lit(value)}).unwrap_or(core::cmp::Ordering::Less)", toward(value))
                                        for value in (2, 7)],
            ("partition_point", "pred"): [(f"lt{value}", f"|x: &T| *x < {lit(value)}", f"x -> {less('x', java(value))}") for value in (2, 7)],
            # A NaN makes both a <= b and a >= b false, so floats compare directly.
            ("is_sorted_by", "compare"): [("le", "|a: &T, b: &T| a <= b", "(p, q) -> p <= q" if floating else f"(p, q) -> !({less('q', 'p')})"),
                                          ("ge", "|a: &T, b: &T| a >= b", "(p, q) -> p >= q" if floating else f"(p, q) -> !({less('p', 'q')})")],
            ("sort_unstable_by", "compare"): [("rev", f"|a: &T, b: &T| b.{'total_cmp' if floating else 'cmp'}(a)",
                                               "(p, q) -> " + order(f"{t.wrapper}.compare(q, p)" if floating else t.compare("q", "p")))],
            ("fill_with", "f"): [("count", f"{{ let mut n = 0i32; move || {{ n += 3; {made} }} }}",
                                  f"new java.util.function.Supplier<{t.wrapper}>() {{ int n; public {t.wrapper} get() {{ n += 3; return ({t.carrier}) n; }} }}")],
            ("binary_search_by_key", "b"): [(f"k{value}", f"&String::from(\"{value}\")", f"\"{value}\"") for value in (2, 7)],
        }
        for name in ("split_off", "split_off_mut"):
            options[(name, "range")] = [
                (f"to{end}", f"..{end}usize", f"new Tuple2<>(Bound.unbounded(), Bound.excluded({end}L))") for end in (0, 2, 9)] + [
                (f"through{end}", f"..={end}usize", f"new Tuple2<>(Bound.unbounded(), Bound.included({end}L))") for end in (0, 1)] + [
                ("all", "..=usize::MAX", "new Tuple2<>(Bound.unbounded(), Bound.included(-1L))")] + [
                (f"from{start}", f"{start}usize..", f"new Tuple2<>(Bound.included({start}L), Bound.unbounded())") for start in (0, 1, 3, 9)]
        options[("select_nth_unstable_by", "compare")] = options[("sort_unstable_by", "compare")]
        for part in PART_ITERATORS:
            if part.kind in ("split", "rsplit", "splitn", "rsplitn", "inclusive"):
                options[(part.method, "pred")] = [
                    ("eq2", f"|x: &T| *x == {lit(2)}", f"x -> x == {java(2)}" if floating else f"x -> {t.compare('x', java(2))} == 0"),
                    ("lt7", f"|x: &T| *x < {lit(7)}", f"x -> {less('x', java(7))}")]
            if part.kind == "chunkby":
                options[(part.method, "pred")] = [
                    ("le", "|a: &T, b: &T| a <= b", "(p, q) -> p <= q" if floating else f"(p, q) -> !({less('q', 'p')})"),
                    ("eq", "|a: &T, b: &T| a == b", f"(p, q) -> ({t.carrier}) p == ({t.carrier}) q" if floating else f"(p, q) -> {t.compare('p', 'q')} == 0")]
        for name in ("is_sorted_by_key", "sort_unstable_by_key", "sort_by_key", "binary_search_by_key", "select_nth_unstable_by_key"):
            options[(name, "f")] = [("debug",) + key]
        found = options.get((self.name, parameter))
        if not found:
            raise ValueError(f"{self.identifier}: no test closures for {parameter}")
        # In a float element's closure a NaN compares as Rust's partial order gives it.
        return [(label, rust.replace("&T", f"&{t.rust}").replace("as T", f"as {t.rust}"), java) for label, rust, java in found]

    def rust_cases(self):
        """One block of cases for each choice of test closures: Rust cannot put closures of
        different types in one array, so the choices are unrolled here."""
        closures = [entry for entry in self.inputs() if entry[0] == "closure"]
        code = ""
        for choice in itertools.product(*[self.closures(entry[2]) for entry in closures]):
            for walk in self.walks():
                for const in (CONST_SIZES if self.name in CONST_N else [None]):
                    code += self.rust_block(dict(zip((entry[1] for entry in closures), choice)), walk, const)
        return code

    def part(self):
        """The iterator over parts of the slice that the function returns, if it returns one."""
        return PART_BY_METHOD.get(self.name)

    def walks(self):
        return part_walks(self.part()) if self.part() else [None]

    def rust_block(self, chosen, walk=None, const=None):
        t = self.integer.rust
        literal = lambda value: families.element_literal(self.integer, value)
        array = lambda values: f"&[{', '.join(literal(value) for value in values)}] as &[{t}]"
        rows = ", ".join(f'("{text(values)}", {array(values)})' for values in states(self.integer))
        code = f"    for &(t_v, i_v) in &[{rows}] {{\n"
        texts, arguments = ["t_v"], []
        loops = 1
        for entry in self.inputs():
            kind, name = entry[0], entry[1]
            if kind == "closure":
                label, rust, _ = chosen[name]
                texts.append(f'"{label}"')
                arguments.append(rust)
                continue
            if kind == "const":
                texts.append(f'"{const}"')
                continue
            texts.append(f"t_{name}")
            loops += 1
            if kind == "size":
                code += f"    for &(t_{name}, {name}) in &[{', '.join(f'(\"{size}\", {size}usize)' for size in SIZES)}] {{\n"
                arguments.append(name)
            elif kind == "element":
                values = [1, 2, 7, GUARD]
                rows = ", ".join(f'("{families.element_text(self.integer, value)}", {literal(value)})' for value in values)
                code += f"    for &(t_{name}, {name}) in &[{rows}] {{\n"
                arguments.append(("&" if entry[2] else "") + name)
            else:
                rows = ", ".join(f'("{text(values)}", {array(values)})' for values in others(self.integer))
                code += f"    for &(t_{name}, {name}) in &[{rows}] {{\n"
                # A slice that the function may write is a fresh copy, so that each case starts alike.
                arguments.append(name if kind == "slice" else f"&mut {name}.to_vec()")
        if walk:
            texts.append(f'"{walk[0]}"')
        code += (f"        let out = catch_unwind(AssertUnwindSafe(|| {{\n"
                 f"            let mut backing: Vec<{t}> = middle(i_v, {literal(GUARD)});\n"
                 f"            let end = backing.len() - 1;\n"
                 f"            let v = &mut backing[1..end];\n"
                 f"            let r = {self.call('v', arguments, const)};\n"
                 f"            let shown = {walk[1] if walk else self.rust_result()};\n"
                 f"            [shown, format!(\"{{:?}}\", backing)].join(\"~\")\n"
                 f"        }})).unwrap_or_else(|_| String::from(\"panic\"));\n"
                 f"        println!(\"{self.identifier}\\t{{}}\\t{{}}\", [{', '.join(texts)}].join(\",\"), out);\n")
        return code + "    }\n" * loops

    def rust_result(self):
        kind = self.result_kind()
        if self.name in PLACED:
            return "r"
        if "chunks" in self.name:
            return generate_arrays.rust_shown(self.integer, self.mutating, "rchunks" in self.name)
        if self.name.startswith("select_nth"):
            # Each side by its elements' text, as their order is not stated.
            key = "|x| (*x as u32).to_string()" if self.integer.rust == "char" else '|x| format!("{:?}", x)'
            return (f'{{ let (low, item, high) = r; low.sort_unstable_by_key({key}); high.sort_unstable_by_key({key}); '
                    f'let old = {families.rust_shown(self.integer, "*item")}; *item = {families.element_literal(self.integer, 4)}; '
                    'format!("{:?}|{}|{:?}", low, old, high) }')
        carrier = families.CARRIER[self.integer.carrier][0]
        pair = 'format!("{:?}|{:?}", pair.0, pair.1)'
        formats = {
            None: "String::new()", "usize": "(r as i64).to_string()", "bool": "r.to_string()",
            "&T": families.rust_shown(self.integer, "*r"), f"{ITER}<'_, T>": 'format!("{:?}", r)',
            "Option<&T>": f'match r {{ Some(value) => {families.rust_shown(self.integer, "*value")}, None => String::from("none") }}',
            "(&[T], &[T])": f"{{ let pair = r; {pair} }}", "(&mut [T], &mut [T])": f"{{ let pair = r; {pair} }}",
            "Option<(&[T], &[T])>": f'match r {{ Some(pair) => {pair}, None => String::from("none") }}',
            "Option<(&mut [T], &mut [T])>": f'match r {{ Some(pair) => {pair}, None => String::from("none") }}',
            "core::result::Result<usize, usize>": 'match r { Ok(i) => format!("ok {}", i), Err(i) => format!("err {}", i) }',
            "Option<(&T, &[T])>": f'match r {{ Some(pair) => format!("{{}}|{{:?}}", {families.rust_shown(self.integer, "*pair.0")}, pair.1), None => String::from("none") }}',
            "Option<&[T]>": 'match r { Some(rest) => format!("{:?}", rest), None => String::from("none") }',
            "&[u8]": 'format!("{:?}", r)',
            "Vec<T>": 'format!("{:?}|{}", r, r.capacity())', "Vec<u8>": 'format!("{:?}|{}", r, r.capacity())',
            "Option<&[T; N]>": 'match r { Some(a) => format!("{:?}", a), None => String::from("none") }',
            "Option<(&[T; N], &[T])>": 'match r { Some(pair) => format!("{:?}|{:?}", pair.0, pair.1), None => String::from("none") }',
            "Option<(&[T], &[T; N])>": 'match r { Some(pair) => format!("{:?}|{:?}", pair.0, pair.1), None => String::from("none") }',
            # A &mut array gets 4 in its first element, which the slice printed after shows.
            "Option<&mut [T; N]>": (f'match r {{ Some(a) => {{ if let Some(x) = a.first_mut() {{ *x = {families.element_literal(self.integer, 4)}; }} '
                                    'format!("{:?}", a) } None => String::from("none") }'),
            "Option<(&mut [T; N], &mut [T])>": (f'match r {{ Some(pair) => {{ if let Some(x) = pair.0.first_mut() {{ *x = {families.element_literal(self.integer, 4)}; }} '
                                                'format!("{:?}|{:?}", pair.0, pair.1) } None => String::from("none") }'),
            "Option<(&mut [T], &mut [T; N])>": (f'match r {{ Some(pair) => {{ if let Some(x) = pair.1.first_mut() {{ *x = {families.element_literal(self.integer, 4)}; }} '
                                                'format!("{:?}|{:?}", pair.0, pair.1) } None => String::from("none") }'),
            # A &mut T is read, then written with 4, which the slice printed after shows.
            "Option<&mut T>": (f'match r {{ Some(value) => {{ let old = {families.rust_shown(self.integer, "*value")}; '
                               f'*value = {families.element_literal(self.integer, 4)}; old }} None => String::from("none") }}'),
            "Option<(&mut T, &mut [T])>": (f'match r {{ Some(pair) => {{ let old = {families.rust_shown(self.integer, "*pair.0")}; '
                                           f'*pair.0 = {families.element_literal(self.integer, 4)}; format!("{{}}|{{:?}}", old, pair.1) }} '
                                           'None => String::from("none") }'),
        }
        if kind not in formats:
            raise ValueError(f"{self.identifier}: no test format for the result type {kind}")
        return formats[kind]

    def java_case(self):
        suffix = self.integer.java_class
        arguments = []
        for position, entry in enumerate(self.inputs(), 1):
            kind, value = entry[0], f"a[{position}]"
            if kind in ("size", "const"):
                arguments.append(f"Long.parseLong({value})")
            elif kind == "element":
                arguments.append(families.java_parse(self.integer.carrier, value))
            elif kind == "closure":
                arguments.append(entry[1])          # replaced below by the chosen closure
            else:
                made = shared_class(self.integer) if kind == "slice" else mut_class(self.integer)
                arguments.append(f"{made}.of(elements{suffix}({value}))")
        closures = [(position, entry) for position, entry in enumerate(self.inputs(), 1) if entry[0] == "closure"]
        calls = []
        for choice in itertools.product(*[self.closures(entry[2]) for _, entry in closures]):
            chosen = list(arguments)
            for (position, _), (_, _, java) in zip(closures, choice):
                chosen[position - 1] = java
            owner = f"{self.java_class}.{self.translation.name}" if self.name in PLACED else f"v.{self.translation.name}"
            chosen = (["place"] if self.name in PLACED else []) + chosen
            calls.append((",".join(label for label, _, _ in choice), f"{owner}({', '.join(chosen)})"))
        if closures:
            # The closure is chosen by its label, so that each call gives its lambda a target type.
            selector = " + \",\" + ".join(f"a[{position}]" for position, _ in closures)
            arms = " ".join(f'case "{label}" -> {call};' for label, call in calls)
            if self.result_kind() is None:
                statement = f"switch ({selector}) {{ {arms} default -> throw new AssertionError(); }} "
            else:
                statement = f"var r = switch ({selector}) {{ {arms} default -> throw new AssertionError(); }}; "
            result = "\"\"" if self.result_kind() is None else self.java_result()
        else:
            call = calls[0][1]
            result = "\"\"" if self.result_kind() is None else self.java_result()
            statement = f"{call}; " if self.result_kind() is None else f"var r = {call}; "
        if self.part():
            result = f"walk(r, a[{len(self.inputs()) + 1}])"
            if self.part().remainder:
                result += f' + "#" + r.{rust_signature.java_name(self.part().remainder)}()'
        if self.name in PLACED:
            statement = "var place = Place.holding(v); " + statement
        return (f'            case "{self.identifier}" -> guard(() -> {{ var backing = middle{suffix}(a[0]); '
                f"var v = new {self.java_class}(backing, 1, backing.length - 2); {statement}"
                f"return {result} + \"~\" + new {shared_class(self.integer)}(backing, 0, backing.length); }});\n")

    def java_result(self):
        """The Java text of the result r, as rust_result gives Rust's."""
        four = families.element_java(self.integer, 4)
        suffix = self.integer.java_class
        if self.name in PLACED:
            got = f'(r.isSome() ? written(r.unwrap(), {four}) : "none")' if self.mutating and not self.ranged() else "show(r)"
            return f'{got} + "|" + place.get()'
        if "chunks" in self.name:
            arrays, rest = ("_1", "_0") if "rchunks" in self.name else ("_0", "_1")
            return f"arrays{'Mut' if self.mutating else ''}{suffix}(r.{arrays}(), r.{rest}())"
        if self.name.startswith("select_nth"):
            return f"selected{suffix}(r)"
        return {"Vec<T>": 'show(r) + "|" + r.capacity()', "Vec<u8>": 'show(r) + "|" + r.capacity()',
                "Option<&mut T>": f'(r.isSome() ? written(r.unwrap(), {four}) : "none")',
                "Option<(&mut T, &mut [T])>": f'(r.isSome() ? written(r.unwrap()._0(), {four}) + "|" + r.unwrap()._1() : "none")',
                "Option<&mut [T; N]>": f'(r.isSome() ? firstSet(r.unwrap(), r.unwrap().length, x -> r.unwrap().set(0, {four})) : "none")',
                "Option<(&mut [T; N], &mut [T])>": (f'(r.isSome() ? firstSet(r.unwrap()._0(), r.unwrap()._0().length, x -> r.unwrap()._0().set(0, {four})) '
                                                    '+ "|" + r.unwrap()._1() : "none")'),
                "Option<(&mut [T], &mut [T; N])>": (f'(r.isSome() ? r.unwrap()._0() + "|" + firstSet(r.unwrap()._1(), r.unwrap()._1().length, '
                                                    f'x -> r.unwrap()._1().set(0, {four})) : "none")'),
                }.get(self.result_kind(), "show(r)")

    # -- native form --

    def native_reason(self):
        if self.part() or self.name in PLACED:
            return None
        if any(entry[0] == "closure" for entry in self.inputs()) and self.name not in NATIVE_CLOSURES:
            return "a closure argument of a slice function has no native form yet"
        kind = self.result_kind()
        if kind not in NATIVE_RESULTS:
            return f"a result of type {kind} has no native form yet"
        return None

    def row(self):
        """The table entry and the Rust function native code calls."""
        t, carrier = self.integer.rust, families.CARRIER[self.integer.carrier][0]
        rust_name = f"__rjc_{self.java_class.lower()}_{self.name}"
        if self.name in PLACED:
            return self.placed_row(t, carrier, rust_name)
        parameters = [f"a0: {self.reference}"]
        arguments = []
        generics = []
        part = self.part()
        holds_closure = part is not None and part.holds_closure
        for entry in self.inputs():
            kind, name = entry[0], entry[1]
            if kind == "closure" and entry[2] == "b":
                parameters.append(f"{name}: B")             # the key searched for, which Rust borrows
                arguments.append(f"&{name}")
            elif kind == "closure":
                # The Java function gets each element as its Java carrier and gives back a value
                # Rust's closure returns; a produced element goes back from the carrier.
                items, value, bound = NATIVE_CLOSURES[part.predicate_method if holds_closure else self.name]
                given = ", ".join(f"{carrier}" for _ in items)
                # A part iterator holds the closure for as long as it borrows the slice ('a).
                held = " + 'a" if holds_closure else ""
                generics += [f"F: FnMut({given}) -> {value.replace('T', carrier)}{held}", *bound]
                parameters.append(f"mut {name}: F")
                names = [f"item{index}" for index in range(len(items))]
                call_items = ", ".join(f"*{item} as {carrier}" for item in names)
                produced = f"{name}({call_items})" + (f" as {t}" if value == "T" else "")
                arguments.append(f"{'move ' if held else ''}|{', '.join(names)}| {produced}")
            elif kind == "size":
                parameters.append(f"{name}: i64")
                arguments.append(f"{name} as usize")
            elif kind == "const":
                generics.insert(0, "const N: usize")       # the compiler passes the Java constant as ::<N>
            elif kind == "element":
                parameters.append(f"{name}: {carrier}")
                arguments.append(("&" if entry[2] else "") + (name if carrier == t else f"({name} as {t})"))
            else:
                parameters.append(f"{name}: &[{t}]" if kind == "slice" else f"{name}: &mut [{t}]")
                arguments.append(name)
        call = self.call("a0", arguments, "N" if self.name in CONST_N else None)
        kind = self.result_kind()
        results = {
            None: ("()", f"{{ {call}; }}"), "usize": ("i64", f"{call} as i64"), "bool": ("bool", call),
            "&T": (carrier, f"*{call} as {carrier}"), f"{ITER}<'_, T>": (f"{ITER}<'_, {t}>", call),
            "Option<&T>": (f"Option<{carrier}>", f"{call}.map(|value| *value as {carrier})"),
            "(&[T], &[T])": (f"(&[{t}], &[{t}])", call),
            "Option<(&[T], &[T])>": (f"Option<(&[{t}], &[{t}])>", call),
            "&[u8]": (f"&[{t}]", call),
            "core::result::Result<usize, usize>": ("core::result::Result<i64, i64>",
                                                   f"{call}.map(|found| found as i64).map_err(|place| place as i64)"),
            "Option<&[T]>": (f"Option<&[{t}]>", call),
            "Vec<T>": (f"Vec<{t}>", call), "Vec<u8>": (f"Vec<{t}>", call),
            "Option<&[T; N]>": (f"Option<&[{t}]>", f"{call}.map(|array| &array[..])"),
            "Option<(&[T; N], &[T])>": (f"Option<(&[{t}], &[{t}])>", f"{call}.map(|(array, rest)| (&array[..], rest))"),
            "Option<(&[T], &[T; N])>": (f"Option<(&[{t}], &[{t}])>", f"{call}.map(|(rest, array)| (rest, &array[..]))"),
            "Option<(&T, &[T])>": (f"Option<({carrier}, &[{t}])>",
                                   f"{call}.map(|(item, rest)| (*item as {carrier}, rest))"),
            # A &mut T is a Place of the Java carrier (generate_iter.ITEM_TRAIT).
            "Option<&mut T>": (f"Option<&mut {carrier}>", call if carrier == t else f"{call}.map(|item| RjcItem::java(item))"),
            "Option<(&mut T, &mut [T])>": (f"Option<(&mut {carrier}, &mut [{t}])>",
                                           call if carrier == t else f"{call}.map(|(item, rest)| (RjcItem::java(item), rest))"),
            "(&mut [T], &mut [T])": (f"(&mut [{t}], &mut [{t}])", call),
            "(&[[T; N]], &[T])": (f"(&[[{t}; N]], &[{t}])", call), "(&[T], &[[T; N]])": (f"(&[{t}], &[[{t}; N]])", call),
            "(&mut [[T; N]], &mut [T])": (f"(&mut [[{t}; N]], &mut [{t}])", call),
            "(&mut [T], &mut [[T; N]])": (f"(&mut [{t}], &mut [[{t}; N]])", call),
            "(&mut [T], &mut T, &mut [T])": (f"(&mut [{t}], &mut {carrier}, &mut [{t}])",
                                             call if carrier == t else f"{{ let (low, item, high) = {call}; (low, RjcItem::java(item), high) }}"),
            "Option<(&mut [T], &mut [T])>": (f"Option<(&mut [{t}], &mut [{t}])>", call),
            "Option<&mut [T; N]>": (f"Option<&mut [{t}]>", f"{call}.map(|array| &mut array[..])"),
            "Option<(&mut [T; N], &mut [T])>": (f"Option<(&mut [{t}], &mut [{t}])>", f"{call}.map(|(array, rest)| (&mut array[..], rest))"),
            "Option<(&mut [T], &mut [T; N])>": (f"Option<(&mut [{t}], &mut [{t}])>", f"{call}.map(|(rest, array)| (rest, &mut array[..]))"),
        }
        if holds_closure:
            # The iterator's closure type is the wrapper's own closure, which only an impl names.
            items = ", ".join(f"&{t}" for _ in NATIVE_CLOSURES[part.predicate_method][0])
            result, body = f"core::slice::{part.name}<'a, {t}, impl FnMut({items}) -> bool + 'a>", call
            parameters[0] = parameters[0].replace("&", "&'a ", 1)
            generics.insert(0, "'a")
        elif part:
            result, body = f"core::slice::{part.name}<'_, {t}{', N' if self.name in CONST_N else ''}>", call
        else:
            result, body = results[kind]
        lifetime = ""
        if "&" in result and sum("&" in parameter for parameter in parameters) > 1 and not holds_closure:
            # Two borrowed inputs: the result borrows the receiver, which elision cannot tell.
            lifetime, parameters[0] = "<'a>", parameters[0].replace("&", "&'a ", 1)
            result = result.replace("&", "&'a ")
        if generics:
            lifetime = f"<{', '.join(([lifetime[1:-1]] if lifetime else []) + generics)}>"
        source = (f"#[inline]\nfn {rust_name}{lifetime}({', '.join(parameters)}) -> Result<{result}, JavaFault> {{\n"
                  f"    __rjc_catch(move || {body})\n}}\n")
        return families.Row(f"dev.rjc.rust.{self.java_class}", self.translation.row_name, len(self.translation.parameters),
                            True, True, rust_name, source)


    def placed_row(self, t, carrier, rust_name):
        """The receiver is the reference itself, a &mut to a local that Place.holding made."""
        held = self.reference.replace("&", "&'a ", 1)
        function = f"<[{t}]>::{self.name}"
        if self.ranged():
            parameters, result = ["a1: (core::ops::Bound<i64>, core::ops::Bound<i64>)"], held
            body = (f"match a1 {{\n        (core::ops::Bound::Unbounded, core::ops::Bound::Excluded(end)) => {function}(a0, ..end as usize),\n"
                    f"        (core::ops::Bound::Unbounded, core::ops::Bound::Included(end)) => {function}(a0, ..=end as usize),\n"
                    f"        (core::ops::Bound::Included(start), core::ops::Bound::Unbounded) => {function}(a0, start as usize..),\n"
                    "        _ => panic!(\"split_off takes a range with one end\"),\n    }")
        elif self.mutating:
            parameters, result, body = [], f"&'a mut {carrier}", f"{function}(a0)" + ("" if carrier == t else ".map(|item| RjcItem::java(item))")
        else:
            parameters, result, body = [], carrier, f"{function}(a0).map(|item| *item{'' if carrier == t else f' as {carrier}'})"
        return families.Row(f"dev.rjc.rust.{self.java_class}", self.translation.row_name, len(self.translation.parameters), False, True, rust_name,
                            families.wrapper(rust_name, ["'a"], [f"a0: &mut {held}"] + parameters, f"Option<{result}>", body, True))


# Slice functions with a closure that native code calls as Rust's own: Rust name -> (the closure's
# element parameters, its result with T the element's carrier, more generic bounds). The closure
# receives &T in Rust; Java's function receives the element's carrier by value. When the iterator
# holds the predicate, the returned Rust type includes the wrapper's closure.
NATIVE_CLOSURES = {
    "split": (["&T"], "bool", []), "rsplit": (["&T"], "bool", []), "splitn": (["&T"], "bool", []),
    "rsplitn": (["&T"], "bool", []), "split_inclusive": (["&T"], "bool", []), "chunk_by": (["&T", "&T"], "bool", []),
    "binary_search_by": (["&T"], "core::cmp::Ordering", []),
    "binary_search_by_key": (["&T"], "B", ["B: Ord"]),
    "partition_point": (["&T"], "bool", []),
    "is_sorted_by": (["&T", "&T"], "bool", []),
    "is_sorted_by_key": (["&T"], "K", ["K: PartialOrd"]),
    "sort_unstable_by": (["&T", "&T"], "core::cmp::Ordering", []),
    "sort_unstable_by_key": (["&T"], "K", ["K: Ord"]),
    "sort_by_key": (["&T"], "K", ["K: Ord"]),
    "select_nth_unstable_by": (["&T", "&T"], "core::cmp::Ordering", []),
    "select_nth_unstable_by_key": (["&T"], "K", ["K: Ord"]),
    "fill_with": ([], "T", []),
}
NATIVE_RESULTS = {None, "usize", "bool", "&T", f"{ITER}<'_, T>", "Option<&T>", "(&[T], &[T])", "Option<(&[T], &[T])>", "&[u8]",
                  "core::result::Result<usize, usize>", "Option<&[T]>", "Option<(&T, &[T])>", "Vec<T>", "Vec<u8>",
                  "Option<&[T; N]>", "Option<(&[T; N], &[T])>", "Option<(&[T], &[T; N])>",
                  "Option<&mut T>", "Option<(&mut T, &mut [T])>", "(&mut [T], &mut [T])", "Option<(&mut [T], &mut [T])>",
                  "Option<&mut [T; N]>", "Option<(&mut [T; N], &mut [T])>", "Option<(&mut [T], &mut [T; N])>",
                  "(&[[T; N]], &[T])", "(&[T], &[[T; N]])", "(&mut [[T; N]], &mut [T])", "(&mut [T], &mut [[T; N]])",
                  "(&mut [T], &mut T, &mut [T])"}


def part_types():
    """A local of a part iterator: Rust's type, its element inferred; it starts unassigned (no Default)."""
    return tuple((f"dev.rjc.rust.{part.name}",
                  (f"core::slice::{part.name}<'_, _{', _' if part.holds_closure or part.method in CONST_N else ''}>", "<assigned before use>", "owned"))
                 for part in PART_ITERATORS)


def part_rows():
    """next and next_back of each native part iterator, and remainder of the exact ones."""
    import generate_iter
    rows = []
    rules = {"next": generate_iter.NATIVE_ITERATOR["next"], "nextBack": generate_iter.NATIVE_DOUBLE_ENDED["nextBack"]}
    for part in PART_ITERATORS:
        for java_name, (parameters, moves, generics, inputs, result, body) in rules.items():
            if java_name == "nextBack" and not part.double:
                continue
            name = f"__rjc_{part.name.lower()}_{java_name.lower()}"
            rows.append(families.Row(f"dev.rjc.rust.{part.name}", java_name, parameters, True, True, name,
                                     families.wrapper(name, generics, inputs, result, body, True), moves))
        if part.remainder:
            name = f"__rjc_{part.name.lower()}_{part.remainder}"
            reference = "" if part.mutable else "&mut "
            result = f"&'a {'mut ' if part.mutable else ''}[T]"
            source = families.wrapper(name, ["'a", "T"], [f"a0: {reference}core::slice::{part.name}<'a, T>"],
                                      result, f"a0.{part.remainder}()", False)
            rows.append(families.Row(f"dev.rjc.rust.{part.name}", rust_signature.java_name(part.remainder),
                                     0, True, False, name, source, part.mutable))
    return rows


def translator(items):
    option = rust_signature.class_map({families.OPTION: "Option", families.RESULT: "Result", families.ORDERING: "Ordering"}, items)
    instances = {f"{ITER}<{integer.rust}>": iter_class(integer) for integer in families.ELEMENTS}
    for integer in families.ELEMENTS:
        for part in PART_ITERATORS:
            java = f"{part.name}<{mut_class(integer) if part.mutable else shared_class(integer)}>"
            for name in (part.name, f"core::slice::{part.name}"):
                for arguments in (integer.rust, f"{integer.rust}, F"):
                    instances[f"{name}<{arguments}>"] = java
    for integer in families.ELEMENTS:          # to_vec, repeat: the Vec class of the element
        for name in ("Vec", "alloc::vec::Vec"):
            instances[f"{name}<{integer.rust}>"] = generate_vec.class_name(integer)
    return rust_signature.Translator(option, families.TUPLES, slices(), instances, places=True)


def build(items):
    """element type -> (members of the shared class, members of the mutable class)."""
    rules = translator(items)
    for name in list(SHARED_RULES) + list(MUT_RULES):
        if not families.usable(items, TRAIT.get(name, f"{SLICE}::{name}")):
            raise ValueError(f"{SLICE}::{name} has a rule but is not a stable function on every packaged target")
    groups = {}
    for integer in families.ELEMENTS:
        shared = [Member(integer, name, items, rules, False) for name in SHARED_RULES if provided(integer, name)]
        mutable = [Member(integer, name, items, rules, True) for name in list(SHARED_RULES) + list(MUT_RULES)
                   if provided(integer, name) and name not in SHARED_ONLY]
        groups[integer.rust] = (shared, mutable, iter_members(items, rules, integer))
    return groups


def tested(group):
    """The members whose cases run: those of the mutable view, those only the shared view has, and the iterator's."""
    shared, mutable, iterator = group
    return mutable + [member for member in shared if member.name in SHARED_ONLY] + iterator


def slice_class(integer, group, mutable, items):
    import generate_text_iter
    name = mut_class(integer) if mutable else shared_class(integer)
    carrier, reference = integer.carrier, f"&mut [{integer.rust}]" if mutable else f"&[{integer.rust}]"
    reborrow = f"""
    /** This view as a {{@code &[{integer.rust}]}}: Rust's implicit reborrow of a mutable slice. Not a Rust function. */
    public {shared_class(integer)} shared() {{
        return new {shared_class(integer)}(data, offset, length);
    }}
""" if mutable else ""
    # Both are an IntoIterator in Rust: &[T] gives Iter, &mut [T] gives IterMut (tools/generators/generate_text_iter.py).
    into = f" implements IntoIterator<Place<{integer.wrapper}>, {generate_text_iter.iter_mut_class(integer)}>, RustEq<{name}>" if mutable else f" implements IntoIterator<{integer.wrapper}, {iter_class(integer)}>, RustEq<{name}>"
    into_iter = "" if mutable else f"""
    /**
     * {{@code core::iter::IntoIterator::into_iter}} for {{@code &[{integer.rust}]}}: the same iterator as {{@code iter()}}.
     */
    @Rust(value = "core::iter::IntoIterator::into_iter", part = "&[{integer.rust}]",
            adapted = "Java has no associated type: the iterator is the class of core::slice::Iter")
    @Override public {iter_class(integer)} intoIter() {{
        return iter();
    }}
"""
    return f"""{families.HEADER}package dev.rjc.rust;

import dev.rjc.runtime.Option;
import dev.rjc.runtime.Place;
import dev.rjc.runtime.support.RustEq;
import dev.rjc.runtime.support.SubSlice;
import dev.rjc.upstream.Rust;
import java.util.Arrays;
import java.util.function.BiFunction;
import java.util.function.BiPredicate;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * Rust's {{@code {reference}}}: a {"mutable" if mutable else "shared"} view of a range of {{@code {carrier}}} values. It does not own them.
 *
 * <p>On the JVM the view is a range of a Java array. Rust's borrow rules are not enforced here: a
 * view of a vector is stale once the vector grows. In native code the view is a real Rust
 * reference and rustc enforces the rules. Where Rust panics, these methods throw {{@link Panic}}.
 */
@Rust(value = "{SLICE}", instance = "[{integer.rust}]", part = "{reference}"{families.missing_tag(MISSING)})
public final class {name}{into} {{
    /** The JVM representation: the array, where the view starts in it, and its length. Not Rust. */
    public final {carrier}[] data;
    public final int offset;
    public final int length;

    /** A view of a range of a Java array, which is not copied and not checked. Not a Rust function. */
    public {name}({carrier}[] data, int offset, int length) {{
        this.data = data;
        this.offset = offset;
        this.length = length;
    }}

    /** A view of a whole Java array, which is not copied. Not a Rust function. */
    public static {name} of({carrier}... values) {{
        return new {name}(values, 0, values.length);
    }}
{reborrow}
    /** The elements as Rust's {{@code Debug}} prints them. */
    @Override public String toString() {{
        var text = new StringBuilder("[");
        for (int index = 0; index < length; index++) {{
            if (index != 0) text.append(", ");
            text.append({generate_vec.shown(integer, "data[offset + index]")});
        }}
        return text.append(']').toString();
    }}

{chr(10).join(member.java() for member in group)}{into_iter}{generate_text_iter.slice_methods(integer, name, mutable, items)}{generate_disjoint.slice_members(integer, name) if mutable else ""}{ASCII_HELPERS if integer.rust == "u8" and not mutable else ""}}}
"""


# ---- the iterator of a shared slice --------------------------------------------------------

ITERATOR = "core::iter::Iterator"
MOVED = "; Rust moves the iterator, here it is left empty"
# Rust function -> (Java body, the Rust call on `it`, what differs from Rust beyond the item type).
ITER_RULES = {
    f"{ITER}::as_slice": ("return new {S}(data, start, end - start);", "it.as_slice()", None),
    f"{ITERATOR}::next": ("return start == end ? Option.none() : Option.some(data[start++]);", "it.next()", ""),
    f"{ITERATOR}::nth": ("""if (Long.compareUnsigned(n, end - start) >= 0) {
            start = end;
            return Option.none();
        }
        start += (int) n;
        return Option.some(data[start++]);""", "it.nth(a1)", ""),
    f"{ITERATOR}::count": ("""long count = end - start;
        start = end;
        return count;""", "it.by_ref().count()", MOVED),
    f"{ITERATOR}::last": ("""if (start == end) return Option.none();
        start = end;
        return Option.some(data[end - 1]);""", "it.by_ref().last()", MOVED),
    f"{ITERATOR}::max": ("""if (start == end) return Option.none();
        {C} best = data[start++];
        while (start < end) {
            {C} value = data[start++];
            if ({GREATER}) best = value;
        }
        return Option.some(best);""", "it.by_ref().max()", MOVED),
    f"{ITERATOR}::min": ("""if (start == end) return Option.none();
        {C} best = data[start++];
        while (start < end) {
            {C} value = data[start++];
            if ({LESS}) best = value;
        }
        return Option.some(best);""", "it.by_ref().min()", MOVED),
    f"{ITERATOR}::all": ("""while (start < end) {
            if (!f.test(data[start++])) return false;
        }
        return true;""", "it.all(|value| *value == a1)", ""),
    f"{ITERATOR}::any": ("""while (start < end) {
            if (f.test(data[start++])) return true;
        }
        return false;""", "it.any(|value| *value == a1)", ""),
    f"{ITERATOR}::position": ("""for (long index = 0; start < end; index++) {
            if (predicate.test(data[start++])) return Option.some(index);
        }
        return Option.none();""", "it.position(|value| *value == a1)", ""),
    "core::iter::ExactSizeIterator::len": ("return end - start;", "it.len()", None),
    # core/src/slice/iter/macros.rs: the length left, exactly.
    f"{ITERATOR}::size_hint": ("return SizeHint.exact(end - start);", "it.size_hint()", ""),
    "core::iter::DoubleEndedIterator::next_back": ("return start == end ? Option.none() : Option.some(data[--end]);",
                                                   "it.next_back()", ""),
    "core::iter::DoubleEndedIterator::nth_back": ("""if (Long.compareUnsigned(n, end - start) >= 0) {
            end = start;
            return Option.none();
        }
        end -= (int) n;
        return Option.some(data[--end]);""", "it.nth_back(a1)", ""),
}
SKIPS = [0, 1]


class IterMember:
    """One function of core::slice::Iter<'_, T> for one element type."""

    def __init__(self, integer, path, items, rules):
        self.integer, self.path = integer, path
        self.body, self.rust_call, self.difference = ITER_RULES[path]
        self.name = path.rsplit("::", 1)[1]
        self.java_class = iter_class(integer)
        self.inherent = path.startswith(ITER + "::")
        self.instance = f"{ITER}<{integer.rust}>"
        self.identifier = f"Iter<{integer.rust}>::{self.name}"
        self.item = items[path]
        if self.inherent:
            self.translation = rules.translate(path, self.item, f"Iter<{integer.rust}>", self.java_class)
        else:
            self.translation = rules.translate(path, self.item, "", self.java_class, ITER, {"Self::Item": f"&{integer.rust}"})
        if self.translation.reasons:
            raise ValueError(f"{self.identifier} has no Java signature: {'; '.join(self.translation.reasons)}")
        self.signature = rust_signature.parse(self.item["signature"])
        self.result = self.signature.result.text
        # (kind, name) after the receiver: a size, or a predicate that compares with an element.
        self.inputs = [("predicate" if kind.startswith("Predicate") else "size", f"a{index + 1}")
                       for index, (_, kind) in enumerate(self.translation.parameters)]

    def java(self):
        t = self.integer
        body = self.body.replace("{C}", t.carrier).replace("{S}", shared_class(t)) \
            .replace("{GREATER}", f"{t.compare('value', 'best')} >= 0").replace("{LESS}", f"{t.compare('value', 'best')} < 0")
        if self.inherent:
            tag = f'@Rust("#{self.name}")'
        elif self.difference is None:
            tag = f'@Rust(value = "{self.path}", part = "{self.instance}")'
        else:
            tag = (f'@Rust(value = "{self.path}", part = "{self.instance}", '
                   f'adapted = "the item is a &{t.rust}, returned or passed by value{self.difference}")')
        return (f"    /**\n     * {{@code {self.path}}}: {{@code {self.item['signature']}}}.\n     */\n"
                f"    {tag}\n    public {self.translation.java(self.java_class)} {{\n        {body}\n    }}\n")

    def rust_show(self):
        carrier = families.CARRIER[self.integer.carrier][0]
        none = 'None => String::from("none")'
        return {
            "Option<Self::Item>": f"match r {{ Some(value) => {families.rust_shown(self.integer, '*value')}, {none} }}",
            "Option<usize>": f"match r {{ Some(value) => (value as i64).to_string(), {none} }}",
            "usize": "(r as i64).to_string()", "bool": "r.to_string()", "&'a [T]": 'format!("{:?}", r)',
            "(usize, Option<usize>)": f'format!("{{}}|{{}}", r.0 as i64, match r.1 {{ Some(value) => (value as i64).to_string(), {none} }})',
        }[self.result]

    def rust_cases(self):
        t = self.integer.rust
        literal = lambda value: families.element_literal(self.integer, value)
        rows = ", ".join(f'("{text(values)}", &[{", ".join(literal(value) for value in values)}] as &[{t}])' for values in states(self.integer))
        code = (f"    for &(t_v, i_v) in &[{rows}] {{\n"
                f"    for &(t_s, skip) in &[{', '.join(f'(\"{skip}\", {skip}usize)' for skip in SKIPS)}] {{\n")
        texts = ["t_v", "t_s"]
        for kind, name in self.inputs:
            texts.append(f"t_{name}")
            if kind == "size":
                rows = ", ".join(f'("{size}", {size}usize)' for size in SIZES)
            else:
                rows = ", ".join(f'("{families.element_text(self.integer, value)}", {literal(value)})' for value in [1, 2, 7, GUARD])
            code += f"    for &(t_{name}, {name}) in &[{rows}] {{\n"
        code += (f"        let out = catch_unwind(AssertUnwindSafe(|| {{\n"
                 f"            let mut it = i_v.iter();\n"
                 f"            for _ in 0..skip {{ it.next(); }}\n"
                 f"            let r = {self.rust_call};\n"
                 f"            let shown = {self.rust_show()};\n"
                 f"            [shown, format!(\"{{:?}}\", it)].join(\"~\")\n"
                 f"        }})).unwrap_or_else(|_| String::from(\"panic\"));\n"
                 f"        println!(\"{self.identifier}\\t{{}}\\t{{}}\", [{', '.join(texts)}].join(\",\"), out);\n")
        return code + "    }\n" * len(texts)

    def java_case(self):
        suffix = self.integer.java_class
        arguments = []
        for position, (kind, _) in enumerate(self.inputs, 2):
            if kind == "size":
                arguments.append(f"Long.parseLong(a[{position}])")
            else:
                arguments.append(f"value -> value == {families.java_parse(self.integer.carrier, f'a[{position}]')}")
        return (f'            case "{self.identifier}" -> guard(() -> {{ var it = {shared_class(self.integer)}.of(elements{suffix}(a[0])).iter(); '
                f"for (int skip = Integer.parseInt(a[1]); skip > 0; skip--) it.next(); "
                f"var r = it.{self.translation.name}({', '.join(arguments)}); return show(r) + \"~\" + it; }});\n")

    def native_reason(self):
        if self.name == "size_hint":
            return "the generic iterator pass registers size_hint"
        if self.result.startswith("("):
            return "a tuple result has no native form yet"
        return "a closure has no native form yet" if any(kind == "predicate" for kind, _ in self.inputs) else None

    def row(self):
        t, carrier = self.integer.rust, families.CARRIER[self.integer.carrier][0]
        rust_name = f"__rjc_{self.java_class.lower()}_{self.name}"
        parameters = [f"it: &mut {ITER}<'a, {t}>"] + [f"{name}: i64" for _, name in self.inputs]
        call = self.rust_call.replace("a1", "a1 as usize")
        result, body = {
            "Option<Self::Item>": (f"Option<{carrier}>", f"{call}.map(|value| *value as {carrier})"),
            "Option<usize>": ("Option<i64>", f"{call}.map(|value| value as i64)"),
            "usize": ("i64", f"{call} as i64"), "bool": ("bool", call), "&'a [T]": (f"&'a [{t}]", call),
        }[self.result]
        if self.name in ("max", "min"):
            # By value: LLVM has no vector code for a loop that keeps a reference to the best one so far (D-2026-12-24-01).
            body = f"it.by_ref().copied().{self.name}().map(|value| value as {carrier})"
        source = (f"#[inline]\nfn {rust_name}<'a>({', '.join(parameters)}) -> Result<{result}, JavaFault> {{\n"
                  f"    __rjc_catch(move || {body})\n}}\n")
        return families.Row(f"dev.rjc.rust.{self.java_class}", self.translation.row_name, len(self.translation.parameters),
                            True, True, rust_name, source)


def iter_members(items, rules, integer):
    for path in ITER_RULES:
        if not families.usable(items, path):
            raise ValueError(f"{path} has a rule but is not a stable function on every packaged target")
    return [IterMember(integer, path, items, rules) for path in ITER_RULES if provided(integer, path)]


def iter_file(integer, members):
    name, carrier = iter_class(integer), integer.carrier
    return f"""{families.HEADER}package dev.rjc.rust;

import dev.rjc.runtime.Option;
import dev.rjc.upstream.Rust;
import java.util.function.Predicate;

/**
 * Rust's {{@code core::slice::Iter<'_, {integer.rust}>}}: the iterator that {{@code iter()}} of a shared slice returns.
 *
 * <p>Rust's iterator yields {{@code &{integer.rust}}}; here the value is returned. A Rust function that
 * takes the iterator by value ({{@code count}}, {{@code last}}, {{@code min}}, {{@code max}}) moves it; Java cannot
 * express a move, so here it is left empty, like {{@code it.by_ref().count()}} in Rust. On the JVM
 * the iterator reads a Java array and Rust's borrow rules are not enforced; in native code it is
 * the real Rust iterator. Java's {{@code for (x : slice)}} is not provided: call {{@code next()}}.
 *
 * <p>The functions written here read the array directly. The other functions of Rust's
 * {{@code Iterator}}, and the adapters ({{@code skip}}, {{@code map}}, {{@code rev}}, ...), come from
 * {{@code Iterator}} and {{@code DoubleEndedIterator}}.
 */
@Rust(value = "{ITER}", instance = "Iter<{integer.rust}>")
public final class {name} implements DoubleEndedIterator<{integer.wrapper}, {name}> {{
    private final {carrier}[] data;
    private int start;
    private int end;

    /** The iterator over a range of a Java array. Not a Rust function. */
    public {name}({carrier}[] data, int start, int end) {{
        this.data = data;
        this.start = start;
        this.end = end;
    }}
{generate_iter.trust_methods("true", "true")}{generate_iter.each_method(integer.wrapper, EACH_ELEMENT)}
    /** The remaining elements as Rust's {{@code Debug}} prints the iterator. */
    @Override public String toString() {{
        var text = new StringBuilder("Iter([");
        for (int index = start; index < end; index++) {{
            if (index != start) text.append(", ");
            text.append({generate_vec.shown(integer, "data[index]")});
        }}
        return text.append("])").toString();
    }}

{chr(10).join(member.java() for member in members)}{generate_sources.iter_members(integer)}}}
"""


# ---- the iterators that yield parts of a slice ---------------------------------------------
EACH_ELEMENT = """while (start < end) {
            if (!step.test(data[start++])) return false;
        }
        return true;"""
# Iterator.each for the parts whose size is known beforehand: the loop over next(), see generate_iter.EACH.
EACH_PART = {
    "windows": """while (size <= end - start) {
            S part = slices.range(start, start + size);
            start++;
            if (!step.test(part)) return false;
        }
        return true;""",
    "chunks": """while (start != end) {
            int n = Math.min(end - start, size);
            S part = slices.range(start, start + n);
            start += n;
            if (!step.test(part)) return false;
        }
        return true;""",
}
#
# One generic class for each Rust iterator, for every element type: the iterator works on
# positions [start, end) of the slice that made it, which supplies the views (SubSlice) and tests
# its elements by position (IntPredicate). The steps are Rust's, rust-src 1.94.1
# core/src/slice/iter.rs: Split 455-540, SplitInclusive 599-660, GenericSplitN 1105-1135,
# Windows 1352-1435, Chunks 1501-1585, ChunksExact 1849, RChunks 2332-2410, RChunksExact 2659,
# ChunkBy 3028-3080.

STEPS = {
    "chunks": ("""if (start == end) return Option.none();
        int n = Math.min(end - start, size);
        S part = slices.range(start, start + n);
        start += n;
        return Option.some(part);""", """if (start == end) return Option.none();
        int remainder = (end - start) % size;
        int n = remainder != 0 ? remainder : size;
        S part = slices.range(end - n, end);
        end -= n;
        return Option.some(part);"""),
    "rchunks": ("""if (start == end) return Option.none();
        int from = end - start < size ? start : end - size;
        S part = slices.range(from, end);
        end = from;
        return Option.some(part);""", """if (start == end) return Option.none();
        int remainder = (end - start) % size;
        int n = remainder != 0 ? remainder : size;
        S part = slices.range(start, start + n);
        start += n;
        return Option.some(part);"""),
    "exact": ("""if (end - start < size) return Option.none();
        S part = slices.range(start, start + size);
        start += size;
        return Option.some(part);""", """if (end - start < size) return Option.none();
        S part = slices.range(end - size, end);
        end -= size;
        return Option.some(part);"""),
    "rexact": ("""if (end - start < size) return Option.none();
        S part = slices.range(end - size, end);
        end -= size;
        return Option.some(part);""", """if (end - start < size) return Option.none();
        S part = slices.range(start, start + size);
        start += size;
        return Option.some(part);"""),
    "windows": ("""if (size > end - start) return Option.none();
        S part = slices.range(start, start + size);
        start++;
        return Option.some(part);""", """if (size > end - start) {
            end = start;
            return Option.none();
        }
        S part = slices.range(end - size, end);
        end--;
        return Option.some(part);"""),
    "chunkby": ("""if (start == end) return Option.none();
        int n = 1;
        while (start + n < end && pair.test(start + n - 1)) n++;
        S part = slices.range(start, start + n);
        start += n;
        return Option.some(part);""", """if (start == end) return Option.none();
        int n = 1;
        while (end - n - 1 >= start && pair.test(end - n - 1)) n++;
        S part = slices.range(end - n, end);
        end -= n;
        return Option.some(part);"""),
    "inclusive": ("""if (finished) return Option.none();
        int index = end;
        for (int at = start; at < end; at++) {
            if (pred.test(at)) {
                index = at + 1;
                break;
            }
        }
        if (index == end) finished = true;
        S part = slices.range(start, index);
        start = index;
        return Option.some(part);""", """if (finished) return Option.none();
        int index = start;
        for (int at = end - 2; at >= start; at--) {
            if (pred.test(at)) {
                index = at + 1;
                break;
            }
        }
        if (index == start) finished = true;
        S part = slices.range(index, end);
        end = index;
        return Option.some(part);"""),
}
SPLIT_FORWARD = """if (finished) return Option.none();
        for (int at = start; at < end; at++) {
            if (pred.test(at)) {
                S part = slices.range(start, at);
                start = at + 1;
                return Option.some(part);
            }
        }
        return finish();"""
SPLIT_BACKWARD = """if (finished) return Option.none();
        for (int at = end - 1; at >= start; at--) {
            if (pred.test(at)) {
                S part = slices.range(at + 1, end);
                end = at;
                return Option.some(part);
            }
        }
        return finish();"""
SPLIT_FINISH = """
    /** Rust's private {@code SplitIter::finish}: the rest of the slice, once. Not a Rust function. */
    private Option<S> finish() {
        if (finished) return Option.none();
        finished = true;
        return Option.some(slices.range(start, end));
    }
"""
STEPS["split"] = (SPLIT_FORWARD, SPLIT_BACKWARD)
STEPS["rsplit"] = (SPLIT_BACKWARD, SPLIT_FORWARD)


def counted(step):
    """GenericSplitN::next: the last part is the rest of the slice."""
    return f"""if (count == 0) return Option.none();
        count--;
        if (count == 0) return finish();
        return {"forward" if step == SPLIT_FORWARD else "backward"}();"""


STEPS["splitn"] = (counted(SPLIT_FORWARD), None)
STEPS["rsplitn"] = (counted(SPLIT_BACKWARD), None)

# The fields beyond start and end, the constructor's extra parameters and statements, by kind.
SHAPES = {
    "chunks": ("int size", "int size", "this.size = size;"),
    "rchunks": ("int size", "int size", "this.size = size;"),
    "windows": ("int size", "int size", "this.size = size;"),
    "exact": ("int size; private final int remainderStart; private final int remainderEnd", "int size",
              "this.size = size; remainderStart = length - length % size; remainderEnd = length; end = remainderStart;"),
    "rexact": ("int size; private final int remainderStart; private final int remainderEnd", "int size",
               "this.size = size; remainderStart = 0; remainderEnd = length % size; start = remainderEnd;"),
    "chunkby": ("IntPredicate pair", "IntPredicate pair", "this.pair = pair;"),
    "split": ("IntPredicate pred", "IntPredicate pred", "this.pred = pred;"),
    "rsplit": ("IntPredicate pred", "IntPredicate pred", "this.pred = pred;"),
    "inclusive": ("IntPredicate pred", "IntPredicate pred", "this.pred = pred; finished = length == 0;"),
    "splitn": ("IntPredicate pred", "long count, IntPredicate pred", "this.count = count; this.pred = pred;"),
    "rsplitn": ("IntPredicate pred", "long count, IntPredicate pred", "this.count = count; this.pred = pred;"),
}


# Rust's size_hint of each kind (core/src/slice/iter.rs, 1.94.1): Chunks 1517, ChunksMut 1694,
# RChunks 2350, RChunksMut 2510, ChunksExact 1904, RChunksExact 2717, Windows 1367, Split 482,
# SplitInclusive 622, RSplit 985 (its inner Split), GenericSplitN 1129, ChunkBy 3051. The slice
# left is start..end here.
SPLIT_HINT = "finished ? SizeHint.exact(0) : SizeHint.of(1, Option.some((long) (end - start) + 1))"
PART_HINTS = {
    "chunks": "return start == end ? SizeHint.exact(0) : SizeHint.exact((end - start) / size + ((end - start) % size != 0 ? 1 : 0));",
    "exact": "return SizeHint.exact((end - start) / size);",
    "windows": "return size > end - start ? SizeHint.exact(0) : SizeHint.exact(end - start - size + 1);",
    "split": f"return {SPLIT_HINT};",
    "inclusive": "return finished ? SizeHint.exact(0) : SizeHint.of(1, Option.some((long) Math.max(1, end - start)));",
    "splitn": f"""var hint = {SPLIT_HINT};
        return SizeHint.of(SizeHint.min(count, hint._0()), Option.some(SizeHint.min(count, hint._1().unwrap())));""",
    "chunkby": "return start == end ? SizeHint.exact(0) : SizeHint.of(1, Option.some((long) (end - start)));",
}
# The kinds Rust makes TrustedLen and TrustedRandomAccess (slice/iter.rs 1441-2969).
TRUSTED_PARTS = {"chunks", "rchunks", "exact", "rexact", "windows"}
PART_HINTS.update(rchunks=PART_HINTS["chunks"], rexact=PART_HINTS["exact"], rsplit=PART_HINTS["split"], rsplitn=PART_HINTS["splitn"])


@dataclass(frozen=True)
class PartIterator:
    """A Rust iterator over parts of a slice, and the slice function that makes it."""
    name: str            # core::slice::<name>
    kind: str            # a key of STEPS
    method: str          # the slice function that returns it
    mutable: bool
    remainder: str = ""  # the Rust function that gives the elements left over, if any

    @property
    def double(self):
        return STEPS[self.kind][1] is not None

    @property
    def predicate_method(self):
        return self.method.removesuffix("_mut")

    @property
    def holds_closure(self):
        return self.predicate_method in NATIVE_CLOSURES


PART_ITERATORS = [
    PartIterator("Chunks", "chunks", "chunks", False), PartIterator("ChunksMut", "chunks", "chunks_mut", True),
    PartIterator("RChunks", "rchunks", "rchunks", False), PartIterator("RChunksMut", "rchunks", "rchunks_mut", True),
    PartIterator("ChunksExact", "exact", "chunks_exact", False, "remainder"),
    PartIterator("ChunksExactMut", "exact", "chunks_exact_mut", True, "into_remainder"),
    PartIterator("RChunksExact", "rexact", "rchunks_exact", False, "remainder"),
    PartIterator("RChunksExactMut", "rexact", "rchunks_exact_mut", True, "into_remainder"),
    PartIterator("Windows", "windows", "windows", False), PartIterator("ArrayWindows", "windows", "array_windows", False),
    PartIterator("Split", "split", "split", False), PartIterator("SplitMut", "split", "split_mut", True),
    PartIterator("RSplit", "rsplit", "rsplit", False), PartIterator("RSplitMut", "rsplit", "rsplit_mut", True),
    PartIterator("SplitInclusive", "inclusive", "split_inclusive", False),
    PartIterator("SplitInclusiveMut", "inclusive", "split_inclusive_mut", True),
    PartIterator("SplitN", "splitn", "splitn", False), PartIterator("SplitNMut", "splitn", "splitn_mut", True),
    PartIterator("RSplitN", "rsplitn", "rsplitn", False), PartIterator("RSplitNMut", "rsplitn", "rsplitn_mut", True),
    PartIterator("ChunkBy", "chunkby", "chunk_by", False), PartIterator("ChunkByMut", "chunkby", "chunk_by_mut", True),
]
PART_BY_METHOD = {part.method: part for part in PART_ITERATORS}
PART_BY_NAME = {part.name: part for part in PART_ITERATORS}


def part_rule(part):
    """The body of the slice function that makes the iterator."""
    view = "{M}" if part.mutable else "{S}"
    slices = f"(from, to) -> new {view}(data, offset + from, to - from)"
    if part.kind in ("chunks", "rchunks", "exact", "rexact"):
        return lambda t: (f"if (chunkSize == 0) {panic('chunk size must be non-zero')};\n"
                          f"        return new {part.name}<>({slices}, length, SubSlice.size(chunkSize));")
    if part.kind == "windows":
        size = "n" if part.method in CONST_N else "size"
        return lambda t: (f"if ({size} == 0) {panic('window size must be non-zero')};\n"
                          f"        return new {part.name}<>({slices}, length, SubSlice.size({size}));")
    if part.kind == "chunkby":
        return lambda t: f"return new {part.name}<>({slices}, length, index -> pred.test(data[offset + index], data[offset + index + 1]));"
    count = "n, " if part.kind in ("splitn", "rsplitn") else ""
    return lambda t: f"return new {part.name}<>({slices}, length, {count}index -> pred.test(data[offset + index]));"


for _part in PART_ITERATORS:
    (MUT_RULES if _part.mutable else SHARED_RULES)[_part.method] = part_rule(_part)
    ADAPTED[_part.method] = "the iterator is generic over the view class it yields, not the element type" \
        + (f"; {ARRAYS_NOTE}" if _part.method in CONST_N else "")


def part_file(part):
    fields, parameters, statements = SHAPES[part.kind]
    forward, backward = STEPS[part.kind]
    extra = ""
    if part.kind in ("split", "rsplit", "splitn", "rsplitn"):
        fields += "; private boolean finished"
        extra += SPLIT_FINISH
    if part.kind == "inclusive":
        fields += "; private boolean finished"
    if part.kind in ("splitn", "rsplitn"):
        fields += "; private long count"
        step = SPLIT_FORWARD if part.kind == "splitn" else SPLIT_BACKWARD
        extra += f"""
    /** One step of the inner {"Split" if part.kind == "splitn" else "RSplit"}. Not a Rust function. */
    private Option<S> {"forward" if part.kind == "splitn" else "backward"}() {{
        {step}
    }}
"""
    if part.remainder:
        java = rust_signature.java_name(part.remainder)
        consumed = " Rust consumes the iterator; here it is left as it is." if part.remainder == "into_remainder" else ""
        extra += f"""
    /** {{@code core::slice::{part.name}::{part.remainder}}}: the elements the chunks leave over.{consumed} */
    @Rust("#{part.remainder}")
    public S {java}() {{
        return slices.range(remainderStart, remainderEnd);
    }}
"""
    fields = "".join(f"    private {field.strip().replace('private ', '')};\n" for field in fields.split(";"))
    fields = fields.replace("private final int remainder", "private int remainder")
    interface = "DoubleEndedIterator" if part.double else "Iterator"
    back = f"""
    /** {{@code core::iter::DoubleEndedIterator::next_back}} for {{@code core::slice::{part.name}}}. */
    @Rust(value = "core::iter::DoubleEndedIterator::next_back", part = "{part.name}")
    @Override public Option<S> nextBack() {{
        {backward}
    }}
""" if part.double else ""
    owner = f"&mut [T]" if part.mutable else "&[T]"
    return f"""{families.HEADER}package dev.rjc.rust;

import dev.rjc.runtime.Option;
import dev.rjc.runtime.support.SubSlice;
import dev.rjc.upstream.Rust;
import java.util.function.IntPredicate;

/**
 * Rust's {{@code core::slice::{part.name}}}: the iterator that {{@code {part.method}}} of a {{@code {owner}}} returns.
 * It yields views of parts of the slice ({{@code S}}, such as {{@code {"SliceMutI32" if part.mutable else "SliceI32"}}}).
 *
 * <p>One class serves every element type: it keeps positions in the slice, and the slice supplies
 * the views and tests its elements by position. The steps are Rust's, so the parts come in the
 * same order and sizes from either end. On the JVM Rust's borrow rules are not enforced.
 */
@Rust(value = "core::slice::{part.name}", adapted = "generic over the view class S instead of the element type T; Rust's closure parameter is held as a test of positions")
public final class {part.name}<S> implements {interface}<S, {part.name}<S>> {{
    private final SubSlice<S> slices;
{fields}    private int start;
    private int end;

    /** Made by {{@code {part.method}}}, over positions 0 to {{@code length}} of a slice. Not a Rust function. */
    public {part.name}(SubSlice<S> slices, int length, {parameters}) {{
        this.slices = slices;
        this.end = length;
        {statements}
    }}

    /** {{@code core::iter::Iterator::next}} for {{@code core::slice::{part.name}}}. */
    @Rust(value = "core::iter::Iterator::next", part = "{part.name}")
    @Override public Option<S> next() {{
        {forward}
    }}

    /** {{@code core::iter::Iterator::size_hint}} for {{@code core::slice::{part.name}}}. */
    @Rust(value = "core::iter::Iterator::size_hint", part = "{part.name}")
    @Override public Tuple2<Long, Option<Long>> sizeHint() {{
        {PART_HINTS[part.kind]}
    }}
{generate_iter.trust_methods(*(("true", "true") if part.kind in TRUSTED_PARTS else (None, None)))}{generate_iter.each_method("S", EACH_PART.get(part.kind))}{back}{extra}}}
"""


def part_walks(part):
    """How a test reads the iterator: (label, Rust that shows r). Each part prints as Debug."""
    remainder = f' + &format!("#{{:?}}", it.{part.remainder}())' if part.remainder else ""
    push = 'parts.push(format!("{:?}", part))'
    walks = [("fwd", f"{{ let mut it = r; let mut parts: Vec<String> = Vec::new(); while let Some(part) = it.next() {{ {push}; }} parts.join(\"/\"){remainder} }}")]
    if part.double:
        walks.append(("back", f"{{ let mut it = r; let mut parts: Vec<String> = Vec::new(); while let Some(part) = it.next_back() {{ {push}; }} parts.join(\"/\"){remainder} }}"))
        walks.append(("alt", f"{{ let mut it = r; let mut parts: Vec<String> = Vec::new(); let mut back = false; loop {{ "
                             f"let part = if back {{ it.next_back() }} else {{ it.next() }}; match part {{ Some(part) => {push}, None => break }} "
                             f"back = !back; }} parts.join(\"/\"){remainder} }}"))
    walks.append(("hint", "{ let mut it = r; let a = it.size_hint(); it.next(); let b = it.size_hint(); it.next(); "
                          f"format!(\"{{:?}} {{:?}} {{:?}}\", a, b, it.size_hint()){remainder} }}"))
    return walks


def test_class(groups):
    dispatch = "".join(f'                    case "[{rust}]" -> call{families.ELEMENT[rust].java_class}(fields[0], arguments);\n'
                       for rust in groups)
    methods = ""
    for rust, group in groups.items():
        integer = families.ELEMENT[rust]
        suffix, carrier = integer.java_class, integer.carrier
        dispatch += f'                    case "Iter<{rust}>" -> call{suffix}(fields[0], arguments);\n'
        methods += f"""
    private static {carrier}[] elements{suffix}(String text) {{
        String[] texts = text.isEmpty() ? new String[0] : text.split(";");
        var elements = new {carrier}[texts.length];
        for (int index = 0; index < texts.length; index++) elements[index] = {families.java_parse(carrier, "texts[index]")};
        return elements;
    }}

    /** The elements between two guard values, so that the slice under test is the middle of an array. */
    private static {carrier}[] middle{suffix}(String text) {{
        var elements = elements{suffix}(text);
        var backing = new {carrier}[elements.length + 2];
        backing[0] = {GUARD};
        backing[backing.length - 1] = {GUARD};
        System.arraycopy(elements, 0, backing, 1, elements.length);
        return backing;
    }}

    private static String call{suffix}(String function, String[] a) {{
        return switch (function) {{
{''.join(member.java_case() for member in tested(group))}            default -> throw new AssertionError("no generated function for " + function);
        }};
    }}

    /** The sides of a selection by their elements' text, and the element, which is then written. */
    private static String selected{suffix}(Tuple3<{mut_class(integer)}, dev.rjc.runtime.Place<{integer.wrapper}>, {mut_class(integer)}> r) {{
        r._0().sortUnstableByKey(x -> String.valueOf({generate_vec.shown(integer, 'x')}));
        r._2().sortUnstableByKey(x -> String.valueOf({generate_vec.shown(integer, 'x')}));
        return r._0() + "|" + written(r._1(), {families.element_java(integer, 4)}) + "|" + r._2();
    }}
{generate_arrays.java_shown(integer)}"""
    count = sum(len(tested(group)) for group in groups.values())
    return f"""{families.HEADER}package dev.rjc.rust;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.rjc.runtime.Option;
import dev.rjc.runtime.Place;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.TreeSet;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;

/**
 * Runs every generated slice function on the middle of a longer array and compares the result and
 * the whole array afterwards with the real Rust slice. A case that panics in Rust must throw Panic
 * here. The functions are called on the mutable view; for a function that only reads, that view
 * calls the shared one. The expected values in rust-slice.tsv were printed by a program compiled
 * with rustc.
 */
class RustSliceTest {{
    static final int FUNCTIONS = {count};

    @Test void everyGeneratedSliceFunctionAgreesWithRust() throws Exception {{
        var seen = new TreeSet<String>();
        int cases = 0;
        try (var reader = new BufferedReader(new InputStreamReader(
                RustSliceTest.class.getResourceAsStream("rust-slice.tsv"), StandardCharsets.UTF_8))) {{
            for (String line = reader.readLine(); line != null; line = reader.readLine()) {{
                String[] fields = line.split("\\t", -1);
                String[] arguments = fields[1].split(",", -1);
                String owner = fields[0].substring(0, fields[0].lastIndexOf("::"));
                String actual = switch (owner) {{
{dispatch}                    default -> throw new AssertionError("no generated type for " + owner);
                }};
                assertEquals(fields[2], actual, line);
                seen.add(fields[0]);
                cases++;
            }}
        }}
        assertEquals(FUNCTIONS, seen.size(), "every generated function needs cases");
        assertTrue(cases > FUNCTIONS);
    }}

    private static String guard(Supplier<String> body) {{
        try {{
            return body.get();
        }} catch (Panic panic) {{
            return "panic";
        }}
    }}

    /** The parts an iterator yields from the front ("fwd"), the back ("back") or each in turn ("alt"). */
    private static String walk(Iterator<?, ?> it, String mode) {{
        if (mode.equals("hint")) {{
            String before = SizeHint.debug(it.sizeHint());
            it.next();
            String after = SizeHint.debug(it.sizeHint());
            it.next();
            return before + " " + after + " " + SizeHint.debug(it.sizeHint());
        }}
        var parts = new java.util.ArrayList<String>();
        boolean back = mode.equals("back");
        while (true) {{
            Option<?> part = back ? ((DoubleEndedIterator<?, ?>) it).nextBack() : it.next();
            if (part.isNone()) break;
            parts.add(String.valueOf(part.unwrap()));
            if (mode.equals("alt")) back = !back;
        }}
        return String.join("/", parts);
    }}

    /** The view as Rust's Debug prints it, after set writes its first element if it has one. */
    private static String firstSet(Object view, int length, java.util.function.Consumer<Object> set) {{
        if (length > 0) set.accept(null);
        return String.valueOf(view);
    }}

    /** The value in a place, as show gives it, before the place is written with the given value. */
    private static <T> String written(dev.rjc.runtime.Place<T> place, T value) {{
        String old = show(place.get());
        place.set(value);
        return old;
    }}

    private static String show(Object value) {{
        if (value instanceof Character character) return String.valueOf((int) character);
        if (value instanceof Float number) return F32.debug(number);
        if (value instanceof Double number) return F64.debug(number);
        if (value instanceof Option.Some<?> some) return show(some.value());
        if (value instanceof Option.None<?> none) return "none";
        if (value instanceof Tuple2<?, ?> pair) return show(pair._0()) + "|" + show(pair._1());
        if (value instanceof Result.Ok<?, ?> ok) return "ok " + show(ok.value());
        if (value instanceof Result.Err<?, ?> err) return "err " + show(err.error());
        return String.valueOf(value);
    }}
{methods}}}
"""


def rust_program(groups):
    return ("""#![allow(unused_parens, unused_mut, unused_variables, overflowing_literals, clippy::all)]
use std::panic::{catch_unwind, AssertUnwindSafe};

fn middle<T: Copy>(items: &[T], guard: T) -> Vec<T> {
    let mut vector = vec![guard];
    vector.extend_from_slice(items);
    vector.push(guard);
    vector
}

""" + cases_functions([member for group in groups.values() for member in tested(group)]))


def cases_functions(members):
    """One Rust function for the cases of each member, and a main that calls them in order. One main
    with every case took rustc more than ten minutes: its time grows faster than the function."""
    code, calls = "", ""
    for index, member in enumerate(members):
        code += f"fn cases_{index}() {{\n{member.rust_cases()}}}\n\n"
        calls += f"    cases_{index}();\n"
    return code + "fn main() {\n    std::panic::set_hook(Box::new(|_| {}));\n" + calls + "}\n"


class Generated:
    """Everything the slice rules produce, for tools/generate_families.py."""

    def __init__(self, items):
        self.groups = build(items)
        self.files, self.rows, types = {}, [], []
        for rust, (shared, mutable, iterator) in self.groups.items():
            integer = families.ELEMENT[rust]
            self.files[JAVA / f"{shared_class(integer)}.java"] = slice_class(integer, shared, False, items)
            self.files[JAVA / f"{mut_class(integer)}.java"] = slice_class(integer, mutable, True, items)
            self.files[JAVA / f"{iter_class(integer)}.java"] = iter_file(integer, iterator)
            self.rows += [member.row() for member in shared + mutable + iterator if member.native_reason() is None]
            types.append((f"dev.rjc.rust.{iter_class(integer)}", (f"{ITER}<'_, {rust}>", f"<[{rust}]>::iter(&[])", "owned")))
            # The implicit reborrow, as a function.
            name = f"__rjc_{mut_class(integer).lower()}_shared"
            self.rows.append(families.Row(f"dev.rjc.rust.{mut_class(integer)}", "shared", 0, True, False, name,
                                          f"#[inline]\nfn {name}(a0: &mut [{rust}]) -> &[{rust}] {{\n    a0\n}}\n"))
            # Java class -> (Rust type, the value a local starts with, how a local is read).
            types.append((f"dev.rjc.rust.{shared_class(integer)}", (f"&[{rust}]", "&[]", "copy")))
            types.append((f"dev.rjc.rust.{mut_class(integer)}", (f"&mut [{rust}]", "&mut []", "reborrow")))
        for part in PART_ITERATORS:
            self.files[JAVA / f"{part.name}.java"] = part_file(part)
        for integer in families.ELEMENTS:
            self.files[JAVA / f"{generate_arrays.arrays_class(integer)}.java"] = generate_arrays.class_file(integer, False)
            self.files[JAVA / f"{generate_arrays.arrays_mut_class(integer)}.java"] = generate_arrays.class_file(integer, True)
        self.files[TEST] = test_class(self.groups)
        # Java class -> the Rust type it stands for.
        self.rust_types = {}
        for rust in self.groups:
            integer = families.ELEMENT[rust]
            self.rust_types.update({generate_arrays.arrays_class(integer): SLICE, generate_arrays.arrays_mut_class(integer): SLICE})
            self.rust_types.update({shared_class(integer): SLICE, mut_class(integer): SLICE, iter_class(integer): ITER})
        self.rust_types.update({part.name: f"core::slice::{part.name}" for part in PART_ITERATORS})
        self.rows += part_rows() + generate_arrays.rows()
        self.types = tuple(types) + part_types() + generate_arrays.types()
        self.count = sum(len(shared) + len(mutable) + len(iterator) for shared, mutable, iterator in self.groups.values())             + sum(2 + part.double + bool(part.remainder) for part in PART_ITERATORS)

    def rust_program(self):
        return rust_program(self.groups)
