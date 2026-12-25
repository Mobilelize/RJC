"""Generate the reference-counted pointers of alloc: Rc and its Weak, Arc and its Weak.

Source, rust-src 1.94.1: alloc/src/rc.rs (new_cyclic 479, try_unwrap 1047, downgrade 1753, weak_count
1777, get_mut 1917, ptr_eq 2006, make_mut 2065, unwrap_or_clone 2136, Weak::upgrade 3517 and the
counts after it) and the same functions of alloc/src/sync.rs.

Both families come from one template. Several Java threads may hold an Arc, so its two counts are one atomic
long, changed in one step as Rust's atomics are (ARC, ARC_WEAK); Rc has two plain counts. Rust has two types named Weak: here RcWeak and ArcWeak.

A count goes down when a handle is dropped. Rust does that at the end of the handle's scope, which a
JVM object does not see, so on the JVM only Mem.drop and the functions that take the handle count.
Native code must give the same result: compiler class CountedHandles refuses a handle that Rust would
drop by itself where a count could show it.

The test cases are a table (tools/generators/generate_cases.py). Called by tools/generate_families.py; it has
no command line of its own.
"""

import generate_cases
from generate_cases import Case, Member
import generate_families as families

JAVA = families.JAVA
TEST = families.TEST.with_name("RustRcTest.java")
VECTORS = families.VECTORS.with_name("rust-rc.tsv")

REFERENCE = "a reference to a Java value is the value"
CLONED = "T: Clone is the clone of a library value; a class of the program has none"
PLACED = "the &mut is a Place over the value"
BORROWED = "the &Weak is a handle that ends with the function: keep a clone"
TYPES = {"Rc": "alloc::rc::Rc", "Arc": "alloc::sync::Arc"}


# The bodies of Arc over Inner, an AtomicLong: the strong handles in the low 32 bits, the Weaks in the high ones.
ARC = {
    "new_cyclic": "Inner<T> inner = new Inner<>(null, 0);\n        ArcWeak<T> given = new ArcWeak<>(inner);\n"
                  "        inner.value = Objects.requireNonNull(data_fn.apply(given));\n        given.inner = null;\n"
                  "        inner.more(Inner.STRONG);        // Only now may another thread upgrade a Weak.\n        return new Arc<T>(inner);",
    "downgrade": "self.held().more(Inner.WEAK);\n        return new ArcWeak<>(self.inner);",
    "strong_count": "return Inner.strong(self.held().get());",
    "weak_count": "return Inner.weak(self.held().get());",
    "get_mut": "Inner<T> inner = self.held();\n        return inner.get() == Inner.STRONG ? Option.some(inner.place()) : Option.none();",
    "make_mut": "Inner<T> inner = self.held();\n        while (true) {\n            long counts = inner.get();\n"
                "            if (counts == Inner.STRONG) return inner.place();\n            if (Inner.strong(counts) != 1) {\n"
                "                self.inner = new Inner<>(Counted.cloned(inner.value), 1);\n                inner.less();\n                return self.inner.place();\n            }\n"
                "            // Only Weaks beside this handle: they lose the value, which moves to a new allocation.\n"
                "            if (inner.compareAndSet(counts, counts - Inner.STRONG)) {\n                self.inner = new Inner<>(inner.value, 1);\n"
                "                inner.value = null;\n                return self.inner.place();\n            }\n        }",
    "try_unwrap": "Inner<T> inner = self.held();\n        while (true) {\n            long counts = inner.get();\n"
                  "            if (Inner.strong(counts) != 1) return Result.err(self);\n            if (inner.compareAndSet(counts, counts - Inner.STRONG)) {\n"
                  "                T value = inner.value;\n                inner.value = null;\n                self.inner = null;\n                return Result.ok(value);\n            }\n        }",
    # Not by way of try_unwrap: of several threads that end the last handles so, one gets the value, as Rust promises.
    "into_inner": "Inner<T> inner = self.held();\n        self.inner = null;\n        if (Inner.strong(inner.getAndAdd(-Inner.STRONG)) != 1) return Option.none();\n"
                  "        T value = inner.value;\n        inner.value = null;\n        return Option.some(value);",
    "clone": "held().more(Inner.STRONG);\n        return new Arc<T>(inner);",
}
ARC_WEAK = {
    "upgrade": "while (true) {\n            long counts = inner.get();\n            if (Inner.strong(counts) == 0) return Option.none();\n"
               "            if (Inner.strong(counts) >= Inner.MOST) throw Inner.tooMany();\n"
               "            if (inner.compareAndSet(counts, counts + Inner.STRONG)) return Option.some(new Arc<T>(inner));\n        }",
    "strong_count": "return Inner.strong(inner.get());",
    "weak_count": "long counts = inner.get();\n        return Inner.strong(counts) == 0 ? 0 : Inner.weak(counts);",
    "clone": "inner.more(Inner.WEAK);\n        return new ArcWeak<>(inner);",
}
ARC_WEAK = {name: body.replace("Inner.", "Arc.Inner.") for name, body in ARC_WEAK.items()}
RC_INNER = """    static final class Inner<T> {
        T value;            // null: the value is gone, or not made yet
        long strong;
        long weak;
        final boolean dangling;     // of Weak::new, which has no value

        Inner(T value, long strong) {
            this(value, strong, false);
        }

        Inner(T value, long strong, boolean dangling) {
            this.value = value;
            this.strong = strong;
            this.dangling = dangling;
        }
"""
ARC_INNER = """    @SuppressWarnings("serial")     // An AtomicLong is Serializable; this object is never seen outside this package.
    static final class Inner<T> extends AtomicLong {
        static final long STRONG = 1, WEAK = 1L << 32, MOST = Integer.MAX_VALUE;

        T value;            // null: the value is gone, or not made yet
        final boolean dangling;     // of Weak::new, which has no value

        Inner(T value, long strong) {
            this(value, strong, false);
        }

        Inner(T value, long strong, boolean dangling) {
            super(strong);
            this.value = value;
            this.dangling = dangling;
        }

        static long strong(long counts) {
            return counts & 0xFFFFFFFFL;
        }

        static long weak(long counts) {
            return counts >>> 32;
        }

        static Panic tooMany() {
            return new Panic("too many handles of one Arc");
        }

        /** One handle more of the kind {@code one}. Rust ends the process at its limit, far below the size of the count. */
        void more(long one) {
            long counts = getAndAdd(one);
            if ((one == STRONG ? strong(counts) : weak(counts)) >= MOST) {
                getAndAdd(-one);
                throw tooMany();
            }
        }

        /** One strong handle less; the last one ends the value. */
        void less() {
            if (strong(getAndAdd(-STRONG)) != 1) return;
            T last = value;
            value = null;
            Counted.drop(last);
        }
"""


def strong_members(java):
    path, weak = TYPES[java], f"{java}Weak"
    own = f"{java}<T>"

    def static(name, adapted, declaration, body):
        if java == "Arc":
            body = ARC.get(name, body)
        # `self` is the handle of these functions: `this` is a word of Java.
        return Member((f"{path}::{name}",), f"public static <T> {declaration}", body, adapted)

    def trait(identifier, declaration, body, adapted=""):
        return Member((identifier,), f"public {declaration}", body, adapted, path)

    return [
        Member((f"{path}::new",), f"public {java}(T {'value' if java == 'Rc' else 'data'})", f"this(new Inner<T>(Objects.requireNonNull({'value' if java == 'Rc' else 'data'}), 1));"),
        static("new_cyclic", BORROWED, f"{own} newCyclic(Function<{weak}<T>, T> data_fn)",
               f"Inner<T> inner = new Inner<>(null, 0);\n        {weak}<T> given = new {weak}<>(inner);\n"
               f"        inner.value = Objects.requireNonNull(data_fn.apply(given));\n        given.inner = null;\n"
               f"        inner.strong = 1;\n        return new {java}<T>(inner);"),
        static("pin", "every Java value is Unpin, so a pinned handle is the handle (tools/generators/generate_pin.py)", f"Pin<{own}> pin(T value)",
               f"return new Pin<>(new {java}<>(value));"),
        static("new_uninit", "", f"{java}<MaybeUninit<T>> newUninit()", f"return new {java}<>(MaybeUninit.uninit());"),
        static("new_zeroed", "MaybeUninit.zeroed: Java has no zero of an arbitrary type (tools/generators/generate_uninit.py)", f"{java}<MaybeUninit<T>> newZeroed()",
               f"return new {java}<>(MaybeUninit.zeroed());"),
        static("downgrade", "", f"{weak}<T> downgrade({own} self)", (f"self.held().weak++;\n        return new {weak}<>(self.inner);")),
        static("strong_count", "", f"long strongCount({own} self)", ("return self.held().strong;")),
        static("weak_count", "", f"long weakCount({own} self)", ("return self.held().weak;")),
        static("ptr_eq", "", f"boolean ptrEq({own} self, {own} other)", "return self.held() == other.held();"),
        static("get_mut", PLACED, f"Option<Place<T>> getMut({own} self)",
               ("Inner<T> inner = self.held();\n        return inner.strong == 1 && inner.weak == 0 ? Option.some(inner.place()) : Option.none();")),
        static("make_mut", f"{PLACED}; {CLONED}", f"Place<T> makeMut({own} self)",
               ("Inner<T> inner = self.held();\n"
                    "        if (inner.strong != 1) {\n            self.inner = new Inner<>(Counted.cloned(inner.value), 1);\n            inner.strong--;\n"
                    "        } else if (inner.weak != 0) {\n            // The Weaks lose the value, which moves to a new allocation.\n"
                    "            self.inner = new Inner<>(inner.value, 1);\n            inner.strong = 0;\n            inner.value = null;\n        }\n"
                    "        return self.inner.place();")),
        static("try_unwrap", "", f"Result<T, {own}> tryUnwrap({own} self)",
               ("Inner<T> inner = self.held();\n        if (inner.strong != 1) return Result.err(self);\n"
                    "        T value = inner.value;\n        inner.strong = 0;\n        inner.value = null;\n        self.inner = null;\n        return Result.ok(value);")),
        static("into_inner", "", f"Option<T> intoInner({own} self)",
               f"Result<T, {own}> result = tryUnwrap(self);\n        if (result.isOk()) return Option.some(result.unwrap());\n        self.dropped();\n        return Option.none();"),
        static("unwrap_or_clone", CLONED, f"T unwrapOrClone({own} self)",
               f"Result<T, {own}> result = tryUnwrap(self);\n        if (result.isOk()) return result.unwrap();\n"
               "        T value = Counted.cloned(self.inner.value);\n        self.dropped();\n        return value;"),
        trait("core::clone::Clone::clone", f"{own} clone()", f"held().strong++;\n        return new {java}<T>(inner);" if java == "Rc" else ARC["clone"]),
        trait("core::ops::Deref::deref", "T get()", "return held().value;",
              "the copy of a Copy value: Java has no * on an object"),
        trait("core::convert::AsRef::as_ref", "T asRef()", "return held().value;", REFERENCE),
        trait("core::cmp::PartialEq::eq", f"boolean eq({own} other)", "return RustItems.equal(get(), other.get());"),
        trait("core::cmp::Ord::cmp", f"Ordering cmp({own} other)",
              "int order = RustItems.partialCompare(get(), other.get());\n        return order < 0 ? Ordering.Less : order > 0 ? Ordering.Greater : Ordering.Equal;"),
    ]


def weak_members(java):
    path, weak = TYPES[java].rsplit("::", 1)[0] + "::Weak", f"{java}Weak"

    def alive(name, body):
        """A body over `inner`, after the check that the handle was not dropped."""
        return "if (inner == null) throw moved();\n        " + (body if java == "Rc" else ARC_WEAK[name])

    return [
        Member((f"{path}::new",), f"public {weak}()", f"this(new {java}.Inner<>(null, 0, true));"),
        Member((f"{path}::upgrade",), f"public Option<{java}<T>> upgrade()",
               alive("upgrade", f"if (inner.strong == 0) return Option.none();\n        inner.strong++;\n        return Option.some(new {java}<T>(inner));")),
        Member((f"{path}::strong_count",), "public long strongCount()", alive("strong_count", "return inner.strong;")),
        # The Weaks of a value that is gone are not counted.
        Member((f"{path}::weak_count",), "public long weakCount()", alive("weak_count", "return inner.strong == 0 ? 0 : inner.weak;")),
        Member((f"{path}::ptr_eq",), f"public boolean ptrEq({weak}<T> other)",
               "if (inner == null || other.inner == null) throw moved();\n        return inner == other.inner || inner.dangling && other.inner.dangling;"),
        Member(("core::clone::Clone::clone",), f"public {weak}<T> clone()", alive("clone", f"inner.weak++;\n        return new {weak}<>(inner);"), "", path),
    ]


HEAD = f"{families.HEADER}package dev.rjc.rust;\n\n"


def strong_class(items, java):
    path, weak = TYPES[java], f"{java}Weak"
    body = "".join(member.java() for member in strong_members(java))
    impls = families.impl_ids(items, f"{path}<T, A>", ("core::clone::Clone", "core::cmp::PartialEq", "core::cmp::Eq", "core::cmp::PartialOrd", "core::cmp::Ord",
                                                   "core::ops::Deref", "core::convert::AsRef<T>", "core::ops::Drop"))
    any_thread = "As in Rust it is for one thread." if java == "Rc" else "Several threads may hold handles of one value; a handle itself belongs to one."
    dropped = ("held();\n        if (--inner.strong == 0) {\n            Counted.drop(inner.value);\n            inner.value = null;\n        }\n        inner = null;" if java == "Rc"
               else "Inner<T> ended = held();\n        inner = null;\n        ended.less();")
    missing = {f"{path}::downcast": "needs dyn Any, a type known only at run time"}
    return HEAD + f"""import dev.rjc.runtime.support.Counted;
import dev.rjc.runtime.Option;
import dev.rjc.runtime.Place;
import dev.rjc.runtime.Result;
import dev.rjc.runtime.support.RustItems;
import dev.rjc.upstream.Rust;
import java.util.Objects;
{"" if java == "Rc" else "import java.util.concurrent.atomic.AtomicLong;" + chr(10)}import java.util.function.Function;

/**
 * Rust's {{@code {path}}}: a handle of a value that several handles share; the value ends with the last of
 * them. {any_thread}
 *
 * <p>{{@link #clone}} makes another handle of the same value. A handle ends with {{@link Mem#drop}} or with a
 * function that takes it ({{@link #tryUnwrap}}, {{@link #intoInner}}, {{@link #unwrapOrClone}}). In Rust it
 * also ends with its variable, which the JVM does not see: there a handle that is left alone still counts.
 * Native code refuses a program in which that would change a result.
 */
{families.rust_tag([path] + impls, "", missing)}
public final class {java}<T> implements Counted {{
    /** The value with its counts, as Rust's {{@code {java}Inner}}: the Weaks without the one that all handles share. */
{RC_INNER if java == "Rc" else ARC_INNER}
        Place<T> place() {{
            return Place.of(() -> value, written -> value = Objects.requireNonNull(written));
        }}
    }}

    private Inner<T> inner;         // null: the handle was dropped or taken

    {java}(Inner<T> inner) {{
        this.inner = inner;
    }}

    private Inner<T> held() {{
        if (inner == null) throw new Panic("use of a moved value: the {java} was dropped or taken");
        return inner;
    }}

{body}    /** The end of this handle, which {{@link Mem#drop}} calls. Not a Rust function. */
    @Override public void dropped() {{
        {dropped}
    }}

    @Override public boolean equals(Object other) {{
        return other instanceof {java} && RustItems.equal(get(), (({java}<?>) other).get());
    }}

    @Override public int hashCode() {{
        return get().hashCode();
    }}

    /** The text of the value. */
    @Override public String toString() {{
        return get().toString();
    }}
}}
"""


def weak_class(items, java):
    path, weak = TYPES[java].rsplit("::", 1)[0] + "::Weak", f"{java}Weak"
    body = "".join(member.java() for member in weak_members(java))
    impls = [name for name in (f"impl core::clone::Clone for {path}<T, A>", f"impl core::ops::Drop for {path}<T, A>") if name in items]
    end = "inner.weak--;" if java == "Rc" else "inner.getAndAdd(-Arc.Inner.WEAK);"
    return HEAD + f"""import dev.rjc.runtime.support.Counted;
import dev.rjc.runtime.Option;
import dev.rjc.upstream.Rust;

/**
 * Rust's {{@code {path}}}: a handle that does not keep the value of an {{@link {java}}}. {{@link #upgrade}}
 * gives an {{@link {java}}} while the value is there. The handle ends with {{@link Mem#drop}}, as an {{@link {java}}} does.
 */
{families.rust_tag([path] + impls)}
public final class {weak}<T> implements Counted {{
    {java}.Inner<T> inner;           // null: the handle was dropped

    {weak}({java}.Inner<T> inner) {{
        this.inner = inner;
    }}

    private static Panic moved() {{
        return new Panic("use of a moved value: the {weak} was dropped");
    }}

{body}    /** The end of this handle, which {{@link Mem#drop}} calls. Not a Rust function. */
    @Override public void dropped() {{
        if (inner == null) throw moved();
        {end}
        inner = null;
    }}

    /** As Rust's {{@code Debug}} prints it. */
    @Override public String toString() {{
        return "(Weak)";
    }}
}}
"""


# ---- native forms ------------------------------------------------------------------------------------------

def native_rows():
    rows = []
    for java, module in (("Rc", "rc"), ("Arc", "sync")):
        strong, weak = f"std::{module}::{java}<T>", f"std::{module}::Weak<T>"
        plain, lent = f"std::{module}::{java}", f"a0: &{strong}"

        def add(owner, name, parameters, receiver, generics, inputs, result, body, moves=False, fallible=False):
            rust = f"__rjc_{owner.lower()}_{name.lower().strip('_<>')}"
            rows.append(families.Row(f"dev.rjc.rust.{owner}", name, parameters, receiver, fallible, rust,
                                     families.wrapper(rust, generics, inputs, result, body, fallible), moves))

        add(java, "<init>", 1, False, ["T"], ["a0: T"], strong, f"{plain}::new(a0)", True, True)
        # The function gets a handle of its own, because a Java lambda takes its parameter by value.
        add(java, "newCyclic", 1, False, ["T", f"F: FnOnce({weak}) -> T"], ["a0: F"], strong, f"{plain}::new_cyclic(|given| a0(given.clone()))", True, True)
        add(java, "downgrade", 1, False, ["T"], [lent], weak, f"{plain}::downgrade(a0)")
        add(java, "strongCount", 1, False, ["T"], [lent], "i64", f"{plain}::strong_count(a0) as i64")
        add(java, "weakCount", 1, False, ["T"], [lent], "i64", f"{plain}::weak_count(a0) as i64")
        add(java, "ptrEq", 2, False, ["T"], [lent, f"a1: &{strong}"], "bool", f"{plain}::ptr_eq(a0, a1)")
        add(java, "getMut", 1, False, ["T"], [f"a0: &mut {strong}"], "Option<&mut T>", f"{plain}::get_mut(a0)")
        add(java, "makeMut", 1, False, ["T: Clone"], [f"a0: &mut {strong}"], "&mut T", f"{plain}::make_mut(a0)", False, True)
        add(java, "tryUnwrap", 1, False, ["T"], [f"a0: {strong}"], f"core::result::Result<T, {strong}>", f"{plain}::try_unwrap(a0)", True)
        add(java, "intoInner", 1, False, ["T"], [f"a0: {strong}"], "Option<T>", f"{plain}::into_inner(a0)", True)
        add(java, "unwrapOrClone", 1, False, ["T: Clone"], [f"a0: {strong}"], "T", f"{plain}::unwrap_or_clone(a0)", True, True)
        add(java, "clone", 0, True, ["T"], [lent], strong, f"{plain}::clone(a0)")
        add(java, "get", 0, True, ["T: Copy"], [lent], "T", "**a0")
        add(java, "asRef", 0, True, ["T"], [lent], "&T", "&**a0")
        add(java, "eq", 1, True, ["T: PartialEq"], [lent, f"a1: &{strong}"], "bool", "a0 == a1", False, True)
        add(java, "cmp", 1, True, ["T: Ord"], [lent, f"a1: &{strong}"], "core::cmp::Ordering", "a0.cmp(a1)", False, True)
        lent = f"a0: &{weak}"
        owner = f"{java}Weak"
        add(owner, "<init>", 0, False, ["T"], [], weak, f"std::{module}::Weak::new()")
        add(owner, "upgrade", 0, True, ["T"], [lent], f"Option<{strong}>", "a0.upgrade()")
        add(owner, "strongCount", 0, True, ["T"], [lent], "i64", "a0.strong_count() as i64")
        add(owner, "weakCount", 0, True, ["T"], [lent], "i64", "a0.weak_count() as i64")
        add(owner, "ptrEq", 1, True, ["T"], [lent, f"a1: &{weak}"], "bool", "a0.ptr_eq(a1)")
        add(owner, "clone", 0, True, ["T"], [lent], weak, "a0.clone()")
    return rows


def native_types():
    return tuple((f"dev.rjc.rust.{name}", (f"{rust}<{{0}}>", "<assigned before use>", "owned"))
                 for name, rust in (("Rc", "std::rc::Rc"), ("RcWeak", "std::rc::Weak"), ("Arc", "std::sync::Arc"), ("ArcWeak", "std::sync::Weak")))


# ---- tests ---------------------------------------------------------------------------------------------------

def cases():
    """One script per function; RC, WEAK and their Java names are replaced for each family."""
    script = [
        ("{S}::new", "i32", "let a = RC::new(5); format!(\"{} {} {}\", *a, RC::strong_count(&a), RC::weak_count(&a))",
         "var a = new RC<>(5); return a.get() + \" \" + RC.strongCount(a) + \" \" + RC.weakCount(a);"),
        ("core::clone::Clone::clone", "S counts", "let a = RC::new(5); let b = a.clone(); let c = b.clone(); let n = RC::strong_count(&a); drop(b); format!(\"{} {} {}\", n, RC::strong_count(&c), *a)",
         "var a = new RC<>(5); var b = a.clone(); var c = b.clone(); var n = RC.strongCount(a); Mem.drop(b); return n + \" \" + RC.strongCount(c) + \" \" + a.get();"),
        ("core::clone::Clone::clone", "S shares a cell", "let a = RC::new(Cell::new(1)); let b = a.clone(); b.set(7); format!(\"{}\", a.get())",
         "var a = new RC<>(new Cell<>(1)); var b = a.clone(); b.asRef().set(7); return String.valueOf(a.asRef().get());"),
        ("core::clone::Clone::clone", "W counts", "let a = RC::new(5); let w = RC::downgrade(&a); let v = w.clone(); let n = RC::weak_count(&a); drop(w); let m = v.weak_count(); drop(a); format!(\"{} {} {} {}\", n, m, v.weak_count(), v.strong_count())",
         "var a = new RC<>(5); var w = RC.downgrade(a); var v = w.clone(); var n = RC.weakCount(a); Mem.drop(w); var m = v.weakCount(); Mem.drop(a); return n + \" \" + m + \" \" + v.weakCount() + \" \" + v.strongCount();"),
        ("{S}::new_cyclic", "value", "let mut n = 9; let mut s = 9; let mut none = false; let a = RC::new_cyclic(|w: &WEAK<i32>| { n = w.strong_count(); s = w.weak_count(); none = w.upgrade().is_none(); 4 }); "
         "format!(\"{} {} {} {} {} {}\", n, s, none, RC::weak_count(&a), RC::strong_count(&a), *a)",
         "long[] n = {9, 9}; boolean[] none = {false}; RC<Integer> a = RC.newCyclic(w -> { n[0] = w.strongCount(); n[1] = w.weakCount(); none[0] = w.upgrade().isNone(); return 4; }); "
         "return n[0] + \" \" + n[1] + \" \" + none[0] + \" \" + RC.weakCount(a) + \" \" + RC.strongCount(a) + \" \" + a.get();"),
        ("{S}::new_cyclic", "kept weak", "let keep: OnceCell<WEAK<i32>> = OnceCell::new(); let a = RC::new_cyclic(|w| { keep.set(w.clone()).ok(); 4 }); let w = keep.into_inner().unwrap(); "
         "let up = w.upgrade().unwrap(); format!(\"{} {} {}\", RC::weak_count(&a), RC::strong_count(&up), RC::ptr_eq(&a, &up))",
         "OnceCell<WEAK<Integer>> keep = new OnceCell<>(); RC<Integer> a = RC.newCyclic(w -> { keep.set(w.clone()); return 4; }); var w = keep.intoInner().unwrap(); "
         "var up = w.upgrade().unwrap(); return RC.weakCount(a) + \" \" + RC.strongCount(up) + \" \" + RC.ptrEq(a, up);"),
        ("{S}::ptr_eq", "handles", "let a = RC::new(5); let b = RC::new(5); let c = a.clone(); format!(\"{} {} {}\", RC::ptr_eq(&a, &b), RC::ptr_eq(&a, &c), a == b)",
         "var a = new RC<>(5); var b = new RC<>(5); var c = a.clone(); return RC.ptrEq(a, b) + \" \" + RC.ptrEq(a, c) + \" \" + a.eq(b);"),
        ("{S}::get_mut", "unique", "let mut a = RC::new(5); *RC::get_mut(&mut a).unwrap() += 1; let w = RC::downgrade(&a); let x = RC::get_mut(&mut a).is_some(); drop(w); let y = RC::get_mut(&mut a).is_some(); let b = a.clone(); let z = RC::get_mut(&mut a).is_some(); format!(\"{} {} {} {}\", a, x, y, z)",
         "var a = new RC<>(5); var p = RC.getMut(a).unwrap(); p.set(p.get() + 1); var w = RC.downgrade(a); var x = RC.getMut(a).isSome(); Mem.drop(w); var y = RC.getMut(a).isSome(); var b = a.clone(); var z = RC.getMut(a).isSome(); return a.get() + \" \" + x + \" \" + y + \" \" + z;"),
        ("{S}::make_mut", "unique", "let mut a = RC::new(5); *RC::make_mut(&mut a) = 6; format!(\"{} {}\", a, RC::strong_count(&a))",
         "var a = new RC<>(5); RC.makeMut(a).set(6); return a.get() + \" \" + RC.strongCount(a);"),
        ("{S}::make_mut", "shared", "let mut a = RC::new(5); let b = a.clone(); let w = RC::downgrade(&b); *RC::make_mut(&mut a) = 6; format!(\"{} {} {} {} {} {}\", a, b, RC::strong_count(&a), RC::strong_count(&b), RC::weak_count(&a), w.strong_count())",
         "var a = new RC<>(5); var b = a.clone(); var w = RC.downgrade(b); RC.makeMut(a).set(6); return a.get() + \" \" + b.get() + \" \" + RC.strongCount(a) + \" \" + RC.strongCount(b) + \" \" + RC.weakCount(a) + \" \" + w.strongCount();"),
        ("{S}::make_mut", "weak only", "let mut a = RC::new(5); let w = RC::downgrade(&a); *RC::make_mut(&mut a) = 6; format!(\"{} {} {} {}\", a, RC::weak_count(&a), w.upgrade().is_none(), w.weak_count())",
         "var a = new RC<>(5); var w = RC.downgrade(a); RC.makeMut(a).set(6); return a.get() + \" \" + RC.weakCount(a) + \" \" + w.upgrade().isNone() + \" \" + w.weakCount();"),
        ("{S}::make_mut", "vector", "let mut a = RC::new(vec![1, 2]); let b = a.clone(); RC::make_mut(&mut a).push(3); format!(\"{} {}\", a.len(), b.len())",
         "var v = new VecI32(); v.push(1); v.push(2); var a = new RC<>(v); var b = a.clone(); RC.makeMut(a).get().push(3); return a.asRef().len() + \" \" + b.asRef().len();"),
        ("{S}::make_mut", "handles inside", "let x = RC::new(1); let mut a = RC::new(Some(x.clone())); let b = a.clone(); RC::make_mut(&mut a); let n = RC::strong_count(&x); drop(b); format!(\"{} {}\", n, RC::strong_count(&x))",
         "var x = new RC<>(1); var a = new RC<>(Option.some(x.clone())); var b = a.clone(); RC.makeMut(a); var n = RC.strongCount(x); Mem.drop(b); return n + \" \" + RC.strongCount(x);"),
        ("{S}::try_unwrap", "both", "let a = RC::new(5); let b = a.clone(); let w = RC::downgrade(&a); let r = RC::try_unwrap(a); let e = r.is_err(); drop(r); let o = RC::try_unwrap(b); format!(\"{} {:?} {} {}\", e, o, w.strong_count(), w.upgrade().is_none())",
         "var a = new RC<>(5); var b = a.clone(); var w = RC.downgrade(a); var r = RC.tryUnwrap(a); var e = r.isErr(); Mem.drop(r); var o = RC.tryUnwrap(b); return e + \" \" + d(o) + \" \" + w.strongCount() + \" \" + w.upgrade().isNone();"),
        ("{S}::into_inner", "both", "let a = RC::new(5); let b = a.clone(); let x = RC::into_inner(a); let n = RC::strong_count(&b); format!(\"{:?} {} {:?}\", x, n, RC::into_inner(b))",
         "var a = new RC<>(5); var b = a.clone(); var x = RC.intoInner(a); var n = RC.strongCount(b); return d(x) + \" \" + n + \" \" + d(RC.intoInner(b));"),
        ("{S}::unwrap_or_clone", "both", "let a = RC::new(5); let b = a.clone(); let x = RC::unwrap_or_clone(a); let n = RC::strong_count(&b); format!(\"{} {} {}\", x, n, RC::unwrap_or_clone(b))",
         "var a = new RC<>(5); var b = a.clone(); var x = RC.unwrapOrClone(a); var n = RC.strongCount(b); return x + \" \" + n + \" \" + RC.unwrapOrClone(b);"),
        ("{S}::unwrap_or_clone", "cell", "let a = RC::new(Cell::new(5)); let b = a.clone(); let x = RC::unwrap_or_clone(a); x.set(6); format!(\"{} {}\", x.get(), b.get())",
         "var a = new RC<>(new Cell<>(5)); var b = a.clone(); var x = RC.unwrapOrClone(a); x.set(6); return x.get() + \" \" + b.asRef().get();"),
        ("{S}::downgrade", "upgrade", "let a = RC::new(5); let w = RC::downgrade(&a); let b = w.upgrade().unwrap(); let n = RC::strong_count(&a); drop(a); let v = *b; drop(b); format!(\"{} {} {} {}\", n, v, w.upgrade().is_none(), w.weak_count())",
         "var a = new RC<>(5); var w = RC.downgrade(a); var b = w.upgrade().unwrap(); var n = RC.strongCount(a); Mem.drop(a); int v = b.get(); Mem.drop(b); return n + \" \" + v + \" \" + w.upgrade().isNone() + \" \" + w.weakCount();"),
        ("{W}::new", "empty", "let w = WEAK::<i32>::new(); let v = WEAK::new(); let a = RC::new(1); let u = RC::downgrade(&a); let c = w.clone(); format!(\"{} {} {} {} {} {}\", w.upgrade().is_none(), w.strong_count(), w.weak_count(), w.ptr_eq(&v), w.ptr_eq(&u), c.weak_count())",
         "WEAK<Integer> w = new WEAK<>(), v = new WEAK<>(); var a = new RC<>(1); var u = RC.downgrade(a); var c = w.clone(); return w.upgrade().isNone() + \" \" + w.strongCount() + \" \" + w.weakCount() + \" \" + w.ptrEq(v) + \" \" + w.ptrEq(u) + \" \" + c.weakCount();"),
        ("{W}::ptr_eq", "values", "let a = RC::new(1); let b = RC::new(1); let (v, w, u) = (RC::downgrade(&a), RC::downgrade(&a), RC::downgrade(&b)); drop(a); format!(\"{} {}\", v.ptr_eq(&w), v.ptr_eq(&u))",
         "var a = new RC<>(1); var b = new RC<>(1); var v = RC.downgrade(a); var w = RC.downgrade(a); var u = RC.downgrade(b); Mem.drop(a); return v.ptrEq(w) + \" \" + v.ptrEq(u);"),
        ("core::ops::Drop::drop", "S inside another", "let a = RC::new(1); let b = RC::new(a.clone()); let c = b.clone(); drop(b); let n = RC::strong_count(&a); drop(c); format!(\"{} {}\", n, RC::strong_count(&a))",
         "var a = new RC<>(1); var b = new RC<>(a.clone()); var c = b.clone(); Mem.drop(b); var n = RC.strongCount(a); Mem.drop(c); return n + \" \" + RC.strongCount(a);"),
        ("core::ops::Drop::drop", "S in values", "let a = RC::new(1); let t = (Some(a.clone()), Cell::new(RC::downgrade(&a))); let r: Result<RC<i32>, i32> = Ok(a.clone()); let n = (RC::strong_count(&a), RC::weak_count(&a)); drop(t); drop(r); format!(\"{} {} {} {}\", n.0, n.1, RC::strong_count(&a), RC::weak_count(&a))",
         "var a = new RC<>(1); var t = new Tuple2<>(Option.some(a.clone()), new Cell<>(RC.downgrade(a))); Result<RC<Integer>, Integer> r = Result.ok(a.clone()); var n = RC.strongCount(a) + \" \" + RC.weakCount(a); Mem.drop(t); Mem.drop(r); return n + \" \" + RC.strongCount(a) + \" \" + RC.weakCount(a);"),
    ]
    found = []
    for java, module in (("Rc", "rc"), ("Arc", "sync")):
        names = {"{S}": TYPES[java], "{W}": f"alloc::{module}::Weak"}
        for item, label, rust, code in script:
            for mark, name in names.items():
                item = item.replace(mark, name)
            rust = rust.replace("WEAK", f"std::{module}::Weak").replace("RC", java)
            found.append(Case(item, f"{java} {label}", rust, code.replace("WEAK", f"{java}Weak").replace("RC", java)))
        for left, right in ((1, 2), (2, 1), (3, 3)):
            rust = f"let a = {java}::new({left}); let b = {java}::new({right}); format!(\"{{:?}} {{}}\", a.cmp(&b), a == b)"
            found.append(Case("core::cmp::Ord::cmp", f"{java} {left} {right}", rust, f"var a = new {java}<>({left}); var b = new {java}<>({right}); return a.cmp(b) + \" \" + a.eq(b);"))
        found.append(Case("core::cmp::PartialEq::eq", f"{java} NaN", f"let a = {java}::new(f64::NAN); let b = a.clone(); let c = {java}::new(Cell::new(1)); let e = {java}::new(Cell::new(1)); format!(\"{{}} {{}}\", a == b, c == e)",
                          f"var a = new {java}<>(Double.NaN); var b = a.clone(); var c = new {java}<>(new Cell<>(1)); var e = new {java}<>(new Cell<>(1)); return a.eq(b) + \" \" + c.eq(e);"))
        # Rust refuses these programs; the JVM class panics.
        for label, code in (("dropped", "Mem.drop(a); return String.valueOf(a.get());"), ("dropped twice", "Mem.drop(a); Mem.drop(a); return \"\";"),
                            ("taken", f"{java}.tryUnwrap(a); return String.valueOf({java}.strongCount(a));")):
            found.append(Case("core::ops::Drop::drop", f"{java} used when {label}", "panic!()", f"var a = new {java}<>(1); {code}"))
    return found


TABLE = generate_cases.Table(TEST, VECTORS, cases(), "Runs the reference-counted pointers of alloc (tools/generators/generate_rc.py).",
                             rust_prelude="use std::{cell::{Cell, OnceCell}, rc::Rc, sync::Arc};\n\n")


class Generated:
    """What tools/generate_families.py needs."""

    def __init__(self, items):
        everything = [member for java in TYPES for member in strong_members(java) + weak_members(java)]
        generate_cases.check_usable(items, everything)
        self.files = {TEST: TABLE.test_class()}
        self.rust_types = {}
        for java, path in TYPES.items():
            self.files[JAVA / f"{java}.java"] = strong_class(items, java)
            self.files[JAVA / f"{java}Weak.java"] = weak_class(items, java)
            self.rust_types[java] = path
            self.rust_types[f"{java}Weak"] = path.rsplit("::", 1)[0] + "::Weak"
        self.count = self.rules = len(everything)
        self.classes = len(self.rust_types)
        self.rows, self.types = native_rows(), native_types()

    def rust_program(self):
        return TABLE.rust_programs()
