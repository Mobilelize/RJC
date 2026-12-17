"""Generate the Vec<T> functions that take closures, places or ranges, or return iterators.

tools/generators/generate_vec.py writes Vec's functions over plain values and tests them with its own program.
The functions here need what the collection generators already have: closures over &mut elements
(Places), Rust's RangeBounds as a pair of Bounds, and iterator classes walked from both ends. So their
members are tools/generators/generate_deque.py Members, put in the Vec classes by tools/generators/generate_vec.py, and
tested by that shared machinery against real Rust in a test of their own.

rust-src 1.94.1 alloc/src/vec: mod.rs dedup_by_key 2500-2506, dedup_by 2527-2620 (the closure gets
the current element first, then the last one kept), pop_if 2757-2760, resize_with 3051-3061,
extend_from_within 3466-3476, extend_trusted 3924-3936 (one reserve); extract_if.rs new (the range is
checked when extract_if is called, by slice::range), next and drop; drain.rs (the gap closes when the
Drain is dropped).

extract_if is lazy, as Rust's is: an element is tested only when next reaches it. Rust's ExtractIf
sets the vector's length to 0 while it lives and moves the elements not reached down when it is
dropped. Java has no drop, so here the vector is whole after every next: a removed element's
successors move down at once. The elements, their order and the capacity after the iterator is
dropped at any point are Rust's; the cost is a move of the tail per removed element instead of one
move at the end.

Called by tools/generators/generate_vec.py; it has no command line of its own.
"""

import generate_deque as deque
import generate_families as families
import generate_slice
import generate_vec
import generate_walks as walks

TEST = families.TEST.with_name("RustVecMoreTest.java")
VECTORS = families.VECTORS.with_name("rust-vec-more.tsv")
VEC = "alloc::vec::Vec"

# A &mut to the element at an index; `at` must be effectively final where it is used.
PLACE = "Place.of(() -> data[at], value -> data[at] = value)"

# Rust function -> Java body. {C} carrier, {W} wrapper, {V} class.
RULES = {
    "retain_mut": f"""int kept = 0;
        for (int index = 0; index < length; index++) {{
            final int at = index;
            if (f.test({PLACE})) data[kept++] = data[index];
        }}
        length = kept;""",
    "pop_if": f"""if (length == 0) return Option.none();
        final int at = length - 1;
        return predicate.test({PLACE}) ? Option.some(data[--length]) : Option.none();""",
    "resize_with": """if (Long.compareUnsigned(newLen, length) <= 0) {
            length = (int) newLen;
            return;
        }
        reserve(newLen - length);
        while (length < newLen) data[length++] = f.get();""",
    "dedup_by": """if (length < 2) return;
        int kept = 1;
        for (int index = 1; index < length; index++) {
            final int current = index, previous = kept - 1;
            if (!sameBucket.test(Place.of(() -> data[current], value -> data[current] = value),
                                 Place.of(() -> data[previous], value -> data[previous] = value))) data[kept++] = data[index];
        }
        length = kept;""",
    "dedup_by_key": "dedupBy((a, b) -> java.util.Objects.equals(key.apply(a), key.apply(b)));",
    "try_reserve": deque.try_reserve(False),
    "try_reserve_exact": deque.try_reserve(True),
    "extend_from_within": """long[] span = Bound.sliceRange(src._0(), src._1(), length);
        int from = (int) span[0], count = (int) (span[1] - span[0]);
        reserve(count);
        System.arraycopy(data, from, data, length, count);
        length += count;""",
    # The drained elements leave at once; Rust closes the gap when the Drain is dropped.
    "drain": """long[] span = Bound.sliceRange(range._0(), range._1(), length);
        int from = (int) span[0], to = (int) span[1];
        {W}[] drained = new {W}[to - from];
        for (int index = from; index < to; index++) drained[index - from] = data[index];
        System.arraycopy(data, to, data, from, length - to);
        length -= to - from;
        return new VecDrain<>(Ends.of(drained));""",
    "extract_if": f"""long[] span = Bound.sliceRange(range._0(), range._1(), length);
        var walk = new java.util.Iterator<{{W}}>() {{
            private int index = (int) span[0];
            private int end = (int) span[1];
            private boolean found;
            private {{C}} taken;

            @Override public boolean hasNext() {{
                while (!found && index < end) {{
                    final int at = index;
                    if (filter.test({PLACE})) {{
                        taken = data[at];
                        System.arraycopy(data, at + 1, data, at, length - at - 1);
                        length--;
                        end--;
                        found = true;
                    }} else {{
                        index++;
                    }}
                }}
                return found;
            }}

            @Override public {{W}} next() {{
                if (!hasNext()) throw new java.util.NoSuchElementException();
                found = false;
                return taken;
            }}
        }};
        // size_hint is (0, Some(end - idx)), the elements of the range not yet visited (vec/extract_if.rs 101-103).
        return new VecExtractIf<>(Ends.forward(walk), () -> (long) (walk.end - walk.index));""",
}
# Rust's Splice does its work when dropped (vec/splice.rs 56-104, fill 110-131, move_tail 135-149;
# Drain::drop moves the tail back, drain.rs 200-250). Here the same steps run in splice itself, so
# the vector and its capacity are those Rust leaves once the Splice is dropped.
RULES["splice"] = """long[] span = Bound.sliceRange(range._0(), range._1(), length);
        int from = (int) span[0], tailStart = (int) span[1], tailLength = length - tailStart;
        {W}[] drained = new {W}[tailStart - from];
        for (int index = from; index < tailStart; index++) drained[index - from] = data[index];
        I items = replaceWith.intoIter();
        length = from;
        if (tailLength == 0) {
            extend(items);
            return new VecSplice<>(Ends.of(drained));
        }
        boolean filled = true;
        FILL
        if (filled) {
            long additional = items.sizeHint()._0();
            if (additional != 0) {
                MOVE_TAIL
                FILL
            }
        }
        if (filled) {
            var rest = new java.util.ArrayList<{W}>();
            for (Option<{W}> item = items.next(); item.isSome(); item = items.next()) rest.add(item.unwrap());
            if (!rest.isEmpty()) {
                long additional = rest.size();
                MOVE_TAIL
                for ({W} item : rest) data[length++] = item;
            }
        }
        if (tailStart != length) System.arraycopy(data, tailStart, data, length, tailLength);
        length += tailLength;
        return new VecSplice<>(Ends.of(drained));""".replace("MOVE_TAIL", """{
            // Drain::move_tail: room for `additional` more before the tail, by RawVec::reserve of the
            // whole length; then the tail moves up.
            long whole = tailStart + (long) tailLength;
            if (Long.compareUnsigned(additional, data.length - whole) > 0) {
                if (Long.compareUnsigned(additional, -1L - whole) > 0) throw new Panic(\"capacity overflow\");
                grow(whole + additional);
            }
            System.arraycopy(data, tailStart, data, (int) (tailStart + additional), tailLength);
            tailStart += (int) additional;
        }""").replace("FILL", """while (length < tailStart) {
                Option<{W}> item = items.next();
                if (item.isNone()) {
                    filled = false;
                    break;
                }
                data[length++] = item.unwrap();
            }""")
RANGE = "Rust takes any RangeBounds<usize>; here the pair of Bounds, which is one"
ADAPTED = {
    "try_reserve": deque.ADAPTED["try_reserve"],
    "try_reserve_exact": deque.ADAPTED["try_reserve"],
    "drain": RANGE + "; the elements leave the vector at once, as they have when Rust drops the Drain",
    "extract_if": RANGE + "; the vector is whole after every next, where Rust moves the rest when the iterator is dropped",
    "splice": RANGE + "; the replacement is read and the vector is whole when splice returns, as Rust leaves them when the Splice is dropped",
    "extend_from_within": RANGE,
    "dedup_by_key": "K is compared with equals, Java's PartialEq",
}


# ---- alloc::collections::TryReserveError and the growth rule of try_reserve ------------------------
TRY_RESERVE_ERROR = "alloc::collections::TryReserveError"
TRY_RESERVE_CLASS = f"""{families.HEADER}package dev.rjc.rust;

import dev.rjc.runtime.Result;
import dev.rjc.upstream.Rust;

/**
 * Rust's {{@code {TRY_RESERVE_ERROR}}}: a reservation that failed, because the capacity it needed is too
 * large for the collection (CapacityOverflow) or because the memory was not given (AllocError, with
 * the layout that was asked for). Rust's {{@code kind()}} and {{@code TryReserveErrorKind}} are unstable;
 * the kind shows in {{@link #debug}}.
 *
 * <p>{{@link #grow}} is the one rule by which every collection's {{@code try_reserve}} finds its new
 * capacity: rust-src 1.94.1 alloc/src/raw_vec/mod.rs grow_amortized 486-515, grow_exact 754-771,
 * finish_grow 527-552, layout_array 867-873, with core::alloc::Layout::repeat (layout.rs 360) and
 * max_size_for_align (78). A capacity whose layout Rust accepts but that a Java array cannot have
 * (more than {{@code Integer.MAX_VALUE - 8}} elements) is reported as AllocError with that layout: the
 * memory is not given. An OutOfMemoryError of the JVM is not caught.
 */
@Rust(value = "{TRY_RESERVE_ERROR}", adapted = "the kind is shown by debug(): TryReserveErrorKind and kind() are unstable")
public final class TryReserveError {{
    private static final TryReserveError CAPACITY_OVERFLOW = new TryReserveError(0, 0);

    private final long size;    // the layout of an AllocError; align 0 for CapacityOverflow
    private final long align;

    private TryReserveError(long size, long align) {{
        this.size = size;
        this.align = align;
    }}

    /** CapacityOverflow. Not a Rust function. */
    public static TryReserveError capacityOverflow() {{
        return CAPACITY_OVERFLOW;
    }}

    /** AllocError for a layout of {{@code size}} bytes aligned to {{@code align}}. Not a Rust function. */
    public static TryReserveError allocError(long size, long align) {{
        return new TryReserveError(size, align);
    }}

    /**
     * The capacity a buffer of {{@code capacity}} elements of {{@code size}} bytes (aligned to their
     * size), holding {{@code length}}, grows to for {{@code additional}} more, or the error Rust gives.
     * Call it only when the buffer must grow: {{@code additional > capacity - length}}. Amortized
     * growth at least doubles and is at least {{@code minNonZero}}; exact growth is the length needed.
     * Not a Rust function.
     */
    public static Result<Long, TryReserveError> grow(long length, long capacity, long additional, boolean exact, int minNonZero, int size) {{
        long required = length + additional;
        if (Long.compareUnsigned(required, length) < 0) return Result.err(CAPACITY_OVERFLOW);
        long grown = required;
        if (!exact) {{
            if (Long.compareUnsigned(capacity * 2, grown) > 0) grown = capacity * 2;
            if (Long.compareUnsigned(minNonZero, grown) > 0) grown = minNonZero;
        }}
        if (Long.compareUnsigned(grown, (Long.MAX_VALUE - (size - 1)) / size) > 0) return Result.err(CAPACITY_OVERFLOW);
        if (grown > Integer.MAX_VALUE - 8) return Result.err(new TryReserveError(grown * size, size));
        return Result.ok(grown);
    }}

    @Override public boolean equals(Object other) {{
        return other instanceof TryReserveError error && error.size == size && error.align == align;
    }}

    @Override public int hashCode() {{
        return Long.hashCode(size) * 31 + Long.hashCode(align);
    }}

    /** The text of Rust's {{@code Debug}}. Not a Rust function. */
    public String debug() {{
        if (align == 0) return "TryReserveError {{ kind: CapacityOverflow }}";
        return "TryReserveError {{ kind: AllocError {{ layout: Layout {{ size: " + Long.toUnsignedString(size) + ", align: " + align
            + " (1 << " + Long.numberOfTrailingZeros(align) + ") }}, non_exhaustive: () }} }}";
    }}

    /** The message, as Rust's {{@code Display}} prints it (collections/mod.rs 177-186). */
    @Override public String toString() {{
        return "memory allocation failed" + (align == 0 ? " because the computed capacity exceeded the collection's maximum"
            : " because the memory allocator returned an error");
    }}
}}
"""



def class_name(t):
    import generate_vec     # it imports this module
    return generate_vec.class_name(t)


def body(t, name):
    return (RULES[name].replace("{G}", "data = Arrays.copyOf(data, (int) (long) grown.ok().unwrap());").replace("{Z}", str(t.width // 8))
            .replace("{C}", t.carrier).replace("{W}", t.wrapper).replace("{V}", class_name(t)))


STATES = [(0, 0, []), (1, 0, [5]), (3, 0, [1, 2, 3]), (8, 0, [7, 7, 9]), (6, 0, [3, 3, 1, 2, 2, 8])]
FLOAT_STATES = [(6, 0, ["NaN", "NaN", -0.0, 0.0, 1.5])]


# The native form of these Vec members (tools/generators/generate_deque.py NativeForm).
# extend_from_within reserves the range's length after slice::range (vec/mod.rs 3466-3478);
# resize_with extends by extend_trusted, which reserves the missing elements once (3051-3061).
deque.NATIVE_FORMS[VEC] = deque.NativeForm(
    "Vec", {"resize_with": ("(a1 as usize).saturating_sub(a0.len())", False)},
    {"extend_from_within": "let range = (a1.0.map(|v| v as usize), a1.1.map(|v| v as usize));\n"
                           "    if let Some((start, end)) = __rjc_range(range, a0.len()) { __rjc_reserve(a0, end - start, false)?; }\n"
                           "    __rjc_catch(move || a0.extend_from_within(range))"},
    {}, (None, "Option<T>", generate_vec.TRY_RESERVE_RESULT), ("usize", "R"))


class VecMember(deque.Member):
    PATH, SHORT = VEC, "Vec"

    def native_reason(self):
        return None if self.name == "splice" else super().native_reason()

    def row(self):
        return generate_vec.splice_row(self, self.t) if self.name == "splice" else super().row()

    def __init__(self, t, name, items, rules):
        if name == "splice":    # the result names I::IntoIter, whose item is this element type
            for key in ("alloc::vec::Splice<I::IntoIter, A>", "Splice<I::IntoIter, A>"):
                rules.instances[key] = f"VecSplice<{t.wrapper}>"
        super().__init__(t, name, items, rules)

    def rust_cases(self):
        """A replacement iterator of each kind has its own Rust type: one block of cases per kind."""
        if not any(entry[0] == "replacement" for entry in self.inputs()):
            return super().rust_cases()
        code = ""
        for label, rust, _ in deque.closures(self.t, "replacement"):
            self.fixed_replacement = (label, rust)
            code += super().rust_cases()
        return code

    @staticmethod
    def class_of(t):
        return class_name(t)

    @staticmethod
    def body_of(t, name):
        return body(t, name)

    @staticmethod
    def adapted(name):
        return ADAPTED.get(name)

    @staticmethod
    def states_of(t, other):
        return STATES[:3] if other else STATES + (FLOAT_STATES if families.is_float(t) else [])


RUST = """fn make_vec<T: Copy>(capacity: usize, _pops: usize, items: &[T], _filler: T) -> Vec<T> {
    let mut vector = Vec::with_capacity(capacity);
    vector.extend_from_slice(items);
    vector
}

fn state_vec<T: Debug>(vector: &Vec<T>) -> String {
    format!("{}:{:?}", vector.capacity(), vector)
}

"""


def java_make(t):
    return f"""        var made = {class_name(t)}.withCapacity(Long.parseLong(parts[0]));
        if (!parts[2].isEmpty()) {{
            for (String element : parts[2].split(";")) made.push({families.java_parse(t.carrier, "element")});
        }}
        return made;"""


def java_state(t):
    return 'return made.capacity() + ":" + made;'


SPEC = deque.Spec("Vec", VecMember, "RustVecMoreTest", "rust-vec-more.tsv", RUST, java_make, java_state)


class ExtractFirstCase:
    """extract_if dropped after one next: the elements not reached stay, in order, as Rust's drop
    leaves them. Tested with the vector's functions."""

    def __init__(self, t):
        self.t = t
        self.identifier = f"Vec<{t.rust}>::extract_if.first"

    def java(self):
        return ""

    def rust_cases(self):
        t = self.t
        literal = lambda value: families.element_literal(t, value)
        rows = ", ".join(f'("{deque.state_text(t, s)}", {s[0]}usize, {s[1]}usize, &[{", ".join(literal(e) for e in s[2])}] as &[{t.rust}])'
                         for s in VecMember.states_of(t, False))
        kind_type = deque.FN_TYPES["pred_mut"].replace("T", t.rust)
        closures = ", ".join(f'("{label}", ({rust}) as {kind_type})' for label, rust, _ in deque.closures(t, "pred_mut"))
        return (f"    for &(t_v, c_v, p_v, i_v) in &[{rows}] {{\n"
                f"    for &(t_f, f) in &[{closures}] {{\n"
                f"        let out = catch_unwind(AssertUnwindSafe(|| {{\n"
                f"            let mut v = make_vec::<{t.rust}>(c_v, p_v, i_v, {literal(deque.GUARD)});\n"
                f"            let text = {{ let mut it = v.extract_if(.., f); match it.next() {{ Some(x) => {families.rust_shown(t, 'x')}, "
                f'None => String::from("none") }} }};\n'
                f"            [text, state_vec(&v)].join(\"~\")\n"
                f"        }})).unwrap_or_else(|_| String::from(\"panic\"));\n"
                f"        println!(\"{self.identifier}\\t{{}}\\t{{}}\", [t_v, t_f].join(\",\"), out);\n    }}\n    }}\n")

    def java_case(self):
        j = self.t.java_class
        return (f'            case "{self.identifier}" -> guard(() -> {{ {class_name(self.t)} v = make{j}(a[0]); '
                f'var x = v.extractIf(new Tuple2<>(Bound.unbounded(), Bound.unbounded()), pred_mut{j}(a[1])).next(); '
                f'String text = x.isNone() ? "none" : show(x.unwrap()); return String.join("~", text, state(v)); }});\n')


def translator(items):
    rules = generate_slice.translator(items)
    rules.classes["core::iter::IntoIterator"] = "IntoIterator"
    for t in families.ELEMENTS:
        rules.instances[f"Vec<{t.rust}>"] = class_name(t)
        rules.instances[f"Vec<{t.rust}, A>"] = class_name(t)
    return walks.add_instances(rules)


class Generated:
    """The members and their test, for tools/generators/generate_vec.py."""

    def __init__(self, items):
        rules = translator(items)
        for name in RULES:
            if not families.usable(items, f"{VEC}::{name}"):
                raise ValueError(f"{VEC}::{name} has a rule but is not a stable function on every packaged target")
        self.groups = {t.rust: [VecMember(t, name, items, rules) for name in RULES] + [ExtractFirstCase(t)] for t in families.ELEMENTS}
        self.files = {TEST: deque.test_class(self.groups, SPEC), families.JAVA / "TryReserveError.java": TRY_RESERVE_CLASS}
        self.rust_types = {"TryReserveError": TRY_RESERVE_ERROR}
        self.count = sum(1 for group in self.groups.values() for member in group if member.java())
        self.rules = len(RULES)

    def native_rows(self):
        """The native table entries of these members: try_reserve, try_reserve_exact,
        extend_from_within, drain, splice and those that take closures."""
        return deque.native_rows(self.groups)

    def java(self, t):
        """The members for the Vec class of element type t."""
        return "\n" + "\n".join(member.java() for member in self.groups[t.rust] if member.java())

    def rust_program(self):
        return deque.rust_program(self.groups, SPEC)
