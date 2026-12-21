"""Generate core's MaybeUninit: a place that may not hold a value yet.

Source, rust-src 1.94.1: core/src/mem/maybe_uninit.rs (new, uninit, zeroed, write, Clone for T: Copy); Box::new_uninit,
new_zeroed and write in tools/generators/generate_box.py, Rc's and Arc's new_uninit and new_zeroed in
tools/generators/generate_rc.py.

Every safe function only puts a value in; reading one out is assume_init and its relatives, which are unsafe and are not
here (B01). Box::write is the safe way from a Box<MaybeUninit<T>> to a Box<T>. Like Rust's, the class has no drop: a
value written over, or one left inside when the MaybeUninit ends, is not ended (an Rc in it keeps its count).
zeroed has no zero to give in Java for an arbitrary type; since nothing safe reads it, it is uninit.
Called by tools/generate_families.py; it has no command line of its own.
"""

import generate_cases
from generate_cases import Case, Member
import generate_families as families

JAVA = families.JAVA
TEST = families.TEST.with_name("RustUninitTest.java")
VECTORS = families.VECTORS.with_name("rust-uninit.tsv")
UNINIT = "core::mem::MaybeUninit"
PLACED = "the &mut is a Place over the value"
ZEROED = "Java has no zero of an arbitrary type; only the unsafe assume_init functions could read it, so it is uninit"


def members():
    def own(name, declaration, body, adapted=""):
        return Member((f"{UNINIT}::{name}",), f"public {declaration}", body, adapted)

    return [
        own("new", "MaybeUninit(T val)", "value = Objects.requireNonNull(val);"),
        own("uninit", "static <T> MaybeUninit<T> uninit()", "return new MaybeUninit<>();"),
        own("zeroed", "static <T> MaybeUninit<T> zeroed()", "return new MaybeUninit<>();", ZEROED),
        own("write", "Place<T> write(T val)", "value = Objects.requireNonNull(val);\n        return Place.of(() -> value, written -> value = Objects.requireNonNull(written));", PLACED),
        Member(("core::clone::Clone::clone",), "public MaybeUninit<T> clone()", "MaybeUninit<T> copy = new MaybeUninit<>();\n        copy.value = value;\n        return copy;",
               "T: Copy, a value Java copies by its reference", UNINIT),
    ]


def uninit_class(items):
    impls = families.impl_ids(items, f"{UNINIT}<T>", ("core::clone::Clone",), ("core::clone::Clone",))
    unsafe = {f"#{name}": "unsafe: its safety conditions are not proven here" for name in
              ("assume_init", "assume_init_drop", "assume_init_mut", "assume_init_read", "assume_init_ref")}
    return f"""{families.HEADER}package dev.rjc.rust;

import dev.rjc.runtime.Place;
import dev.rjc.upstream.Rust;
import java.util.Objects;

/**
 * Rust's {{@code {UNINIT}}}: a place that may not hold a value yet. The safe functions put a value in; reading one out
 * is unsafe in Rust and not here, but {{@code write}} gives a Place over the value it wrote and {{@code Box.write}} a Box.
 * As in Rust, nothing in it is ended: a value written over or left inside keeps what it holds.
 */
{families.rust_tag([UNINIT] + impls, "", unsafe)}
public final class MaybeUninit<T> {{
    private T value;        // null: nothing written yet

    private MaybeUninit() {{
    }}

{"".join(member.java() for member in members())}}}
"""


def cases():
    table = [
        (f"{UNINIT}::new", "write over", "let mut m = MaybeUninit::new(1); let r = m.write(2); *r += 1; r.to_string()",
         "var m = new MaybeUninit<>(1); var r = m.write(2); r.set(r.get() + 1); return String.valueOf(r.get());"),
        (f"{UNINIT}::uninit", "i32", "let mut m = MaybeUninit::<i32>::uninit(); m.write(7).to_string()",
         "var m = MaybeUninit.<Integer>uninit(); return \"\" + m.write(7).get();"),
        (f"{UNINIT}::zeroed", "i32", "let mut m = MaybeUninit::<i32>::zeroed(); m.write(8).to_string()",
         "var m = MaybeUninit.<Integer>zeroed(); return \"\" + m.write(8).get();"),
        (f"{UNINIT}::write", "no drop", "let a = Rc::new(1); let mut m = MaybeUninit::new(a.clone()); m.write(a.clone()); drop(m); Rc::strong_count(&a).to_string()",
         "var a = new Rc<>(1); var m = new MaybeUninit<>(a.clone()); m.write(a.clone()); Mem.drop(m); return \"\" + Rc.strongCount(a);"),
        ("core::clone::Clone::clone", "i32", "let a = MaybeUninit::new(1); let mut b = a.clone(); b.write(2).to_string()",
         "var a = new MaybeUninit<>(1); var b = a.clone(); return \"\" + b.write(2).get();"),
        ("alloc::boxed::Box::new_uninit", "write", "let b = Box::<i32>::new_uninit(); let b = Box::write(b, 5); format!(\"{} {}\", b, *b + 1)",
         "var b = Box.write(Box.<Integer>newUninit(), 5); return b + \" \" + (b.get() + 1);"),
        ("alloc::boxed::Box::new_zeroed", "write", "let b = Box::<i32>::new_zeroed(); Box::write(b, 6).to_string()",
         "return Box.write(Box.<Integer>newZeroed(), 6).toString();"),
        ("alloc::boxed::Box::write", "used again", "panic!()",
         "var b = Box.<Integer>newUninit(); Box.write(b, 5); return Box.write(b, 6).toString();"),
        ("alloc::rc::Rc::new_uninit", "get_mut", "let mut r = Rc::<i32>::new_uninit(); let x = *Rc::get_mut(&mut r).unwrap().write(5); format!(\"{} {}\", x, Rc::strong_count(&r))",
         "var r = Rc.<Integer>newUninit(); var x = Rc.getMut(r).unwrap().get().write(5).get(); return x + \" \" + Rc.strongCount(r);"),
        ("alloc::rc::Rc::new_zeroed", "shared", "let mut r = Rc::<i32>::new_zeroed(); let s = r.clone(); format!(\"{}\", Rc::get_mut(&mut r).is_none() && Rc::strong_count(&s) == 2)",
         "var r = Rc.<Integer>newZeroed(); var s = r.clone(); return \"\" + (Rc.getMut(r).isNone() && Rc.strongCount(s) == 2);"),
        ("alloc::sync::Arc::new_uninit", "get_mut", "let mut r = Arc::<i32>::new_uninit(); Arc::get_mut(&mut r).unwrap().write(9).to_string()",
         "var r = Arc.<Integer>newUninit(); return \"\" + Arc.getMut(r).unwrap().get().write(9).get();"),
        ("alloc::sync::Arc::new_zeroed", "get_mut", "let mut r = Arc::<i32>::new_zeroed(); Arc::get_mut(&mut r).unwrap().write(4).to_string()",
         "var r = Arc.<Integer>newZeroed(); return \"\" + Arc.getMut(r).unwrap().get().write(4).get();"),
    ]
    return [Case(*case) for case in table]


TABLE = generate_cases.Table(TEST, VECTORS, cases(), "Runs MaybeUninit (tools/generators/generate_uninit.py).",
                             rust_prelude="use std::{mem::MaybeUninit, rc::Rc, sync::Arc};\n\n")


class Generated:
    """What tools/generate_families.py needs."""

    def __init__(self, items):
        everything = members()
        generate_cases.check_usable(items, everything)
        self.vectors = VECTORS
        self.files = {TEST: TABLE.test_class(), JAVA / "MaybeUninit.java": uninit_class(items)}
        self.rust_types = {"MaybeUninit": UNINIT}
        self.count = self.rules = len(everything)
        self.classes = 1
        self.rows, self.types = [], ()

    def rust_program(self):
        return TABLE.rust_programs()
