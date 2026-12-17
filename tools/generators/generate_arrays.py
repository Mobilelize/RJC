"""Generate the Java classes for a slice of arrays, Rust's &[[T; N]] and &mut [[T; N]].

`as_chunks` and its three siblings return one. Rust's const N is a field here: every array of the
slice has the same size, which as_chunks was given. ArraysI32 is `&[[i32; N]]` and ArraysMutI32 is
`&mut [[i32; N]]`; both are views of a range of a Java array, and each array is a view of its elements.

Part of tools/generators/generate_slice.py, whose test program also runs these functions on every result of as_chunks.
"""

import generate_families as families

ITER_NOTE = "Rust's Iter<[T; N]> yields the arrays; ChunksExact yields the same views in the same order"
STRINGS_NOTE = "Rust also joins a slice of strings; here the items are arrays"


def arrays_class(integer):
    return "Arrays" + integer.java_class


def arrays_mut_class(integer):
    return "ArraysMut" + integer.java_class


def method(name, adapted, instance, declaration, body, part):
    chosen = f', instance = "{instance}"' if instance else ""
    note = f', adapted = "{adapted}"' if adapted else ""
    return (f"    /** {{@code slice::{name}}} for {{@code {part}}}. */\n"
            f'    @Rust(value = "slice::{name}", part = "{part}"{chosen}{note})\n    public {declaration} {{\n        {body}\n    }}\n')


def class_file(t, mutable):
    """The class of &[[T; N]], or of &mut [[T; N]]."""
    name = arrays_mut_class(t) if mutable else arrays_class(t)
    S, M, V, C = "Slice" + t.java_class, "SliceMut" + t.java_class, "Vec" + t.java_class, t.carrier
    part = f"&mut [[{t.rust}; N]]" if mutable else f"&[[{t.rust}; N]]"
    element = "the array is a view of its elements"
    at = "data, offset + (int) index * size, size"
    rules = [
        ("len", "", "", "long len()", "return count;"),
        ("is_empty", "", "", "boolean isEmpty()", "return count == 0;"),
    ]
    if mutable:
        rules += [
            ("get_mut", element, "::<usize>", f"Option<{M}> getMut(long index)",
             f"return Long.compareUnsigned(index, count) < 0 ? Option.some(new {M}({at})) : Option.none();"),
            ("iter_mut", ITER_NOTE.replace("Iter<", "IterMut<").replace("ChunksExact", "ChunksExactMut"), "", f"ChunksExactMut<{M}> iterMut()",
             "return asFlattenedMut().chunksExactMut(size);"),
            ("as_flattened_mut", "", "", f"{M} asFlattenedMut()", f"return new {M}(data, offset, count * size);"),
        ]
    else:
        # alloc/src/slice.rs 724-782 at 1.94.1: one allocation of the exact length; none for no arrays.
        def joined(extra, between):
            return f"""if (count == 0) return new {V}();
        {V} vector = {V}.withCapacity((long) count * size + {extra});
        for (int index = 0; index < count; index++) {{
            if (index != 0) {between};
            vector.extendFromSlice(new {S}(data, offset + index * size, size));
        }}
        return vector;"""
        rules += [
            ("get", element, "::<usize>", f"Option<{S}> get(long index)",
             f"return Long.compareUnsigned(index, count) < 0 ? Option.some(new {S}({at})) : Option.none();"),
            ("iter", ITER_NOTE, "", f"ChunksExact<{S}> iter()", "return asFlattened().chunksExact(size);"),
            ("as_flattened", "", "", f"{S} asFlattened()", f"return new {S}(data, offset, count * size);"),
            ("concat", STRINGS_NOTE, "", f"{V} concat()", "return asFlattened().toVec();"),
            ("join", STRINGS_NOTE, "Join<&T>", f"{V} join({C} separator)", joined("count - 1", "vector.push(separator)")),
            ("join", "a slice between the arrays; its own name, as native functions are found by name and number of arguments",
             "Join<&[T]>", f"{V} joinSlice({S} separator)", joined("(long) separator.length * (count - 1)", "vector.extendFromSlice(separator)")),
        ]
    members = "\n".join(method(*rule, part) for rule in rules)
    maker = "as_chunks_mut" if mutable else "as_chunks"
    return f"""{families.HEADER}package dev.rjc.rust;

import dev.rjc.runtime.Option;
import dev.rjc.upstream.Rust;

/**
 * Rust's {{@code {part}}}: a {"mutable" if mutable else "shared"} view of arrays of one size that lie one after the other, as
 * {{@code {maker}}} of a slice gives it. It does not own them.
 *
 * <p>Rust's {{@code N}} is the field {{@link #size}}; it is never 0.
 */
@Rust(value = "slice", instance = "[[{t.rust}; N]]", part = "{part}", adapted = "Rust's const N is a field; [T; N] is a view of N elements")
public final class {name} {{
    /** The JVM representation: the array, where the view starts in it, how many arrays it has, and N. Not Rust. */
    public final {C}[] data;
    public final int offset;
    public final int count;
    public final int size;

    /** Made by {{@code {maker}}}. Not a Rust function. */
    public {name}({C}[] data, int offset, int count, int size) {{
        this.data = data;
        this.offset = offset;
        this.count = count;
        this.size = size;
    }}

    /** The arrays as Rust's {{@code Debug}} prints them. */
    @Override public String toString() {{
        var text = new StringBuilder("[");
        for (int index = 0; index < count; index++) {{
            text.append(index == 0 ? "" : ", ").append(new {S}(data, offset + index * size, size));
        }}
        return text.append(']').toString();
    }}

{members}}}
"""


def types():
    """A local's type leaves N to rustc; it starts unassigned, as nothing gives its N before that."""
    made = []
    for t in families.ELEMENTS:
        made.append((f"dev.rjc.rust.{arrays_class(t)}", (f"&[[{t.rust}; _]]", "<assigned before use>", "copy")))
        made.append((f"dev.rjc.rust.{arrays_mut_class(t)}", (f"&mut [[{t.rust}; _]]", "<assigned before use>", "reborrow")))
    return tuple(made)


def rows():
    """Rust's own functions, generic over the element where its Java carrier does not matter.

    N is never the first parameter of a wrapper: the compiler takes a leading `const N` from the
    Java call (RustIntrinsic.constArgument), and here rustc finds it in the type of the slice."""
    shared = [
        ("len", "len", 0, "i64", "a0.len() as i64"), ("isEmpty", "is_empty", 0, "bool", "a0.is_empty()"),
        ("get", "get", 1, "Option<&[T]>", "a0.get(a1 as usize).map(|array| &array[..])"),
        ("iter", "iter", 0, "core::slice::ChunksExact<'_, T>", "a0.as_flattened().chunks_exact(N)"),
        ("asFlattened", "as_flattened", 0, "&[T]", "a0.as_flattened()"),
        ("concat", "concat", 0, "Vec<T>", "a0.concat()"),
    ]
    mutable = [
        ("len", "len", 0, "i64", "a0.len() as i64"), ("isEmpty", "is_empty", 0, "bool", "a0.is_empty()"),
        ("getMut", "get_mut", 1, "Option<&mut [T]>", "a0.get_mut(a1 as usize).map(|array| &mut array[..])"),
        ("iterMut", "iter_mut", 0, "core::slice::ChunksExactMut<'_, T>", "a0.as_flattened_mut().chunks_exact_mut(N)"),
        ("asFlattenedMut", "as_flattened_mut", 0, "&mut [T]", "a0.as_flattened_mut()"),
    ]
    made = []
    for position, t in enumerate(families.ELEMENTS):
        carrier = families.CARRIER[t.carrier][0]
        for name, kind, rules in ((arrays_class(t), "&[[T; N]]", shared), (arrays_mut_class(t), "&mut [[T; N]]", mutable)):
            for java_name, rust, parameters, result, body in rules:
                function = f"__rjc_arrays{'_mut' if rules is mutable else ''}_{rust}"
                source = families.wrapper(function, ["T: Clone", "const N: usize"], [f"a0: {kind}"] + ["a1: i64"] * parameters, result, body, True)
                made.append(families.Row(f"dev.rjc.rust.{name}", java_name, parameters, True, True, function, "" if position else source))
        cast = "" if carrier == t.rust else f" as {t.rust}"
        for java_name, separator, value in (("join", carrier, f"&(a1{cast})"), ("joinSlice", f"&[{t.rust}]", "a1")):
            function = f"__rjc_{arrays_class(t).lower()}_{java_name.lower()}"
            made.append(families.Row(f"dev.rjc.rust.{arrays_class(t)}", java_name, 1, True, True, function, families.wrapper(
                function, ["'a", "const N: usize"], [f"a0: &'a [[{t.rust}; N]]", f"a1: {separator}"], f"Vec<{t.rust}>", f"a0.join({value})", True)))
    return made


# ---- what the tests of as_chunks print of the arrays -----------------------------------------

def rust_shown(t, mutable, last):
    """The text of r, the pair as_chunks returns (last: as_rchunks, whose arrays come second)."""
    one, two, four = (families.element_literal(t, value) for value in (1, 2, 4))
    pair = "(rest, arrays)" if last else "(arrays, rest)"
    if mutable:
        return (f'{{ let {pair} = r; let len = arrays.len(); for part in arrays.iter_mut() {{ if let Some(x) = part.first_mut() {{ *x = {four}; }} }} '
                f'if let Some(part) = arrays.get_mut(1) {{ if let Some(x) = part.first_mut() {{ *x = {two}; }} }} let empty = arrays.is_empty(); let flat = arrays.as_flattened_mut(); '
                f'if let Some(last) = flat.last_mut() {{ *last = {one}; }} format!("{{}} {{}} {{:?}}|{{:?}}", len, empty, flat, rest) }}')
    return (f'{{ let {pair} = r; let vec = |v: Vec<{t.rust}>| format!("{{:?}}^{{}}", v, v.capacity()); '
            'let parts: Vec<String> = arrays.iter().map(|part| format!("{:?}", part)).collect(); '
            'let second = match arrays.get(1) { Some(part) => format!("{:?}", part), None => String::from("none") }; '
            'format!("{} {} {:?} {} {} {:?} {} {} {}|{:?}", arrays.len(), arrays.is_empty(), arrays, parts.join("/"), second, arrays.as_flattened(), '
            f'vec(arrays.concat()), vec(arrays.join(&{one})), vec(arrays.join(&[{two}, {one}][..])), rest) }}')


def java_shown(t):
    """The helpers of the test class that print the same."""
    one, two, four = (families.element_java(t, value) for value in (1, 2, 4))
    suffix, S, M = t.java_class, "Slice" + t.java_class, "SliceMut" + t.java_class
    return f"""
    private static String arrays{suffix}({arrays_class(t)} a, {S} rest) {{
        var parts = new java.util.ArrayList<String>();
        var each = a.iter();
        for (var part = each.next(); part.isSome(); part = each.next()) parts.add(part.unwrap().toString());
        var joined = a.join({one});
        var between = a.joinSlice({S}.of({two}, {one}));
        return a.len() + " " + a.isEmpty() + " " + a + " " + String.join("/", parts) + " " + show(a.get(1)) + " " + a.asFlattened()
            + " " + a.concat() + "^" + a.concat().capacity() + " " + joined + "^" + joined.capacity() + " " + between + "^" + between.capacity() + "|" + rest;
    }}

    private static String arraysMut{suffix}({arrays_mut_class(t)} a, {M} rest) {{
        var each = a.iterMut();
        for (var part = each.next(); part.isSome(); part = each.next()) part.unwrap().set(0, {four});
        if (a.getMut(1).isSome()) a.getMut(1).unwrap().set(0, {two});
        var flat = a.asFlattenedMut();
        if (flat.length > 0) flat.set(flat.length - 1, {one});
        return a.len() + " " + a.isEmpty() + " " + flat + "|" + rest;
    }}
"""
