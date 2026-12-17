"""Generate core's RefCell with its guards Ref and RefMut, and the two errors of a refused borrow.

Source, rust-src 1.94.1: core/src/cell.rs (the errors 847 and 873, RefCell::into_inner 972, replace 1002,
replace_with 1026, swap 1056, borrow 1098, try_borrow 1135, borrow_mut 1198, try_borrow_mut 1232, get_mut
1307, clone 1419, eq 1450, cmp 1507, Deref of Ref 1601 and of RefMut 2085, DerefMut 2097).

A guard ends its borrow when it is dropped. Rust does that at the end of the guard's scope, which a JVM
object does not see, so on the JVM a guard ends with Mem.drop. Native code must give the same result:
compiler class CountedHandles refuses a guard that Rust would drop by itself where a borrow could show it.

The test cases are a table (tools/generators/generate_cases.py). Called by tools/generate_families.py; it has
no command line of its own.
"""

import generate_cases
from generate_cases import Case, Member
import generate_families as families

JAVA = families.JAVA
TEST = families.TEST.with_name("RustRefCellTest.java")
VECTORS = families.VECTORS.with_name("rust-refcell.tsv")

CELL, REF, MUT = "core::cell::RefCell", "core::cell::Ref", "core::cell::RefMut"
ERRORS = {"BorrowError": "RefCell already mutably borrowed", "BorrowMutError": "RefCell already borrowed"}
REFERENCE = "a reference to a Java value is the value"
PLACED = "the &mut is a Place over the value"
CONSUMED = "native code refuses a later use of the cell; Java does not"
CLONED = "T: Clone is the clone of a library value; a class of the program has none"
COPIED = "the copy of a Copy value: Java has no * on an object"
PART = "the function returns a reference to a part of the value, which Java does not have"


def cell_members():
    def own(name, adapted, declaration, body):
        return Member((f"{CELL}::{name}",), f"public {declaration}", body, adapted)

    def trait(identifier, declaration, body, adapted=""):
        return Member((identifier,), f"public {declaration}", body, adapted, CELL)

    return [
        own("new", "", "static <T> RefCell<T> new_(T value)", "return new RefCell<>(value);"),
        own("into_inner", CONSUMED, "T intoInner()", "return value;"),
        own("replace", "", "T replace(T t)", "free();\n        T old = value;\n        value = Objects.requireNonNull(t);\n        return old;"),
        # The borrow lasts while the function runs, and ends when it panics too.
        own("replace_with", "the &mut is a Place over the value", "T replaceWith(Function<Place<T>, T> f)",
            "free();\n        borrow = -1;\n        try {\n            T made = Objects.requireNonNull(f.apply(place()));\n"
            "            T old = value;\n            value = made;\n            return old;\n        } finally {\n            borrow = 0;\n        }"),
        own("swap", "", "void swap(RefCell<T> other)",
            "free();\n        other.free();\n        if (this == other) throw new Panic(\"RefCell already borrowed\");\n"
            "        T held = value;\n        value = other.value;\n        other.value = held;"),
        own("borrow", "", "Ref<T> borrow()", "readable();\n        borrow++;\n        return new Ref<>(this);"),
        own("try_borrow", "", "Result<Ref<T>, BorrowError> tryBorrow()", "return borrow < 0 ? Result.err(new BorrowError()) : Result.ok(borrow());"),
        own("borrow_mut", "", "RefMut<T> borrowMut()", "free();\n        borrow = -1;\n        return new RefMut<>(this);"),
        own("try_borrow_mut", "", "Result<RefMut<T>, BorrowMutError> tryBorrowMut()",
            "return borrow != 0 ? Result.err(new BorrowMutError()) : Result.ok(borrowMut());"),
        own("get_mut", PLACED, "Place<T> getMut()", "return place();"),
        trait("core::clone::Clone::clone", "RefCell<T> clone()", "readable();\n        return new RefCell<>(Counted.cloned(value));", CLONED),
        trait("core::cmp::PartialEq::eq", "boolean eq(RefCell<T> other)", "readable();\n        other.readable();\n        return RustItems.equal(value, other.value);"),
        trait("core::cmp::Ord::cmp", "Ordering cmp(RefCell<T> other)",
              "readable();\n        other.readable();\n        int order = RustItems.partialCompare(value, other.value);\n"
              "        return order < 0 ? Ordering.Less : order > 0 ? Ordering.Greater : Ordering.Equal;"),
    ]


def guard_members(java):
    path = REF if java == "Ref" else MUT

    def trait(identifier, declaration, body, adapted):
        return Member((identifier,), f"public {declaration}", body, adapted, path)

    members = [
        trait("core::ops::Deref::deref", "T get()", "return held().value;", COPIED),
        trait("core::ops::Deref::deref", "T asRef()", "return held().value;", REFERENCE),
    ]
    if java == "Ref":
        return [Member((f"{REF}::clone",), "public static <T> Ref<T> clone(Ref<T> orig)", "return orig.held().borrow();")] + members
    return members + [
        trait("core::ops::DerefMut::deref_mut", "void set(T value)", "held().value = Objects.requireNonNull(value);", "Rust's *guard = value"),
        trait("core::ops::DerefMut::deref_mut", "Place<T> asMut()", "return held().place();", PLACED),
    ]


HEAD = f"{families.HEADER}package dev.rjc.rust;\n\n"


def cell_class(items):
    impls = families.impl_ids(items, f"{CELL}<T>", ("core::clone::Clone", "core::cmp::PartialEq", "core::cmp::Eq", "core::cmp::PartialOrd", "core::cmp::Ord"))
    missing = {"#take": "T: Default; Java cannot make a value of a type parameter, so the JVM body has no Default of T"}
    return HEAD + f"""import dev.rjc.runtime.support.Counted;
import dev.rjc.runtime.Place;
import dev.rjc.runtime.Result;
import dev.rjc.runtime.support.RustItems;
import dev.rjc.upstream.Rust;
import java.util.Objects;
import java.util.function.Function;

/**
 * Rust's {{@code {CELL}}}: a value that changes through a shared reference, with Rust's borrow rule checked
 * while the program runs: many readers, or one writer. As in Rust it is for one thread.
 *
 * <p>{{@link #borrow}} and {{@link #borrowMut}} give a guard, and the borrow lasts until the guard ends with
 * {{@link Mem#drop}}. In Rust it also ends with its variable, which the JVM does not see: there a guard that is
 * left alone still borrows. Native code refuses a program in which that would change a result.
 */
{families.rust_tag([CELL] + impls, "", missing)}
public final class RefCell<T> {{
    T value;
    private long borrow;        // the readers, or -1 for a writer

    private RefCell(T value) {{
        this.value = Objects.requireNonNull(value);
    }}

    private void readable() {{
        if (borrow < 0) throw new Panic("{ERRORS['BorrowError']}");
    }}

    private void free() {{
        if (borrow != 0) throw new Panic(borrow < 0 ? "RefCell already mutably borrowed" : "{ERRORS['BorrowMutError']}");
    }}

    /** The end of a guard. */
    void ended() {{
        borrow = borrow < 0 ? 0 : borrow - 1;
    }}

    Place<T> place() {{
        return Place.of(() -> value, written -> value = Objects.requireNonNull(written));
    }}

{"".join(member.java() for member in cell_members()).rstrip(chr(10))}
}}
"""


def guard_class(items, java):
    path = REF if java == "Ref" else MUT
    about = "a reader of a {@link RefCell}" if java == "Ref" else "the writer of a {@link RefCell}"
    impls = families.impl_ids(items, f"{path}<'_, T>", ("core::ops::Deref", "core::ops::DerefMut", "core::fmt::Display"))
    missing = {f"#{name}": PART for name in ("map", "filter_map", "map_split")}
    imports = ["dev.rjc.runtime.support.Counted"] + (["dev.rjc.runtime.Place"] if java == "RefMut" else []) + ["dev.rjc.upstream.Rust"] \
        + (["java.util.Objects"] if java == "RefMut" else [])
    return HEAD + "".join(f"import {name};\n" for name in imports) + f"""
/**
 * Rust's {{@code {path}}}: {about}. The borrow lasts until {{@link Mem#drop}} of this guard.
 */
{families.rust_tag([path] + impls, "", missing)}
public final class {java}<T> implements Counted {{
    private RefCell<T> cell;        // null: the guard was dropped

    {java}(RefCell<T> cell) {{
        this.cell = cell;
    }}

    private RefCell<T> held() {{
        if (cell == null) throw new Panic("use of a moved value: the {java} was dropped");
        return cell;
    }}

{"".join(member.java() for member in guard_members(java))}    /** The end of this guard, which {{@link Mem#drop}} calls. Not a Rust function. */
    @Override public void dropped() {{
        held().ended();
        cell = null;
    }}

    /** The text of the value, as Rust's {{@code Display}}. */
    @Override public String toString() {{
        return held().value.toString();
    }}
}}
"""


def error_class(items, java):
    path = f"core::cell::{java}"
    when = "a writer holds the {@link RefCell}" if java == "BorrowError" else "a reader or a writer holds the {@link RefCell}"
    return HEAD + f"""import dev.rjc.upstream.Rust;

/**
 * Rust's {{@code {path}}}: {when}.
 */
{families.rust_tag([path] + families.impl_ids(items, path, ("core::fmt::Display",)))}
public final class {java} {{
    {java}() {{}}

    /** The message, as Rust's {{@code Display}}. */
    @Override public String toString() {{
        return "{ERRORS[java]}";
    }}
}}
"""


# ---- native forms ------------------------------------------------------------------------------------------

def native_rows():
    rows = []
    cell, lent = f"{CELL}<T>", f"a0: &{CELL}<T>"
    other = f"a1: &{CELL}<T>"

    def add(owner, name, parameters, receiver, generics, inputs, result, body, moves=False, fallible=False):
        rust = f"__rjc_{owner.lower()}_{name.lower().strip('_')}"
        rows.append(families.Row(f"dev.rjc.rust.{owner}", name, parameters, receiver, fallible, rust,
                                 families.wrapper(rust, generics, inputs, result, body, fallible), moves))

    def guard(name, result, body):
        """A refused borrow is a fault without unwinding: the result of the try function says it."""
        rust = f"__rjc_refcell_{name.lower()}"
        rows.append(families.Row("dev.rjc.rust.RefCell", name, 0, True, True, rust,
                                 f"#[inline]\nfn {rust}<T>({lent}) -> Result<{result}, JavaFault> {{\n    {body}.map_err(|_| JavaFault::Panic)\n}}\n"))

    add("RefCell", "new_", 1, False, ["T"], ["a0: T"], cell, f"{CELL}::new(a0)", True)
    add("RefCell", "intoInner", 0, True, ["T"], [f"a0: {cell}"], "T", "a0.into_inner()", True)
    add("RefCell", "replace", 1, True, ["T"], [lent, "a1: T"], "T", "a0.replace(a1)", "rest", True)
    add("RefCell", "replaceWith", 1, True, ["T", "F: FnOnce(&mut T) -> T"], [lent, "a1: F"], "T", "a0.replace_with(a1)", False, True)
    add("RefCell", "swap", 1, True, ["T"], [lent, other], "()", "a0.swap(a1)", False, True)
    guard("borrow", f"{REF}<'_, T>", "a0.try_borrow()")
    add("RefCell", "tryBorrow", 0, True, ["T"], [lent], f"core::result::Result<{REF}<'_, T>, core::cell::BorrowError>", "a0.try_borrow()")
    guard("borrowMut", f"{MUT}<'_, T>", "a0.try_borrow_mut()")
    add("RefCell", "tryBorrowMut", 0, True, ["T"], [lent], f"core::result::Result<{MUT}<'_, T>, core::cell::BorrowMutError>", "a0.try_borrow_mut()")
    add("RefCell", "getMut", 0, True, ["T"], [f"a0: &mut {cell}"], "&mut T", "a0.get_mut()")
    add("RefCell", "clone", 0, True, ["T: Clone"], [lent], cell, "a0.clone()", False, True)
    add("RefCell", "eq", 1, True, ["T: PartialEq"], [lent, other], "bool", "a0 == a1", False, True)
    add("RefCell", "cmp", 1, True, ["T: Ord"], [lent, other], "core::cmp::Ordering", "a0.cmp(a1)", False, True)
    add("Ref", "clone", 1, False, ["'a", "T"], [f"a0: &{REF}<'a, T>"], f"{REF}<'a, T>", f"{REF}::clone(a0)")
    for java, path in (("Ref", REF), ("RefMut", MUT)):
        add(java, "get", 0, True, ["T: Copy"], [f"a0: &{path}<'_, T>"], "T", "**a0")
        # The &T lives as long as the borrow of the guard, not as the guard's own.
        add(java, "asRef", 0, True, ["'a", "T"], [f"a0: &'a {path}<'_, T>"], "&'a T", "&**a0")
    add("RefMut", "set", 1, True, ["T"], [f"a0: &mut {MUT}<'_, T>", "a1: T"], "()", "**a0 = a1", "rest")
    add("RefMut", "asMut", 0, True, ["'a", "T"], [f"a0: &'a mut {MUT}<'_, T>"], "&'a mut T", "&mut **a0")
    return rows


def native_types():
    unmade = "<assigned before use>"
    return tuple((f"dev.rjc.rust.{java}", (rust, unmade, "owned")) for java, rust in (
        ("RefCell", f"{CELL}<{{0}}>"), ("Ref", f"{REF}<'_, {{0}}>"), ("RefMut", f"{MUT}<'_, {{0}}>"),
        ("BorrowError", "core::cell::BorrowError"), ("BorrowMutError", "core::cell::BorrowMutError")))


# ---- tests ---------------------------------------------------------------------------------------------------

def cases():
    state = 'state(&c)'
    asked = 'state(c)'
    table = [
        (f"{CELL}::new", "i32", "let c = RefCell::new(5); let v = *c.borrow(); format!(\"{} {}\", v, " + state + ")",
         f"var c = RefCell.new_(5); var r = c.borrow(); int v = r.get(); Mem.drop(r); return v + \" \" + {asked};"),
        (f"{CELL}::into_inner", "i32", "let c = RefCell::new(5); *c.borrow_mut() += 1; format!(\"{}\", c.into_inner())",
         "var c = RefCell.new_(5); var m = c.borrowMut(); m.set(m.get() + 1); Mem.drop(m); return String.valueOf(c.intoInner());"),
        (f"{CELL}::replace", "i32", "let c = RefCell::new(5); let o = c.replace(6); format!(\"{} {} {}\", o, read(&c), " + state + ")",
         f"var c = RefCell.new_(5); var o = c.replace(6); var r = c.borrow(); String v = r.toString(); Mem.drop(r); return o + \" \" + v + \" \" + {asked};"),
        (f"{CELL}::replace", "while read", "let c = RefCell::new(5); let _r = c.borrow(); format!(\"{}\", c.replace(6))",
         "var c = RefCell.new_(5); var r = c.borrow(); return String.valueOf(c.replace(6));"),
        (f"{CELL}::replace_with", "i32", "let c = RefCell::new(5); let o = c.replace_with(|v| { *v += 10; *v * 2 }); format!(\"{} {} {}\", o, read(&c), " + state + ")",
         f"var c = RefCell.new_(5); var o = c.replaceWith(v -> {{ v.set(v.get() + 10); return v.get() * 2; }}); var r = c.borrow(); var v = r.get(); Mem.drop(r); return o + \" \" + v + \" \" + {asked};"),
        (f"{CELL}::replace_with", "reads the cell", "let c = RefCell::new(5); format!(\"{}\", c.replace_with(|_| *c.borrow()))",
         "var c = RefCell.new_(5); return String.valueOf(c.replaceWith(v -> c.borrow().get()));"),
        (f"{CELL}::replace_with", "asks the cell", "let c = RefCell::new(5); let o = c.replace_with(|_| c.try_borrow().is_ok() as i32); format!(\"{} {}\", o, c.borrow())",
         "var c = RefCell.new_(5); var o = c.replaceWith(v -> c.tryBorrow().isOk() ? 1 : 0); return o + \" \" + c.borrow().get();"),
        (f"{CELL}::replace_with", "ends on a panic", "let c = RefCell::new(5); let e = std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| c.replace_with(|v| { *v = 9; panic!() }))).is_err(); format!(\"{} {} {}\", e, read(&c), " + state + ")",
         f"var c = RefCell.new_(5); boolean e = false; try {{ c.replaceWith(v -> {{ v.set(9); throw new Panic(\"\"); }}); }} catch (Panic p) {{ e = true; }} var r = c.borrow(); var v = r.get(); Mem.drop(r); return e + \" \" + v + \" \" + {asked};"),
        (f"{CELL}::swap", "two", "let a = RefCell::new(1); let b = RefCell::new(2); a.swap(&b); format!(\"{} {}\", a.borrow(), b.borrow())",
         "var a = RefCell.new_(1); var b = RefCell.new_(2); a.swap(b); return a.borrow().get() + \" \" + b.borrow().get();"),
        (f"{CELL}::swap", "itself", "let a = RefCell::new(1); a.swap(&a); String::new()", "var a = RefCell.new_(1); a.swap(a); return \"\";"),
        (f"{CELL}::swap", "other is read", "let a = RefCell::new(1); let b = RefCell::new(2); let _r = b.borrow(); a.swap(&b); String::new()",
         "var a = RefCell.new_(1); var b = RefCell.new_(2); var r = b.borrow(); a.swap(b); return \"\";"),
        (f"{CELL}::borrow", "two readers", "let c = RefCell::new(5); let a = c.borrow(); let b = c.borrow(); let x = " + state + "; drop(a); let y = " + state + "; drop(b); format!(\"{} {} {}\", x, y, " + state + ")",
         f"var c = RefCell.new_(5); var a = c.borrow(); var b = c.borrow(); var x = {asked}; Mem.drop(a); var y = {asked}; Mem.drop(b); return x + \" \" + y + \" \" + {asked};"),
        (f"{CELL}::borrow", "while written", "let c = RefCell::new(5); let _m = c.borrow_mut(); format!(\"{}\", c.borrow())",
         "var c = RefCell.new_(5); var m = c.borrowMut(); return String.valueOf(c.borrow().get());"),
        (f"{CELL}::borrow_mut", "writer", "let c = RefCell::new(5); let mut m = c.borrow_mut(); *m = 8; let x = " + state + "; let v = *m; drop(m); format!(\"{} {} {} {}\", v, x, " + state + ", read(&c))",
         f"var c = RefCell.new_(5); var m = c.borrowMut(); m.set(8); var x = {asked}; var v = m.get(); Mem.drop(m); var y = {asked}; return v + \" \" + x + \" \" + y + \" \" + c.borrow().get();"),
        (f"{CELL}::borrow_mut", "while read", "let c = RefCell::new(5); let _r = c.borrow(); *c.borrow_mut() = 1; String::new()",
         "var c = RefCell.new_(5); var r = c.borrow(); c.borrowMut().set(1); return \"\";"),
        (f"{CELL}::borrow_mut", "while written", "let c = RefCell::new(5); let _r = c.borrow_mut(); *c.borrow_mut() = 1; String::new()",
         "var c = RefCell.new_(5); var r = c.borrowMut(); c.borrowMut().set(1); return \"\";"),
        (f"{CELL}::borrow_mut", "vector", "let c = RefCell::new(vec![1]); c.borrow_mut().push(2); let n = c.borrow().len(); format!(\"{}\", n)",
         "var v = new VecI32(); v.push(1); var c = RefCell.new_(v); var m = c.borrowMut(); m.asMut().get().push(2); Mem.drop(m); return String.valueOf(c.borrow().asRef().len());"),
        (f"{CELL}::try_borrow", "errors", "let c = RefCell::new(5); let m = c.borrow_mut(); let e = c.try_borrow().err().unwrap().to_string(); drop(m); let r = c.try_borrow(); format!(\"{} {}\", e, r.unwrap())",
         "var c = RefCell.new_(5); var m = c.borrowMut(); var e = c.tryBorrow().err().unwrap().toString(); Mem.drop(m); var r = c.tryBorrow(); return e + \" \" + r.unwrap();"),
        (f"{CELL}::try_borrow_mut", "errors", "let c = RefCell::new(5); let m = c.borrow(); let e = c.try_borrow_mut().err().unwrap().to_string(); drop(m); let r = c.try_borrow_mut(); format!(\"{} {}\", e, r.unwrap())",
         "var c = RefCell.new_(5); var m = c.borrow(); var e = c.tryBorrowMut().err().unwrap().toString(); Mem.drop(m); var r = c.tryBorrowMut(); return e + \" \" + r.unwrap();"),
        (f"{CELL}::try_borrow", "dropped result", "let c = RefCell::new(5); let r = c.try_borrow_mut(); let x = " + state + "; drop(r); format!(\"{} {}\", x, " + state + ")",
         f"var c = RefCell.new_(5); var r = c.tryBorrowMut(); var x = {asked}; Mem.drop(r); return x + \" \" + {asked};"),
        (f"{CELL}::get_mut", "i32", "let mut c = RefCell::new(5); *c.get_mut() += 1; format!(\"{} {}\", read(&c), " + state + ")",
         f"var c = RefCell.new_(5); var p = c.getMut(); p.set(p.get() + 1); var s = {asked}; return c.borrow().get() + \" \" + s;"),
        (f"{REF}::clone", "counts", "let c = RefCell::new(5); let a = c.borrow(); let b = Ref::clone(&a); drop(a); let x = " + state + "; let v = *b; drop(b); format!(\"{} {} {}\", v, x, " + state + ")",
         f"var c = RefCell.new_(5); var a = c.borrow(); var b = Ref.clone(a); Mem.drop(a); var x = {asked}; var v = b.get(); Mem.drop(b); return v + \" \" + x + \" \" + {asked};"),
        ("core::clone::Clone::clone", "cell", "let c = RefCell::new(vec![1]); let d = c.clone(); d.borrow_mut().push(2); let n = (c.borrow().len(), d.borrow().len()); format!(\"{} {}\", n.0, n.1)",
         "var v = new VecI32(); v.push(1); var c = RefCell.new_(v); var d = c.clone(); var m = d.borrowMut(); m.asMut().get().push(2); Mem.drop(m); return c.borrow().asRef().len() + \" \" + d.borrow().asRef().len();"),
        ("core::clone::Clone::clone", "while written", "let c = RefCell::new(5); let _m = c.borrow_mut(); let _ = c.clone(); String::new()",
         "var c = RefCell.new_(5); var m = c.borrowMut(); c.clone(); return \"\";"),
        ("core::cmp::PartialEq::eq", "cells", "let a = RefCell::new(1); let b = RefCell::new(1); let _r = a.borrow(); let x = a == b; b.replace(2); format!(\"{} {} {:?}\", x, a == b, a.cmp(&b))",
         "var a = RefCell.new_(1); var b = RefCell.new_(1); var r = a.borrow(); var x = a.eq(b); b.replace(2); return x + \" \" + a.eq(b) + \" \" + a.cmp(b);"),
        ("core::cmp::PartialEq::eq", "while written", "let a = RefCell::new(1); let b = RefCell::new(1); let _m = b.borrow_mut(); format!(\"{}\", a == b)",
         "var a = RefCell.new_(1); var b = RefCell.new_(1); var m = b.borrowMut(); return String.valueOf(a.eq(b));"),
        ("core::cmp::Ord::cmp", "while written", "let a = RefCell::new(1); let b = RefCell::new(1); let _m = a.borrow_mut(); format!(\"{:?}\", a.cmp(&b))",
         "var a = RefCell.new_(1); var b = RefCell.new_(1); var m = a.borrowMut(); return String.valueOf(a.cmp(b));"),
        (f"{CELL}::new", "shared by Rc", "let a = Rc::new(RefCell::new(vec![1])); let b = a.clone(); a.borrow_mut().push(2); let n = b.borrow().len(); let x = Rc::new(RefCell::new(3)) == Rc::new(RefCell::new(3)); format!(\"{} {}\", n, x)",
         "var v = new VecI32(); v.push(1); var a = Rc.new_(RefCell.new_(v)); var b = a.clone(); var m = a.asRef().borrowMut(); m.asMut().get().push(2); Mem.drop(m); return b.asRef().borrow().asRef().len() + \" \" + Rc.new_(RefCell.new_(3)).eq(Rc.new_(RefCell.new_(3)));"),
        (f"{CELL}::new", "holds an Rc", "let a = Rc::new(1); let c = RefCell::new(a.clone()); let n = Rc::strong_count(&a); drop(c); format!(\"{} {}\", n, Rc::strong_count(&a))",
         "var a = Rc.new_(1); var c = RefCell.new_(a.clone()); var n = Rc.strongCount(a); Mem.drop(c); return n + \" \" + Rc.strongCount(a);"),
    ]
    found = [Case(item, label, rust, java) for item, label, rust, java in table]
    # Rust refuses these programs; the JVM class panics.
    for label, code in (("dropped", "Mem.drop(r); return String.valueOf(r.get());"), ("dropped twice", "Mem.drop(r); Mem.drop(r); return \"\";")):
        found.append(Case(f"{CELL}::borrow", f"used when {label}", "panic!()", f"var c = RefCell.new_(1); var r = c.borrow(); {code}"))
    return found


TABLE = generate_cases.Table(TEST, VECTORS, cases(), "Runs RefCell and its guards (tools/generators/generate_refcell.py).",
                             rust_prelude="use std::{cell::{Ref, RefCell}, rc::Rc};\n\n"
                                          # A guard in a let of its own ends before the next one is asked for.
                                          "fn state<T>(c: &RefCell<T>) -> String {\n    let reads = c.try_borrow().is_ok();\n"
                                          "    let writes = c.try_borrow_mut().is_ok();\n    format!(\"{} {}\", reads, writes)\n}\n"
                                          "fn read(c: &RefCell<i32>) -> i32 {\n    *c.borrow()\n}\n\n", java_helpers="""
    /** Whether the cell may be read, and written. */
    private static String state(RefCell<?> cell) {
        var read = cell.tryBorrow();
        boolean reads = read.isOk();
        if (reads) Mem.drop(read);
        var written = cell.tryBorrowMut();
        boolean writes = written.isOk();
        if (writes) Mem.drop(written);
        return reads + " " + writes;
    }
""")


class Generated:
    """What tools/generate_families.py needs."""

    def __init__(self, items):
        everything = cell_members() + guard_members("Ref") + guard_members("RefMut")
        generate_cases.check_usable(items, everything)
        self.files = {TEST: TABLE.test_class(), JAVA / "RefCell.java": cell_class(items)}
        self.files.update({JAVA / f"{java}.java": guard_class(items, java) for java in ("Ref", "RefMut")})
        self.files.update({JAVA / f"{java}.java": error_class(items, java) for java in ERRORS})
        self.rust_types = {java: f"core::cell::{java}" for java in ("RefCell", "Ref", "RefMut", *ERRORS)}
        self.count = self.rules = len(everything)
        self.classes = len(self.rust_types)
        self.rows, self.types = native_rows(), native_types()

    def rust_program(self):
        return TABLE.rust_programs()
