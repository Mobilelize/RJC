"""Generate Rust's BinaryHeap<T> for every primitive element type that is Ord, with tests against real Rust.

One Java class per element type, as for Vec: BinaryHeap<i32> is BinaryHeapI32, a max-heap in a
growable array. as_slice and into_vec show the order of the array, so the Java class moves elements
by Rust's steps: rust-src 1.94.1 alloc/src/collections/binary_heap/mod.rs, pop 652, push 686,
into_sorted_vec 713, sift_up 747, sift_down_range 778, sift_down 820, sift_down_to_bottom 836,
rebuild_tail 873, rebuild 909, append 938, retain 1000 (with RebuildOnDrop 494). Comparisons are
the element type's Ord, unsigned for the unsigned types; float elements are not Ord and have no heap.
The capacity is the inner Vec's, which grows by the Vec rule.

The tests share the collection machinery of tools/generators/generate_deque.py: each state is built by pushes
in order in both languages, and the result, the capacity and as_slice are compared after every call.

Called by tools/generate_families.py; it has no command line of its own.
"""

import generate_deque as deque
import generate_families as families
import generate_shrink
import generate_slice
import generate_walks as walks
import generate_vec

NOT_NATIVE = {}

JAVA = families.JAVA
TEST = families.TEST.with_name("RustHeapTest.java")
VECTORS = families.VECTORS.with_name("rust-heap.tsv")
HEAP = "alloc::collections::BinaryHeap"


def class_name(t):
    return "BinaryHeap" + t.java_class


RULES = {
    "new": "return new {H}(0);",
    "with_capacity": "return new {H}(checked(capacity));",
    **{name: generate_vec.RULES[name] for name in ("len", "capacity", "is_empty", "clear", "reserve", "reserve_exact",
                                                   "shrink_to_fit", "shrink_to")},
    "peek": "return length == 0 ? Option.none() : Option.some(data[0]);",
    "push": """if (length == data.length) grow(length + 1L);
        data[length++] = item;
        siftUp(0, length - 1);""",
    "pop": """if (length == 0) return Option.none();
        {C} item = data[--length];
        if (length > 0) {
            {C} top = data[0];
            data[0] = item;
            item = top;
            siftDownToBottom(0);
        }
        return Option.some(item);""",
    "as_slice": "return new {S}(data, 0, length);",
    "into_vec": """var vec = {VEC}.withCapacity(data.length);
        for (int index = 0; index < length; index++) vec.push(data[index]);
        length = 0;
        return vec;""",
    "into_sorted_vec": """for (int end = length - 1; end > 0; end--) {
            {C} value = data[0];
            data[0] = data[end];
            data[end] = value;
            siftDownRange(0, end);
        }
        return intoVec();""",
    # The larger heap keeps its array; Rust swaps the two heaps first.
    "append": """if (other == this) throw new IllegalArgumentException("a heap cannot be appended to itself");
        if (length < other.length) {
            {C}[] array = data;
            data = other.data;
            other.data = array;
            int count = length;
            length = other.length;
            other.length = count;
        }
        int start = length;
        reserve(other.length);
        System.arraycopy(other.data, 0, data, length, other.length);
        length += other.length;
        other.length = 0;
        rebuildTail(start);""",
    # The order of the array, as Rust's slice iterator gives it.
    "iter": "return new BinaryHeapIter<>(Ends.indexed(index -> data[index], 0, length));",
    "drain": """{W}[] drained = new {W}[length];
        for (int index = 0; index < length; index++) drained[index] = data[index];
        length = 0;
        return new BinaryHeapDrain<>(Ends.of(drained));""",
    # Rust sifts the top down when the PeekMut is dropped after a write (mod.rs 308-320). Java has
    # no drop: a write marks the heap, and the next use of the heap sifts. Rust's borrow keeps the
    # heap unused while the PeekMut lives, so the next use comes after the drop would have.
    "peek_mut": """if (length == 0) return Option.none();
        return Option.some(new BinaryHeapPeekMut<>(Place.of(() -> data[0], value -> {
            data[0] = value;
            unsettled = true;
        }), () -> {
            unsettled = false;
            return pop().unwrap();
        }));""",
    "retain": """int kept = 0, rebuildFrom = length;
        for (int index = 0; index < length; index++) {
            if (f.test(data[index])) data[kept++] = data[index];
            else if (index < rebuildFrom) rebuildFrom = index;
        }
        length = kept;
        rebuildTail(rebuildFrom);""",
}
ADAPTED = {
    "into_vec": "Rust moves the heap into the Vec; here the heap is left empty",
    "into_sorted_vec": "Rust moves the heap into the Vec; here the heap is left empty",
    "drain": "the elements leave the heap at once, as they have when Rust drops the Drain",
    "peek_mut": "the allocator is the global one: PeekMut has no allocator parameter here",
}
NOT_PROVIDED = {}
RULES["try_reserve"] = deque.RULES["try_reserve"].replace("increased((int) (long) grown.ok().unwrap());", "data = Arrays.copyOf(data, (int) (long) grown.ok().unwrap());")
RULES["try_reserve_exact"] = deque.RULES["try_reserve_exact"].replace("increased((int) (long) grown.ok().unwrap());", "data = Arrays.copyOf(data, (int) (long) grown.ok().unwrap());")
ADAPTED["try_reserve"] = ADAPTED["try_reserve_exact"] = deque.ADAPTED["try_reserve"]


# Every function but the constructors first finishes what a PeekMut that wrote the top left to do.
SETTLES = lambda name: name not in ("new", "with_capacity")


def body(t, name):
    return ("settle();\n        " if SETTLES(name) else "") + (RULES[name].replace("{C}", t.carrier).replace("{W}", t.wrapper).replace("{H}", class_name(t)).replace("{Z}", str(t.width // 8)).replace("{S}", generate_slice.shared_class(t))
            .replace("{VEC}", generate_vec.class_name(t)))


STATES = [(0, 0, []), (1, 0, [5]), (4, 0, [1, 2, 3]), (8, 0, [7, 7, 9, 4, 1]), (3, 0, [3, 1, 2, 2, 8, 6, 9, 9])]


class HeapMember(deque.Member):
    PATH, SHORT = HEAP, "BinaryHeap"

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
        return STATES[:3] if other else STATES


RUST = """fn make_binaryheap<T: Ord>(capacity: usize, _pops: usize, items: &[T], _filler: T) -> BinaryHeap<T> where T: Copy {
    let mut heap = BinaryHeap::with_capacity(capacity);
    for &item in items { heap.push(item); }
    heap
}

fn state_binaryheap<T: Debug>(heap: &BinaryHeap<T>) -> String {
    format!("{}:{:?}", heap.capacity(), heap.as_slice())
}

"""


def java_make(t):
    return f"""        var made = {class_name(t)}.withCapacity(Long.parseLong(parts[0]));
        if (!parts[2].isEmpty()) {{
            for (String element : parts[2].split(";")) made.push({families.java_parse(t.carrier, "element")});
        }}
        return made;"""


def java_state(t):
    return 'return made.capacity() + ":" + made.asSlice();'


SPEC = deque.Spec("BinaryHeap", HeapMember, "RustHeapTest", "rust-heap.tsv", RUST, java_make, java_state)


def heap_class(t, group):
    name, c = class_name(t), t.carrier
    less_equal = lambda a, b: f"{t.compare(a, b)} <= 0"
    return f"""{families.HEADER}package dev.rjc.rust;

import dev.rjc.runtime.support.Ends;
import dev.rjc.runtime.Option;
import dev.rjc.runtime.Place;
import dev.rjc.runtime.Result;
import dev.rjc.upstream.Rust;
import java.util.Arrays;
import java.util.function.Predicate;

/**
 * Rust's {{@code BinaryHeap<{t.rust}>}}: a max-heap of {{@code {c}}} in a growable array. Java generics
 * cannot hold a primitive, so each element type has its own class.
 *
 * <p>The array is in the order Rust's heap keeps, because the elements move by Rust's steps;
 * {{@code as_slice}} and {{@code into_vec}} show it. Elements compare by {{@code {t.rust}}}'s order. Where
 * Rust panics, these methods throw {{@link Panic}}.
 */
@Rust(value = "{HEAP}", instance = "BinaryHeap<{t.rust}>", part = "BinaryHeap<{t.rust}>")
public final class {name}{walks.into_clause("BinaryHeap", t)} {{
{generate_vec.owned_buffer(name, c, 8 if t.width == 8 else 4)}
    /** A PeekMut wrote the top, and the heap has not sifted it yet: what Rust's PeekMut drop does. */
    private boolean unsettled;

    private void settle() {{
        if (!unsettled) return;
        unsettled = false;
        if (length > 1) siftDownRange(0, length);
    }}

    /** Rust's sift_up: moves the element at pos up while it is greater than its parent. */
    private int siftUp(int start, int pos) {{
        {c} element = data[pos];
        while (pos > start) {{
            int parent = (pos - 1) / 2;
            if ({less_equal('element', 'data[parent]')}) break;
            data[pos] = data[parent];
            pos = parent;
        }}
        data[pos] = element;
        return pos;
    }}

    /** Rust's sift_down_range: moves the element at pos down, within [0, end). */
    private int siftDownRange(int pos, int end) {{
        {c} element = data[pos];
        int child = 2 * pos + 1;
        int last = end >= 2 ? end - 2 : 0;
        while (child <= last) {{
            if ({less_equal('data[child]', 'data[child + 1]')}) child++;
            if ({t.compare('element', 'data[child]')} >= 0) {{
                data[pos] = element;
                return pos;
            }}
            data[pos] = data[child];
            pos = child;
            child = 2 * pos + 1;
        }}
        if (child == end - 1 && {t.compare('element', 'data[child]')} < 0) {{
            data[pos] = data[child];
            pos = child;
        }}
        data[pos] = element;
        return pos;
    }}

    /** Rust's sift_down_to_bottom: down to a leaf without comparing, then up. */
    private void siftDownToBottom(int pos) {{
        int end = length, start = pos;
        {c} element = data[pos];
        int child = 2 * pos + 1;
        int last = end >= 2 ? end - 2 : 0;
        while (child <= last) {{
            if ({less_equal('data[child]', 'data[child + 1]')}) child++;
            data[pos] = data[child];
            pos = child;
            child = 2 * pos + 1;
        }}
        if (child == end - 1) {{
            data[pos] = data[child];
            pos = child;
        }}
        data[pos] = element;
        siftUp(start, pos);
    }}

    /** Rust's rebuild_tail: restores the heap after the elements from start on changed. */
    private void rebuildTail(int start) {{
        if (start == length) return;
        int tail = length - start;
        boolean rebuild = start < tail || (length <= 2048
                ? 2L * length < (long) tail * (31 - Integer.numberOfLeadingZeros(start))
                : 2L * length < tail * 11L);
        if (rebuild) {{
            for (int n = length / 2; n > 0; ) siftDownRange(--n, length);
        }} else {{
            for (int index = start; index < length; index++) siftUp(0, index);
        }}
    }}

    /** The array in heap order, as Rust's {{@code Debug}} prints the heap. */
    @Override public String toString() {{
        return new {generate_slice.shared_class(t)}(data, 0, length).toString();
    }}

{chr(10).join(member.java() for member in group if member.java())}}}
"""


def translator(items):
    rules = generate_slice.translator(items)
    for t in families.ELEMENTS:
        rules.instances[f"BinaryHeap<{t.rust}>"] = class_name(t)
        rules.instances[f"Vec<{t.rust}, A>"] = generate_vec.class_name(t)
        rules.instances[f"Vec<{t.rust}>"] = generate_vec.class_name(t)
        for path in (PEEK, "PeekMut"):
            rules.instances[f"{path}<{t.rust}, A>"] = f"BinaryHeapPeekMut<{t.wrapper}>"
    return walks.add_instances(rules)


ELEMENTS = [t for t in families.ELEMENTS if not families.is_float(t)]
PEEK = "alloc::collections::binary_heap::PeekMut"
PEEK_CLASS = f"""{families.HEADER}package dev.rjc.rust;

import dev.rjc.runtime.Place;
import dev.rjc.upstream.Rust;
import java.util.function.Supplier;

/**
 * Rust's {{@code {PEEK}}}: the greatest element of a heap, which may be written. As a Place it is
 * Rust's Deref and DerefMut. Rust sifts a written top down when the PeekMut is dropped; here the
 * heap sifts it before its next use, which Rust's borrow puts after that drop.
 */
@Rust(value = "{PEEK}", adapted = "generic in the element: a Place of the heap's top; the sift of its drop comes at the heap's next use")
public final class BinaryHeapPeekMut<T> implements Place<T> {{
    private final Place<T> top;
    private final Supplier<T> pop;

    /** The top of a heap, and how the heap pops it without first sifting it. Not a Rust function. */
    public BinaryHeapPeekMut(Place<T> top, Supplier<T> pop) {{
        this.top = top;
        this.pop = pop;
    }}

    @Override public T get() {{
        return top.get();
    }}

    @Override public void set(T value) {{
        top.set(value);
    }}

    /**
     * {{@code {PEEK}::pop}}: {{@code fn(this: PeekMut<'a, T, A>) -> T}}. A written top is popped as it is:
     * Rust does not sift it first (mod.rs 434-448).
     */
    @Rust(value = "#pop", adapted = "generic in the element; the allocator is the global one")
    public static <T> T pop(BinaryHeapPeekMut<T> this_) {{
        return this_.pop.get();
    }}
}}
"""


class PeekPopCase:
    """PeekMut::pop, run from the heap states: a function of PeekMut, tested with the heap."""

    def __init__(self, t):
        self.t = t
        self.identifier = f"BinaryHeap<{t.rust}>::PeekMut.pop"

    def java(self):
        return ""

    def rust_cases(self):
        t = self.t
        literal = lambda value: families.element_literal(t, value)
        rows = ", ".join(f'("{deque.state_text(t, s)}", {s[0]}usize, {s[1]}usize, &[{", ".join(literal(e) for e in s[2])}] as &[{t.rust}])'
                         for s in STATES)
        return (f"    for &(t_v, c_v, p_v, i_v) in &[{rows}] {{\n"
                f"        let out = catch_unwind(AssertUnwindSafe(|| {{\n"
                f"            let mut v = make_binaryheap::<{t.rust}>(c_v, p_v, i_v, {literal(deque.GUARD)});\n"
                f"            let text = match v.peek_mut() {{ Some(p) => {{ let r = std::collections::binary_heap::PeekMut::pop(p); "
                f'{families.rust_shown(t, "r")} }}, None => String::from("none") }};\n'
                f"            [text, state_binaryheap(&v)].join(\"~\")\n"
                f"        }})).unwrap_or_else(|_| String::from(\"panic\"));\n"
                f"        println!(\"{self.identifier}\\t{{}}\\t{{}}\", t_v, out);\n    }}\n")

    def java_case(self):
        j = self.t.java_class
        return (f'            case "{self.identifier}" -> guard(() -> {{ {class_name(self.t)} v = make{j}(a[0]); var p = v.peekMut(); '
                f'String text = p.isNone() ? "none" : show(BinaryHeapPeekMut.pop(p.unwrap())); return String.join("~", text, state(v)); }});\n')


# The native form (tools/generators/generate_deque.py NativeForm). push grows the inner Vec by its amortized
# rule (binary_heap/mod.rs push 686 -> Vec::push), reserve and reserve_exact are the Vec's. append
# swaps the heaps when self is the shorter one and then appends to the longer one (938-946), so the
# reservation is on that one. into_vec and into_sorted_vec take the heap by value and keep its memory
# (713-731, 1325), so nothing is reserved.
deque.NATIVE_FORMS[HEAP] = deque.NativeForm(
    "std::collections::BinaryHeap",
    {"push": ("1", False), "reserve": ("a1 as usize", False), "reserve_exact": ("a1 as usize", True)},
    {"with_capacity": "let mut heap = std::collections::BinaryHeap::new();\n"
                      "    __rjc_reserved::<{T}>(0, a0 as usize, heap.try_reserve_exact(a0 as usize))?;\n    Ok(heap)",
     "append": "let (longer, extra) = if a0.len() < a1.len() { (&mut *a1, a0.len()) } else { (&mut *a0, a1.len()) };\n"
               "    __rjc_reserved::<{T}>(longer.len(), extra, longer.try_reserve(extra))?;\n"
               "    __rjc_catch(move || std::collections::BinaryHeap::append(a0, a1))",
     **generate_shrink.HEAP_BODIES},
    deque.NOT_NATIVE, deque.NATIVE_RESULTS + ("BinaryHeap<T>", "Vec<T>", "Vec<T, A>", "Option<alloc::collections::binary_heap::PeekMut<'_, T, A>>"))

# Native code holds Rust's own PeekMut, which sifts the heap when it is dropped. Java sifts at the
# heap's next use. No program sees the difference: the PeekMut borrows the heap, and as it has a
# Drop, rustc refuses any use of the heap before it is dropped. The element is left to rustc: Java
# names its carrier. It has no Default, so its local starts unassigned.
PEEK_TYPE = ("dev.rjc.rust.BinaryHeapPeekMut", ("std::collections::binary_heap::PeekMut<'_, _>", "<assigned before use>", "owned"))


def peek_rows():
    """The functions of a PeekMut: Deref, DerefMut (which marks the heap to be sifted) and pop."""
    peek = "std::collections::binary_heap::PeekMut<'_, T>"
    element = "T: Ord + Copy + RjcItem"
    row = lambda name, parameters, instance, generics, inputs, result, body, moves=False: families.Row(
        PEEK_TYPE[0], name, parameters, instance, True, f"__rjc_peekmut_{name}",
        families.wrapper(f"__rjc_peekmut_{name}", generics, inputs, result, body, True), moves)
    return [row("get", 0, True, [element], [f"a0: &{peek}"], "T::Java", "RjcItem::java(**a0)"),
            families.Row(PEEK_TYPE[0], "set", 1, True, True, "__rjc_peekmut_set",
                         f"#[inline]\nfn __rjc_peekmut_set<T: Ord, J>(a0: &mut {peek}, a1: J) -> Result<(), JavaFault>\n"
                         "where for<'b> &'b mut T: RjcItem<Java = &'b mut J> {\n"
                         "    __rjc_catch(move || *RjcItem::java(&mut **a0) = a1)\n}\n"),
            row("pop", 1, False, [element], [f"a0: {peek}"], "T::Java",
                "RjcItem::java(std::collections::binary_heap::PeekMut::pop(a0))", True)]


class Generated:
    """Everything these rules produce, for tools/generate_families.py."""

    def __init__(self, items):
        rules = translator(items)
        for name in RULES:
            if not families.usable(items, f"{HEAP}::{name}"):
                raise ValueError(f"{HEAP}::{name} has a rule but is not a stable function on every packaged target")
        self.groups = {t.rust: [HeapMember(t, name, items, rules) for name in RULES] + [walks.IntoIterMember(HeapMember, t), PeekPopCase(t)]
                       for t in ELEMENTS}
        self.files = {JAVA / f"{class_name(families.ELEMENT[rust])}.java": heap_class(families.ELEMENT[rust], group)
                      for rust, group in self.groups.items()}
        self.files[TEST] = deque.test_class(self.groups, SPEC)
        self.rust_types = {class_name(families.ELEMENT[rust]): HEAP for rust in self.groups}
        if PEEK not in items:
            raise ValueError(f"{PEEK} is not in the snapshot")
        self.files[JAVA / "BinaryHeapPeekMut.java"] = PEEK_CLASS
        self.rust_types["BinaryHeapPeekMut"] = PEEK
        self.count = sum(len(group) for group in self.groups.values())
        self.rules = len(RULES) + 1
        self.classes = len(self.groups) + 1
        self.rows = deque.native_rows(self.groups) + peek_rows()
        self.types = deque.native_types(self.groups, class_name, deque.NATIVE_FORMS[HEAP]) + (PEEK_TYPE,)

    def rust_program(self):
        return deque.rust_program(self.groups, SPEC)
