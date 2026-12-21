"""Generate core's Pin: a pointer whose target does not move.

Source, rust-src 1.94.1: core/src/pin.rs (new 1183, into_inner 1212, as_ref, as_mut, set 1483, get_ref 1570, into_ref 1581,
get_mut 1598, static_ref 1662, static_mut 1676, PartialEq 1105, Ord 1148). Box::pin and Box::into_pin are in
tools/generators/generate_box.py, Rc::pin and Arc::pin in tools/generators/generate_rc.py, Option::as_pin_ref and
as_pin_mut in tools/generators/generate_option.py.

A Java object has no address that code can see, so nothing in Java depends on a value staying where it is: every Java
value is Unpin, and Pin is the pointer with Rust's functions around it. The functions that need Unpin (new, into_inner,
get_mut) are therefore always allowed. The unsafe ones (new_unchecked, get_unchecked_mut, map_unchecked...) are not here.

A &T is the Java value and a &mut T a Place, so Pin<&T> is Pin<T> and Pin<&mut T> is Pin<Place<T>>. Java has no Deref
trait: as_ref, as_mut and set take the pointer's deref or deref_mut, as Option.asDeref does (Box::get, Box::asMut).
Called by tools/generate_families.py; it has no command line of its own.
"""

import generate_cases
from generate_cases import Case, Member
import generate_families as families

JAVA = families.JAVA
TEST = families.TEST.with_name("RustPinTest.java")
VECTORS = families.VECTORS.with_name("rust-pin.tsv")
PIN = "core::pin::Pin"
UNPIN = "every Java value is Unpin: no Java code depends on where a value is"
DEREF = "Java has no Deref trait: the caller passes the pointer's deref (Box::get)"
DEREF_MUT = "Java has no DerefMut trait: the caller passes the pointer's deref_mut (Box::asMut)"
SHARED = "a &T is the Java value, so Pin<&T> is Pin<T>"
OTHER = "Rust compares with a Pin of another pointer type whose target compares; here with a Pin"
LENT = "a &mut T is a Place, so Pin<&mut T> is Pin<Place<T>>"


def members():
    def own(name, declaration, body, adapted=""):
        return Member((f"{PIN}::{name}",), f"public {declaration}", body, adapted)

    def trait(identifier, declaration, body):
        return Member((identifier,), f"public {declaration}", body, OTHER, PIN)

    return [
        own("new", "Pin(Ptr pointer)", "this.pointer = Objects.requireNonNull(pointer);", UNPIN),
        own("into_inner", "static <Ptr> Ptr intoInner(Pin<Ptr> pin)", "return pin.pointer;", UNPIN),
        own("as_ref", "<T> Pin<T> asRef(Function<? super Ptr, ? extends T> deref)", "return new Pin<>(deref.apply(pointer));", f"{DEREF}; {SHARED}"),
        own("as_mut", "<T> Pin<Place<T>> asMut(Function<? super Ptr, ? extends Place<T>> derefMut)", "return new Pin<>(derefMut.apply(pointer));",
            f"{DEREF_MUT}; {LENT}"),
        own("set", "<T> void set(Function<? super Ptr, ? extends Place<T>> derefMut, T value)", "derefMut.apply(pointer).set(value);", DEREF_MUT),
        own("get_ref", "static <T> T getRef(Pin<T> self)", "return self.pointer;", SHARED),
        own("into_ref", "static <T> Pin<T> intoRef(Pin<Place<T>> self)", "return new Pin<>(self.pointer.get());", f"{LENT}; {SHARED}"),
        own("get_mut", "static <T> Place<T> getMut(Pin<Place<T>> self)", "return self.pointer;", f"{UNPIN}; {LENT}"),
        own("static_ref", "static <T> Pin<T> staticRef(T r)", "return new Pin<>(r);", SHARED),
        own("static_mut", "static <T> Pin<Place<T>> staticMut(Place<T> r)", "return new Pin<>(r);", LENT),
        # As Rust's, these compare the targets, which the pointers of the library compare.
        trait("core::cmp::PartialEq::eq", "boolean eq(Pin<?> other)", "return RustItems.equal(pointer, other.pointer);"),
        trait("core::cmp::Ord::cmp", "Ordering cmp(Pin<Ptr> other)",
              "int order = RustItems.partialCompare(pointer, other.pointer);\n        return order < 0 ? Ordering.Less : order > 0 ? Ordering.Greater : Ordering.Equal;"),
    ]


def pin_class(items):
    impls = families.impl_ids(items, f"{PIN}<Ptr>", ("core::cmp::PartialEq", "core::cmp::Eq", "core::cmp::PartialOrd", "core::cmp::Ord",
                                                     "core::fmt::Display"))
    unsafe = {f"#{name}": "unsafe: its safety conditions are not proven here" for name in
              ("new_unchecked", "into_inner_unchecked", "get_unchecked_mut", "map_unchecked", "map_unchecked_mut")}
    return f"""{families.HEADER}package dev.rjc.rust;

import dev.rjc.runtime.Place;
import dev.rjc.runtime.support.RustItems;
import dev.rjc.upstream.Rust;
import java.util.Objects;
import java.util.function.Function;

/**
 * Rust's {{@code {PIN}}}: a pointer, such as a Box or a {{@code &mut T}}, whose target does not move. A Java value never
 * moves where code could see it, so this is the pointer with Rust's functions around it. {{@code Box.pin(value)}} makes
 * one; a {{@code &mut T}} is a Place, so {{@code new Pin<>(place)}} is Rust's {{@code Pin::new(&mut value)}}.
 */
{families.rust_tag([PIN] + impls, "", unsafe)}
public final class Pin<Ptr> {{
    private final Ptr pointer;

{"".join(member.java() for member in members())}    @Override public boolean equals(Object other) {{
        return other instanceof Pin && RustItems.equal(pointer, ((Pin<?>) other).pointer);
    }}

    @Override public int hashCode() {{
        return pointer.hashCode();
    }}

    /** The text of the pointer, which is that of its target for the library's pointers. */
    @Override public String toString() {{
        return pointer.toString();
    }}
}}
"""


def cases():
    table = [
        (f"{PIN}::new", "Box", "let p = Pin::new(Box::new(5)); let b = Pin::into_inner(p); format!(\"{}\", b)",
         "var p = new Pin<>(new Box<>(5)); var b = Pin.intoInner(p); return b.toString();"),
        (f"{PIN}::as_mut", "Box::pin",
         "let mut p = Box::pin(5); *p.as_mut() += 1; let before = *p.as_ref(); p.set(10); format!(\"{} {} {}\", before, *p.as_ref(), p)",
         "var p = Box.pin(5); var m = Pin.getMut(p.asMut(Box::asMut)); m.set(m.get() + 1); var before = Pin.getRef(p.asRef(Box::get)); "
         "p.set(Box::asMut, 10); return before + \" \" + Pin.getRef(p.asRef(Box::get)) + \" \" + p;"),
        (f"{PIN}::into_ref", "&mut i32",
         "let mut x = 3; let s = { let mut p = Pin::new(&mut x); *Pin::get_mut(p.as_mut()) += 4; let r = p.into_ref(); Pin::get_ref(r).to_string() }; format!(\"{} {}\", s, x)",
         "var x = cell(3); var p = new Pin<>(x); var m = Pin.getMut(p.asMut(q -> q)); m.set(m.get() + 4); var r = Pin.intoRef(p); "
         "return Pin.getRef(r) + \" \" + x.get();"),
        (f"{PIN}::set", "&mut i32", "let mut x = 3; { let mut p = Pin::new(&mut x); p.set(8); } x.to_string()",
         "var x = cell(3); new Pin<>(x).set(q -> q, 8); return String.valueOf(x.get());"),
        (f"{PIN}::static_ref", "i32", "static V: i32 = 9; let p = Pin::static_ref(&V); Pin::get_ref(p).to_string()",
         "return \"\" + Pin.getRef(Pin.staticRef(9));"),
        (f"{PIN}::static_mut", "i32",
         "let r: &'static mut i32 = Box::leak(Box::new(1)); let mut p = Pin::static_mut(r); *Pin::get_mut(p.as_mut()) += 1; Pin::into_ref(p).to_string()",
         "var r = cell(1); var p = Pin.staticMut(r); var m = Pin.getMut(p.asMut(q -> q)); m.set(m.get() + 1); return Pin.intoRef(p).toString();"),
        ("alloc::rc::Rc::pin", "i32", "let p = Rc::pin(5); let q = p.clone(); format!(\"{} {}\", *p.as_ref(), Rc::strong_count(&Pin::into_inner(q)))",
         "var p = Rc.pin(5); var q = new Pin<>(Pin.intoInner(p).clone()); return Pin.getRef(p.asRef(Rc::get)) + \" \" + Rc.strongCount(Pin.intoInner(q));"),
        ("alloc::sync::Arc::pin", "i32", "let p = Arc::pin(6); format!(\"{}\", *p.as_ref())", "var p = Arc.pin(6); return \"\" + Pin.getRef(p.asRef(Arc::get));"),
        ("alloc::boxed::Box::into_pin", "i32", "let p = Box::into_pin(Box::new(7)); format!(\"{}\", p)", "return Box.intoPin(new Box<>(7)).toString();"),
        ("core::option::Option::as_pin_ref", "Some", "let o = Some(4); let p = Pin::new(&o); format!(\"{:?}\", p.as_pin_ref().map(|q| *q))",
         "var o = Option.some(4); return d(Option.asPinRef(new Pin<>(o)).map(Pin::getRef));"),
        ("core::option::Option::as_pin_ref", "None", "let o: Option<i32> = None; let p = Pin::new(&o); format!(\"{:?}\", p.as_pin_ref().map(|q| *q))",
         "var o = Option.<Integer>none(); return d(Option.asPinRef(new Pin<>(o)).map(Pin::getRef));"),
    ]
    for label, rust, java in (("Some", "Some(4)", "Option.some(4)"), ("None", "None::<i32>", "Option.<Integer>none()")):
        table.append(("core::option::Option::as_pin_mut", label,
                      f"let mut o = {rust}; {{ let p = Pin::new(&mut o); if let Some(q) = p.as_pin_mut() {{ *Pin::get_mut(q) += 1; }} }} format!(\"{{:?}}\", o)",
                      f"var o = cell({java}); var q = Option.asPinMut(new Pin<>(o)); "
                      "if (q.isSome()) { var m = Pin.getMut(q.unwrap()); m.set(m.get() + 1); } return d(o.get());"))
    for left, right in ((1, 2), (2, 1), (3, 3)):
        table.append(("core::cmp::Ord::cmp", f"{left} {right}",
                      f"let a = Box::pin({left}); let b = Box::pin({right}); format!(\"{{:?}} {{}} {{}}\", a.cmp(&b), a == b, a != b)",
                      f"var a = Box.pin({left}); var b = Box.pin({right}); return a.cmp(b) + \" \" + a.eq(b) + \" \" + !a.eq(b);"))
    return [Case(*case) for case in table]


TABLE = generate_cases.Table(TEST, VECTORS, cases(), "Runs Pin (tools/generators/generate_pin.py).",
                             rust_prelude="use std::{pin::Pin, rc::Rc, sync::Arc};\n\n")


class Generated:
    """What tools/generate_families.py needs."""

    def __init__(self, items):
        everything = members()
        generate_cases.check_usable(items, everything)
        self.vectors = VECTORS
        self.files = {TEST: TABLE.test_class(), JAVA / "Pin.java": pin_class(items)}
        self.rust_types = {"Pin": PIN}
        self.count = self.rules = len(everything)
        self.classes = 1
        self.rows, self.types = [], ()

    def rust_program(self):
        return TABLE.rust_programs()
