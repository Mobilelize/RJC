"""Generate Rust's VecDeque<T> for every primitive element type, with tests against real Rust.

One Java class per element type, as for Vec: VecDeque<i32> is VecDequeI32, a ring buffer over a
Java array. Rust keeps the elements at physical positions head, head + 1, ... (modulo the
capacity) in logical order, so the state Rust exposes (as_slices, capacity) is the capacity, the
head and the elements. The Java class keeps the same three and changes head and capacity by Rust's
rules: rust-src 1.94.1 alloc/src/collections/vec_deque/mod.rs, handle_capacity_increase 628,
reserve 1018-1060, shrink_to 1204, clear 1920, pop/push 2064-2240, swap_remove 2333-2380,
insert 2405-2470, remove 2485-2530, split_off 2537, append 2603, retain_mut 2687, grow 2725,
make_contiguous 2829-2985, rotate 2988-3070, binary_search_by and partition_point 3116-3300.
How Rust moves the elements (wrap_copy) is not copied: where they end up follows from the head.

The test builds each starting state the way the Rust program does (with_capacity, then pushes and
pops that move the head) and compares the result, the capacity and as_slices after every call.

Called by tools/generate_families.py; it has no command line of its own.
"""

import re
from dataclasses import dataclass

import generate_families as families
import generate_shrink
import generate_slice
import generate_vec
import generate_entries as entries
import generate_walks as walks
import rust_signature

JAVA = families.JAVA
TEST = families.TEST.with_name("RustDequeTest.java")
VECTORS = families.VECTORS.with_name("rust-deque.tsv")
DEQUE = "alloc::collections::VecDeque"


def class_name(t):
    return "VecDeque" + t.java_class


def panic(message):
    return f'throw new Panic("{message}")'


# Rust function -> Java body. {C} carrier, {W} wrapper, {V} class, {S}/{M} shared/mutable slice.
RULES = {
    "new": "this(0);",
    "with_capacity": "return new {V}(checked(capacity));",
    "len": "return length;",
    "is_empty": "return length == 0;",
    "capacity": "return data.length;",
    "get": "return Long.compareUnsigned(index, length) >= 0 ? Option.none() : Option.some(data[physical((int) index)]);",
    "front": "return length == 0 ? Option.none() : Option.some(data[head]);",
    "back": "return length == 0 ? Option.none() : Option.some(data[physical(length - 1)]);",
    "push_back": """if (length == data.length) grow();
        data[physical(length)] = value;
        length++;""",
    "push_front": """if (length == data.length) grow();
        head = wrapSub(head, 1);
        data[head] = value;
        length++;""",
    "pop_front": """if (length == 0) return Option.none();
        {C} value = data[head];
        head = physical(1);
        length--;
        return Option.some(value);""",
    "pop_back": """if (length == 0) return Option.none();
        length--;
        return Option.some(data[physical(length)]);""",
    "pop_front_if": "return length != 0 && predicate.test(place(head)) ? popFront() : Option.none();",
    "pop_back_if": "return length != 0 && predicate.test(place(physical(length - 1))) ? popBack() : Option.none();",
    "get_mut": "return Long.compareUnsigned(index, length) >= 0 ? Option.none() : Option.some(place(physical((int) index)));",
    "front_mut": "return length == 0 ? Option.none() : Option.some(place(head));",
    "back_mut": "return length == 0 ? Option.none() : Option.some(place(physical(length - 1)));",
    "iter_mut": "return new VecDequeIterMut<>(Ends.indexed(index -> place(physical(index)), 0, length));",
    "range_mut": """long[] span = Bound.sliceRange(range._0(), range._1(), length);
        return new VecDequeIterMut<>(Ends.indexed(index -> place(physical(index)), (int) span[0], (int) span[1]));""",
    "swap": f"""if (Long.compareUnsigned(i, length) >= 0) {panic('assertion failed: i < self.len()')};
        if (Long.compareUnsigned(j, length) >= 0) {panic('assertion failed: j < self.len()')};
        int left = physical((int) i), right = physical((int) j);
        {{C}} value = data[left];
        data[left] = data[right];
        data[right] = value;""",
    "contains": """for (int index = 0; index < length; index++) {
            if (data[physical(index)] == x) return true;
        }
        return false;""",
    # Rust moves the shorter side: the back part one place on, or the front part one place back.
    "insert": f"""if (Long.compareUnsigned(index, length) > 0) {panic('index out of bounds')};
        if (length == data.length) grow();
        int at = (int) index;
        if (length - at < at) {{
            for (int i = length; i > at; i--) data[physical(i)] = data[physical(i - 1)];
        }} else {{
            head = wrapSub(head, 1);
            for (int i = 0; i < at; i++) data[physical(i)] = data[physical(i + 1)];
        }}
        data[physical(at)] = value;
        length++;""",
    "remove": """if (Long.compareUnsigned(index, length) >= 0) return Option.none();
        int at = (int) index;
        {C} value = data[physical(at)];
        if (length - at - 1 < at) {
            for (int i = at; i < length - 1; i++) data[physical(i)] = data[physical(i + 1)];
        } else {
            for (int i = at; i > 0; i--) data[physical(i)] = data[physical(i - 1)];
            head = physical(1);
        }
        length--;
        return Option.some(value);""",
    "swap_remove_front": """if (Long.compareUnsigned(index, length) >= 0) return Option.none();
        if (index != 0) swap(index, 0);
        return popFront();""",
    "swap_remove_back": """if (Long.compareUnsigned(index, length) >= 0) return Option.none();
        if (index < length - 1) swap(index, length - 1);
        return popBack();""",
    "truncate": "if (Long.compareUnsigned(len, length) < 0) length = (int) len;",
    "clear": """length = 0;
        head = 0;""",
    "reserve": "if (required(additional) > data.length) increased(checked(Math.max(Math.max(data.length * 2L, required(additional)), MIN_CAPACITY)));",
    "reserve_exact": "if (required(additional) > data.length) increased(checked(required(additional)));",
    "shrink_to": """int capacity = data.length;
        if (Long.compareUnsigned(minCapacity, capacity) >= 0 || length == capacity) return;
        int target = Math.max((int) minCapacity, length);
        boolean tailOutside = head + length >= target + 1 && head + length <= capacity;
        int next = head;
        if (length == 0) next = 0;
        else if (head >= target && tailOutside) next = 0;
        else if (head < target && tailOutside) next = head;
        else if (head > capacity - length) next = target - (capacity - head);
        layout(target, next);""",
    "shrink_to_fit": "shrinkTo(0);",
    # extend with a TrustedLen iterator: one reserve, then the elements at the back.
    "resize": """if (Long.compareUnsigned(newLen, length) <= 0) {
            truncate(newLen);
            return;
        }
        reserve(newLen - length);
        while (length < newLen) data[physical(length++)] = value;""",
    "resize_with": """if (Long.compareUnsigned(newLen, length) <= 0) {
            truncate(newLen);
            return;
        }
        reserve(newLen - length);
        while (length < newLen) data[physical(length++)] = generator.get();""",
    "retain": """int kept = 0;
        for (int index = 0; index < length; index++) {
            {C} value = data[physical(index)];
            if (f.test(value)) data[physical(kept++)] = value;
        }
        length = kept;""",
    # Each element once, in order, as Rust's retain_mut calls f; a kept element moves after f wrote it.
    "retain_mut": """int kept = 0;
        for (int index = 0; index < length; index++) {
            int at = physical(index);
            if (f.test(place(at))) data[physical(kept++)] = data[at];
        }
        length = kept;""",
    "rotate_left": f"""if (Long.compareUnsigned(n, length) > 0) {panic('assertion failed: n <= self.len()')};
        int k = length - (int) n;
        if (n <= k) rotateLeftInner((int) n);
        else rotateRightInner(k);""",
    "rotate_right": f"""if (Long.compareUnsigned(n, length) > 0) {panic('assertion failed: n <= self.len()')};
        int k = length - (int) n;
        if (n <= k) rotateRightInner((int) n);
        else rotateLeftInner(k);""",
    "make_contiguous": """int capacity = data.length;
        if (head <= capacity - length) return new {M}(data, head, length);
        int free = capacity - length, headLength = capacity - head, tailLength = length - headLength;
        int next = free >= headLength ? 0 : free >= tailLength ? tailLength : headLength > tailLength ? free : 0;
        layout(capacity, next);
        return new {M}(data, head, length);""",
    "as_slices": """int first = Math.min(length, data.length - head);
        return new Tuple2<>(new {S}(data, length == 0 ? 0 : head, first), new {S}(data, 0, length - first));""",
    "as_mut_slices": """int first = Math.min(length, data.length - head);
        return new Tuple2<>(new {M}(data, length == 0 ? 0 : head, first), new {M}(data, 0, length - first));""",
    "append": """if (other == this) throw new IllegalArgumentException("a deque cannot be appended to itself");
        reserve(other.length);
        for (int index = 0; index < other.length; index++) data[physical(length + index)] = other.data[other.physical(index)];
        length += other.length;
        other.length = 0;
        other.head = 0;""",
    "split_off": f"""if (Long.compareUnsigned(at, length) > 0) {panic('`at` out of bounds')};
        int count = length - (int) at;
        {{V}} other = new {{V}}(count);
        for (int index = 0; index < count; index++) other.data[index] = data[physical((int) at + index)];
        other.length = count;
        length = (int) at;
        return other;""",
    # The searches look at the back half first: the index found among equal elements follows.
    "binary_search_by": """var halves = asSlices();
        {S} front = halves._0(), back = halves._1();
        if (back.length > 0) {
            Ordering order = f.apply(back.data[back.offset]);
            if (order == Ordering.Equal) return Result.ok((long) front.length);
            if (order == Ordering.Less) {
                Result<Long, Long> found = back.binarySearchBy(f);
                return found.isOk() ? Result.ok(found.ok().unwrap() + front.length) : Result.err(found.err().unwrap() + front.length);
            }
        }
        return front.binarySearchBy(f);""",
    "binary_search_by_key": """return binarySearchBy(k -> {
            int order = f.apply(k).compareTo(b);
            return order < 0 ? Ordering.Less : order > 0 ? Ordering.Greater : Ordering.Equal;
        });""",
    "iter": "return new VecDequeIter<>(Ends.indexed(index -> data[physical(index)], 0, length));",
    "range": """long[] span = Bound.sliceRange(range._0(), range._1(), length);
        return new VecDequeIter<>(Ends.indexed(index -> data[physical(index)], (int) span[0], (int) span[1]));""",
    # The drained elements leave at once; Rust closes the gap when the Drain is dropped
    # (vec_deque/drain.rs 94-230): the shorter side moves, the head with it if that is the front.
    "drain": """long[] span = Bound.sliceRange(range._0(), range._1(), length);
        int from = (int) span[0], to = (int) span[1], tail = length - to;
        {W}[] drained = new {W}[to - from];
        for (int index = from; index < to; index++) drained[index - from] = data[physical(index)];
        {C}[] kept = new {C}[from + tail];
        for (int index = 0; index < from; index++) kept[index] = data[physical(index)];
        for (int index = 0; index < tail; index++) kept[from + index] = data[physical(to + index)];
        if (kept.length == 0) head = 0;
        else if (from < tail) head = physical(to - from);
        length = kept.length;
        for (int index = 0; index < length; index++) data[physical(index)] = kept[index];
        return new VecDequeDrain<>(Ends.of(drained));""",
    "partition_point": """var halves = asSlices();
        {S} front = halves._0(), back = halves._1();
        if (back.length > 0 && pred.test(back.data[back.offset])) return back.partitionPoint(pred) + front.length;
        return front.partitionPoint(pred);""",
}


def try_reserve(exact):
    """The body of try_reserve or try_reserve_exact for every class with a growable `data` array and
    `length` (Vec, VecDeque, BinaryHeap): Rust's RawVec rule is TryReserveError.grow. {Z} is the
    element size in bytes, {G} how the class takes the new capacity.

    The Java heap is the allocator here: when it cannot give the new array, the OutOfMemoryError is
    Rust's AllocError with the layout asked for (finish_grow, raw_vec/mod.rs 527-552; an element's
    alignment is its size). Owner decision 2026-12-10."""
    return f"""if (Long.compareUnsigned(additional, data.length - length) <= 0) return Result.ok(Tuple0.UNIT);
        var grown = TryReserveError.grow(length, data.length, additional, {str(exact).lower()}, MIN_CAPACITY, {{Z}});
        if (grown.isErr()) return Result.err(grown.err().unwrap());
        try {{
            {{G}}
        }} catch (OutOfMemoryError refused) {{
            return Result.err(TryReserveError.allocError(grown.ok().unwrap() * {{Z}}, {{Z}}));
        }}
        return Result.ok(Tuple0.UNIT);"""


# Rust checks len + additional, then grows the buffer and moves the head (vec_deque/mod.rs 1100-1160).
RULES["try_reserve"] = try_reserve(False).replace("{G}", "increased((int) (long) grown.ok().unwrap());")
RULES["try_reserve_exact"] = try_reserve(True).replace("{G}", "increased((int) (long) grown.ok().unwrap());")


def binary_search(t):
    return f"""return binarySearchBy(e -> {{
            int order = {t.compare('e', 'x')};
            return order < 0 ? Ordering.Less : order > 0 ? Ordering.Greater : Ordering.Equal;
        }});"""


ORD_ONLY = {"binary_search"}
RANGE_ADAPTED = "Rust takes any RangeBounds<usize>; here the pair of Bounds, which is one"
USIZE_BOUNDS = "(core::ops::Bound<usize>, core::ops::Bound<usize>)"
ADAPTED = {
    "range": RANGE_ADAPTED,
    "range_mut": RANGE_ADAPTED,
    "drain": RANGE_ADAPTED + "; the elements leave the deque at once, as they have when Rust drops the Drain",
    "try_reserve": "a capacity a Java array cannot have is refused as AllocError, where Rust's allocator may give it; the Java heap's OutOfMemoryError is AllocError",
    "try_reserve_exact": "a capacity a Java array cannot have is refused as AllocError, where Rust's allocator may give it; the Java heap's OutOfMemoryError is AllocError",
}
# Rust functions of VecDeque not written here, and why. The rest of the type is in RULES.
NOT_PROVIDED = {}


# -- native form: a collection of primitives is the real Rust collection in native code -----------

@dataclass
class NativeForm:
    """How native code calls the functions of one collection. Functions that grow inside std, where
    a failed allocation aborts the process, reserve first by the rule the function grows by
    (`reserve`: name -> (additional, exact)) or have a body of their own (`bodies`, {T} the
    element type)."""
    path: str                                       # std::collections::VecDeque
    reserve: dict
    bodies: dict
    not_native: dict
    results: tuple
    parameters: tuple = ("usize", "T", "&T", "&mut Self", "R", "&B")     # R: a RangeBounds; &B: a key
    valued: bool = False        # a map: the key is the primitive, the value the Java type parameter V

    def reserving(self, additional, exact):
        """Reserves on the receiver a0 by try_reserve, so a refusal is a Java error, not an abort."""
        method = "try_reserve_exact" if exact == "true" else "try_reserve"
        return f"__rjc_reserved::<{{T}}>(a0.len(), {additional}, a0.{method}({additional}))?;"


NOT_NATIVE = {}
# try_reserve and try_reserve_exact give Rust's Result; native code holds its TryReserveError.
NATIVE_RESULTS = (None, "Self", "T", "Option<T>", "Option<&T>", "usize", "bool", "&[T]", "&mut [T]", generate_vec.TRY_RESERVE_RESULT,
                  "core::result::Result<usize, usize>", "Option<&mut T>", "(&[T], &[T])", "(&mut [T], &mut [T])")
MAP_RESULTS = (None, "Self", "usize", "bool", "Option<V>", "Option<&V>", "Option<(K, V)>", "Option<(&K, &V)>",
               generate_vec.TRY_RESERVE_RESULT, "Option<&mut V>",
               "Option<alloc::collections::btree_map::OccupiedEntry<'_, K, V, A>>")
# Rust path -> its native form; a collection without one is JVM-only. rust-src 1.94.1
# alloc/src/collections/vec_deque/mod.rs: grow, reserve, reserve_exact, resize -> extend, append ->
# reserve; with_capacity and split_off allocate their deque inside std, so here it is reserved
# exactly first, as with_capacity_in does; split_off's drain panics for an `at` past the end, as
# Rust's assert does.
# push_back and push_front test for a full deque themselves and tell rustc that there is room after it: with the usual
# reserve and its return of a fault, or without the hint, LLVM makes the wrap of an index in std a conditional move, on
# which the next index waits. Compiled as one part (RJC_CODEGEN_UNITS=1) a queue's loop then takes 1.6 ns for each number
# and not 1.2; with rustc's own 16 parts it takes 1.6 either way (docs/BENCHMARK-RESULTS.md).
PUSH = ("if a0.len() == a0.capacity() {{ __rjc_grow_deque(a0); }}\n"
        "    // SAFETY: the deque was not full, or __rjc_grow_deque returned: try_reserve(1) gave room for one more.\n"
        "    unsafe {{ core::hint::assert_unchecked(a0.len() < a0.capacity()) }};\n"
        "    __rjc_catch(move || a0.{call}(a1 as {{T}}))")
NATIVE_FORMS = {
    DEQUE: NativeForm(
        "std::collections::VecDeque",
        {"insert": ("1", False),
         "reserve": ("a1 as usize", False), "reserve_exact": ("a1 as usize", True),
         "resize": ("(a1 as usize).saturating_sub(a0.len())", False), "append": ("a1.len()", False),
         # resize_with extends from repeat_with(..).take(n), whose size hint reserves n, as resize does.
         "resize_with": ("(a1 as usize).saturating_sub(a0.len())", False)},
        {"push_back": PUSH.format(call="push_back"), "push_front": PUSH.format(call="push_front"),
         "with_capacity": "let mut deque = std::collections::VecDeque::new();\n"
                          "    __rjc_reserved::<{T}>(0, a0 as usize, deque.try_reserve_exact(a0 as usize))?;\n    Ok(deque)",
         "split_off": "let mut tail = std::collections::VecDeque::new();\n    let length = a0.len().saturating_sub(a1 as usize);\n"
                      "    __rjc_reserved::<{T}>(0, length, tail.try_reserve_exact(length))?;\n"
                      "    __rjc_catch(move || { tail.extend(a0.drain(a1 as usize..)); tail })",
         **generate_shrink.DEQUE_BODIES},
        NOT_NATIVE, NATIVE_RESULTS + ("VecDeque<T>",)),
}


def provided(t, name):
    return not (families.is_float(t) and name in ORD_ONLY)


def body(t, name):
    text = binary_search(t) if name == "binary_search" else RULES[name]
    return (text.replace("{C}", t.carrier).replace("{W}", t.wrapper).replace("{V}", class_name(t)).replace("{Z}", str(t.width // 8))
            .replace("{S}", generate_slice.shared_class(t)).replace("{M}", generate_slice.mut_class(t)))


# ---- test inputs ----------------------------------------------------------------------------
# A state is capacity:pops:elements. with_capacity(capacity), `pops` pushes and pops at the front
# to move the head, then the elements pushed at the back: some states wrap around the end.
STATES = [(0, 0, []), (4, 0, [1, 2]), (4, 3, [1, 2, 3]), (8, 6, [7, 7, 9, 4]), (5, 2, [1, 2, 3]),
          (3, 0, [3, 1, 2]), (4, 2, [5, 6, 7, 8])]
FLOAT_STATES = [(4, 3, ["NaN", -0.0, 0.0])]
OTHERS = STATES[:4]
SIZES = [0, 1, 2, 3, 5, 9]
# try_reserve also gets sizes whose sum with the length overflows, whose layout exceeds isize::MAX for
# the wider elements, and that no allocator gives (2^58 elements is at least 2^58 bytes, more than the
# address space of every packaged target), so the error is the same on every machine.
RESERVE_SIZES = SIZES + [2 ** 58, 2 ** 62, 2 ** 63 - 1, 2 ** 64 - 1]
GUARD = 9


def states(t, other=False):
    return (OTHERS if other else STATES) + ([] if other or not families.is_float(t) else FLOAT_STATES)


def state_text(t, state):
    capacity, pops, elements = state
    return f"{capacity}:{pops}:" + ";".join(families.element_text(t, value) for value in elements)


def closures(t, kind):
    """(label, Rust fn item, Java expression) for a closure parameter of the given kind."""
    lit = lambda value: families.element_literal(t, value)
    java = lambda value: families.element_java(t, value)
    floating = families.is_float(t)
    order = lambda expression: (f"{{ int c = {expression}; return c < 0 ? Ordering.Less : c > 0 ? Ordering.Greater : Ordering.Equal; }}")
    if kind in ("pred", "pred_mut"):
        # A &mut closure gets a Place: it reads the element with get(), and "flip" writes it.
        ref, x = ("&mut ", "x.get()") if kind == "pred_mut" else ("&", "x")
        found = [("gt2", f"|x: {ref}{t.rust}| *x > {lit(2)}", f"x -> {x + ' > ' + java(2) if floating else t.compare(x, java(2)) + ' > 0'}"),
                 ("even", f"|x: {ref}{t.rust}| *x % {lit(2)} == {lit(0)}", f"x -> {x} % {java(2)} == {java(0)}")]
        if kind == "pred_mut" and not floating and t.rust != "char":
            found.append(("flip", f"|x: &mut {t.rust}| {{ *x ^= 1; *x % 2 == 0 }}",
                          f"x -> {{ x.set(({t.carrier}) (x.get() ^ 1)); return x.get() % 2 == 0; }}"))
        return found
    if kind == "order":
        found = []
        for value in (2, 7):
            if floating:
                rust = f"|x: &{t.rust}| x.partial_cmp(&{lit(value)}).unwrap_or(core::cmp::Ordering::Less)"
                expression = (f"x -> x < {java(value)} ? Ordering.Less : x > {java(value)} ? Ordering.Greater : "
                              f"x == {java(value)} ? Ordering.Equal : Ordering.Less")
            else:
                rust = f"|x: &{t.rust}| x.cmp(&{lit(value)})"
                expression = "x -> " + order(t.compare("x", java(value)))
            found.append((f"to{value}", rust, expression))
        return found
    if kind == "key":
        rust = f"|x: &{t.rust}| (*x as u32).to_string()" if t.rust == "char" else f"|x: &{t.rust}| format!(\"{{:?}}\", x)"
        import generate_vec
        return [("debug", rust, f"x -> String.valueOf({generate_vec.shown(t, 'x')})")]
    if kind == "keyvalue_pred":
        return [("keygt2", f"|k: &{t.rust}, _v: &mut i32| *k > {lit(2)}",
                 f"(k, v) -> {'k > ' + java(2) if floating else t.compare('k', java(2)) + ' > 0'}"),
                ("val20", f"|_k: &{t.rust}, v: &mut i32| *v % 20 == 0", "(k, v) -> v.get() % 20 == 0"),
                ("bump", f"|_k: &{t.rust}, v: &mut i32| {{ *v += 1; *v % 20 == 1 }}",
                 "(k, v) -> { v.set(v.get() + 1); return v.get() % 20 == 1; }")]
    if kind == "generator":
        return [("three", f"|| {lit(3)}", f"() -> {java(3)}")]
    if kind == "replacement":
        # Iterators of each size_hint and TrustedLen case: exact and TrustedLen, lower 0, lower 1 of 4.
        import generate_vec
        vec = lambda values: f"vec![{', '.join(lit(value) for value in values)}].into_iter()"
        jvec = lambda values: (f"{generate_vec.class_name(t)}.fromIter(Slice{t.java_class}.of(new {t.carrier}[] {{"
                               f"{', '.join(java(value) for value in values)}}})).intoIter()")
        return [("empty", f"core::iter::empty::<{t.rust}>()", f"Empty.<{t.wrapper}>empty()"),
                ("two", vec([4, 6]), jvec([4, 6])),
                ("five", vec([4, 6, 8, 10, 12]), jvec([4, 6, 8, 10, 12])),
                ("filter", f"{vec([4, 6, 8])}.filter(|_| true)", f"{jvec([4, 6, 8])}.filter(x -> true)"),
                ("chain", f"{vec([4])}.chain({vec([6, 8, 10])}.filter(|_| true))", f"{jvec([4])}.chain({jvec([6, 8, 10])}.filter(x -> true))")]
    c = t.carrier
    if kind == "pair_mut":
        # The current element, then the last one kept; "copy" writes the kept one and keeps both.
        a, b = f"({c}) a.get()", f"({c}) b.get()"
        return [("eq", f"|a: &mut {t.rust}, b: &mut {t.rust}| *a == *b", f"(a, b) -> {a} == {b}"),
                ("le", f"|a: &mut {t.rust}, b: &mut {t.rust}| *a <= *b", f"(a, b) -> {a + ' <= ' + b if floating else t.compare(a, b) + ' <= 0'}"),
                ("copy", f"|a: &mut {t.rust}, b: &mut {t.rust}| {{ *b = *a; false }}", "(a, b) -> { b.set(a.get()); return false; }")]
    if kind == "key_mut":
        return [("third", f"|x: &mut {t.rust}| (*x as i64) / 3", f"x -> (long) ({c}) x.get() / 3")]
    raise ValueError(kind)


FN_TYPES = {"pred": "fn(&T) -> bool", "pred_mut": "fn(&mut T) -> bool", "order": "fn(&T) -> core::cmp::Ordering",
            "key": "fn(&T) -> String", "generator": "fn() -> T", "keyvalue_pred": "fn(&T, &mut i32) -> bool",
            "pair_mut": "fn(&mut T, &mut T) -> bool", "key_mut": "fn(&mut T) -> i64"}


class Member:
    """One function of a collection for one element type. A subclass for another collection
    changes the class attributes; the Rust program has a make and a state function for each."""
    PATH, SHORT = DEQUE, "VecDeque"
    RUST_ARGUMENTS = "{t}"       # the Rust type's arguments in the tests
    # Functions after which Rust's own state is not determined (a hash table's capacity after a
    # removal depends on where the hashes put the elements): the tests compare the contents only.
    CONTENTS_ONLY = ()

    def state_name(self):
        return "contents" if self.name in self.CONTENTS_ONLY else "state"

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
        return states(t, other)

    @classmethod
    def self_class_of(cls, t):
        """The class as a method's own type: a class generic in the value has it, BTreeMapI32<V>."""
        return cls.class_of(t)

    @classmethod
    def java_type_of(cls, t):
        """The class as the test declares a local of it."""
        return cls.class_of(t)

    @staticmethod
    def fixed_of(t):
        """Generic parameters of the Rust function fixed to a type, such as a borrowed key Q."""
        return {"R": USIZE_BOUNDS}

    def __init__(self, t, name, items, rules):
        self.t, self.name = t, name
        self.java_class = self.class_of(t)
        self.instance = f"{self.SHORT}<{t.rust}>"
        self.identifier = f"{self.instance}::{name}"
        self.item = items[f"{self.PATH}::{name}"]
        self.translation = rules.translate(f"{self.PATH}::{name}", self.item, self.instance, self.self_class_of(t), fixed=self.fixed_of(t))
        if self.translation.reasons:
            raise ValueError(f"{self.identifier} has no Java signature: {'; '.join(self.translation.reasons)}")
        self.signature = rust_signature.parse(self.item["signature"])

    def native_reason(self):
        """Why native code cannot call this function, or None. A collection without a native form is JVM-only."""
        form = NATIVE_FORMS.get(self.PATH)
        if form is None:
            return f"{self.SHORT} has no native form yet"
        reason = generate_vec.native_reason(self, form.not_native, form.parameters)
        result = self.signature.result.text if self.signature.result else None
        return reason or (None if result in form.results or result and (generate_vec.ITERATOR_RESULT.fullmatch(result) or generate_vec.SET_OPERATION.fullmatch(result)
                                                                        or generate_vec.EXTRACT_RESULT.fullmatch(result)
                                                                        or result in walks.MAP_PROJECTIONS)
                          else f"result of type {result}")

    def row(self):
        form = NATIVE_FORMS[self.PATH]
        projection = walks.MAP_PROJECTIONS.get(self.signature.result.text) if self.signature.result else None
        if projection is not None:
            return walks.map_projection_row(self, form.path, projection)
        return generate_vec.native_row(self, self.t, form.path, form.reserving, form.reserve, form.bodies, form.valued)

    def java(self):
        notes = "".join(f"\n     * <p>{note}." for note in self.translation.notes if "Allocator" not in note and "bound" not in note)
        reasons = [self.adapted(self.name)] + [note for note in self.translation.notes if note == rust_signature.Translator.PLACE_NOTE]
        adapted = f', adapted = "{"; ".join(reason for reason in reasons if reason)}"' if any(reasons) else ""
        return (f"    /**\n     * {{@code {self.PATH}::{self.name}}}: {{@code {self.item['signature']}}}.{notes}\n     */\n"
                f"    @Rust(value = \"#{self.name}\", part = \"{self.instance}\"{adapted})\n"
                f"    public {self.translation.java(self.java_class)} {{\n        {self.body_of(self.t, self.name)}\n    }}\n")

    def inputs(self):
        """(kind, name) per input, receiver first."""
        inputs = [("state", "v")] if self.signature.receiver else []
        for index, (_, kind) in enumerate(self.signature.parameters):
            name = f"a{index}"
            bounds = " ".join(self.signature.generics.get(kind.name, [])) if kind.kind == "generic" else ""
            text = kind.text
            if text == "usize":
                inputs.append(("size", name))
            elif text in ("T", "&T", "&Q", "K"):
                inputs.append(("element", name, text not in ("T", "K")))
            elif text == "V":
                inputs.append(("value", name))
            elif "RangeBounds<usize>" in bounds:
                inputs.append(("bounds", name))
            elif "RangeBounds<" in bounds:
                inputs.append(("keybounds", name))
            elif "FnMut(&K, &mut V) -> bool" in bounds:
                inputs.append(("keyvalue_pred", name))
            elif text == "&mut Self":
                inputs.append(("other", name))
            elif text == "&Self" or text.startswith("&") and re.sub(r"^'\w+\s+", "", text[1:]).split("::")[-1] in (f"{self.SHORT}<T, A>", f"{self.SHORT}<T>", f"{self.SHORT}<T, S, A>"):
                inputs.append(("otherref", name))
            elif text == "&B":
                inputs.append(("keyvalue", name))
            elif "FnMut(&mut T, &mut T) -> bool" in bounds:
                inputs.append(("pair_mut", name))
            elif "FnMut(&mut T) -> K" in bounds:
                inputs.append(("key_mut", name))
            elif "FnMut(&mut T) -> bool" in bounds or "FnOnce(&mut T) -> bool" in text:
                inputs.append(("pred_mut", name))
            elif "FnMut(&T) -> bool" in bounds:
                inputs.append(("pred", name))
            elif "-> Ordering" in bounds or "-> core::cmp::Ordering" in bounds:
                inputs.append(("order", name))
            elif "-> B" in bounds:
                inputs.append(("key", name))
            elif re.fullmatch(r"IntoIterator<Item = T>", bounds):
                inputs.append(("replacement", name))
            elif "FnMut() -> T" in text or "FnMut() -> T" in bounds:
                inputs.append(("generator", name))
            else:
                raise ValueError(f"{self.identifier}: no test values for a parameter of type {text} {bounds}")
        return inputs

    def elements(self):
        if families.is_float(self.t):
            return [1, 7, "NaN"]
        return [1, 7, self.t.values()[-2]]

    def rust_cases(self):
        t, code, texts, setup, arguments = self.t.rust, "", [], "", []
        literal = lambda value: families.element_literal(self.t, value)
        for entry in self.inputs():
            kind, name = entry[0], entry[1]
            texts.append(f"t_{name}")
            if kind in ("state", "other", "otherref"):
                rows = ", ".join(f'("{state_text(self.t, s)}", {s[0]}usize, {s[1]}usize, &[{", ".join(literal(e) for e in s[2])}] as &[{t}])'
                                 for s in self.states_of(self.t, kind != "state"))
                code += f"    for &(t_{name}, c_{name}, p_{name}, i_{name}) in &[{rows}] {{\n"
                setup += f"            let mut {name} = make_{self.SHORT.lower()}::<{t}>(c_{name}, p_{name}, i_{name}, {literal(GUARD)});\n"
                if kind != "state":
                    arguments.append(("&mut " if kind == "other" else "&") + name)
            elif kind == "size":
                sizes = RESERVE_SIZES if self.name.startswith(("try_reserve", "shrink_to")) else SIZES
                code += f"    for &(t_{name}, {name}) in &[{', '.join(f'(\"{size}\", {size}usize)' for size in sizes)}] {{\n"
                arguments.append(name)
            elif kind == "element":
                rows = ", ".join(f'("{families.element_text(self.t, value)}", {literal(value)})' for value in self.elements())
                code += f"    for &(t_{name}, {name}) in &[{rows}] {{\n"
                arguments.append(("&" if entry[2] else "") + name)
            elif kind == "value":
                code += f'    for &(t_{name}, {name}) in &[("10", 10i32), ("20", 20i32)] {{\n'
                arguments.append(name)
            elif kind == "keyvalue":
                code += f'    for &(t_{name}, {name}) in &[("2", "2"), ("7", "7")] {{\n'
                arguments.append(f"&String::from({name})")
            elif kind == "replacement":     # fixed for this block by the member (VecMember.rust_cases)
                label, rust = self.fixed_replacement
                code += f'    for &(t_{name}, _) in &[("{label}", ())] {{\n'
                arguments.append(rust)
            elif kind in ("bounds", "keybounds"):
                element = "usize" if kind == "bounds" else t
                rows = ", ".join(f'("{label}", {rust})' for label, rust in walks.rust_bounds(None if kind == "bounds" else self.t))
                code += f"    for &(t_{name}, {name}) in &[{rows}] as &[(&str, (Bound<{element}>, Bound<{element}>))] {{\n"
                arguments.append(name)
            else:
                kind_type = FN_TYPES[kind].replace("T", t)
                rows = ", ".join(f'("{label}", ({rust}) as {kind_type})' for label, rust, _ in closures(self.t, kind))
                code += f"    for &(t_{name}, {name}) in &[{rows}] {{\n"
                arguments.append(name)
        call = f"v.{self.name}({', '.join(arguments)})" if self.signature.receiver \
            else f"{self.SHORT}::<{self.RUST_ARGUMENTS.format(t=t)}>::{self.name}({', '.join(arguments)})"
        parts = []
        if self.signature.result is not None:
            parts.append(self.rust_result())
        # A receiver taken by value is gone after the call: only the result is shown.
        consumed = self.signature.receiver == "self"
        parts += [f"{self.state_name()}_{self.SHORT.lower()}(&{entry[1]})" for entry in self.inputs()
                  if entry[0] in ("other", "otherref") or entry[0] == "state" and not consumed]
        code += (f"        let out = catch_unwind(AssertUnwindSafe(|| {{\n{setup}"
                 f"            let r = {call};\n            [{', '.join(parts)}].join(\"~\")\n"
                 f"        }})).unwrap_or_else(|_| String::from(\"panic\"));\n"
                 f"        println!(\"{self.identifier}\\t{{}}\\t{{}}\", [{', '.join(texts) or 'String::new().as_str()'}].join(\",\"), out);\n")
        return code + "    }\n" * len(self.inputs())

    def rust_result(self):
        kind = re.sub(r"'\w+ ", "", self.signature.result.text)
        walk = walks.walk_of(kind)
        if walk:
            return walks.rust_format(walk, self.t)
        # A place is shown, then written with 5, so the state after the call shows the write.
        element_place = f"{{ let s = {families.rust_shown(self.t, '*x')}; *x = {families.element_literal(self.t, 5)}; s }}"
        places = {"Option<&mut T>": f'match r {{ Some(x) => {element_place}, None => String::from("none") }}',
                  "Option<&mut V>": 'match r { Some(x) => { let s = x.to_string(); *x = 5; s }, None => String::from("none") }',
                  "&mut V": "{ let s = r.to_string(); *r = 5; s }"}
        if kind in places:
            return places[kind]
        if "binary_heap::PeekMut" in kind:      # written through DerefMut, then dropped: Rust sifts
            return f'{{ let r = r; let shown: String = match r {{ Some(mut x) => {element_place}, None => String::from("none") }}; shown }}'
        entry = entries.rust_format(kind, self.t)
        if entry:
            return entry
        shown = lambda expression: families.rust_shown(self.t, expression)
        none = 'None => String::from("none")'
        formats = {
            "usize": "(r as i64).to_string()", "bool": "r.to_string()",
            "Option<T>": f"match r {{ Some(value) => {shown('value')}, {none} }}",
            "Option<&T>": f"match r {{ Some(value) => {shown('*value')}, {none} }}",
            "Self": f"state_{self.SHORT.lower()}(&r)", f"{self.SHORT}<T>": f"state_{self.SHORT.lower()}(&r)",
            "&[T]": 'format!("{:?}", r)', "Vec<T, A>": 'format!("{}:{:?}", r.capacity(), r)',
            "(&[T], &[T])": 'format!("{:?}|{:?}", r.0, r.1)', "(&mut [T], &mut [T])": 'format!("{:?}|{:?}", r.0, r.1)',
            "&mut [T]": 'format!("{:?}", r)',
            "Option<V>": f"match r {{ Some(value) => value.to_string(), {none} }}",
            "Option<&V>": f"match r {{ Some(value) => value.to_string(), {none} }}",
            "Option<(&K, &V)>": f"match r {{ Some(pair) => format!(\"{{}}|{{}}\", {shown('*pair.0')}, pair.1), {none} }}",
            "Option<(K, V)>": f"match r {{ Some(pair) => format!(\"{{}}|{{}}\", {shown('pair.0')}, pair.1), {none} }}",
            f"{self.SHORT}<K, V>": f"state_{self.SHORT.lower()}(&r)",
            "core::result::Result<usize, usize>": 'match r { Ok(i) => format!("ok {}", i), Err(i) => format!("err {}", i) }',
            "core::result::Result<(), alloc::collections::TryReserveError>": 'match r { Ok(()) => String::from("ok ()"), Err(e) => format!("err {:?}|{}", e, e) }',
            "Result<(), TryReserveError>": 'match r { Ok(()) => String::from("ok ()"), Err(e) => format!("err {:?}|{}", e, e) }',
        }
        if kind.split("::")[-1].startswith(f"{self.SHORT}<"):
            return f"state_{self.SHORT.lower()}(&r)"
        if kind not in formats:
            raise ValueError(f"{self.identifier}: no test format for the result type {kind}")
        return formats[kind]

    def java_case(self):
        j, statements, arguments, held = self.t.java_class, "", [], []
        for position, entry in enumerate(self.inputs()):
            kind, name, text = entry[0], entry[1], f"a[{position}]"
            if kind in ("state", "other", "otherref"):
                statements += f"{self.java_type_of(self.t)} {name} = make{j}({text}); "
                held.append(name)
                if kind != "state":
                    arguments.append(name)
            elif kind == "size":
                arguments.append(f"Long.parseUnsignedLong({text})")
            elif kind == "element":
                arguments.append(families.java_parse(self.t.carrier, text))
            elif kind == "keyvalue":
                arguments.append(text)
            elif kind == "bounds":
                arguments.append(f"sizes({text})")
            elif kind == "keybounds":
                arguments.append(f"keys{j}({text})")
            elif kind == "value":
                arguments.append(f"Integer.parseInt({text})")
            else:
                arguments.append(f"{kind}{j}({text})")
        if self.translation.constructor:
            call = f"new {self.java_class}({', '.join(arguments)})"
        elif self.translation.static:
            call = f"{self.java_class}.{self.translation.name}({', '.join(arguments)})"
        else:
            call = f"v.{self.translation.name}({', '.join(arguments)})"
        parts = [f"{self.state_name()}({name})" for name in held if not (name == "v" and self.signature.receiver == "self")]
        if self.signature.result is not None:
            statements += f"var r = {call}; "
            walk = walks.walk_of(self.signature.result.text)
            parts.insert(0, f"({walks.java_format(walk)})" if walk else "show(r)")
        else:
            statements += f"{call}; "
        return f'            case "{self.identifier}" -> guard(() -> {{ {statements}return String.join("~", {", ".join(parts)}); }});\n'


def members(items, rules, t):
    names = [name for name in list(RULES) + ["binary_search"] if provided(t, name)]
    return [Member(t, name, items, rules) for name in names]


def deque_class(t, group):
    import generate_vec
    import generate_sources
    name, c = class_name(t), t.carrier
    return f"""{families.HEADER}package dev.rjc.rust;

import dev.rjc.runtime.support.Ends;
import dev.rjc.runtime.Option;
import dev.rjc.runtime.Place;
import dev.rjc.runtime.Result;
import dev.rjc.upstream.Rust;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * Rust's {{@code VecDeque<{t.rust}>}}: a double-ended queue of {{@code {c}}} in a ring buffer. Java generics
 * cannot hold a primitive, so each element type has its own class.
 *
 * <p>The elements sit at positions {{@code head}}, {{@code head + 1}}, ... of the array, modulo its
 * length, which is the capacity. Head and capacity change by Rust's rules, so {{@code as_slices}} and
 * {{@code capacity}} give what Rust gives. Where Rust panics, these methods throw {{@link Panic}}.
 */
@Rust(value = "{DEQUE}", instance = "VecDeque<{t.rust}>", part = "VecDeque<{t.rust}>")
public final class {name}{walks.into_clause("VecDeque", t)} {{
    /** Rust's smallest non-zero capacity for an element of this size. */
    private static final int MIN_CAPACITY = {8 if t.width == 8 else 4};

    private {c}[] data;
    private int head;
    private int length;

    private {name}(int capacity) {{
        data = new {c}[capacity];
    }}

    private static int checked(long capacity) {{
        if (capacity < 0 || capacity > Integer.MAX_VALUE - 8) throw new Panic("capacity overflow");
        return (int) capacity;
    }}

    private long required(long additional) {{
        if (additional < 0 || length + additional < 0) throw new Panic("capacity overflow");
        return length + additional;
    }}

    /** A &mut to the element at an array position. */
    private Place<{t.wrapper}> place(int at) {{
        return Place.of(() -> data[at], value -> data[at] = value);
    }}

    /** The array position of an element: Rust's to_physical_idx. */
    private int physical(int index) {{
        int at = head + index;
        return at >= data.length ? at - data.length : at;
    }}

    private int wrapSub(int at, int by) {{
        int value = at - by;
        return value < 0 ? value + data.length : value;
    }}

    /** The same elements in an array of the given capacity, from the given head. */
    private void layout(int capacity, int newHead) {{
        var next = new {c}[capacity];
        for (int index = 0; index < length; index++) next[(newHead + index) % capacity] = data[physical(index)];
        data = next;
        head = newHead;
    }}

    /** Rust's handle_capacity_increase: where the head is once the buffer has grown. */
    private void increased(int capacity) {{
        int old = data.length;
        int next = head;
        if (head > old - length) {{
            int headLength = old - head, tailLength = length - headLength;
            if (!(headLength > tailLength && capacity - old >= tailLength)) next = capacity - headLength;
        }}
        layout(capacity, next);
    }}

    /** Rust's grow_one: at least double, at least the smallest non-zero capacity. */
    private void grow() {{
        increased(checked(Math.max(Math.max(data.length * 2L, data.length + 1L), MIN_CAPACITY)));
    }}

    private void rotateLeftInner(int mid) {{
        var moved = new {c}[mid];
        for (int index = 0; index < mid; index++) moved[index] = data[physical(index)];
        head = physical(mid);
        for (int index = 0; index < mid; index++) data[physical(length - mid + index)] = moved[index];
    }}

    private void rotateRightInner(int k) {{
        var moved = new {c}[k];
        for (int index = 0; index < k; index++) moved[index] = data[physical(length - k + index)];
        head = wrapSub(head, k);
        for (int index = 0; index < k; index++) data[physical(index)] = moved[index];
    }}

    /** The elements in order as Rust's {{@code Debug}} prints them. */
    @Override public String toString() {{
        var text = new StringBuilder("[");
        for (int index = 0; index < length; index++) {{
            if (index != 0) text.append(", ");
            text.append({generate_vec.shown(t, "data[physical(index)]")});
        }}
        return text.append(']').toString();
    }}

{chr(10).join(member.java() for member in group)}{generate_sources.deque_members(t)}}}
"""


def test_class(groups, spec):
    methods, dispatch = "", ""
    for rust, group in groups.items():
        t = families.ELEMENT[rust]
        j, c, w, name = t.java_class, t.carrier, t.wrapper, spec.member.class_of(t)
        dispatch += f'                    case "{spec.short}<{rust}>" -> call{j}(fields[0], arguments);\n'
        helpers = ""
        for kind, kind_type in (("pred", f"Predicate<{w}>"), ("pred_mut", f"Predicate<dev.rjc.runtime.Place<{w}>>"), ("order", f"Function<{w}, Ordering>"),
                                ("key", f"Function<{w}, String>"), ("generator", f"Supplier<{w}>"),
                                ("keyvalue_pred", f"java.util.function.BiPredicate<{w}, dev.rjc.runtime.Place<Integer>>"),
                                ("pair_mut", f"java.util.function.BiPredicate<dev.rjc.runtime.Place<{w}>, dev.rjc.runtime.Place<{w}>>"),
                                ("key_mut", f"Function<dev.rjc.runtime.Place<{w}>, Long>"),
                                ("replacement", f"IntoIterator<{w}, ?>")):
            arms = " ".join(f'case "{label}" -> {java};' for label, _, java in closures(t, kind))
            helpers += (f"\n    private static {kind_type} {kind}{j}(String label) {{\n"
                        f"        return switch (label) {{ {arms} default -> throw new AssertionError(label); }};\n    }}\n")
        methods += f"""
    private static {name} make{j}(String text) {{
        String[] parts = text.split(":", -1);
{spec.java_make(t)}
    }}

    private static String state({name} made) {{
        {spec.java_state(t)}
    }}
{"" if spec.java_contents is None else f"""
    private static String contents({name} made) {{
        {spec.java_contents(t)}
    }}
"""}
{helpers}{walks.java_key_helpers(t)}
    private static String call{j}(String function, String[] a) {{
        return switch (function) {{
{''.join(member.java_case() for member in group)}            default -> throw new AssertionError("no generated function for " + function);
        }};
    }}
"""
    count = sum(len(group) for group in groups.values())
    return f"""{families.HEADER}package dev.rjc.rust;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.rjc.runtime.Option;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;

/**
 * Runs every generated {spec.short} function from states built as the Rust program builds them, and
 * compares the result, the capacity and as_slices afterwards with the real {spec.short}. A case that
 * panics in Rust must throw Panic here. The expected values in {spec.vectors} were printed by a
 * program compiled with rustc.
 */
class {spec.test} {{
    static final int FUNCTIONS = {count};

    @Test void everyGeneratedFunctionAgreesWithRust() throws Exception {{
        var seen = new TreeSet<String>();
        int cases = 0;
        try (var reader = new BufferedReader(new InputStreamReader(
                {spec.test}.class.getResourceAsStream("{spec.vectors}"), StandardCharsets.UTF_8))) {{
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

    private static String show(Object value) {{
        if (value instanceof Character character) return String.valueOf((int) character);
        if (value instanceof Float number) return F32.debug(number);
        if (value instanceof Double number) return F64.debug(number);
        if (value instanceof dev.rjc.runtime.Place<?> place) return shownPlace(place);
        if (value instanceof TryReserveError error) return error.debug() + "|" + error;
{entries.JAVA_SHOW}
        if (value instanceof Option.Some<?> some) return show(some.value());
        if (value instanceof Option.None<?> none) return "none";
        if (value instanceof Tuple2<?, ?> pair) return show(pair._0()) + "|" + show(pair._1());
        if (value instanceof Result.Ok<?, ?> ok) return "ok " + show(ok.value());
        if (value instanceof Result.Err<?, ?> err) return "err " + show(err.error());
{''.join(f"        if (value instanceof {spec.member.class_of(families.ELEMENT[rust])} made) return state(made);{chr(10)}"
         f"        if (value instanceof Vec{families.ELEMENT[rust].java_class} vec) return vec.capacity() + \":\" + vec;{chr(10)}" for rust in groups)}        return String.valueOf(value);
    }}
{walks.JAVA_HELPERS}{methods}}}
"""


def rust_program(groups, spec):
    code = ("#![allow(unused_parens, unused_mut, unused_variables, overflowing_literals, clippy::all)]\n"
            + ("" if spec.short == "Vec" else f"use std::collections::{spec.short};\n") + "use std::fmt::Debug;\nuse std::ops::Bound;\nuse std::panic::{catch_unwind, AssertUnwindSafe};\n\n"
            + walks.RUST_HELPERS + spec.rust_helpers)
    calls = ""
    index = 0
    for group in groups.values():
        for member in group:
            code += f"fn cases_{index}() {{\n{member.rust_cases()}}}\n\n"
            calls += f"    cases_{index}();\n"
            index += 1
    return code + "fn main() {\n    std::panic::set_hook(Box::new(|_| {}));\n" + calls + "}\n"


@dataclass(frozen=True)
class Spec:
    """What the shared test machinery needs to know of one collection."""
    short: str              # the Rust type's name, VecDeque
    member: type            # the Member class
    test: str               # the JUnit class
    vectors: str            # the file of expected values
    rust_helpers: str       # Rust make_<short> and state_<short>
    java_make: object       # element type -> Java statements that build a value from parts[]
    java_state: object      # element type -> Java statements that show `made`
    java_contents: object = None    # element type -> Java statements that show `made` without capacity


DEQUE_RUST = """fn make_vecdeque<T: Copy>(capacity: usize, pops: usize, items: &[T], filler: T) -> VecDeque<T> {
    let mut deque = VecDeque::with_capacity(capacity);
    for _ in 0..pops { deque.push_back(filler); }
    for _ in 0..pops { deque.pop_front(); }
    for &item in items { deque.push_back(item); }
    deque
}

fn state_vecdeque<T: Debug>(deque: &VecDeque<T>) -> String {
    let (front, back) = deque.as_slices();
    format!("{}:{:?}|{:?}", deque.capacity(), front, back)
}

"""


def deque_make(t):
    return f"""        var made = {class_name(t)}.withCapacity(Long.parseLong(parts[0]));
        for (int pop = Integer.parseInt(parts[1]); pop > 0; pop--) made.pushBack({families.element_java(t, GUARD)});
        for (int pop = Integer.parseInt(parts[1]); pop > 0; pop--) made.popFront();
        if (!parts[2].isEmpty()) {{
            for (String element : parts[2].split(";")) made.pushBack({families.java_parse(t.carrier, "element")});
        }}
        return made;"""


def deque_state(t):
    return """var halves = made.asSlices();
        return made.capacity() + ":" + halves._0() + "|" + halves._1();"""


DEQUE_SPEC = Spec("VecDeque", Member, "RustDequeTest", "rust-deque.tsv", DEQUE_RUST, deque_make, deque_state)


def translator(items):
    rules = generate_slice.translator(items)
    for t in families.ELEMENTS:
        rules.instances[f"VecDeque<{t.rust}>"] = class_name(t)
    return walks.add_instances(rules)


def native_rows(groups):
    return [member.row() for group in groups.values() for member in group
            if isinstance(member, Member) and member.native_reason() is None]


def native_types(groups, name_of, form):
    """Java class -> (Rust type, the value a local starts with, "owned"): owned as a Vec is."""
    value = ", {0}" if form.valued else ""      # a map's value: the native type of the Java type argument
    return tuple((f"dev.rjc.rust.{name_of(families.ELEMENT[rust])}", (f"{form.path}<{rust}{value}>", f"{form.path}::new()", "owned"))
                 for rust in groups)


class Generated:
    """Everything these rules produce, for tools/generate_families.py."""

    def __init__(self, items):
        rules = translator(items)
        for name in list(RULES) + ["binary_search"]:
            if not families.usable(items, f"{DEQUE}::{name}"):
                raise ValueError(f"{DEQUE}::{name} has a rule but is not a stable function on every packaged target")
        self.groups = {t.rust: members(items, rules, t) + [walks.IntoIterMember(Member, t)] for t in families.ELEMENTS}
        self.files = {JAVA / f"{class_name(families.ELEMENT[rust])}.java": deque_class(families.ELEMENT[rust], group)
                      for rust, group in self.groups.items()}
        self.files[TEST] = test_class(self.groups, DEQUE_SPEC)
        self.rust_types = {class_name(families.ELEMENT[rust]): DEQUE for rust in self.groups}
        self.count = sum(len(group) for group in self.groups.values())
        self.rules = len(RULES) + 1
        self.classes = len(self.groups)
        self.rows = native_rows(self.groups)
        # Java class -> (Rust type, the value a local starts with). A VecDeque is owned, as a Vec is.
        self.types = native_types(self.groups, class_name, NATIVE_FORMS[DEQUE])

    def rust_program(self):
        return rust_program(self.groups, DEQUE_SPEC)
