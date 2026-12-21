"""Generate core::alloc::Layout with LayoutError, and the functions of core::mem that ask for a type's size.

Source, rust-src 1.94.1: core/src/alloc/layout.rs, core/src/mem/mod.rs.

Rust gives these functions a type, Layout::new::<i32>(). Java has no type to give at run time, so a class stands for it:
new Layout(int.class). On the JVM the layouts are a table, KNOWN, which the test compares with rustc for every class in
it. In native code a class literal is a PhantomData<T>, from which rustc infers T, and rustc computes the layout. The
trait RjcLayout holds for the types of the table alone, so that native code refuses what the JVM refuses: a type whose
layout depends on its parameters, as Option<T>, because a Java class does not say them.

A Java value that stands for a reference without a size of its own, a String, a slice or an array, has the layout of what
it refers to, as for_value(&*slice) gives it.

Rust does not promise the layout of its library types. The table holds for the pinned rustc and 64 bits, where usize is a
long. SystemTime is left out: its layout is another one on Windows.

generate_core.py takes the functions of core::mem from here. The test cases are a table
(tools/generators/generate_cases.py). Called by tools/generate_families.py; it has no command line of its own.
"""

import generate_cases
from generate_cases import Case, Member
import generate_families as families

JAVA = families.JAVA
TEST = families.TEST.with_name("RustLayoutTest.java")
VECTORS = families.VECTORS.with_name("rust-layout.tsv")
LAYOUT, ERROR = "core::alloc::Layout", "core::alloc::LayoutError"
TYPES = {"Layout": LAYOUT, "LayoutError": ERROR}
HEAD = f"{families.HEADER}package dev.rjc.rust;\n\n"
CLASS = "the class stands for Rust's type argument: int.class is i32, VecI32.class is Vec<i32>"
VALUE = "a String, a slice, an array or a Place stands for what it refers to; a value whose layout its class does not say is refused"


# ---- the table ---------------------------------------------------------------------------------------------

def known():
    """(Java classes, Rust type, size, alignment, whether it needs a drop, generic parameters of the Rust type)."""
    rows = []

    def add(classes, rust, size, align, drop=False, generics=""):
        rows.append((classes if isinstance(classes, tuple) else (f"dev.rjc.rust.{classes}",), rust, size, align, drop, generics))

    boxes = {"i8": ("byte", "Byte"), "i16": ("short", "Short"), "u16": ("char", "Character"), "i32": ("int", "Integer"), "i64": ("long", "Long"),
             "f32": ("float", "Float"), "f64": ("double", "Double"), "bool": ("boolean", "Boolean")}
    sizes = {"I8": 1, "I16": 2, "I32": 4, "I64": 8, "ISize": 8, "U8": 1, "U16": 2, "U32": 4, "U64": 8, "USize": 8}
    floats = {"F32": 4, "F64": 8}
    for name, size in {**sizes, **floats, "Bool": 1, "Char": 4}.items():
        box = boxes.get(name.lower())
        add(((box[0], f"java.lang.{box[1]}") if box else ()) + (f"dev.rjc.rust.{name}",), name.lower(), size, size)
    for name in ("U128", "I128"):
        add(name, name.lower(), 16, 16)
    add("Tuple0", "()", 0, 1)
    add("Ordering", "core::cmp::Ordering", 1, 1)
    add("Duration", "core::time::Duration", 16, 8)
    add("Instant", "std::time::Instant", 16, 8)
    add("Layout", LAYOUT, 16, 8)
    for name, size, align in (("Ipv4Addr", 4, 1), ("Ipv6Addr", 16, 1), ("IpAddr", 17, 1), ("SocketAddrV4", 6, 2), ("SocketAddrV6", 28, 4)):
        add(name, f"core::net::{name}", size, align)
    add("AtomicBool", "core::sync::atomic::AtomicBool", 1, 1)
    for name, size in sizes.items():
        rust = name.lower()
        atomic = {"ISize": "AtomicIsize", "USize": "AtomicUsize"}.get(name, f"Atomic{name}")
        add(atomic, f"core::sync::atomic::{atomic}", size, size)
        add(f"Range{name}", f"core::ops::Range<{rust}>", 2 * size, size)
        add(f"RangeInclusive{name}", f"core::ops::RangeInclusive<{rust}>", 3 * size, size)
        add(f"BinaryHeap{name}", f"std::collections::BinaryHeap<{rust}>", 24, 8, True)
        add(f"HashSet{name}", f"std::collections::HashSet<{rust}>", 48, 8, True)
        add(f"BTreeSet{name}", f"std::collections::BTreeSet<{rust}>", 24, 8, True)
        add(f"HashMap{name}", f"std::collections::HashMap<{rust}, V>", 48, 8, True, "V")
        add(f"BTreeMap{name}", f"std::collections::BTreeMap<{rust}, V>", 24, 8, True, "V")
    for name, size in {**sizes, "U128": 16, "I128": 16}.items():
        for struct in ("NonZero", "Wrapping", "Saturating"):
            add(f"{struct}{name}", f"core::num::{struct}<{name.lower()}>", size, size)
    for name in (*sizes, *floats):
        for struct, rust, size in (("Vec", "Vec", 24), ("VecDeque", "std::collections::VecDeque", 32), ("LinkedList", "std::collections::LinkedList", 24)):
            add(f"{struct}{name}", f"{rust}<{name.lower()}>", size, 8, True)
    add("RustString", "String", 24, 8, True)
    for name, rust in (("Box", "std::boxed::Box"), ("Rc", "std::rc::Rc"), ("RcWeak", "std::rc::Weak"), ("Arc", "std::sync::Arc"), ("ArcWeak", "std::sync::Weak")):
        add(name, f"{rust}<T>", 8, 8, True, "T")
    return rows


KNOWN = known()


def java_table():
    """The private part of the class Mem: the table, by name, so that no class is loaded for it."""
    groups = {}
    for classes, _, size, align, drop, _ in KNOWN:
        groups.setdefault((size, align, drop), []).extend(classes)
    arms = []
    for (size, align, drop), classes in sorted(groups.items()):
        lines, line = [], ""
        for name in classes:
            part = f'"{name}", '
            if len(line) + len(part) > 120:
                lines.append(line.rstrip())
                line = ""
            line += part
        arms.append("            case " + "\n                ".join(lines + [line.rstrip(", ")]) + f" -> {size << 6 | align << 1 | drop};")
    return """    /**
     * The layout of the Rust type that a class stands for: size << 6 | alignment << 1 | whether it needs a drop. The
     * library types have that of the pinned rustc on a system with 64 bits.
     */
    private static int known(String name) {
        return switch (name) {
""" + "\n".join(arms) + """
            default -> throw new IllegalArgumentException("no Rust layout is known for " + name);
        };
    }

    private static final String SLICE = "dev.rjc.rust.primitive.slice.Slice";

    /** The class of the items of a slice or an array, or null for any other value. */
    private static String items(Object value) {
        String name = value.getClass().getName();
        if (value instanceof String) return "byte";
        if (value.getClass().isArray()) return value.getClass().getComponentType().getName();
        if (!name.startsWith(SLICE)) return null;
        name = name.substring(SLICE.length());
        return "dev.rjc.rust.primitive." + (name.startsWith("Mut") ? name.substring(3) : name);
    }

    private static long count(Object value) {
        if (value instanceof String text) return text.getBytes(java.nio.charset.StandardCharsets.UTF_8).length;
        return value.getClass().isArray() ? java.lang.reflect.Array.getLength(value) : ((IntoIterator<?, ?>) value).intoIter().sizeHint()._0();
    }
"""


# For tools/generators/generate_core.py: (Rust items, adapted, declaration, body) and the native forms.
MEM = [
    (["core::mem::size_of"], CLASS, "public static <T> long sizeOf(Class<T> type)", "return known(type.getName()) >> 6;"),
    (["core::mem::align_of"], CLASS, "public static <T> long alignOf(Class<T> type)", "return known(type.getName()) >> 1 & 31;"),
    (["core::mem::size_of_val"], VALUE, "public static <T> long sizeOfVal(T val)",
     "if (val instanceof Place<?> place) return sizeOfVal(place.get());\n"
     "        String items = items(val);\n        return items == null ? sizeOf(val.getClass()) : count(val) * (known(items) >> 6);"),
    (["core::mem::align_of_val"], VALUE, "public static <T> long alignOfVal(T val)",
     "if (val instanceof Place<?> place) return alignOfVal(place.get());\n"
     "        String items = items(val);\n        return known(items == null ? val.getClass().getName() : items) >> 1 & 31;"),
    (["core::mem::needs_drop"], CLASS, "public static <T> boolean needsDrop(Class<T> type)", "return (known(type.getName()) & 1) != 0;"),
]
TYPE, HELD = "a0: core::marker::PhantomData<T>", "a0: &T"
# A wrapper asks for the trait by a call of it: the compiler adds the trait's source where its function is called.
ASK = "RjcLayout::known(None::<&T>)"


def typed(code):
    return f"{{ let _ = a0; {ASK}; {code} }}"


MEM_NATIVE = (
    ("Mem", "sizeOf", 1, False, ["T: RjcLayout"], [TYPE], "i64", typed("T::array(1).unwrap_or_else(|_| unreachable!()).size() as i64"), False),
    ("Mem", "alignOf", 1, False, ["T: RjcLayout"], [TYPE], "i64", typed("core::mem::align_of::<T>() as i64"), False),
    ("Mem", "sizeOfVal", 1, False, ["T: RjcLayout + ?Sized"], [HELD], "i64", typed("T::layout_of(a0).size() as i64"), False),
    ("Mem", "alignOfVal", 1, False, ["T: RjcLayout + ?Sized"], [HELD], "i64", typed("core::mem::align_of_val(a0) as i64"), False),
    ("Mem", "needsDrop", 1, False, ["T: RjcLayout"], [TYPE], "bool", typed("core::mem::needs_drop::<T>()"), False),
)


def hashed(rust):
    """Native code holds a map with its choice of a hasher (generate_state.py); its layout is said to be that of Rust's type."""
    if "collections::Hash" not in rust:
        return ""
    own = "/* std */" + rust
    return (f" fn layout_of(_: &Self) -> core::alloc::Layout {{ core::alloc::Layout::new::<{own}>() }} "
            f"fn array(count: usize) -> Result<core::alloc::Layout, core::alloc::LayoutError> {{ core::alloc::Layout::array::<{own}>(count) }} ")


TRAIT = ("/// The types whose layout the JVM knows too.\ntrait RjcLayout {\n    fn known(_: Option<&Self>) {}\n    fn layout_of(value: &Self) -> core::alloc::Layout { core::alloc::Layout::for_value(value) }\n"
         "    fn array(count: usize) -> Result<core::alloc::Layout, core::alloc::LayoutError> where Self: Sized { core::alloc::Layout::array::<Self>(count) }\n}\n"
         "impl RjcLayout for str {}\nimpl<T: RjcLayout> RjcLayout for [T] {}\n"
         + "".join(f"impl{f'<{generics}>' if generics else ''} RjcLayout for {rust} {{{hashed(rust)}}}\n" for _, rust, _, _, _, generics in KNOWN))


# ---- the classes -------------------------------------------------------------------------------------------

def member(name, declaration, body, adapted=""):
    return Member((f"{LAYOUT}::{name}",), f"public {declaration}", body, adapted)


def trait(identifier, owner, declaration, body):
    return Member((identifier,), f"public {declaration}", body, "", owner)


CLONE, EQ = "core::clone::Clone::clone", "core::cmp::PartialEq::eq"
MEMBERS = {
    "Layout": [
        member("new", "<T> Layout(Class<T> type)", "this(Mem.sizeOf(type), Mem.alignOf(type));", CLASS),
        member("from_size_align", "static Result<Layout, LayoutError> fromSizeAlign(long size, long align)",
               "return Long.bitCount(align) == 1 ? checked(size, align) : Result.err(LayoutError.INSTANCE);"),
        member("size", "long size()", "return size;"),
        member("align", "long align()", "return align;"),
        member("for_value", "static <T> Layout forValue(T t)", "return new Layout(Mem.sizeOfVal(t), Mem.alignOfVal(t));", VALUE),
        member("align_to", "Result<Layout, LayoutError> alignTo(long align)",
               "return Long.bitCount(align) == 1 ? checked(size, larger(align)) : Result.err(LayoutError.INSTANCE);"),
        member("pad_to_align", "Layout padToAlign()", "return new Layout(rounded(align), align);"),
        member("extend", "Result<Tuple2<Layout, Long>, LayoutError> extend(Layout next)",
               "long offset = rounded(next.align);\n"
               "        return checked(offset + next.size, larger(next.align)).map(whole -> new Tuple2<>(whole, offset));"),
        member("array", "static <T> Result<Layout, LayoutError> array(Class<T> type, long n)",
               "long size = Mem.sizeOf(type), align = Mem.alignOf(type);\n"
               "        if (size != 0 && Long.compareUnsigned(n, Long.divideUnsigned(Long.MIN_VALUE - align, size)) > 0) return Result.err(LayoutError.INSTANCE);\n"
               "        return Result.ok(new Layout(size * n, align));", CLASS),
        trait(CLONE, LAYOUT, "Layout clone()", "return this;"),
        trait(EQ, LAYOUT, "boolean eq(Layout other)", "return size == other.size && align == other.align;"),
    ],
    "LayoutError": [
        trait(CLONE, ERROR, "LayoutError clone()", "return this;"),
        trait(EQ, ERROR, "boolean eq(LayoutError other)", "return true;"),
    ],
}


def body(name):
    return "".join(member.java() for member in MEMBERS[name]).rstrip("\n")


def classes(items):
    def tag(name, *traits):
        return families.rust_tag([TYPES[name]] + families.impl_ids(items, TYPES[name], traits))

    return {
        "Layout": HEAD + f"""import dev.rjc.runtime.Result;
import dev.rjc.upstream.Rust;

/**
 * Rust's {{@code {LAYOUT}}}: the size of a block of memory and the number of bytes it is aligned to, a power of two. Both
 * are a usize: compare them as unsigned. Rounded up to the alignment, a size is at most {{@link Long#MAX_VALUE}}.
 *
 * <p>The layouts are those of Rust's types, not of Java's objects.
 */
{tag("Layout", "core::clone::Clone", "core::marker::Copy", "core::cmp::PartialEq", "core::cmp::Eq", "core::hash::Hash")}
public final class Layout {{
    private final long size, align;

    private Layout(long size, long align) {{
        this.size = size;
        this.align = align;
    }}

    /** The layout, if the size is not too large for this power of two. */
    private static Result<Layout, LayoutError> checked(long size, long align) {{
        return Long.compareUnsigned(size, Long.MIN_VALUE - align) > 0 ? Result.err(LayoutError.INSTANCE) : Result.ok(new Layout(size, align));
    }}

    private long larger(long other) {{
        return Long.compareUnsigned(align, other) > 0 ? align : other;
    }}

    /** The size rounded up to a power of two. */
    private long rounded(long to) {{
        return size + (to - 1) & -to;
    }}

{body("Layout")}

    @Override public boolean equals(Object other) {{
        return other instanceof Layout && eq((Layout) other);
    }}

    @Override public int hashCode() {{
        return Long.hashCode(size) * 31 + Long.hashCode(align);
    }}

    /** The text, as Rust's {{@code Debug}} prints it. */
    @Override public String toString() {{
        return "Layout {{ size: " + size + ", align: " + Long.toUnsignedString(align) + " (1 << " + Long.numberOfTrailingZeros(align) + ") }}";
    }}
}}
""",
        "LayoutError": HEAD + f"""import dev.rjc.upstream.Rust;

/** Rust's {{@code {ERROR}}}: the alignment is no power of two, or the size is too large. */
{tag("LayoutError", "core::clone::Clone", "core::cmp::PartialEq", "core::cmp::Eq", "core::fmt::Display", "core::error::Error")}
public final class LayoutError {{
    static final LayoutError INSTANCE = new LayoutError();

    private LayoutError() {{}}

{body("LayoutError")}

    /** The message, as Rust's {{@code Display}}. */
    @Override public String toString() {{
        return "invalid parameters to Layout::from_size_align";
    }}
}}
""",
    }


# ---- native forms ------------------------------------------------------------------------------------------

def native_rows():
    rows, made, own = [], f"core::result::Result<{LAYOUT}, {ERROR}>", f"a0: {LAYOUT}"

    def add(java, name, inputs, result, code, receiver=True, generics=()):
        rust = f"__rjc_{java.lower()}_{name.lower().strip('_<>')}"
        rows.append(families.Row(f"dev.rjc.rust.{java}", name, len(inputs) - receiver, receiver, False, rust,
                                 families.wrapper(rust, list(generics), inputs, result, code, False)))

    add("Layout", "<init>", [TYPE], LAYOUT, typed("T::array(1).unwrap_or_else(|_| unreachable!())"), False, ["T: RjcLayout"])
    add("Layout", "fromSizeAlign", ["a0: i64", "a1: i64"], made, f"{LAYOUT}::from_size_align(a0 as usize, a1 as usize)", False)
    add("Layout", "size", [own], "i64", "a0.size() as i64")
    add("Layout", "align", [own], "i64", "a0.align() as i64")
    add("Layout", "forValue", [HELD], LAYOUT, typed("T::layout_of(a0)"), False, ["T: RjcLayout + ?Sized"])
    add("Layout", "alignTo", [own, "a1: i64"], made, "a0.align_to(a1 as usize)")
    add("Layout", "padToAlign", [own], LAYOUT, "a0.pad_to_align()")
    add("Layout", "extend", [own, f"a1: {LAYOUT}"], f"core::result::Result<({LAYOUT}, i64), {ERROR}>",
        "a0.extend(a1).map(|(whole, offset)| (whole, offset as i64))")
    add("Layout", "array", [TYPE, "a1: i64"], made, typed("T::array(a1 as usize)"), False, ["T: RjcLayout"])
    add("Layout", "clone", [own], LAYOUT, "a0")
    add("Layout", "eq", [own, f"a1: {LAYOUT}"], "bool", "a0 == a1")
    add("LayoutError", "clone", [f"a0: &{ERROR}"], ERROR, "a0.clone()")
    add("LayoutError", "eq", [f"a0: &{ERROR}", f"a1: &{ERROR}"], "bool", "a0 == a1")
    rows.append(families.Row("dev.rjc.rust.Mem", "<class>", -2, False, False, "__rjc_class",
                             families.wrapper("__rjc_class", ["T"], [], "core::marker::PhantomData<T>", "core::marker::PhantomData", False)))
    rows.append(families.Row("dev.rjc.rust.Mem", "<layout>", -2, False, False, "RjcLayout::known", TRAIT))
    return rows


def native_types():
    """The two classes, a class literal, and the classes that hold a primitive type's functions: they are named in one."""
    primitives = [(classes[-1], (rust, "Default::default()", "copy")) for classes, rust, *_ in KNOWN
                  if rust in rust_primitives() and rust not in ("i128", "u128")]
    return (("dev.rjc.rust.Layout", (LAYOUT, f"{LAYOUT}::new::<()>()", "copy")),
            ("dev.rjc.rust.LayoutError", (ERROR, f"{LAYOUT}::from_size_align(0, 0).unwrap_err()", "owned")),
            ("java.lang.Class", ("core::marker::PhantomData<{0}>", "core::marker::PhantomData", "copy")), *primitives)


def rust_primitives():
    return {"i8", "i16", "i32", "i64", "isize", "u8", "u16", "u32", "u64", "usize", "f32", "f64", "bool", "char", "i128", "u128"}


# ---- tests ---------------------------------------------------------------------------------------------------

SIZES = (0, 1, 3, 4, 7, 8, 17, 4096, 2 ** 62, 2 ** 63 - 4096, 2 ** 63 - 8, 2 ** 63 - 7, 2 ** 63 - 1, 2 ** 63, 2 ** 64 - 1)
ALIGNS = (0, 1, 2, 3, 4, 8, 12, 4096, 2 ** 62, 2 ** 63, 2 ** 64 - 1)
PAIRS = ((0, 1), (1, 1), (3, 1), (5, 2), (4, 4), (9, 8), (2 ** 62, 4), (2 ** 63 - 8, 8), (2 ** 63 - 2, 1), (1, 2 ** 62), (0, 2 ** 63))


def signed(value):
    return f"{value - 2 ** 64 if value >= 2 ** 63 else value}L"


def cases():
    found = []

    def add(item, label, rust, java):
        found.append(Case(item, label, rust, java))

    def made(size, align):
        return f"Layout::from_size_align({size}, {align}).unwrap()", f"Layout.fromSizeAlign({signed(size)}, {signed(align)}).unwrap()"

    for classes, rust, _, _, _, generics in KNOWN:
        rust = rust.replace(", V>", ", i64>").replace("<T>", "<i64>")
        java = ", ".join(f"{name.removeprefix('java.lang.').removeprefix('dev.rjc.rust.')}.class" for name in classes)
        label = classes[-1].split(".")[-1]
        add("core::mem::size_of", label, f"format!(\"{{}} {{}} {{}} {{:?}}\", size_of::<{rust}>(), align_of::<{rust}>(), needs_drop::<{rust}>(), Layout::new::<{rust}>())",
            f"return same({java});")
    for align in ALIGNS:
        add(f"{LAYOUT}::from_size_align", str(align), f"[{', '.join(map(str, SIZES))}].map(|size: usize| text(Layout::from_size_align(size, {align}))).join(\"; \")",
            f"var all = new java.util.ArrayList<String>(); for (long size : new long[] {{{', '.join(map(signed, SIZES))}}}) all.add(l(Layout.fromSizeAlign(size, {signed(align)}))); return String.join(\"; \", all);")
    for size, align in PAIRS:
        rust, java = made(size, align)
        label = f"{size} {align}"
        add(f"{LAYOUT}::pad_to_align", label, f"let l = {rust}; format!(\"{{:?}} {{}} {{}}\", l.pad_to_align(), l.size(), l.align())",
            f"var l = {java}; return l.padToAlign() + \" \" + l.size() + \" \" + Long.toUnsignedString(l.align());")
        add(f"{LAYOUT}::align_to", label, f"let l = {rust}; [{', '.join(map(str, ALIGNS))}].map(|align: usize| text(l.align_to(align))).join(\"; \")",
            f"var l = {java}; var all = new java.util.ArrayList<String>(); for (long align : new long[] {{{', '.join(map(signed, ALIGNS))}}}) all.add(l(l.alignTo(align))); return String.join(\"; \", all);")
        rust_next, java_next = zip(*(made(*pair) for pair in PAIRS))
        add(f"{LAYOUT}::extend", label, f"let l = {rust}; [{', '.join(rust_next)}].map(|next| l.extend(next).map_or(\"error\".to_string(), |(whole, at)| format!(\"{{:?}} {{}}\", whole, at))).join(\"; \")",
            f"var l = {java}; var all = new java.util.ArrayList<String>(); for (var next : new Layout[] {{{', '.join(java_next)}}}) {{ var r = l.extend(next); "
            "all.add(r.isErr() ? \"error\" : r.unwrap()._0() + \" \" + Long.toUnsignedString(r.unwrap()._1())); } return String.join(\"; \", all);")
        other = made(4, 4)
        add(EQ, f"Layout {label}", f"let l = {rust}; format!(\"{{}} {{}}\", l == l.clone(), l == {other[0]})", f"var l = {java}; return l.eq(l.clone()) + \" \" + l.eq({other[1]});")
    for rust, java in (("i32", "int.class"), ("u8", "U8.class"), ("()", "Tuple0.class"), ("Vec<i32>", "VecI32.class"), ("u128", "U128.class")):
        counts = (0, 1, 3, 2 ** 58, 2 ** 59 - 1, 2 ** 59, 2 ** 61 - 1, 2 ** 61, 2 ** 63 - 1, 2 ** 63, 2 ** 64 - 1)
        add(f"{LAYOUT}::array", rust, f"[{', '.join(map(str, counts))}].map(|n: usize| text(Layout::array::<{rust}>(n))).join(\"; \")",
            f"var all = new java.util.ArrayList<String>(); for (long n : new long[] {{{', '.join(map(signed, counts))}}}) all.add(l(Layout.array({java}, n))); return String.join(\"; \", all);")
    for label, rust, java in (("i32", "&5i32", "5"), ("bool", "&true", "true"), ("u16", "&7u16", "'a'"), ("f64", "&1.0f64", "1.0"), ("str", "\"h\\u{e9}llo\"", '"h\\u00e9llo"'), ("empty str", "\"\"", '""'),
                              ("array", "&[1i64, 2, 3]", "new long[] {1, 2, 3}"), ("no items", "&[0u16; 0]", "new char[0]"), ("slice", "&[1i32, 2, 3][1..]", "SliceI32.of(1, 2, 3).splitAt(1)._1()"),
                              ("slice of u8", "&[1u8, 2, 3][..]", "SliceU8.of((byte) 1, (byte) 2, (byte) 3)"), ("mutable slice", "&*&mut [1i16, 2, 3][..]", "SliceMutI16.of(new short[] {1, 2, 3})"),
                              ("&mut", "&*&mut 5i64", "cell(5L)"), ("Vec", "&vec![1i32]", "new VecI32()"), ("Duration", "&std::time::Duration::ZERO", "Duration.ZERO"), ("Rc", "&std::rc::Rc::new(1i32)", "new Rc<>(1)"),
                              ("HashMap", "&std::collections::HashMap::<i32, i64>::new()", "new HashMapI32<Long>()"), ("Layout", "&Layout::new::<i32>()", "new Layout(int.class)")):
        add(f"{LAYOUT}::for_value", label, f"format!(\"{{:?}} {{}} {{}}\", Layout::for_value({rust}), size_of_val({rust}), align_of_val({rust}))",
            f"return Layout.forValue({java}) + \" \" + Mem.sizeOfVal({java}) + \" \" + Mem.alignOfVal({java});")
    add(EQ, "LayoutError", "let e = Layout::from_size_align(1, 3).unwrap_err(); format!(\"{} {}\", e, e == e.clone())",
        "var e = Layout.fromSizeAlign(1, 3).unwrapErr(); return e + \" \" + e.eq(e.clone());")
    return found


HELPERS = """
    private static String l(Result<Layout, LayoutError> made) {
        return made.isErr() ? "error" : made.unwrap().toString();
    }

    /** The layout of the classes, which is one. */
    private static String same(Class<?>... types) {
        String found = null;
        for (Class<?> type : types) {
            String next = Mem.sizeOf(type) + " " + Mem.alignOf(type) + " " + Mem.needsDrop(type) + " " + new Layout(type);
            if (found != null && !found.equals(next)) throw new AssertionError(type + ": " + next + ", not " + found);
            found = next;
        }
        return found;
    }
"""
RUST_PRELUDE = """use std::alloc::{Layout, LayoutError};
use std::mem::{align_of, align_of_val, needs_drop, size_of, size_of_val};

fn text(made: Result<Layout, LayoutError>) -> String {
    made.map_or("error".to_string(), |layout| format!("{:?}", layout))
}

"""
TABLE = generate_cases.Table(TEST, VECTORS, cases(), "Runs Layout and the sizes of core::mem (tools/generators/generate_layout.py).",
                             rust_prelude=RUST_PRELUDE, java_helpers=HELPERS)


class Generated:
    """What tools/generate_families.py needs."""

    def __init__(self, items):
        everything = [member for members in MEMBERS.values() for member in members]
        generate_cases.check_usable(items, everything)
        self.files = {TEST: TABLE.test_class(), **{JAVA / f"{name}.java": text for name, text in classes(items).items()}}
        self.rust_types = TYPES
        self.count = self.rules = len(everything)
        self.classes = len(TYPES)
        self.rows, self.types = native_rows(), native_types()

    def rust_program(self):
        return TABLE.rust_programs()
