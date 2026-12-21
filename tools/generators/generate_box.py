"""Generate alloc's Box of one value.

Source, rust-src 1.94.1: alloc/src/boxed.rs (new 264, leak 1825, clone 1956, eq 2050, cmp 2086, Deref 2180,
DerefMut 2189, AsRef 2280, AsMut 2287) and boxed/convert.rs (From<T>).

In Rust `*boxed` moves the value out. Java has no such operator, and Box::into_inner is unstable, so that is
the Java function intoInner, which names no Rust item. The test cases are a table (tools/generators/generate_cases.py).
Called by tools/generate_families.py; it has no command line of its own.
"""

import generate_cases
from generate_cases import Case, Member
import generate_families as families

JAVA = families.JAVA
TEST = families.TEST.with_name("RustBoxTest.java")
VECTORS = families.VECTORS.with_name("rust-box.tsv")
BOX = "alloc::boxed::Box"
PLACED = "the &mut is a Place over the value"
ZEROED = "MaybeUninit.zeroed: Java has no zero of an arbitrary type (tools/generators/generate_uninit.py)"
UNPIN = "every Java value is Unpin, so a pinned Box is the Box (tools/generators/generate_pin.py)"


def members():
    def trait(identifier, declaration, body, adapted="", instance=""):
        return Member((identifier,), f"public {declaration}", body, adapted, BOX, instance)

    return [
        Member((f"{BOX}::new",), "public Box(T x)", "value = Objects.requireNonNull(x);"),
        Member((f"{BOX}::pin",), "public static <T> Pin<Box<T>> pin(T x)", "return new Pin<>(new Box<>(x));", UNPIN),
        Member((f"{BOX}::into_pin",), "public static <T> Pin<Box<T>> intoPin(Box<T> boxed)", "return new Pin<>(boxed);", UNPIN),
        Member((f"{BOX}::new_uninit",), "public static <T> Box<MaybeUninit<T>> newUninit()", "return new Box<>(MaybeUninit.uninit());"),
        Member((f"{BOX}::new_zeroed",), "public static <T> Box<MaybeUninit<T>> newZeroed()", "return new Box<>(MaybeUninit.zeroed());", ZEROED),
        Member((f"{BOX}::write",), "public static <T> Box<T> write(Box<MaybeUninit<T>> boxed, T value)", "boxed.intoInner();\n        return new Box<>(value);",
               "a new Box: Java code cannot tell it from the old one, whose MaybeUninit is not ended, as in Rust"),
        trait("core::convert::From::from", "static <T> Box<T> from(T t)", "return new Box<>(t);", "", "From<T>"),
        trait("core::ops::Deref::deref", "T get()", "return held();", "the copy of a Copy value: Java has no * on an object"),
        trait("core::convert::AsRef::as_ref", "T asRef()", "return held();", "a reference to a Java value is the value"),
        trait("core::ops::DerefMut::deref_mut", "void set(T value)", "held();\n        this.value = Objects.requireNonNull(value);", "Rust's *boxed = value"),
        trait("core::convert::AsMut::as_mut", "Place<T> asMut()", "held();\n        return Place.of(this::get, this::set);", PLACED),
        Member(tuple(f"{BOX}<dyn {any}, A>::downcast" for any in ("Any", "Any + Send", "Any + Send + Sync")),
               "public static <T> Result<Box<T>, Box<Object>> downcast(Box<Object> self, Class<T> type)",
               "Object value = self.held();\n        boolean same = Types.typeId(value).eq(TypeId.of(type));\n"
               "        if (same && !MethodType.methodType(type).wrap().returnType().isInstance(value)) throw new IllegalArgumentException(\"a value of this type is a \" + value.getClass().getName() + \", not a \" + type.getName());\n"
               "        @SuppressWarnings(\"unchecked\") T found = (T) value;\n"
               "        self.value = null;\n        return same ? Result.ok(new Box<>(found)) : Result.err(new Box<>(value));",
               "a Box of Object is Rust's Box<dyn Any>, and the class of the Java value is the type argument"),
        trait("core::clone::Clone::clone", "Box<T> clone()", "return new Box<>(Counted.cloned(held()));", "T: Clone is the clone of a library value; a class of the program has none"),
        trait("core::cmp::PartialEq::eq", "boolean eq(Box<T> other)", "return RustItems.equal(held(), other.held());"),
        trait("core::cmp::Ord::cmp", "Ordering cmp(Box<T> other)",
              "int order = RustItems.partialCompare(held(), other.held());\n        return order < 0 ? Ordering.Less : order > 0 ? Ordering.Greater : Ordering.Equal;"),
    ]


def box_class(items):
    impls = families.impl_ids(items, f"{BOX}<T, A>", ("core::clone::Clone", "core::cmp::PartialEq", "core::cmp::Eq", "core::cmp::PartialOrd", "core::cmp::Ord",
                                                   "core::ops::Deref", "core::ops::DerefMut", "core::convert::AsRef<T>", "core::convert::AsMut<T>"))
    return f"""{families.HEADER}package dev.rjc.rust;

import dev.rjc.runtime.support.Counted;
import dev.rjc.runtime.Place;
import dev.rjc.runtime.Result;
import dev.rjc.runtime.support.RustItems;
import dev.rjc.upstream.Rust;
import java.lang.invoke.MethodType;
import java.util.Objects;

/**
 * Rust's {{@code {BOX}}}: one value on the heap with one owner, and only for a sized type: Box of a slice, of
 * a str or of a trait object is not here, but for a Box of Object, which is {{@code Box<dyn Any>}}. The value ends with the box.
 */
{families.rust_tag([BOX] + impls)}
public final class Box<T> implements Counted {{
    private T value;        // null: the box was dropped or taken

    private T held() {{
        if (value == null) throw new Panic("use of a moved value: the Box was dropped or taken");
        return value;
    }}

{"".join(member.java() for member in members())}    /** Takes the value out: Rust's {{@code *boxed}}. Not a stable Rust function. */
    public T intoInner() {{
        T taken = held();
        value = null;
        return taken;
    }}

    /** The end of this box, which {{@link Mem#drop}} calls: it ends the value. Not a Rust function. */
    @Override public void dropped() {{
        Counted.drop(intoInner());
    }}

    @Override public boolean equals(Object other) {{
        return other instanceof Box && RustItems.equal(held(), ((Box<?>) other).held());
    }}

    @Override public int hashCode() {{
        return held().hashCode();
    }}

    /** The text of the value. */
    @Override public String toString() {{
        return held().toString();
    }}
}}
"""


def native_rows():
    rows = []
    own, lent = f"{BOX}<T>".replace("alloc::", "std::"), "a0: &std::boxed::Box<T>"

    def add(name, parameters, receiver, generics, inputs, result, body, moves=False, fallible=False):
        rust = f"__rjc_box_{name.lower().strip('_<>')}"
        rows.append(families.Row("dev.rjc.rust.Box", name, parameters, receiver, fallible, rust,
                                 families.wrapper(rust, generics, inputs, result, body, fallible), moves))

    add("<init>", 1, False, ["T"], ["a0: T"], own, "std::boxed::Box::new(a0)", True, True)
    add("from", 1, False, ["T"], ["a0: T"], own, "std::boxed::Box::from(a0)", True, True)
    add("get", 0, True, ["T: Copy"], [lent], "T", "**a0")
    add("asRef", 0, True, ["T"], [lent], "&T", "&**a0")
    add("set", 1, True, ["T"], [f"a0: &mut {own}", "a1: T"], "()", "**a0 = a1", "rest", True)
    add("asMut", 0, True, ["T"], [f"a0: &mut {own}"], "&mut T", "&mut **a0")
    add("clone", 0, True, ["T: Clone"], [lent], own, "a0.clone()", False, True)
    add("eq", 1, True, ["T: PartialEq"], [lent, f"a1: &{own}"], "bool", "a0 == a1", False, True)
    add("cmp", 1, True, ["T: Ord"], [lent, f"a1: &{own}"], "core::cmp::Ordering", "a0.cmp(a1)", False, True)
    add("intoInner", 0, True, ["T"], [f"a0: {own}"], "T", "*a0", True)
    return rows


def native_types():
    return (("dev.rjc.rust.Box", ("std::boxed::Box<{0}>", "<assigned before use>", "owned")),)


def cases():
    table = [
        (f"{BOX}::new", "i32", "let b = Box::new(5); format!(\"{} {}\", *b, b)", "var b = new Box<>(5); return b.get() + \" \" + b;"),
        (f"{BOX}::new", "moved out", "let b = Box::new(vec![1, 2]); let v = *b; format!(\"{}\", v.len())",
         "var v = new VecI32(); v.push(1); v.push(2); var b = new Box<>(v); return String.valueOf(b.intoInner().len());"),
        (f"{BOX}::new", "moved out twice", "panic!()", "var b = new Box<>(5); b.intoInner(); return String.valueOf(b.intoInner());"),
        (f"{BOX}::new", "used when dropped", "panic!()", "var b = new Box<>(5); Mem.drop(b); return String.valueOf(b.get());"),
        (f"{BOX}::new", "nested", "let b = Box::new(Box::new(Some(3))); format!(\"{:?} {}\", b, **b == Some(3))",
         "var b = new Box<>(new Box<>(Option.some(3))); return d(b.asRef().get()) + \" \" + b.asRef().eq(new Box<>(Option.some(3)));"),
        (f"{BOX}<dyn Any, A>::downcast", "each type", "let a: Box<dyn std::any::Any> = Box::new(5); let b = a.downcast::<f64>().unwrap_err(); let c = b.downcast::<i32>().unwrap(); (*c + 1).to_string()",
         "var a = new Box<Object>(5); var b = Box.downcast(a, double.class).unwrapErr(); var c = Box.downcast(b, int.class).unwrap(); return String.valueOf(c.get() + 1);"),
        (f"{BOX}<dyn Any, A>::downcast", "used again", "panic!()", "var a = new Box<Object>(5); Box.downcast(a, double.class); return String.valueOf(a.get());"),
        ("core::convert::From::from", "i32", "let b: Box<i32> = Box::from(5); b.to_string()", "return Box.from(5).toString();"),
        ("core::ops::DerefMut::deref_mut", "i32", "let mut b = Box::new(5); *b += 2; *b *= 3; b.to_string()", "var b = new Box<>(5); b.set(b.get() + 2); b.set(b.get() * 3); return b.toString();"),
        ("core::convert::AsMut::as_mut", "i32", "let mut b = Box::new(5); *b.as_mut() += 2; b.to_string()", "var b = new Box<>(5); var p = b.asMut(); p.set(p.get() + 2); return b.toString();"),
        ("core::convert::AsMut::as_mut", "vector", "let mut b = Box::new(vec![1]); b.as_mut().push(2); b.as_ref().len().to_string()",
         "var v = new VecI32(); v.push(1); var b = new Box<>(v); b.asMut().get().push(2); return String.valueOf(b.asRef().len());"),
        ("core::clone::Clone::clone", "own value", "let mut a = Box::new(5); let b = a.clone(); *a = 6; format!(\"{} {}\", a, b)", "var a = new Box<>(5); var b = a.clone(); a.set(6); return a + \" \" + b;"),
        ("core::clone::Clone::clone", "vector", "let mut a = Box::new(vec![1]); let b = a.clone(); a.push(2); format!(\"{} {}\", a.len(), b.len())",
         "var v = new VecI32(); v.push(1); var a = new Box<>(v); var b = a.clone(); a.asMut().get().push(2); return a.asRef().len() + \" \" + b.asRef().len();"),
        ("core::cmp::PartialEq::eq", "NaN", "let a = Box::new(f64::NAN); let b = a.clone(); format!(\"{} {}\", a == b, a == a)", "var a = new Box<>(Double.NaN); var b = a.clone(); return a.eq(b) + \" \" + a.eq(a);"),
        ("core::ops::Drop::drop", "holds an Rc", "let a = Rc::new(1); let b = Box::new(a.clone()); let c = Box::new(a.clone()); let n = Rc::strong_count(&a); drop(b); let m = Rc::strong_count(&a); let d = *c; format!(\"{} {} {}\", n, m, Rc::strong_count(&d))",
         "var a = new Rc<>(1); var b = new Box<>(a.clone()); var c = new Box<>(a.clone()); var n = Rc.strongCount(a); Mem.drop(b); var m = Rc.strongCount(a); var x = c.intoInner(); return n + \" \" + m + \" \" + Rc.strongCount(x);"),
    ]
    found = [Case(*case) for case in table]
    for left, right in ((1, 2), (2, 1), (3, 3)):
        found.append(Case("core::cmp::Ord::cmp", f"{left} {right}", f"let a = Box::new({left}); let b = Box::new({right}); format!(\"{{:?}} {{}}\", a.cmp(&b), a == b)",
                          f"var a = new Box<>({left}); var b = new Box<>({right}); return a.cmp(b) + \" \" + a.eq(b);"))
    # The order of the library's own values inside another one.
    order = (("None", "Some(1)", "Option.<Integer>none()", "Option.some(1)"), ("Some(2)", "Some(1)", "Option.some(2)", "Option.some(1)"), ("Some(1)", "None", "Option.some(1)", "Option.<Integer>none()"),
             ("Poll::Ready(9)", "Poll::Pending", "Poll.ready(9)", "Poll.<Integer>pending()"), ("Poll::Ready(1)", "Poll::Ready(2)", "Poll.ready(1)", "Poll.ready(2)"),
             ("Ok::<i32, i32>(9)", "Err(1)", "Result.<Integer, Integer>ok(9)", "Result.<Integer, Integer>err(1)"), ("Err::<i32, i32>(2)", "Err(1)", "Result.<Integer, Integer>err(2)", "Result.<Integer, Integer>err(1)"),
             ("Cell::new(2)", "Cell::new(1)", "new Cell<>(2)", "new Cell<>(1)"), ("RefCell::new(1)", "RefCell::new(1)", "new RefCell<>(1)", "new RefCell<>(1)"),
             ("Rc::new(1)", "Rc::new(2)", "new Rc<>(1)", "new Rc<>(2)"), ("Arc::new(3)", "Arc::new(2)", "new Arc<>(3)", "new Arc<>(2)"))
    for left, right, java_left, java_right in order:
        found.append(Case("core::cmp::Ord::cmp", f"{left} {right}", f"format!(\"{{:?}} {{}}\", Box::new({left}).cmp(&Box::new({right})), Box::new({left}) == Box::new({right}))",
                          f"return new Box<>({java_left}).cmp(new Box<>({java_right})) + \" \" + new Box<>({java_left}).eq(new Box<>({java_right}));"))
    return found


TABLE = generate_cases.Table(TEST, VECTORS, cases(), "Runs Box (tools/generators/generate_box.py).",
                             rust_prelude="use std::{cell::{Cell, RefCell}, rc::Rc, sync::Arc, task::Poll};\n\n")


class Generated:
    """What tools/generate_families.py needs."""

    def __init__(self, items):
        everything = members()
        generate_cases.check_usable(items, everything)
        self.files = {TEST: TABLE.test_class(), JAVA / "Box.java": box_class(items)}
        self.rust_types = {"Box": BOX}
        self.count = self.rules = len(everything)
        self.classes = 1
        self.rows, self.types = native_rows(), native_types()

    def rust_program(self):
        return TABLE.rust_programs()
