"""Generate the values that are made when they are first read: core::cell::LazyCell and std::sync::LazyLock.

Source, rust-src 1.94.1: core/src/cell/lazy.rs and std/src/sync/lazy_lock.rs.

Both are the same list of functions. Rust's functions take the cell as an argument, as those of Rc do, so they are static here.
In native code the type of the closure has no name: a local holds the cell, a helper method cannot take it.

Called by tools/generate_families.py; it has no command line of its own.
"""

import generate_cases
from generate_cases import Case, Member
import generate_families as families

JAVA = families.JAVA
TEST = families.TEST.with_name("RustLazyTest.java")
VECTORS = families.VECTORS.with_name("rust-lazy.tsv")
TYPES = {"LazyCell": "core::cell::LazyCell", "LazyLock": "std::sync::LazyLock"}
VALUE = "a reference to a Java value is the value"
PLACE = "the &mut is a Place over the value"


def members(java):
    path, own = TYPES[java], f"{java}<T>"
    poisoned = f'throw new Panic("{java} instance has previously been poisoned");'
    if java == "LazyCell":
        force = f"""if (self.state == READY) return self.value;
        if (self.state == POISONED) {poisoned}
        self.state = POISONED;                  // so it stays if the function ends with an exception, or asks for the value itself
        Supplier<T> f = self.f;
        self.f = null;
        self.value = Objects.requireNonNull(f.get());
        self.state = READY;
        return self.value;"""
        ready = "self.state == READY"
    else:
        force = f"""self.once.callOnceForce(state -> {{
            if (state.isPoisoned()) {poisoned}
            Supplier<T> f = self.f;
            self.f = null;
            self.value = Objects.requireNonNull(f.get());
        }});
        return self.value;"""
        ready = "self.once.isCompleted()"
    place = "Place.<T>of(() -> self.value, written -> self.value = Objects.requireNonNull(written))"
    return [
        Member((f"{path}::new",), f"public {java}(Supplier<T> f)", "this.f = Objects.requireNonNull(f);"),
        Member((f"{path}::force",), f"public static <T> T force({own} self)", force, VALUE),
        Member((f"{path}::force_mut",), f"public static <T> Place<T> forceMut({own} self)", f"force(self);\n        return {place};", PLACE),
        Member((f"{path}::get",), f"public static <T> Option<T> get({own} self)", f"return {ready} ? Option.some(self.value) : Option.none();", VALUE),
        Member((f"{path}::get_mut",), f"public static <T> Option<Place<T>> getMut({own} self)", f"return {ready} ? Option.some({place}) : Option.none();", PLACE),
        Member(("core::ops::Deref::deref",), "public T deref()", "return force(this);", f"{VALUE}; native code lends it, so that a value that is not Copy can be read", path),
        Member(("core::ops::DerefMut::deref_mut",), "public Place<T> derefMut()", "return forceMut(this);", PLACE, path),
    ]


MEMBERS = {java: members(java) for java in TYPES}


def classes(items):
    made = {}
    for java, path in TYPES.items():
        cell = java == "LazyCell"
        tag = families.rust_tag([path] + families.impl_ids(items, f"{path}<T, F>", ("core::fmt::Debug",)), "")
        about = ("for one thread. A function that asks for the value that it makes is a Panic." if cell else
                 "which many threads may share: one of them runs the function and the others wait for it.")
        imports = ["dev.rjc.runtime.Option", "dev.rjc.runtime.Place"] + ["dev.rjc.rust.Panic", "dev.rjc.upstream.Rust", "java.util.Objects", "java.util.function.Supplier"]
        fields = ("    private static final byte WAITS = 0, READY = 1, POISONED = 2;\n\n    private byte state = WAITS;\n" if cell else "    private final SyncOnce once = new SyncOnce();\n")
        note = "" if cell else "        // written before the once has completed, which orders it before a read"
        made[java] = f"""{families.HEADER}package dev.rjc.rust;

{"".join(f"import {name};{chr(10)}" for name in imports)}
/**
 * Rust's {{@code {path}}}: a value that a function makes when it is first read, {about}
 * If the function ends with an exception there is never a value: each later {{@link #force}} is a Panic.
 *
 * <p>In native code {{@link #force}} and {{@link #get}} need a Copy type; {{@link #deref}} lends any other value.
 */
{tag}
public final class {java}<T> {{
{fields}    private Supplier<T> f;
    private T value;{note}

{"".join(member.java() for member in MEMBERS[java]).rstrip(chr(10))}

    /** As Rust's {{@code Debug}} prints it. */
    @Override public String toString() {{
        Option<T> made = get(this);
        return "{java}(" + (made.isSome() ? String.valueOf(made.unwrap()) : "<uninit>") + ")";
    }}
}}
"""
    return made


# ---- native forms ------------------------------------------------------------------------------------------

def native_rows():
    rows = []
    for java, path in TYPES.items():
        own, f = f"{path.replace('core::', 'std::')}<T, F>", "F: FnOnce() -> T"

        def add(name, parameters, receiver, generics, inputs, result, code, moves=False, fallible=True):
            rust = f"__rjc_{java.lower()}_{name.lower().strip('<>')}"
            rows.append(families.Row(f"dev.rjc.rust.{java}", name, parameters, receiver, fallible, rust, families.wrapper(rust, generics, inputs, result, code, fallible), moves))

        plain = own.split("<")[0]
        add("<init>", 1, False, ["T", f], ["a0: F"], own, f"{plain}::new(a0)")
        add("force", 1, False, ["T: Copy", f], [f"a0: &{own}"], "T", f"*{plain}::force(a0)")
        add("forceMut", 1, False, ["T", f], [f"a0: &mut {own}"], "&mut T", f"{plain}::force_mut(a0)")
        add("get", 1, False, ["T: Copy", "F"], [f"a0: &{own}"], "Option<T>", f"{plain}::get(a0).copied()", fallible=False)
        add("getMut", 1, False, ["T", "F"], [f"a0: &mut {own}"], "Option<&mut T>", f"{plain}::get_mut(a0)", fallible=False)
        add("deref", 0, True, ["T", f], [f"a0: &{own}"], "&T", "&**a0")
        add("derefMut", 0, True, ["T", f], [f"a0: &mut {own}"], "&mut T", "&mut **a0")
    return rows


# ---- tests ---------------------------------------------------------------------------------------------------

def cases():
    """The same for both classes; LAZY stands for the name."""
    both = (
        ("force", "twice", "let n = Cell::new(0); let c = LAZY::new(|| { n.set(n.get() + 1); 7 }); let a = LAZY::get(&c).is_none(); let b = *c + *LAZY::force(&c); format!(\"{} {} {} {:?}\", a, b, n.get(), LAZY::get(&c))",
         "int[] n = {0}; var c = new LAZY<Integer>(() -> { n[0]++; return 7; }); var a = LAZY.get(c).isNone(); var b = c.deref() + LAZY.force(c); return a + \" \" + b + \" \" + n[0] + \" \" + d(LAZY.get(c));"),
        ("force", "after a panic", "let c: LAZY<i32, _> = LAZY::new(|| panic!()); let t = || catch_unwind(AssertUnwindSafe(|| { LAZY::force(&c); })); let a = t().is_err(); let e = t().unwrap_err(); "
         "let m = e.downcast_ref::<&str>().map(|s| s.to_string()).or(e.downcast_ref::<String>().cloned()).unwrap(); format!(\"{} {} {} {:?}\", a, m, LAZY::get(&c).is_none(), c)",
         "var c = new LAZY<Integer>(() -> { throw new Panic(\"\"); }); var a = false; try { LAZY.force(c); } catch (Panic p) { a = true; } var m = \"\"; try { LAZY.force(c); } catch (Panic p) { m = p.getMessage(); } "
         "return a + \" \" + m + \" \" + LAZY.get(c).isNone() + \" \" + c;"),
        ("force_mut", "then a write", "let mut c = LAZY::new(|| 3); *LAZY::force_mut(&mut c) += 1; *c *= 5; c.to_string()", "var c = new LAZY<Integer>(() -> 3); var p = LAZY.forceMut(c); p.set(p.get() + 1); var q = c.derefMut(); q.set(q.get() * 5); return c.deref().toString();"),
        ("get_mut", "before and after", "let mut c = LAZY::new(|| 3); let a = LAZY::get_mut(&mut c).is_none(); LAZY::force(&c); *LAZY::get_mut(&mut c).unwrap() = 9; format!(\"{} {}\", a, *c)",
         "var c = new LAZY<Integer>(() -> 3); var a = LAZY.getMut(c).isNone(); LAZY.force(c); LAZY.getMut(c).unwrap().set(9); return a + \" \" + c.deref();"),
        ("new", "Debug", "let c = LAZY::new(|| 3); let a = format!(\"{:?}\", c); LAZY::force(&c); format!(\"{} {:?}\", a, c)", "var c = new LAZY<Integer>(() -> 3); var a = c.toString(); LAZY.force(c); return a + \" \" + c;"),
        ("new", "dropped", "let a = Rc::new(1); let b = a.clone(); let c = LAZY::new(move || b); let d = LAZY::force(&c).clone(); let n = Rc::strong_count(&a); drop(c); format!(\"{} {}\", n, Rc::strong_count(&d))",
         "var a = new Rc<>(1); var b = a.clone(); var c = new LAZY<Rc<Integer>>(() -> b); var e = LAZY.force(c).clone(); var n = Rc.strongCount(a); Mem.drop(c); return n + \" \" + Rc.strongCount(e);"),
    )
    found = [Case(f"{path}::{name}", label, rust.replace("LAZY", java), code.replace("LAZY", java)) for java, path in TYPES.items() for name, label, rust, code in both]
    found.append(Case("std::sync::LazyLock::force", "four threads", "let n = AtomicI32::new(0); let c = LazyLock::new(|| { std::thread::sleep(Duration::from_millis(5)); n.fetch_add(1, SeqCst) + 1 }); "
                      "let s = std::thread::scope(|s| { let all: Vec<_> = (0..4).map(|_| s.spawn(|| *c)).collect(); all.into_iter().map(|t| t.join().unwrap()).sum::<i32>() }); format!(\"{} {}\", s, n.load(SeqCst))",
                      """var n = new java.util.concurrent.atomic.AtomicInteger(); var sum = new java.util.concurrent.atomic.AtomicInteger();
                var c = new LazyLock<Integer>(() -> { try { Thread.sleep(5); } catch (InterruptedException e) { throw new AssertionError(e); } return n.incrementAndGet(); });
                var all = new Thread[4]; for (int i = 0; i < 4; i++) { all[i] = new Thread(() -> sum.addAndGet(LazyLock.force(c))); all[i].start(); }
                try { for (var t : all) t.join(); } catch (InterruptedException e) { throw new AssertionError(e); }
                return sum + " " + n;"""))
    return found


TABLE = generate_cases.Table(TEST, VECTORS, cases(), "Runs LazyCell and LazyLock (tools/generators/generate_lazy.py).",
                             rust_prelude="use std::{cell::{Cell, LazyCell}, rc::Rc, time::Duration, sync::{LazyLock, atomic::{AtomicI32, Ordering::SeqCst}}};\n\n")


class Generated:
    """What tools/generate_families.py needs."""

    def __init__(self, items):
        everything = [member for java in TYPES for member in MEMBERS[java]]
        generate_cases.check_usable(items, everything)
        self.files = {TEST: TABLE.test_class(), **{JAVA / f"{name}.java": text for name, text in classes(items).items()}}
        self.vectors = VECTORS
        self.rust_types = dict(TYPES)
        self.count = self.rules = len(everything)
        self.classes = len(TYPES)
        self.rows = native_rows()
        self.types = tuple((f"dev.rjc.rust.{java}", (f"{path.replace('core::', 'std::')}<{{0}}, _>", "<assigned before use>", "owned")) for java, path in TYPES.items())

    def rust_program(self):
        return TABLE.rust_programs()
