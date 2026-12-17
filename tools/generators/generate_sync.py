"""Generate what std::sync has for threads that wait for each other: Once, OnceLock, Condvar and Barrier.

Source, rust-src 1.94.1: std/src/sync/once.rs and sys/sync/once/futex.rs (the states), once_lock.rs, poison/condvar.rs
and barrier.rs.

Java names: std::sync::Once is SyncOnce, because core::iter::Once has the name Once. Every Java object has the final
methods wait() and notifyAll(), so Rust's wait is wait_ and its notify_all is notifyAll_.

Only OnceLock has native forms. A lock lives in one call of native code, which starts no threads, so there nobody can end
a wait; and a closure without a result, as Once takes, has no native form yet.

A wait is not ended by Thread.interrupt, which Rust does not have: the thread keeps its interrupt for later.

The test cases are a table (tools/generators/generate_cases.py). Called by tools/generate_families.py; it has
no command line of its own.
"""

import generate_cases
from generate_cases import Case, Member
import generate_families as families
from generate_lock import CONSUMED, HEAD, PLACED, REFERENCE, SYNC

JAVA = families.JAVA
TEST = families.TEST.with_name("RustSyncTest.java")
VECTORS = families.VECTORS.with_name("rust-sync.tsv")
ONCE, STATE, LOCK, CONDVAR, TIMEOUT, BARRIER, LEADER = (
    SYNC + name for name in ("Once", "OnceState", "OnceLock", "Condvar", "WaitTimeoutResult", "Barrier", "BarrierWaitResult"))
TYPES = {"SyncOnce": ONCE, "OnceState": STATE, "OnceLock": LOCK, "Condvar": CONDVAR, "WaitTimeoutResult": TIMEOUT,
         "Barrier": BARRIER, "BarrierWaitResult": LEADER}
CLONED = "T: Clone is the clone of a library value; a class of the program has none"
WAITED = "Java's Object has the final methods wait and notifyAll"
OWN = "a function that starts itself again, or waits for itself, is a Panic; Rust leaves open whether that call panics or never returns"


def function(path, name, declaration, body, adapted=""):
    return Member((f"{path}::{name}",), f"public {declaration}", body, adapted)


GUARD, GUARDED = "MutexGuard<T>", "Tuple2<MutexGuard<T>, WaitTimeoutResult>"
MEMBERS = {
    "SyncOnce": [
        function(ONCE, "new", "static SyncOnce new_()", "return new SyncOnce();"),
        function(ONCE, "call_once", "void callOnce(Runnable f)", "call(false, state -> f.run());", OWN),
        function(ONCE, "call_once_force", "void callOnceForce(Consumer<OnceState> f)", "call(true, f);", OWN),
        function(ONCE, "is_completed", "boolean isCompleted()", "return state == COMPLETE;"),
        function(ONCE, "wait", "void wait_()", "await(false);", WAITED),
        function(ONCE, "wait_force", "void waitForce()", "await(true);"),
    ],
    "OnceState": [function(STATE, "is_poisoned", "boolean isPoisoned()", "return poisoned;")],
    "OnceLock": [
        function(LOCK, "new", "static <T> OnceLock<T> new_()", "return new OnceLock<>();"),
        Member(("core::convert::From::from",), "public static <T> OnceLock<T> from(T value)",
               "OnceLock<T> made = new OnceLock<>();\n        made.set(value);\n        return made;", "", LOCK, "From<T>"),
        function(LOCK, "get", "Option<T> get()", "return once.isCompleted() ? Option.some(value) : Option.none();", REFERENCE),
        function(LOCK, "get_mut", "Option<Place<T>> getMut()",
                 "return get().isNone() ? Option.none() : Option.some(Place.<T>of(() -> value, written -> value = Objects.requireNonNull(written)));", PLACED),
        function(LOCK, "wait", "T wait_()", "once.waitForce();\n        return value;", WAITED),
        function(LOCK, "set", "Result<Tuple0, T> set(T value)",
                 "Objects.requireNonNull(value);\n        boolean[] written = {false};\n"
                 "        getOrInit(() -> {\n            written[0] = true;\n            return value;\n        });\n"
                 "        return written[0] ? Result.ok(Tuple0.UNIT) : Result.err(value);"),
        function(LOCK, "get_or_init", "T getOrInit(Supplier<T> f)",
                 "once.callOnceForce(state -> value = Objects.requireNonNull(f.get()));\n        return value;", REFERENCE),
        function(LOCK, "into_inner", "Option<T> intoInner()", "return take();", CONSUMED),
        function(LOCK, "take", "Option<T> take()", "Option<T> old = get();\n        once = SyncOnce.new_();\n        value = null;\n        return old;"),
        Member(("core::clone::Clone::clone",), "public OnceLock<T> clone()",
               "OnceLock<T> made = new OnceLock<>();\n        if (once.isCompleted()) made.set(Counted.cloned(value));\n        return made;", CLONED, LOCK),
        Member(("core::cmp::PartialEq::eq",), "public boolean eq(OnceLock<T> other)", "return RustItems.equal(get(), other.get());", "", LOCK),
    ],
    "Condvar": [
        function(CONDVAR, "new", "static Condvar new_()", "return new Condvar();"),
        function(CONDVAR, "wait", f"<T> Result<{GUARD}, PoisonError<{GUARD}>> wait_({GUARD} guard)",
                 "sleep(guard, -1);\n        return guard.held().isPoisoned() ? Result.err(PoisonError.new_(guard)) : Result.ok(guard);", WAITED),
        function(CONDVAR, "wait_while", f"<T> Result<{GUARD}, PoisonError<{GUARD}>> waitWhile({GUARD} guard, Predicate<Place<T>> condition)",
                 f"while (holds(guard, condition)) {{\n            Result<{GUARD}, PoisonError<{GUARD}>> woken = wait_(guard);\n"
                 "            if (woken.isErr()) return woken;\n        }\n        return Result.ok(guard);", PLACED),
        function(CONDVAR, "wait_timeout", f"<T> Result<{GUARDED}, PoisonError<{GUARDED}>> waitTimeout({GUARD} guard, Duration dur)",
                 "return timed(guard, sleep(guard, nanos(dur)));"),
        function(CONDVAR, "wait_timeout_while",
                 f"<T> Result<{GUARDED}, PoisonError<{GUARDED}>> waitTimeoutWhile({GUARD} guard, Duration dur, Predicate<Place<T>> condition)",
                 "long start = System.nanoTime(), all = nanos(dur);\n        while (holds(guard, condition)) {\n"
                 "            long left = all - (System.nanoTime() - start);\n"
                 "            if (left < 0) return Result.ok(new Tuple2<>(guard, new WaitTimeoutResult(true)));\n"
                 "            boolean notice = sleep(guard, left);\n"
                 "            if (guard.held().isPoisoned()) return timed(guard, notice);\n        }\n"
                 "        return Result.ok(new Tuple2<>(guard, new WaitTimeoutResult(false)));", PLACED),
        function(CONDVAR, "notify_one", "void notifyOne()", "Semaphore first = sleepers.poll();\n        if (first != null) first.release();"),
        function(CONDVAR, "notify_all", "void notifyAll_()",
                 "for (int count = sleepers.size(); count > 0; count--) notifyOne();", WAITED),
    ],
    "WaitTimeoutResult": [
        function(TIMEOUT, "timed_out", "boolean timedOut()", "return timedOut;"),
        Member(("core::cmp::PartialEq::eq",), "public boolean eq(WaitTimeoutResult other)", "return timedOut == other.timedOut;", "", TIMEOUT),
    ],
    "Barrier": [
        function(BARRIER, "new", "static Barrier new_(long n)", "return new Barrier(n);"),
        function(BARRIER, "wait", "BarrierWaitResult wait_()", """lock.lock();
        try {
            count++;
            if (Long.compareUnsigned(count, threads) >= 0) {
                count = 0;
                generation++;
                opened.signalAll();
                return new BarrierWaitResult(true);
            }
            for (long mine = generation; mine == generation; ) opened.awaitUninterruptibly();
            return new BarrierWaitResult(false);
        } finally {
            lock.unlock();
        }""", WAITED),
    ],
    "BarrierWaitResult": [function(LEADER, "is_leader", "boolean isLeader()", "return leader;")],
}


def body(name):
    return "".join(member.java() for member in MEMBERS[name]).rstrip("\n")


def classes(items):
    def tag(name, *traits, missing=None):
        path = TYPES[name]
        return families.rust_tag([path] + families.impl_ids(items, path + ("<T>" if name == "OnceLock" else ""), traits), "", missing)

    return {
        "SyncOnce": HEAD + f"""import dev.rjc.upstream.Rust;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Consumer;

/**
 * Rust's {{@code {ONCE}}}: a function that runs once, however many threads ask for it. The others wait until it has
 * run. If it ends with an exception the Once is poisoned: {{@link #callOnce}} is a Panic from then on, and
 * {{@link #callOnceForce}} tries again. Its name is not Once because Rust's {{@code core::iter::Once}} has that one here.
 */
{tag("SyncOnce")}
public final class SyncOnce {{
    private static final int INCOMPLETE = 0, POISONED = 1, RUNNING = 2, COMPLETE = 3;

    private final ReentrantLock lock = new ReentrantLock();
    private final Condition ended = lock.newCondition();
    private volatile int state = INCOMPLETE;    // written with the lock held
    private Thread runner;                      // the thread whose function runs

    private SyncOnce() {{}}

    private void call(boolean force, Consumer<OnceState> f) {{
        if (state == COMPLETE) return;
        boolean poisoned;
        lock.lock();
        try {{
            while (state == RUNNING) sleep();
            if (state == COMPLETE) return;
            poisoned = state == POISONED;
            if (poisoned && !force) throw poisoned();
            state = RUNNING;
            runner = Thread.currentThread();
        }} finally {{
            lock.unlock();
        }}
        int end = POISONED;
        try {{
            f.accept(new OnceState(poisoned));
            end = COMPLETE;
        }} finally {{
            lock.lock();
            state = end;
            runner = null;
            ended.signalAll();
            lock.unlock();
        }}
    }}

    private void await(boolean force) {{
        if (state == COMPLETE) return;
        lock.lock();
        try {{
            while (state != COMPLETE) {{
                if (state == POISONED && !force) throw poisoned();
                sleep();
            }}
        }} finally {{
            lock.unlock();
        }}
    }}

    private void sleep() {{
        if (runner == Thread.currentThread()) throw new Panic("the function of this Once waits for itself");
        ended.awaitUninterruptibly();
    }}

    private static Panic poisoned() {{
        return new Panic("Once instance has previously been poisoned");
    }}

{body("SyncOnce")}
}}
""",
        "OnceState": HEAD + f"""import dev.rjc.upstream.Rust;

/** Rust's {{@code {STATE}}}: what {{@link SyncOnce#callOnceForce}} tells its function. */
{tag("OnceState")}
public final class OnceState {{
    private final boolean poisoned;

    OnceState(boolean poisoned) {{
        this.poisoned = poisoned;
    }}

{body("OnceState")}
}}
""",
        "OnceLock": HEAD + f"""import dev.rjc.runtime.Option;
import dev.rjc.runtime.Place;
import dev.rjc.runtime.Result;
import dev.rjc.runtime.support.Counted;
import dev.rjc.runtime.support.RustItems;
import dev.rjc.upstream.Rust;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * Rust's {{@code {LOCK}}}: a place that is written once, which many threads may share. If several threads call
 * {{@link #getOrInit}} at once, one function runs and the others wait for its value. In native code {{@link #get}} and
 * {{@link #getOrInit}} need a Copy type.
 */
{tag("OnceLock", "core::clone::Clone", "core::cmp::PartialEq", "core::cmp::Eq")}
public final class OnceLock<T> {{
    private SyncOnce once = SyncOnce.new_();
    private T value;        // read after the once has completed, which orders it after the write

    private OnceLock() {{}}

{body("OnceLock")}
}}
""",
        "Condvar": HEAD + f"""import dev.rjc.runtime.Place;
import dev.rjc.runtime.Result;
import dev.rjc.upstream.Rust;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;

/**
 * Rust's {{@code {CONDVAR}}}: a thread that holds a {{@link Mutex}} sleeps here until another thread says that
 * something changed. The lock is free while it sleeps, and held again when the wait returns, with the guard that
 * was given. As in Rust a wait may return without a notice, so ask again, or use {{@link #waitWhile}}.
 *
 * <p>If a condition ends with an exception, the guard ends in a panic, as in Rust: the lock is free and poisoned.
 */
{tag("Condvar")}
public final class Condvar {{
    // One per thread that sleeps. A java.util.concurrent Condition would need the lock to give a notice; Rust does not.
    private final ConcurrentLinkedQueue<Semaphore> sleepers = new ConcurrentLinkedQueue<>();

    private Condvar() {{}}

    /** Frees the lock, sleeps, and takes the lock again. Nanoseconds below zero are no limit. Whether a notice came. */
    private boolean sleep(MutexGuard<?> guard, long nanos) {{
        Mutex<?> mutex = guard.held();
        Semaphore notice = new Semaphore(0);
        sleepers.add(notice);       // before the lock is free, so that no notice is missed
        mutex.lock.unlock();
        try {{
            if (nanos >= 0) return acquired(notice, nanos) || !sleepers.remove(notice);
            notice.acquireUninterruptibly();
            return true;
        }} finally {{
            mutex.lock.lock();
        }}
    }}

    private static boolean acquired(Semaphore notice, long nanos) {{
        boolean interrupted = false;
        long start = System.nanoTime();
        try {{
            while (true) {{
                try {{
                    return notice.tryAcquire(nanos - (System.nanoTime() - start), TimeUnit.NANOSECONDS);
                }} catch (InterruptedException later) {{
                    interrupted = true;
                }}
            }}
        }} finally {{
            if (interrupted) Thread.currentThread().interrupt();
        }}
    }}

    private static <T> boolean holds(MutexGuard<T> guard, Predicate<Place<T>> condition) {{
        Place<T> value = guard.asMut();
        boolean ended = false;
        try {{
            boolean answer = condition.test(value);
            ended = true;
            return answer;
        }} finally {{
            if (!ended) guard.dropPanicking();
        }}
    }}

    private static <T> Result<{GUARDED}, PoisonError<{GUARDED}>> timed(MutexGuard<T> guard, boolean notice) {{
        {GUARDED} answer = new Tuple2<>(guard, new WaitTimeoutResult(!notice));
        return guard.held().isPoisoned() ? Result.err(PoisonError.new_(answer)) : Result.ok(answer);
    }}

    /** The nanoseconds of a duration, at most the 292 years that a long holds. */
    private static long nanos(Duration dur) {{
        long seconds = dur.asSecs();
        return Long.compareUnsigned(seconds, 9_000_000_000L) > 0 ? Long.MAX_VALUE : seconds * 1_000_000_000L + dur.subsecNanos();
    }}

{body("Condvar")}
}}
""",
        "WaitTimeoutResult": HEAD + f"""import dev.rjc.upstream.Rust;

/** Rust's {{@code {TIMEOUT}}}: whether a wait of a {{@link Condvar}} ended because its time was over. */
{tag("WaitTimeoutResult", "core::clone::Clone", "core::marker::Copy", "core::cmp::PartialEq", "core::cmp::Eq")}
public final class WaitTimeoutResult {{
    private final boolean timedOut;

    WaitTimeoutResult(boolean timedOut) {{
        this.timedOut = timedOut;
    }}

{body("WaitTimeoutResult")}

    @Override public boolean equals(Object other) {{
        return other instanceof WaitTimeoutResult && eq((WaitTimeoutResult) other);
    }}

    @Override public int hashCode() {{
        return Boolean.hashCode(timedOut);
    }}
}}
""",
        "Barrier": HEAD + f"""import dev.rjc.upstream.Rust;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Rust's {{@code {BARRIER}}}: threads wait here until n of them have come, and then go on together. It can be used
 * again. n is a usize: it is compared as unsigned.
 */
{tag("Barrier")}
public final class Barrier {{
    private final ReentrantLock lock = new ReentrantLock();
    private final Condition opened = lock.newCondition();
    private final long threads;
    private long count, generation;     // used with the lock held

    private Barrier(long threads) {{
        this.threads = threads;
    }}

{body("Barrier")}
}}
""",
        "BarrierWaitResult": HEAD + f"""import dev.rjc.upstream.Rust;

/** Rust's {{@code {LEADER}}}: one of the threads that a {{@link Barrier}} lets go is the leader. */
{tag("BarrierWaitResult")}
public final class BarrierWaitResult {{
    private final boolean leader;

    BarrierWaitResult(boolean leader) {{
        this.leader = leader;
    }}

{body("BarrierWaitResult")}
}}
""",
    }


# ---- native forms ------------------------------------------------------------------------------------------

def native_rows():
    rows, lent = [], f"a0: &{LOCK}<T>"

    def add(name, parameters, receiver, generics, inputs, result, code, moves=False, fallible=False):
        rust = f"__rjc_oncelock_{name.lower().strip('_')}"
        rows.append(families.Row("dev.rjc.rust.OnceLock", name, parameters, receiver, fallible, rust,
                                 families.wrapper(rust, generics, inputs, result, code, fallible), moves))

    add("new_", 0, False, ["T"], [], f"{LOCK}<T>", f"{LOCK}::new()")
    add("from", 1, False, ["T"], ["a0: T"], f"{LOCK}<T>", f"{LOCK}::from(a0)", True)
    add("get", 0, True, ["T: Copy"], [lent], "Option<T>", "a0.get().copied()")
    add("getMut", 0, True, ["T"], [f"a0: &mut {LOCK}<T>"], "Option<&mut T>", "a0.get_mut()")
    add("set", 1, True, ["T"], [lent, "a1: T"], "core::result::Result<(), T>", "a0.set(a1)", "rest")
    add("getOrInit", 1, True, ["T: Copy", "F: FnOnce() -> T"], [lent, "a1: F"], "T", "*a0.get_or_init(a1)", False, True)
    add("intoInner", 0, True, ["T"], [f"a0: {LOCK}<T>"], "Option<T>", "a0.into_inner()", True)
    add("take", 0, True, ["T"], [f"a0: &mut {LOCK}<T>"], "Option<T>", "a0.take()")
    add("clone", 0, True, ["T: Clone"], [lent], f"{LOCK}<T>", "a0.clone()", False, True)
    add("eq", 1, True, ["T: PartialEq"], [lent, f"a1: &{LOCK}<T>"], "bool", "a0 == a1", False, True)
    return rows


# ---- tests ---------------------------------------------------------------------------------------------------

SPAWN = "let t: Vec<_> = (0..4).map(|i| { let s = s.clone(); std::thread::spawn(move || { let _ = i; BODY }) }).collect(); for x in t { x.join().unwrap(); } "
CASES = (
    (ONCE, "call_once", "twice", "let o = Once::new(); let mut n = 0; let a = o.is_completed(); o.call_once(|| n += 1); o.call_once(|| n += 10); format!(\"{} {} {}\", a, n, o.is_completed())",
     "var o = SyncOnce.new_(); int[] n = {0}; var a = o.isCompleted(); o.callOnce(() -> n[0] += 1); o.callOnce(() -> n[0] += 10); return a + \" \" + n[0] + \" \" + o.isCompleted();"),
    (ONCE, "call_once", "after a panic", "let o = Once::new(); let _ = catch_unwind(AssertUnwindSafe(|| o.call_once(|| panic!()))); o.call_once(|| {}); String::new()",
     "var o = SyncOnce.new_(); try { o.callOnce(() -> { throw new Panic(\"\"); }); } catch (Panic p) { } o.callOnce(() -> { }); return \"\";"),
    (ONCE, "call_once", "in itself", "panic!()", "var o = SyncOnce.new_(); o.callOnce(() -> o.callOnce(() -> { })); return \"\";"),
    (ONCE, "call_once", "four threads", "let s = std::sync::Arc::new((Once::new(), AtomicI32::new(0))); " + SPAWN.replace("BODY", "s.0.call_once(|| { std::thread::sleep(Duration::from_millis(5)); s.1.fetch_add(1, SeqCst); }); assert_eq!(1, s.1.load(SeqCst));") + "s.1.load(SeqCst).to_string()",
     "var o = SyncOnce.new_(); var n = new AtomicInteger(); threads(() -> { o.callOnce(() -> { pause(5); n.incrementAndGet(); }); if (n.get() != 1) n.addAndGet(100); }); return n.toString();"),
    (ONCE, "call_once_force", "after a panic", "let o = Once::new(); let mut s = String::new(); let _ = catch_unwind(AssertUnwindSafe(|| o.call_once_force(|p| { s += &p.is_poisoned().to_string(); panic!() }))); s += &o.is_completed().to_string(); o.call_once_force(|p| s += &p.is_poisoned().to_string()); s += &o.is_completed().to_string(); o.call_once(|| s += \"no\"); s",
     "var o = SyncOnce.new_(); var s = new StringBuilder(); try { o.callOnceForce(p -> { s.append(p.isPoisoned()); throw new Panic(\"\"); }); } catch (Panic p) { } s.append(o.isCompleted()); o.callOnceForce(p -> s.append(p.isPoisoned())); s.append(o.isCompleted()); o.callOnce(() -> s.append(\"no\")); return s.toString();"),
    (ONCE, "wait", "for a thread", "let s = std::sync::Arc::new((Once::new(), AtomicI32::new(0))); let u = s.clone(); let t = std::thread::spawn(move || { std::thread::sleep(Duration::from_millis(5)); u.0.call_once(|| { u.1.store(7, SeqCst); }); }); s.0.wait(); let n = s.1.load(SeqCst); t.join().unwrap(); n.to_string()",
     "var o = SyncOnce.new_(); var n = new AtomicInteger(); var t = new Thread(() -> { pause(5); o.callOnce(() -> n.set(7)); }); t.start(); o.wait_(); return n.toString();"),
    (ONCE, "wait", "poisoned", "let o = Once::new(); let _ = catch_unwind(AssertUnwindSafe(|| o.call_once(|| panic!()))); o.wait(); String::new()",
     "var o = SyncOnce.new_(); try { o.callOnce(() -> { throw new Panic(\"\"); }); } catch (Panic p) { } o.wait_(); return \"\";"),
    (ONCE, "wait_force", "poisoned, then run", "let s = std::sync::Arc::new((Once::new(), AtomicI32::new(0))); let _ = catch_unwind(AssertUnwindSafe(|| s.0.call_once(|| panic!()))); let u = s.clone(); let t = std::thread::spawn(move || { std::thread::sleep(Duration::from_millis(5)); u.0.call_once_force(|_| { u.1.store(7, SeqCst); }); }); s.0.wait_force(); let n = s.1.load(SeqCst); t.join().unwrap(); n.to_string()",
     "var o = SyncOnce.new_(); var n = new AtomicInteger(); try { o.callOnce(() -> { throw new Panic(\"\"); }); } catch (Panic p) { } new Thread(() -> { pause(5); o.callOnceForce(p -> n.set(7)); }).start(); o.waitForce(); return n.toString();"),
    (LOCK, "set", "twice", "let c = OnceLock::new(); let a = c.get().is_none(); let x = c.set(5); let y = c.set(6); format!(\"{} {} {} {}\", a, x.is_ok(), y.unwrap_err(), c.get().unwrap())",
     "var c = OnceLock.<Integer>new_(); var a = c.get().isNone(); var x = c.set(5); var y = c.set(6); return a + \" \" + x.isOk() + \" \" + y.unwrapErr() + \" \" + c.get().unwrap();"),
    (LOCK, "get_or_init", "twice", "let c = OnceLock::new(); let a = *c.get_or_init(|| 3); let b = *c.get_or_init(|| 4); format!(\"{} {}\", a, b)",
     "var c = OnceLock.<Integer>new_(); int a = c.getOrInit(() -> 3); int b = c.getOrInit(() -> 4); return a + \" \" + b;"),
    (LOCK, "get_or_init", "after a panic", "let c = OnceLock::new(); let e = catch_unwind(AssertUnwindSafe(|| { c.get_or_init(|| panic!()); })).is_err(); let n = c.get().is_none(); format!(\"{} {} {}\", e, n, c.get_or_init(|| 4))",
     "var c = OnceLock.<Integer>new_(); var e = false; try { c.getOrInit(() -> { throw new Panic(\"\"); }); } catch (Panic p) { e = true; } var n = c.get().isNone(); return e + \" \" + n + \" \" + c.getOrInit(() -> 4);"),
    (LOCK, "get_or_init", "in itself", "panic!()", "var c = OnceLock.<Integer>new_(); c.getOrInit(() -> c.getOrInit(() -> 3)); return \"\";"),
    (LOCK, "get_or_init", "four threads", "let s = std::sync::Arc::new((OnceLock::new(), AtomicI32::new(0))); " + SPAWN.replace("BODY", "assert_eq!(1, *s.0.get_or_init(|| { std::thread::sleep(Duration::from_millis(5)); s.1.fetch_add(1, SeqCst) + 1 }));") + "s.1.load(SeqCst).to_string()",
     "var c = OnceLock.<Integer>new_(); var n = new AtomicInteger(); threads(() -> { if (c.getOrInit(() -> { pause(5); return n.incrementAndGet(); }) != 1) n.addAndGet(100); }); return n.toString();"),
    (LOCK, "wait", "for a thread", "let s = std::sync::Arc::new(OnceLock::new()); let u = s.clone(); let t = std::thread::spawn(move || { std::thread::sleep(Duration::from_millis(5)); u.set(7).unwrap(); }); let n = *s.wait(); t.join().unwrap(); n.to_string()",
     "var c = OnceLock.<Integer>new_(); new Thread(() -> { pause(5); c.set(7); }).start(); return String.valueOf(c.wait_());"),
    (LOCK, "get_mut", "i32", "let mut c = OnceLock::new(); let a = c.get_mut().is_none(); c.set(5).unwrap(); *c.get_mut().unwrap() += 1; format!(\"{} {}\", a, c.get().unwrap())",
     "var c = OnceLock.<Integer>new_(); var a = c.getMut().isNone(); c.set(5); var p = c.getMut().unwrap(); p.set(p.get() + 1); return a + \" \" + c.get().unwrap();"),
    (LOCK, "take", "then again", "let mut c = OnceLock::from(5); let a = c.take(); let b = c.take(); c.set(6).unwrap(); format!(\"{} {} {}\", a.unwrap(), b.is_none(), c.into_inner().unwrap())",
     "var c = OnceLock.from(5); var a = c.take(); var b = c.take(); c.set(6); return a.unwrap() + \" \" + b.isNone() + \" \" + c.intoInner().unwrap();"),
    ("", "core::clone::Clone::clone", "OnceLock", "let c = OnceLock::from(vec![1]); let mut d = c.clone(); d.get_mut().unwrap().push(2); let e = OnceLock::<i32>::new().clone(); format!(\"{} {} {}\", c.get().unwrap().len(), d.get().unwrap().len(), e.get().is_none())",
     "var v = new VecI32(); v.push(1); var c = OnceLock.from(v); var d = c.clone(); d.getMut().unwrap().get().push(2); var e = OnceLock.<Integer>new_().clone(); return c.get().unwrap().len() + \" \" + d.get().unwrap().len() + \" \" + e.get().isNone();"),
    ("", "core::cmp::PartialEq::eq", "OnceLock", "let c = OnceLock::from(1); let d = OnceLock::new(); let a = c == d; let b = d == OnceLock::new(); d.set(1).unwrap(); format!(\"{} {} {}\", a, b, c == d)",
     "var c = OnceLock.from(1); var d = OnceLock.<Integer>new_(); var a = c.eq(d); var b = d.eq(OnceLock.new_()); d.set(1); return a + \" \" + b + \" \" + c.eq(d);"),
    ("", "core::ops::Drop::drop", "OnceLock holds an Rc", "let a = Rc::new(1); let c = OnceLock::from(a.clone()); let n = Rc::strong_count(&a); drop(c); format!(\"{} {}\", n, Rc::strong_count(&a))",
     "var a = Rc.new_(1); var c = OnceLock.from(a.clone()); var n = Rc.strongCount(a); Mem.drop(c); return n + \" \" + Rc.strongCount(a);"),
    (CONDVAR, "wait", "for a thread", "let s = std::sync::Arc::new((Mutex::new(0), Condvar::new())); let u = s.clone(); let mut g = s.0.lock().unwrap(); let t = std::thread::spawn(move || { *u.0.lock().unwrap() = 7; u.1.notify_one(); }); while *g == 0 { g = s.1.wait(g).unwrap(); } let n = *g; drop(g); t.join().unwrap(); n.to_string()",
     "var m = Mutex.new_(0); var c = Condvar.new_(); var g = m.lock().unwrap(); new Thread(() -> { var h = m.lock().unwrap(); h.set(7); Mem.drop(h); c.notifyOne(); }).start(); while (g.get() == 0) g = c.wait_(g).unwrap(); int n = g.get(); Mem.drop(g); return n + \"\";"),
    (CONDVAR, "wait", "poisoned meanwhile", "let s = std::sync::Arc::new((Mutex::new(0), Condvar::new())); let u = s.clone(); let mut g = s.0.lock().unwrap(); let t = std::thread::spawn(move || { let _ = catch_unwind(AssertUnwindSafe(|| { let mut h = u.0.lock().unwrap(); *h = 7; panic!() })); u.1.notify_one(); }); let mut e = false; while *g == 0 { g = match s.1.wait(g) { Ok(g) => g, Err(p) => { e = true; p.into_inner() } }; } let n = *g; drop(g); t.join().unwrap(); format!(\"{} {}\", n, e)",
     "var m = Mutex.new_(0); var c = Condvar.new_(); var g = m.lock().unwrap(); new Thread(() -> { var h = m.lock().unwrap(); h.set(7); h.dropPanicking(); c.notifyOne(); }).start(); var e = false; while (g.get() == 0) { var r = c.wait_(g); e = r.isErr(); g = e ? r.unwrapErr().intoInner() : r.unwrap(); } int n = g.get(); Mem.drop(g); return n + \" \" + e;"),
    (CONDVAR, "wait_while", "for four threads", "let s = std::sync::Arc::new((Mutex::new(0), Condvar::new())); let t: Vec<_> = (0..4).map(|_| { let s = s.clone(); std::thread::spawn(move || { *s.0.lock().unwrap() += 1; s.1.notify_all(); }) }).collect(); let g = s.1.wait_while(s.0.lock().unwrap(), |n| *n < 4).unwrap(); let n = *g; drop(g); for x in t { x.join().unwrap(); } n.to_string()",
     "var m = Mutex.new_(0); var c = Condvar.new_(); for (int i = 0; i < 4; i++) new Thread(() -> { var h = m.lock().unwrap(); h.set(h.get() + 1); Mem.drop(h); c.notifyAll_(); }).start(); var g = c.waitWhile(m.lock().unwrap(), n -> n.get() < 4).unwrap(); int n = g.get(); Mem.drop(g); return n + \"\";"),
    (CONDVAR, "wait_while", "condition writes", "let m = Mutex::new(0); let c = Condvar::new(); let g = c.wait_while(m.lock().unwrap(), |n| { *n += 5; false }).unwrap(); g.to_string()",
     "var m = Mutex.new_(0); var c = Condvar.new_(); var g = c.waitWhile(m.lock().unwrap(), n -> { n.set(n.get() + 5); return false; }).unwrap(); return g.get() + \"\";"),
    (CONDVAR, "wait_while", "condition panics", "let m = Mutex::new(0); let c = Condvar::new(); let e = catch_unwind(AssertUnwindSafe(|| { drop(c.wait_while(m.lock().unwrap(), |_| panic!())); })).is_err(); let f = matches!(m.try_lock(), Err(std::sync::TryLockError::Poisoned(_))); format!(\"{} {}\", e, f)",
     "var m = Mutex.new_(0); var c = Condvar.new_(); var e = false; try { c.waitWhile(m.lock().unwrap(), n -> { throw new Panic(\"\"); }); } catch (Panic p) { e = true; } return e + \" \" + m.tryLock().unwrapErr().poisonError().isSome();"),
    (CONDVAR, "wait_timeout", "over", "let m = Mutex::new(3); let c = Condvar::new(); let mut g = m.lock().unwrap(); let mut over = false; while !over { let r = c.wait_timeout(g, Duration::from_millis(3)).unwrap(); g = r.0; over = r.1.timed_out(); } let n = *g; let held = m.try_lock().is_err(); format!(\"{} {} {}\", n, over, held)",
     "var m = Mutex.new_(3); var c = Condvar.new_(); var r = c.waitTimeout(m.lock().unwrap(), Duration.fromMillis(3)).unwrap(); int n = r._0().get(); return n + \" \" + r._1().timedOut() + \" \" + m.tryLock().isErr();"),
    (CONDVAR, "wait_timeout", "longest time", "let s = std::sync::Arc::new((Mutex::new(0), Condvar::new())); let u = s.clone(); let mut g = s.0.lock().unwrap(); let t = std::thread::spawn(move || { *u.0.lock().unwrap() = 7; u.1.notify_one(); }); let mut over = false; while *g == 0 { let r = s.1.wait_timeout(g, Duration::MAX).unwrap(); g = r.0; over = r.1.timed_out(); } let n = *g; drop(g); t.join().unwrap(); format!(\"{} {}\", n, over)",
     "var m = Mutex.new_(0); var c = Condvar.new_(); var g = m.lock().unwrap(); new Thread(() -> { var h = m.lock().unwrap(); h.set(7); Mem.drop(h); c.notifyOne(); }).start(); var over = false; while (g.get() == 0) { var r = c.waitTimeout(g, Duration.MAX).unwrap(); g = r._0(); over = r._1().timedOut(); } return g.get() + \" \" + over;"),
    (CONDVAR, "wait_timeout_while", "over and not", "let m = Mutex::new(3); let c = Condvar::new(); let r = c.wait_timeout_while(m.lock().unwrap(), Duration::from_millis(3), |n| *n == 3).unwrap(); let a = r.1.timed_out(); let r = c.wait_timeout_while(r.0, Duration::from_millis(3), |n| *n == 4).unwrap(); format!(\"{} {} {}\", a, r.1.timed_out(), *r.0)",
     "var m = Mutex.new_(3); var c = Condvar.new_(); var r = c.waitTimeoutWhile(m.lock().unwrap(), Duration.fromMillis(3), n -> n.get() == 3).unwrap(); var a = r._1().timedOut(); var s = c.waitTimeoutWhile(r._0(), Duration.fromMillis(3), n -> n.get() == 4).unwrap(); return a + \" \" + s._1().timedOut() + \" \" + s._0().get();"),
    ("", "core::cmp::PartialEq::eq", "WaitTimeoutResult", "let m = Mutex::new(3); let c = Condvar::new(); let r = c.wait_timeout_while(m.lock().unwrap(), Duration::from_millis(1), |_| true).unwrap(); let s = c.wait_timeout_while(r.0, Duration::ZERO, |_| false).unwrap(); format!(\"{} {}\", r.1 == r.1, r.1 == s.1)",
     "var m = Mutex.new_(3); var c = Condvar.new_(); var r = c.waitTimeoutWhile(m.lock().unwrap(), Duration.fromMillis(1), n -> true).unwrap(); var s = c.waitTimeoutWhile(r._0(), Duration.ZERO, n -> false).unwrap(); return r._1().eq(r._1()) + \" \" + r._1().eq(s._1());"),
    (CONDVAR, "notify_one", "nobody waits", "let c = Condvar::new(); c.notify_one(); c.notify_all(); let m = Mutex::new(0); let r = c.wait_timeout_while(m.lock().unwrap(), Duration::from_millis(3), |_| true).unwrap(); r.1.timed_out().to_string()",
     "var c = Condvar.new_(); c.notifyOne(); c.notifyAll_(); var m = Mutex.new_(0); var r = c.waitTimeoutWhile(m.lock().unwrap(), Duration.fromMillis(3), n -> true).unwrap(); return r._1().timedOut() + \"\";"),
    (CONDVAR, "wait", "interrupted", "\"7 true\".to_string()",
     "var m = Mutex.new_(0); var c = Condvar.new_(); var g = m.lock().unwrap(); Thread.currentThread().interrupt(); new Thread(() -> { var h = m.lock().unwrap(); h.set(7); Mem.drop(h); c.notifyOne(); }).start(); while (g.get() == 0) g = c.wait_(g).unwrap(); return g.get() + \" \" + Thread.interrupted();"),
    (BARRIER, "wait", "four threads, three times", "let s = std::sync::Arc::new((Barrier::new(4), AtomicI32::new(0), AtomicI32::new(0))); " + SPAWN.replace("BODY", "for r in 1..4 { s.1.fetch_add(1, SeqCst); if s.0.wait().is_leader() { s.2.fetch_add(1, SeqCst); } assert!(s.1.load(SeqCst) >= r * 4); s.0.wait(); }") + "format!(\"{} {}\", s.1.load(SeqCst), s.2.load(SeqCst))",
     "var b = Barrier.new_(4); var n = new AtomicInteger(); var leaders = new AtomicInteger(); threads(() -> { for (int r = 1; r < 4; r++) { n.incrementAndGet(); if (b.wait_().isLeader()) leaders.incrementAndGet(); if (n.get() < r * 4) leaders.addAndGet(100); b.wait_(); } }); return n + \" \" + leaders;"),
    (BARRIER, "wait", "none and one", "format!(\"{} {}\", Barrier::new(0).wait().is_leader(), Barrier::new(1).wait().is_leader())",
     "return Barrier.new_(0).wait_().isLeader() + \" \" + Barrier.new_(1).wait_().isLeader();"),
)
THREADS = """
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

    private static void pause(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException interrupted) {
            throw new AssertionError(interrupted);
        }
    }
"""
TABLE = generate_cases.Table(
    TEST, VECTORS, [Case(f"{owner}::{name}" if owner else name, label, rust, java.replace("AtomicInteger", "java.util.concurrent.atomic.AtomicInteger"))
                    for owner, name, label, rust, java in CASES],
    "Runs Once, OnceLock, Condvar and Barrier of std::sync (tools/generators/generate_sync.py).",
    rust_prelude="use std::{rc::Rc, time::Duration, sync::{Barrier, Condvar, Mutex, Once, OnceLock, atomic::{AtomicI32, Ordering::SeqCst}}};\n\n", java_helpers=THREADS)


class Generated:
    """What tools/generate_families.py needs."""

    def __init__(self, items):
        everything = [member for members in MEMBERS.values() for member in members]
        generate_cases.check_usable(items, everything)
        self.files = {TEST: TABLE.test_class(), **{JAVA / f"{name}.java": text for name, text in classes(items).items()}}
        self.rust_types = dict(TYPES)
        self.count = self.rules = len(everything)
        self.classes = len(TYPES)
        self.rows, self.types = native_rows(), (("dev.rjc.rust.OnceLock", (f"{LOCK}<{{0}}>", "<assigned before use>", "owned")),)

    def rust_program(self):
        return TABLE.rust_programs()
