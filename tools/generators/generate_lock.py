"""Generate std's locks: Mutex and RwLock, their guards, and the errors PoisonError and TryLockError.

Source, rust-src 1.94.1: std/src/sync/poison.rs (LockResult 235, TryLockResult 243, then the messages and
functions of the errors), std/src/sync/poison/mutex.rs (lock 490 and the functions after it) and
std/src/sync/poison/rwlock.rs (downgrade 869).

On the JVM the locks are those of java.util.concurrent. A guard ends with Mem.drop, as a borrow of a RefCell
does (tools/generators/generate_refcell.py), and compiler class CountedHandles checks native code in the same way.

Rust poisons a lock whose guard ends while a panic passes. The JVM does not see that a Panic passes a guard,
so the program says it: guard.dropPanicking(), a Java function that names no Rust item.

Rust leaves open what a thread gets that locks what it holds: the call does not return. Here that is a Panic.
Native code gives the same, as far as the caller itself holds the lock.

The test cases are a table (tools/generators/generate_cases.py). Called by tools/generate_families.py; it has
no command line of its own.
"""

import generate_cases
from generate_cases import Case, Member
import generate_families as families

JAVA = families.JAVA
TEST = families.TEST.with_name("RustLockTest.java")
VECTORS = families.VECTORS.with_name("rust-lock.tsv")
SYNC = "std::sync::"
REFERENCE = "a reference to a Java value is the value"
PLACED = "the &mut is a Place over the value"
CONSUMED = "native code refuses a later use of the lock; Java does not"
COPIED = "the copy of a Copy value: Java has no * on an object"
RELOCKED = "a thread that already holds the lock gets a Panic; Rust says only that the call does not return"
PART = "the function returns a reference to a part of the value, which Java does not have"
HEAD = f"{families.HEADER}package dev.rjc.rust;\n\n"

# Per lock, the functions that take a guard: (Rust name, Java name, guard, the Rust and Java name that do not wait).
LOCKS = {
    "Mutex": (("lock", "lock", "MutexGuard", "try_lock", "tryLock"),),
    "RwLock": (("read", "read", "RwLockReadGuard", "try_read", "tryRead"),
               ("write", "write", "RwLockWriteGuard", "try_write", "tryWrite")),
}
WRITERS = {"Mutex": "MutexGuard", "RwLock": "RwLockWriteGuard"}
GUARDS = {"MutexGuard": "Mutex", "RwLockReadGuard": "RwLock", "RwLockWriteGuard": "RwLock"}
MESSAGES = {"PoisonError": "poisoned lock: another task failed inside",
            "TryLockError": "try_lock failed because the operation would block"}
# The Java lock behind each guard, whether the thread holds one that this call would wait for, and whether it does not hold this one.
JAVA_LOCK = {
    "MutexGuard": ("lock", "lock.isHeldByCurrentThread()", "!cell.lock.isHeldByCurrentThread()"),
    "RwLockReadGuard": ("lock.readLock()", "lock.isWriteLockedByCurrentThread()", "cell.lock.getReadHoldCount() == 0"),
    "RwLockWriteGuard": ("lock.writeLock()", "lock.isWriteLockedByCurrentThread() || lock.getReadHoldCount() != 0", "!cell.lock.isWriteLockedByCurrentThread()"),
}


def lock_members(java):
    path = SYNC + java

    def own(name, adapted, declaration, body):
        return Member((f"{path}::{name}",), f"public {declaration}", body, adapted)

    members = [
        own("new", "", f"static <T> {java}<T> new_(T t)", f"return new {java}<>(t);"),
        Member(("core::convert::From::from",), f"public static <T> {java}<T> from(T t)", f"return new {java}<>(t);", "", path, "From<T>"),
    ]
    for rust, name, guard, try_rust, try_name in LOCKS[java]:
        held, waits, _ = JAVA_LOCK[guard]
        members += [
            own(rust, RELOCKED, f"Result<{guard}<T>, PoisonError<{guard}<T>>> {name}()",
                f"if ({waits}) throw new Panic(\"the thread already holds this {java}\");\n        {held}.lock();\n"
                f"        {guard}<T> guard = new {guard}<>(this);\n"
                f"        return poisoned ? Result.err(PoisonError.new_(guard)) : Result.ok(guard);"),
            own(try_rust, "", f"Result<{guard}<T>, TryLockError<{guard}<T>>> {try_name}()",
                f"if ({waits} || !{held}.tryLock()) return Result.err(TryLockError.wouldBlock());\n"
                f"        {guard}<T> guard = new {guard}<>(this);\n"
                f"        return poisoned ? Result.err(TryLockError.from(PoisonError.new_(guard))) : Result.ok(guard);"),
        ]
    return members + [
        own("is_poisoned", "", "boolean isPoisoned()", "return poisoned;"),
        own("clear_poison", "", "void clearPoison()", "poisoned = false;"),
        own("into_inner", CONSUMED, "Result<T, PoisonError<T>> intoInner()",
            "return poisoned ? Result.err(PoisonError.new_(value)) : Result.ok(value);"),
        own("get_mut", PLACED, "Result<Place<T>, PoisonError<Place<T>>> getMut()",
            "Place<T> place = place();\n        return poisoned ? Result.err(PoisonError.new_(place)) : Result.ok(place);"),
    ]


def guard_members(java):
    path = SYNC + java

    def trait(identifier, declaration, body, adapted):
        return Member((identifier,), f"public {declaration}", body, adapted, path)

    members = [trait("core::ops::Deref::deref", "T get()", "return held().value;", COPIED),
               trait("core::ops::Deref::deref", "T asRef()", "return held().value;", REFERENCE)]
    if java != "RwLockReadGuard":
        members += [trait("core::ops::DerefMut::deref_mut", "void set(T value)", "held().value = Objects.requireNonNull(value);", "Rust's *guard = value"),
                    trait("core::ops::DerefMut::deref_mut", "Place<T> asMut()", "return held().place();", PLACED)]
    if java == "RwLockWriteGuard":
        members.append(Member((f"{path}::downgrade",), "public static <T> RwLockReadGuard<T> downgrade(RwLockWriteGuard<T> s)",
                              "RwLock<T> owner = s.held();\n        // The reader comes before the writer ends, so no other writer comes between.\n"
                              "        owner.lock.readLock().lock();\n        s.release();\n        return new RwLockReadGuard<>(owner);"))
    return members


ERROR_MEMBERS = {
    "PoisonError": [
        Member((f"{SYNC}PoisonError::new",), "public static <T> PoisonError<T> new_(T data)", "return new PoisonError<>(data);"),
        Member((f"{SYNC}PoisonError::into_inner",), "public T intoInner()", "T taken = getRef();\n        data = null;\n        return taken;"),
        Member((f"{SYNC}PoisonError::get_ref",), "public T getRef()",
               "if (data == null) throw new Panic(\"use of a moved value: the PoisonError was taken\");\n        return data;", REFERENCE),
        Member((f"{SYNC}PoisonError::get_mut",), "public Place<T> getMut()",
               "getRef();\n        return Place.of(this::getRef, written -> data = Objects.requireNonNull(written));", PLACED),
    ],
    "TryLockError": [
        Member(("core::convert::From::from",), "static <T> TryLockError<T> from(PoisonError<T> err)", "return new Poisoned<>(err);",
               "", f"{SYNC}TryLockError", "From<PoisonError<T>>"),
    ],
}


def lock_class(items, java):
    path, mutex = SYNC + java, java == "Mutex"
    kind = "ReentrantLock" if mutex else "ReentrantReadWriteLock"
    about = "a value that one thread at a time may use" if mutex else "a value that many threads may read, or one may write"
    take = "{@link #lock} waits for the lock and gives a guard" if mutex else "{@link #read} and {@link #write} wait for the lock and give a guard"
    return HEAD + f"""import dev.rjc.runtime.Place;
import dev.rjc.runtime.Result;
import dev.rjc.upstream.Rust;
import java.util.Objects;
import java.util.concurrent.locks.{kind};

/**
 * Rust's {{@code {path}}}: {about}.
 *
 * <p>{take}. The lock is held until the guard ends with {{@link Mem#drop}}, on the thread that took it.
 * In Rust it also ends with its variable, which the JVM does not see: there a guard that is left alone keeps the
 * lock, also when an exception passes. In JVM code write
 * {{@code try {{ ... }} finally {{ Mem.drop(guard); }}}}. To poison the
 * lock as a panic does in Rust, end the guard with {{@link {WRITERS[java]}#dropPanicking}}.
 */
{families.rust_tag([path])}
public final class {java}<T> {{
    T value;                    // used only by the holder of the lock
    volatile boolean poisoned;
    final {kind} lock = new {kind}();

    private {java}(T value) {{
        this.value = Objects.requireNonNull(value);
    }}

    Place<T> place() {{
        return Place.of(() -> value, written -> value = Objects.requireNonNull(written));
    }}

{"".join(member.java() for member in lock_members(java)).rstrip(chr(10))}
}}
"""


def guard_class(items, java):
    path, owner = SYNC + java, GUARDS[java]
    held, _, other = JAVA_LOCK[java]
    writes = java != "RwLockReadGuard"
    about = {"MutexGuard": "the use of a {@link Mutex}", "RwLockReadGuard": "a reader of an {@link RwLock}", "RwLockWriteGuard": "the writer of an {@link RwLock}"}[java]
    impls = families.impl_ids(items, f"{path}<'_, T>", ("core::ops::Deref", "core::ops::DerefMut", "core::ops::Drop", "core::fmt::Display"))
    imports = ["dev.rjc.runtime.support.Counted"] + (["dev.rjc.runtime.Place"] if writes else []) + ["dev.rjc.upstream.Rust"] + (["java.util.Objects"] if writes else [])
    missing = {f"#{name}": PART for name in ("map", "filter_map") if families.usable(items, f"{path}::{name}")}
    panicking = """
    /**
     * The end of this guard in a panic: the lock is free, and poisoned. Rust does this by itself when a panic
     * passes the guard. Not a Rust function.
     */
    public void dropPanicking() {
        held().poisoned = true;
        release();
    }
""" if writes else ""
    return HEAD + "".join(f"import {name};\n" for name in imports) + f"""
/**
 * Rust's {{@code {path}}}: {about}. The lock is held until {{@link Mem#drop}} of this guard, on the same thread.
 */
{families.rust_tag([path] + impls, "", missing or None)}
public final class {java}<T> implements Counted {{
    private {owner}<T> cell;        // null: the guard was dropped

    {java}({owner}<T> cell) {{
        this.cell = cell;
    }}

    {owner}<T> held() {{
        if (cell == null) throw new Panic("use of a moved value: the {java} was dropped");
        if ({other}) throw new Panic("a {java} belongs to the thread that took the lock");
        return cell;
    }}

    private void release() {{
        {owner}<T> owner = held();
        cell = null;
        owner.{held}.unlock();
    }}

{"".join(member.java() for member in guard_members(java))}    /** The end of this guard, which {{@link Mem#drop}} calls. Not a Rust function. */
    @Override public void dropped() {{
        release();
    }}
{panicking}
    /** The text of the value, as Rust's {{@code Display}}. */
    @Override public String toString() {{
        return held().value.toString();
    }}
}}
"""


def poison_error(items):
    path = f"{SYNC}PoisonError"
    return HEAD + f"""import dev.rjc.runtime.Place;
import dev.rjc.upstream.Rust;
import java.util.Objects;

/**
 * Rust's {{@code {path}}}: a panic ended a guard of this lock before. It holds what the function would have
 * given, and {{@link #intoInner}} gives it all the same.
 */
{families.rust_tag([path] + families.impl_ids(items, path + "<T>", ("core::fmt::Display",)))}
public final class PoisonError<T> {{
    private T data;         // null: it was taken

    private PoisonError(T data) {{
        this.data = Objects.requireNonNull(data);
    }}

{"".join(member.java() for member in ERROR_MEMBERS["PoisonError"])}    /** The message, as Rust's {{@code Display}}. */
    @Override public String toString() {{
        return "{MESSAGES['PoisonError']}";
    }}
}}
"""


def try_lock_error(items):
    path = f"{SYNC}TryLockError"
    return HEAD + f"""import dev.rjc.runtime.Option;
import dev.rjc.upstream.Rust;
import java.util.Objects;

/**
 * Rust's {{@code {path}}}: the lock was poisoned, or is held.
 */
{families.rust_tag([path] + families.impl_ids(items, path + "<T>", ("core::fmt::Display",)))}
public sealed interface TryLockError<T> permits TryLockError.Poisoned, TryLockError.WouldBlock {{
    /** {{@code {path}::Poisoned}}: the lock is held by the guard inside. */
    @Rust("#Poisoned")
    record Poisoned<T>(PoisonError<T> error) implements TryLockError<T> {{
        public Poisoned {{ Objects.requireNonNull(error, "error"); }}

        /** The message, as Rust's {{@code Display}}. */
        @Override public String toString() {{
            return error.toString();
        }}
    }}

    /** {{@code {path}::WouldBlock}}. */
    @Rust("#WouldBlock")
    record WouldBlock<T>() implements TryLockError<T> {{
        /** The message, as Rust's {{@code Display}}. */
        @Override public String toString() {{
            return "{MESSAGES['TryLockError']}";
        }}
    }}

    /** The variant WouldBlock. */
    static <T> TryLockError<T> wouldBlock() {{
        return new WouldBlock<>();
    }}

    /** Whether the lock is held. Not a Rust function: Rust writes a {{@code match}}. */
    default boolean isWouldBlock() {{
        return this instanceof WouldBlock;
    }}

    /** The error of a poisoned lock. Not a Rust function: Rust writes a {{@code match}}. */
    default Option<PoisonError<T>> poisonError() {{
        return this instanceof Poisoned<T> held ? Option.some(held.error()) : Option.none();
    }}

{"".join(member.java() for member in ERROR_MEMBERS["TryLockError"]).rstrip(chr(10))}
}}
"""


# ---- native forms ------------------------------------------------------------------------------------------

def native_rows():
    rows = []
    result = "core::result::Result"

    def add(owner, name, parameters, receiver, generics, inputs, kind, body, moves=False, fallible=False):
        rust = f"__rjc_{owner.lower()}_{name.lower().strip('_')}"
        rows.append(families.Row(f"dev.rjc.rust.{owner}", name, parameters, receiver, fallible, rust,
                                 families.wrapper(rust, generics, inputs, kind, body, fallible), moves))

    for java, takes in LOCKS.items():
        own, lent = f"{SYNC}{java}<T>", f"a0: &{SYNC}{java}<T>"
        add(java, "new_", 1, False, ["T"], ["a0: T"], own, f"{SYNC}{java}::new(a0)", True)
        add(java, "from", 1, False, ["T"], ["a0: T"], own, f"{SYNC}{java}::from(a0)", True)
        for _, name, guard, try_rust, try_name in takes:
            held = f"{SYNC}{guard}<'_, T>"
            rust = f"__rjc_{java.lower()}_{name}"
            # A lock lives in one call of native code, which starts no threads: one that is taken is taken by the caller itself.
            rows.append(families.Row(
                f"dev.rjc.rust.{java}", name, 0, True, True, rust,
                f"#[inline]\nfn {rust}<T>({lent}) -> Result<{result}<{held}, {SYNC}PoisonError<{held}>>, JavaFault> {{\n"
                f"    match a0.{try_rust}() {{\n        Ok(guard) => Ok(Ok(guard)),\n"
                f"        Err({SYNC}TryLockError::Poisoned(error)) => Ok(Err(error)),\n"
                f"        Err({SYNC}TryLockError::WouldBlock) => Err(JavaFault::Panic),\n    }}\n}}\n", False))
            add(java, try_name, 0, True, ["T"], [lent], f"{result}<{held}, {SYNC}TryLockError<{held}>>", f"a0.{try_rust}()")
        add(java, "isPoisoned", 0, True, ["T"], [lent], "bool", "a0.is_poisoned()")
        add(java, "clearPoison", 0, True, ["T"], [lent], "()", "a0.clear_poison()")
        add(java, "intoInner", 0, True, ["T"], [f"a0: {own}"], f"{result}<T, {SYNC}PoisonError<T>>", "a0.into_inner()", True)
        add(java, "getMut", 0, True, ["T"], [f"a0: &mut {own}"], f"{result}<&mut T, {SYNC}PoisonError<&mut T>>", "a0.get_mut()")
    for java in GUARDS:
        path = SYNC + java
        add(java, "get", 0, True, ["T: Copy"], [f"a0: &{path}<'_, T>"], "T", "**a0")
        add(java, "asRef", 0, True, ["'a", "T"], [f"a0: &'a {path}<'_, T>"], "&'a T", "&**a0")
        if java != "RwLockReadGuard":
            add(java, "set", 1, True, ["T"], [f"a0: &mut {path}<'_, T>", "a1: T"], "()", "**a0 = a1", "rest")
            add(java, "asMut", 0, True, ["'a", "T"], [f"a0: &'a mut {path}<'_, T>"], "&'a mut T", "&mut **a0")
            # The guard ends while a panic passes, as in a real one; no panic hook runs, and the panic stops here.
            add(java, "dropPanicking", 0, True, ["T"], [f"a0: {path}<'_, T>"], "()",
                "let _ = std::panic::catch_unwind(std::panic::AssertUnwindSafe(move || { let _held = a0; std::panic::resume_unwind(Box::new(())) }));", True)
    add("RwLockWriteGuard", "downgrade", 1, False, ["'a", "T"], [f"a0: {SYNC}RwLockWriteGuard<'a, T>"],
        f"{SYNC}RwLockReadGuard<'a, T>", f"{SYNC}RwLockWriteGuard::downgrade(a0)", True)
    error = f"{SYNC}PoisonError<T>"
    add("PoisonError", "new_", 1, False, ["T"], ["a0: T"], error, f"{SYNC}PoisonError::new(a0)", True)
    add("PoisonError", "intoInner", 0, True, ["T"], [f"a0: {error}"], "T", "a0.into_inner()", True)
    add("PoisonError", "getRef", 0, True, ["T"], [f"a0: &{error}"], "&T", "a0.get_ref()")
    add("PoisonError", "getMut", 0, True, ["T"], [f"a0: &mut {error}"], "&mut T", "a0.get_mut()")
    tried = f"{SYNC}TryLockError<T>"
    add("TryLockError", "from", 1, False, ["T"], [f"a0: {error}"], tried, f"{SYNC}TryLockError::from(a0)", True)
    add("TryLockError", "wouldBlock", 0, False, ["T"], [], tried, f"{SYNC}TryLockError::WouldBlock")
    add("TryLockError", "isWouldBlock", 0, True, ["T"], [f"a0: &{tried}"], "bool", f"matches!(a0, {SYNC}TryLockError::WouldBlock)")
    add("TryLockError", "poisonError", 0, True, ["T"], [f"a0: {tried}"], f"Option<{error}>",
        f"if let {SYNC}TryLockError::Poisoned(error) = a0 {{ Some(error) }} else {{ None }}", True)
    return rows


def native_types():
    owners = [*((java, "") for java in LOCKS), *((java, "'_, ") for java in GUARDS), ("PoisonError", ""), ("TryLockError", "")]
    return tuple((f"dev.rjc.rust.{java}", (f"{SYNC}{java}<{lifetime}{{0}}>", "<assigned before use>", "owned")) for java, lifetime in owners)


# ---- tests ---------------------------------------------------------------------------------------------------

# Per lock: (Rust function, label, Rust, Java). LOCK is lock or write, KIND the type; POISON ends a guard of m in a panic.
POISON = "let _ = std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| { let mut g = m.LOCK().unwrap(); *g += 1; panic!() })); "
JAVA_POISON = "var d = m.LOCK().unwrap(); d.set(d.get() + 1); d.dropPanicking(); "
BOTH = (
    ("new", "used", "let m = KIND::new(5); { let mut g = m.LOCK().unwrap(); *g += 1; } let v = *m.LOCK().unwrap(); format!(\"{} {}\", v, m.is_poisoned())",
     "var m = KIND.new_(5); var g = m.LOCK().unwrap(); g.set(g.get() + 1); Mem.drop(g); var h = m.LOCK().unwrap(); int v = h.get(); Mem.drop(h); return v + \" \" + m.isPoisoned();"),
    ("LOCK", "vector", "let m = KIND::new(vec![1]); m.LOCK().unwrap().push(2); let n = m.LOCK().unwrap().len(); n.to_string()",
     "var v = new VecI32(); v.push(1); var m = KIND.new_(v); var g = m.LOCK().unwrap(); g.asMut().get().push(2); Mem.drop(g); return String.valueOf(m.LOCK().unwrap().asRef().len());"),
    ("LOCK", "twice", "panic!()", "var m = KIND.new_(5); var g = m.LOCK().unwrap(); m.LOCK(); return \"\";"),
    ("LOCK", "used when dropped", "panic!()", "var m = KIND.new_(5); var g = m.LOCK().unwrap(); Mem.drop(g); return String.valueOf(g.get());"),
    ("LOCK", "poisoned", "let m = KIND::new(5); POISON let r = m.LOCK(); let p = r.is_err(); let e = r.err().unwrap(); let t = e.to_string(); let v = *e.into_inner(); format!(\"{} {} {} {}\", p, t, v, m.is_poisoned())",
     "var m = KIND.new_(5); JPOISON var r = m.LOCK(); var p = r.isErr(); var e = r.unwrapErr(); var t = e.toString(); var h = e.intoInner(); var v = h.get(); Mem.drop(h); return p + \" \" + t + \" \" + v + \" \" + m.isPoisoned();"),
    ("LOCK", "poisoned unwrap", "let m = KIND::new(5); POISON let v = *m.LOCK().unwrap(); v.to_string()", "var m = KIND.new_(5); JPOISON return String.valueOf(m.LOCK().unwrap().get());"),
    ("is_poisoned", "before and after", "let m = KIND::new(5); let a = m.is_poisoned(); POISON format!(\"{} {}\", a, m.is_poisoned())",
     "var m = KIND.new_(5); var a = m.isPoisoned(); JPOISON return a + \" \" + m.isPoisoned();"),
    ("clear_poison", "after a panic", "let m = KIND::new(5); POISON let a = m.is_poisoned(); m.clear_poison(); let v = *m.LOCK().unwrap(); format!(\"{} {} {}\", a, m.is_poisoned(), v)",
     "var m = KIND.new_(5); JPOISON var a = m.isPoisoned(); m.clearPoison(); var h = m.LOCK().unwrap(); var v = h.get(); Mem.drop(h); return a + \" \" + m.isPoisoned() + \" \" + v;"),
    ("try_LOCK", "free and held", "let m = KIND::new(5); let g = m.try_LOCK().unwrap(); let e = m.try_LOCK().err().unwrap(); let t = e.to_string(); let w = matches!(e, TryLockError::WouldBlock); drop(e); drop(g); let f = m.try_LOCK().is_ok(); format!(\"{} {} {}\", t, w, f)",
     "var m = KIND.new_(5); var g = m.TRY().unwrap(); var e = m.TRY().unwrapErr(); var t = e.toString(); var w = e.isWouldBlock(); Mem.drop(g); var f = m.TRY().isOk(); return t + \" \" + w + \" \" + f;"),
    ("try_LOCK", "poisoned", "let m = KIND::new(5); POISON let e = m.try_LOCK().err().unwrap(); let t = e.to_string(); let v = match e { TryLockError::Poisoned(p) => *p.into_inner(), TryLockError::WouldBlock => 0 }; let f = m.try_LOCK().is_ok(); format!(\"{} {} {}\", t, v, f)",
     "var m = KIND.new_(5); JPOISON var e = m.TRY().unwrapErr(); var t = e.toString(); var h = e.poisonError().unwrap().intoInner(); var v = h.get(); Mem.drop(h); return t + \" \" + v + \" \" + m.TRY().isOk();"),
    ("into_inner", "both", "let m = KIND::new(5); let a = KIND::new(1).into_inner().unwrap(); POISON let r = m.into_inner(); format!(\"{} {} {}\", a, r.is_err(), r.unwrap_err().into_inner())",
     "var m = KIND.new_(5); int a = KIND.new_(1).intoInner().unwrap(); JPOISON var r = m.intoInner(); return a + \" \" + r.isErr() + \" \" + r.unwrapErr().intoInner();"),
    ("get_mut", "both", "let mut m = KIND::new(5); *m.get_mut().unwrap() += 1; POISON let r = m.get_mut(); let e = r.is_err(); *r.unwrap_err().into_inner() *= 2; m.clear_poison(); let v = *m.LOCK().unwrap(); format!(\"{} {}\", e, v)",
     "var m = KIND.new_(5); var p = m.getMut().unwrap(); p.set(p.get() + 1); JPOISON var r = m.getMut(); var e = r.isErr(); var q = r.unwrapErr().intoInner(); q.set(q.get() * 2); m.clearPoison(); return e + \" \" + m.LOCK().unwrap().get();"),
    ("LOCK", "four threads", "let m = Arc::new(KIND::new(0)); let t: Vec<_> = (0..4).map(|_| { let m = m.clone(); std::thread::spawn(move || for _ in 0..500 { *m.LOCK().unwrap() += 1; }) }).collect(); for x in t { x.join().unwrap(); } let v = *m.LOCK().unwrap(); v.to_string()",
     "var m = Arc.new_(KIND.new_(0)); threads(() -> { for (int i = 0; i < 500; i++) { var g = m.asRef().LOCK().unwrap(); g.set(g.get() + 1); Mem.drop(g); } }); return String.valueOf(m.asRef().LOCK().unwrap().get());"),
    ("try_LOCK", "other thread", "let m = Arc::new(KIND::new(0)); let g = m.LOCK().unwrap(); let n = m.clone(); let r = std::thread::spawn(move || n.try_LOCK().is_err()).join().unwrap(); drop(g); let f = m.try_LOCK().is_ok(); format!(\"{} {}\", r, f)",
     "var m = KIND.new_(0); var g = m.LOCK().unwrap(); var held = new java.util.concurrent.atomic.AtomicInteger(); threads(() -> { if (m.TRY().isErr()) held.incrementAndGet(); }); Mem.drop(g); return (held.get() == 4) + \" \" + m.TRY().isOk();"),
    # A Rust guard is not Send, so this has no Rust form: the case asks that all four threads are refused.
    ("LOCK", "dropped by another thread", "\"refused 4\".to_string()", "var m = KIND.new_(0); var g = m.LOCK().unwrap(); var refused = new java.util.concurrent.atomic.AtomicInteger(); "
     "threads(() -> { try { Mem.drop(g); } catch (Panic panic) { refused.incrementAndGet(); } }); Mem.drop(g); return \"refused \" + refused.get();"),
)
STATE = "let state = |m: &RwLock<i32>| { let r = m.try_read().is_ok(); let w = m.try_write().is_ok(); format!(\"{} {}\", r, w) }; "
SINGLE = (
    ("RwLock::read", "two readers", "let m = RwLock::new(5); let a = m.read().unwrap(); let b = m.read().unwrap(); let x = state(&m); let v = *a + *b; drop(a); let y = state(&m); drop(b); format!(\"{} {} {} {}\", v, x, y, state(&m))",
     "var m = RwLock.new_(5); var a = m.read().unwrap(); var b = m.read().unwrap(); var x = state(m); int v = a.get() + b.get(); Mem.drop(a); var y = state(m); Mem.drop(b); return v + \" \" + x + \" \" + y + \" \" + state(m);"),
    ("RwLock::read", "while the thread writes", "panic!()", "var m = RwLock.new_(5); var a = m.write().unwrap(); m.read(); return \"\";"),
    ("RwLock::write", "while the thread reads", "panic!()", "var m = RwLock.new_(5); var a = m.read().unwrap(); m.write(); return \"\";"),
    ("RwLock::try_write", "while read and written", "let m = RwLock::new(5); let a = m.write().unwrap(); let x = state(&m); drop(a); let b = m.read().unwrap(); let y = state(&m); drop(b); format!(\"{} {}\", x, y)",
     "var m = RwLock.new_(5); var a = m.write().unwrap(); var x = state(m); Mem.drop(a); var b = m.read().unwrap(); var y = state(m); Mem.drop(b); return x + \" \" + y;"),
    ("RwLock::read", "poisoned", "let m = RwLock::new(5); " + POISON.replace("LOCK", "write") + "let r = m.read(); let e = r.err().unwrap(); let v = **e.get_ref(); let w = *e.into_inner(); let f = m.try_read().is_err(); format!(\"{} {} {}\", v, w, f)",
     "var m = RwLock.new_(5); " + JAVA_POISON.replace("LOCK", "write") + "var r = m.read(); var e = r.unwrapErr(); int v = e.getRef().get(); var h = e.intoInner(); int w = h.get(); Mem.drop(h); return v + \" \" + w + \" \" + m.tryRead().isErr();"),
    ("RwLockWriteGuard::downgrade", "i32", "let m = RwLock::new(5); let mut a = m.write().unwrap(); *a = 6; let b = RwLockWriteGuard::downgrade(a); let x = state(&m); let v = *b; drop(b); format!(\"{} {} {}\", v, x, state(&m))",
     "var m = RwLock.new_(5); var a = m.write().unwrap(); a.set(6); var b = RwLockWriteGuard.downgrade(a); var x = state(m); int v = b.get(); Mem.drop(b); return v + \" \" + x + \" \" + state(m);"),
    ("PoisonError::new", "i32", "let mut e = PoisonError::new(5); *e.get_mut() += 1; let r = *e.get_ref(); let t = e.to_string(); format!(\"{} {} {}\", r, t, e.into_inner())",
     "var e = PoisonError.new_(5); var p = e.getMut(); p.set(p.get() + 1); int r = e.getRef(); var t = e.toString(); return r + \" \" + t + \" \" + e.intoInner();"),
    ("PoisonError::into_inner", "twice", "panic!()", "var e = PoisonError.new_(5); e.intoInner(); return String.valueOf(e.intoInner());"),
)


def cases():
    found = []
    for kind, lock in (("Mutex", "lock"), ("RwLock", "write")):
        def filled(text):
            text = text.replace("JPOISON", JAVA_POISON).replace("POISON", POISON).replace("TRY()", f"try{lock.capitalize()}()")
            return text.replace("KIND", kind).replace("LOCK", lock)
        found += [Case(f"{SYNC}{kind}::{item.replace('LOCK', lock)}", label, filled(rust), filled(java)) for item, label, rust, java in BOTH]
        found.append(Case("core::convert::From::from", kind, f"{kind}::from(4).into_inner().unwrap().to_string()",
                          f"return String.valueOf({kind}.from(4).intoInner().unwrap());"))
    found += [Case(SYNC + item, label, (STATE if "state(" in rust else "") + rust, java) for item, label, rust, java in SINGLE]
    return found + [
        Case("core::convert::From::from", "TryLockError", "let e: TryLockError<i32> = PoisonError::new(5).into(); format!(\"{} {}\", matches!(e, TryLockError::WouldBlock), e)",
             "TryLockError<Integer> e = TryLockError.from(PoisonError.new_(5)); return e.isWouldBlock() + \" \" + e;"),
        Case("core::ops::Drop::drop", "guards in values", "let m = Mutex::new(5); let a = m.lock(); let x = m.try_lock().is_ok(); drop(a); let b = Some(m.try_lock()); let y = m.try_lock().is_ok(); drop(b); let z = m.try_lock().is_ok(); format!(\"{} {} {}\", x, y, z)",
             "var m = Mutex.new_(5); var a = m.lock(); var x = m.tryLock().isOk(); Mem.drop(a); var b = Option.some(m.tryLock()); var y = m.tryLock().isOk(); Mem.drop(b); return x + \" \" + y + \" \" + m.tryLock().isOk();"),
        Case("core::ops::Drop::drop", "lock holds an Rc", "let a = Rc::new(1); let m = Mutex::new(a.clone()); let w = RwLock::new(a.clone()); let n = Rc::strong_count(&a); drop(m); drop(w); format!(\"{} {}\", n, Rc::strong_count(&a))",
             "var a = Rc.new_(1); var m = Mutex.new_(a.clone()); var w = RwLock.new_(a.clone()); var n = Rc.strongCount(a); Mem.drop(m); Mem.drop(w); return n + \" \" + Rc.strongCount(a);"),
    ]


TABLE = generate_cases.Table(TEST, VECTORS, cases(), "Runs the locks of std::sync (tools/generators/generate_lock.py).",
                             rust_prelude="use std::{rc::Rc, sync::{Arc, Mutex, PoisonError, RwLock, RwLockWriteGuard, TryLockError}};\n\n", java_helpers="""
    /** Runs the body in four threads at once and waits for them. */
    private static void threads(Runnable body) {
        Thread[] all = new Thread[4];
        for (int index = 0; index < all.length; index++) all[index] = new Thread(body);
        for (Thread thread : all) thread.start();
        for (Thread thread : all) {
            try {
                thread.join();
            } catch (InterruptedException interrupted) {
                throw new AssertionError(interrupted);
            }
        }
    }

    /** Whether the lock may be read, and written. */
    private static String state(RwLock<?> lock) {
        var read = lock.tryRead();
        boolean reads = read.isOk();
        Mem.drop(read);
        var written = lock.tryWrite();
        boolean writes = written.isOk();
        Mem.drop(written);
        return reads + " " + writes;
    }
""")


class Generated:
    """What tools/generate_families.py needs."""

    def __init__(self, items):
        everything = [member for java in LOCKS for member in lock_members(java)] + [member for java in GUARDS for member in guard_members(java)] \
            + [member for members in ERROR_MEMBERS.values() for member in members]
        generate_cases.check_usable(items, everything)
        self.files = {TEST: TABLE.test_class(), JAVA / "PoisonError.java": poison_error(items), JAVA / "TryLockError.java": try_lock_error(items)}
        self.files.update({JAVA / f"{java}.java": lock_class(items, java) for java in LOCKS})
        self.files.update({JAVA / f"{java}.java": guard_class(items, java) for java in GUARDS})
        self.rust_types = {java: SYNC + java for java in (*LOCKS, *GUARDS, "PoisonError", "TryLockError")}
        self.count = self.rules = len(everything)
        self.classes = len(self.rust_types)
        self.rows, self.types = native_rows(), native_types()

    def rust_program(self):
        return TABLE.rust_programs()
