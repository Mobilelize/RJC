"""Generate std::thread: the functions that start, stop and wait for threads, their handles, and thread-local values.

Source, rust-src 1.94.1: std/src/thread/ functions.rs, builder.rs, lifecycle.rs (how a thread ends), join_handle.rs,
scoped.rs, thread.rs, id.rs and local.rs; std/src/sys/sync/thread_parking/futex.rs (the token of park); and
std/src/sys/thread_local/destructors/list.rs (thread-local values end in reverse order).

Java names: java.lang has Thread, so Rust's Thread is RustThread; Builder is ThreadBuilder and Scope is ThreadScope, as both
words say little without their module. Threads holds the functions of the module.

A Rust thread is a Java thread here. As in Rust the program does not wait for a thread that nobody joins: it is a daemon.
Whatever the body throws is its panic. It is the Err of join, and the thread's UncaughtExceptionHandler hears of it first, as
Rust's panic hook does.

A thread that cannot start gives the code that Rust gets on this system: for a stack that is too large, 87 on Windows
(ERROR_INVALID_PARAMETER, seen with rustc); else that of a system without room for a thread, 8 on Windows and EAGAIN elsewhere.
Java does not say the code, so these are by the rule, not read from the system.

Only sleep, yield_now and panicking have native forms: native code starts no threads. A wait is not ended by Thread.interrupt,
which Rust does not have: the thread keeps its interrupt for later.

The test cases are a table (tools/generators/generate_cases.py). Called by tools/generate_families.py; it has
no command line of its own.
"""

import generate_cases
from generate_cases import Case, Member
import generate_families as families

JAVA = families.JAVA
TEST = families.TEST.with_name("RustThreadTest.java")
VECTORS = families.VECTORS.with_name("rust-thread.tsv")
MODULE = "std::thread::"
TYPES = {"RustThread": "Thread", "ThreadId": "ThreadId", "ThreadBuilder": "Builder", "ThreadScope": "Scope", "JoinHandle": "JoinHandle",
         "ScopedJoinHandle": "ScopedJoinHandle", "LocalKey": "LocalKey", "AccessError": "AccessError"}
HEAD = f"{families.HEADER}package dev.rjc.rust;\n\n"
THROWN = "the panic's payload is what the body threw"
FAILED = "why the system starts no thread is not known to Java: the code is that of a system without room for one"
DEFAULT = "T: Default; Java cannot make a value of a type parameter, so the JVM body has no Default of T"
CELL, REFCELL = "LocalKey<crate::cell::Cell<T>>", "LocalKey<crate::cell::RefCell<T>>"
STATIC = "Java has no methods for one instance of a type alone: the receiver is the first argument"
NAMED = STATIC + ", and the name says which cell it holds"
CLONE, EQ = "core::clone::Clone::clone", "core::cmp::PartialEq::eq"


def function(owner, name, declaration, body, adapted=""):
    return Member((f"{MODULE}{owner}::{name}" if owner else MODULE + name,), f"public {declaration}", body, adapted)


def trait(identifier, owner, declaration, body):
    return Member((identifier,), f"public {declaration}", body, "", MODULE + owner)


def handle(java):
    return [
        function(java, "thread", "RustThread thread()", "return held().thread;", "a reference to a Java value is the value"),
        function(java, "join", "Result<T, Throwable> join()",
                 "JoinInner<T> ending;\n        synchronized (this) {\n            ending = held();\n            inner = null;\n        }\n        return ending.join();", THROWN),
        function(java, "is_finished", "boolean isFinished()", "return held().finished();"),
    ]


MEMBERS = {
    "Threads": [
        function("", "spawn", "static <T> JoinHandle<T> spawn(Supplier<T> f)",
                 "return new ThreadBuilder().spawn(f).expect(\"failed to spawn thread\");"),
        function("", "scope", "static <T> T scope(Function<ThreadScope, T> f)",
                 "ThreadScope scope = new ThreadScope(current());\n        T result;\n        boolean panicked;\n"
                 "        try {\n            result = Objects.requireNonNull(f.apply(scope));\n        } finally {\n            panicked = scope.finish();\n        }\n"
                 "        if (panicked) throw new Panic(\"a scoped thread panicked\");\n        return result;"),
        function("", "current", "static RustThread current()", "return RustThread.CURRENT.get();"),
        function("", "park", "static void park()", "current().park(-1);"),
        function("", "park_timeout", "static void parkTimeout(Duration dur)", "current().park(Waits.nanos(dur));"),
        function("", "sleep", "static void sleep(Duration dur)",
                 """long nanos = Waits.nanos(dur), start = System.nanoTime();
        boolean interrupted = false;
        for (long left = nanos; left > 0; left = nanos - (System.nanoTime() - start)) {
            try {
                Thread.sleep(left / 1_000_000, (int) (left % 1_000_000));
            } catch (InterruptedException later) {
                interrupted = true;
            }
        }
        if (interrupted) Thread.currentThread().interrupt();"""),
        function("", "yield_now", "static void yieldNow()", "Thread.yield();"),
        function("", "panicking", "static boolean panicking()", "return PanicHook.running();",
                 "true in the panic hook alone: Java has no code that ends values during a panic"),
        function("", "available_parallelism", "static Result<NonZeroUSize, IoError> availableParallelism()",
                 "return Result.ok(new NonZeroUSize(Runtime.getRuntime().availableProcessors()));", "NonZero<usize> is the class NonZeroUSize"),
    ],
    "RustThread": [
        function("Thread", "id", "ThreadId id()", "return id;"),
        function("Thread", "name", "Option<String> name()", "return Option.fromNullable(name);"),
        function("Thread", "unpark", "void unpark()", "token.set(true);\n        LockSupport.unpark(thread);"),
        trait(CLONE, "Thread", "RustThread clone()", "return this;"),
    ],
    "ThreadId": [
        trait(CLONE, "ThreadId", "ThreadId clone()", "return this;"),
        trait(EQ, "ThreadId", "boolean eq(ThreadId other)", "return number == other.number;"),
    ],
    "ThreadBuilder": [
        function("Builder", "new", "ThreadBuilder()", "this(null, DEFAULT_STACK);"),
        function("Builder", "name", "ThreadBuilder name(String name)", "return new ThreadBuilder(Objects.requireNonNull(name), stackSize);"),
        function("Builder", "stack_size", "ThreadBuilder stackSize(long size)", "return new ThreadBuilder(name, size);",
                 "the JVM and the system may round the size or use another one"),
        function("Builder", "spawn", "<T> Result<JoinHandle<T>, IoError> spawn(Supplier<T> f)",
                 "return JoinInner.start(name, stackSize, null, f).map(JoinHandle::new);", FAILED),
        function("Builder", "spawn_scoped", "<T> Result<ScopedJoinHandle<T>, IoError> spawnScoped(ThreadScope scope, Supplier<T> f)",
                 "return JoinInner.start(name, stackSize, Objects.requireNonNull(scope), f).map(ScopedJoinHandle::new);", FAILED),
    ],
    "ThreadScope": [
        function("Scope", "spawn", "<T> ScopedJoinHandle<T> spawn(Supplier<T> f)",
                 "return new ThreadBuilder().spawnScoped(this, f).expect(\"failed to spawn thread\");"),
    ],
    "JoinHandle": handle("JoinHandle"),
    "ScopedJoinHandle": handle("ScopedJoinHandle"),
    "LocalKey": [
        function("LocalKey", "with", "<R> R with(Function<T, R> f)", "return f.apply(held());"),
        function("LocalKey", "try_with", "<R> Result<R, AccessError> tryWith(Function<T, R> f)", "return Result.ok(with(f));",
                 "it never fails: no code of the program runs when the values of a thread end"),
        function("LocalKey", "get", "static <T> T get(LocalKey<Cell<T>> self)", "return self.held().get();", STATIC),
        function(CELL, "set", "static <T> void set(LocalKey<Cell<T>> self, T value)", "if (!self.start(new Cell<>(value))) self.held().set(value);", STATIC),
        function(CELL, "replace", "static <T> T replace(LocalKey<Cell<T>> self, T value)", "return self.held().replace(value);", STATIC),
        function("LocalKey", "with_borrow", "static <T, R> R withBorrow(LocalKey<RefCell<T>> self, Function<T, R> f)",
                 "Ref<T> guard = self.held().borrow();\n        try {\n            return f.apply(guard.asRef());\n        } finally {\n            guard.dropped();\n        }", STATIC),
        function("LocalKey", "with_borrow_mut", "static <T, R> R withBorrowMut(LocalKey<RefCell<T>> self, Function<Place<T>, R> f)",
                 "RefMut<T> guard = self.held().borrowMut();\n        try {\n            return f.apply(guard.asMut());\n        } finally {\n            guard.dropped();\n        }",
                 STATIC + ", and the &mut is a Place"),
        function(REFCELL, "set", "static <T> void setRefCell(LocalKey<RefCell<T>> self, T value)",
                 "if (!self.start(new RefCell<>(value))) self.held().replace(value);", NAMED),
        function(REFCELL, "replace", "static <T> T replaceRefCell(LocalKey<RefCell<T>> self, T value)", "return self.held().replace(value);", NAMED),
    ],
    "AccessError": [
        trait(CLONE, "AccessError", "AccessError clone()", "return this;"),
        trait(EQ, "AccessError", "boolean eq(AccessError other)", "return true;"),
    ],
}


def body(name):
    return "".join(member.java() for member in MEMBERS[name]).rstrip("\n")


INNER = HEAD + """import dev.rjc.runtime.Result;
import dev.rjc.runtime.support.Counted;
import java.util.Objects;
import java.util.function.Supplier;

/** A thread and the place for its result, which a handle and the thread share. Not a Rust item. */
final class JoinInner<T> implements Runnable {
    final RustThread thread;
    private final Thread java;
    private final ThreadScope scope;            // null: the thread is in no scope
    private Supplier<T> body;                   // null once it has run
    private Result<T, Throwable> result;        // null: not there yet, or taken
    private boolean finished, left;             // left: no handle asks for the result

    private JoinInner(String name, long stackSize, ThreadScope scope, Supplier<T> body) {
        this.scope = scope;
        this.body = Objects.requireNonNull(body);
        java = new Thread(null, this, name == null ? "<unnamed>" : name, stackSize);
        java.setDaemon(true);
        thread = new RustThread(java, name);
    }

    static <T> Result<JoinInner<T>, IoError> start(String name, long stackSize, ThreadScope scope, Supplier<T> body) {
        if (name != null && name.indexOf(0) >= 0) throw new Panic("thread name may not contain interior null bytes");
        if (stackSize < 0) return Result.err(refused(87));
        JoinInner<T> made = new JoinInner<>(name, stackSize, scope, body);
        if (scope != null) scope.starts(made);
        boolean started = false;
        try {
            made.java.start();
            started = true;
        } catch (OutOfMemoryError none) {       // the system gives no more threads
            return Result.err(refused(8));
        } finally {
            if (!started && scope != null) scope.ends(made);
        }
        return Result.ok(made);
    }

    /** The error of a thread that does not start: the code of Windows, or EAGAIN. */
    private static IoError refused(int windows) {
        String system = System.getProperty("os.name");
        return IoError.fromRawOsError(system.startsWith("Windows") ? windows : system.startsWith("Linux") ? 11 : 35);
    }

    @Override public void run() {
        RustThread.CURRENT.set(thread);
        Result<T, Throwable> made = Panics.catchUnwind(body);
        body = null;
        boolean unseen;
        synchronized (this) {
            finished = true;
            unseen = left && !(scope != null && made.isErr());      // the scope still asks for a panic
            if (!unseen) result = made;
        }
        if (unseen) Counted.drop(made);
        if (scope != null) scope.ends(this);
        thread.endLocals();
    }

    synchronized boolean finished() {
        return finished;
    }

    /** Whether the thread ended in a panic that no handle took. */
    synchronized boolean panicked() {
        return result != null && result.isErr();
    }

    /** Waits for the thread and takes its result. */
    Result<T, Throwable> join() {
        boolean interrupted = false;
        while (true) {
            try {
                java.join();
                break;
            } catch (InterruptedException later) {
                interrupted = true;
            }
        }
        if (interrupted) Thread.currentThread().interrupt();
        Result<T, Throwable> taken;
        synchronized (this) {
            taken = result;
            result = null;
        }
        if (taken == null) throw new Panic("use of a moved value: the result of this thread was taken");
        return taken;
    }

    /** The handle ends: the thread goes on, and its result ends with it. */
    void leave() {
        Result<T, Throwable> dropped;
        synchronized (this) {
            left = true;
            dropped = scope != null && panicked() ? null : result;
            if (dropped != null) result = null;
        }
        if (dropped != null) Counted.drop(dropped);
    }
}
"""


def classes(items):
    def tag(name, *traits, missing=None):
        path = MODULE + TYPES[name]
        return families.rust_tag([path] + [identifier for of in traits for identifier in families.impl_ids(items, path, (of,), (of,))], "", missing)

    def joined(java, about):
        return HEAD + f"""import dev.rjc.runtime.Result;
import dev.rjc.runtime.support.Counted;
import dev.rjc.upstream.Rust;

/**
 * Rust's {{@code {MODULE}{java}}}: {about}
 */
{tag(java)}
public final class {java}<T> implements Counted {{
    private JoinInner<T> inner;         // null: it was joined or dropped

    {java}(JoinInner<T> inner) {{
        this.inner = inner;
    }}

    private synchronized JoinInner<T> held() {{
        if (inner == null) throw new Panic("use of a moved value: the {java} was joined or dropped");
        return inner;
    }}

{body(java)}

    /** The end of this handle, which {{@link Mem#drop}} calls: the thread goes on without it. Not a Rust function. */
    @Override public void dropped() {{
        JoinInner<T> ending;
        synchronized (this) {{
            ending = held();
            inner = null;
        }}
        ending.leave();
    }}

    /** The text, as Rust's {{@code Debug}} prints it. */
    @Override public String toString() {{
        return "{java} {{ .. }}";
    }}
}}
"""

    return {
        "JoinInner": INNER,
        "Threads": HEAD + f"""import dev.rjc.runtime.Option;
import dev.rjc.runtime.Result;
import dev.rjc.runtime.support.PanicHook;
import dev.rjc.runtime.support.Waits;
import dev.rjc.upstream.Rust;
import java.util.Objects;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Functions of Rust's module {{@code std::thread}}. Whatever the body of a thread throws is its panic: it ends that thread
 * alone, and {{@link JoinHandle#join}} gives it. Before that the hook of {{@link Panics#setHook}} hears of it, which prints it
 * unless the program set another.
 *
 * <p>As in Rust the program does not wait for a thread that nobody joins: they are daemon threads.
 */
public final class Threads {{
    private Threads() {{}}

{body("Threads")}

    /** {{@link #spawn(Supplier)}} for a body without a value, which is {{@code ()}} in Rust. */
    public static JoinHandle<Tuple0> spawn(Runnable f) {{
        return spawn(unit(f));
    }}

    static Supplier<Tuple0> unit(Runnable f) {{
        Objects.requireNonNull(f);
        return () -> {{
            f.run();
            return Tuple0.UNIT;
        }};
    }}
}}
""",
        "RustThread": HEAD + f"""import dev.rjc.runtime.Option;
import dev.rjc.upstream.Rust;
import java.util.ArrayDeque;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.LockSupport;

/**
 * Rust's {{@code {MODULE}Thread}}: a handle to a thread. {{@link Threads#current}} gives that of any Java thread, with the name
 * that Java gives it.
 */
{tag("RustThread", "core::clone::Clone")}
public final class RustThread {{
    static final ThreadLocal<RustThread> CURRENT = ThreadLocal.withInitial(() -> new RustThread(Thread.currentThread(), Thread.currentThread().getName()));

    private final ThreadId id = new ThreadId();
    private final Thread thread;
    private final String name;          // null: none was given
    private final AtomicBoolean token = new AtomicBoolean();
    private ArrayDeque<LocalKey<?>> locals;     // used by the thread itself, which Threads started; null for another

    RustThread(Thread thread, String name) {{
        this.thread = thread;
        this.name = name;
    }}

    /** Waits for the token and takes it; below zero is no limit. Only the thread itself calls this. */
    void park(long nanos) {{
        long start = System.nanoTime();
        boolean interrupted = false;
        while (!token.getAndSet(false)) {{
            long left = nanos - (System.nanoTime() - start);
            if (nanos >= 0 && left <= 0) break;
            if (nanos < 0) LockSupport.park(this);
            else LockSupport.parkNanos(this, left);
            interrupted |= Thread.interrupted();        // an interrupt would end every later park at once
        }}
        if (interrupted) Thread.currentThread().interrupt();
    }}

    /** A thread-local value has started, which ends with this thread. */
    void started(LocalKey<?> key) {{
        if (locals == null) locals = new ArrayDeque<>();
        locals.push(key);
    }}

    /** Ends the thread-local values, the last one first. */
    void endLocals() {{
        while (locals != null && !locals.isEmpty()) locals.pop().end();
    }}

{body("RustThread")}

    /** The text, as Rust's {{@code Debug}} prints it. */
    @Override public String toString() {{
        return "Thread {{ id: " + id + ", name: " + (name == null ? "None" : "Some(\\"" + name + "\\")") + ", .. }}";
    }}
}}
""",
        "ThreadId": HEAD + f"""import dev.rjc.upstream.Rust;
import java.util.concurrent.atomic.AtomicLong;

/** Rust's {{@code {MODULE}ThreadId}}: a number that no other thread of the program gets, also after this one has ended. */
{tag("ThreadId", "core::clone::Clone", "core::marker::Copy", "core::cmp::PartialEq", "core::cmp::Eq", "core::hash::Hash")}
public final class ThreadId {{
    private static final AtomicLong LAST = new AtomicLong();

    private final long number = LAST.incrementAndGet();

    ThreadId() {{}}

{body("ThreadId")}

    @Override public boolean equals(Object other) {{
        return other instanceof ThreadId && eq((ThreadId) other);
    }}

    @Override public int hashCode() {{
        return Long.hashCode(number);
    }}

    /** The text, as Rust's {{@code Debug}} prints it. */
    @Override public String toString() {{
        return "ThreadId(" + number + ")";
    }}
}}
""",
        "ThreadBuilder": HEAD + f"""import dev.rjc.runtime.Result;
import dev.rjc.upstream.Rust;
import java.util.Objects;
import java.util.function.Supplier;

/** Rust's {{@code {MODULE}Builder}}: starts a thread with a name or a stack size, and says if the system gives none. */
{tag("ThreadBuilder")}
public final class ThreadBuilder {{
    private static final long DEFAULT_STACK = 2 * 1024 * 1024;      // Rust's

    private final String name;          // null: none
    private final long stackSize;

    private ThreadBuilder(String name, long stackSize) {{
        this.name = name;
        this.stackSize = stackSize;
    }}

{body("ThreadBuilder")}

    /** {{@link #spawn(Supplier)}} for a body without a value, which is {{@code ()}} in Rust. */
    public Result<JoinHandle<Tuple0>, IoError> spawn(Runnable f) {{
        return spawn(Threads.unit(f));
    }}

    /** {{@link #spawnScoped(ThreadScope, Supplier)}} for a body without a value, which is {{@code ()}} in Rust. */
    public Result<ScopedJoinHandle<Tuple0>, IoError> spawnScoped(ThreadScope scope, Runnable f) {{
        return spawnScoped(scope, Threads.unit(f));
    }}
}}
""",
        "ThreadScope": HEAD + f"""import dev.rjc.upstream.Rust;
import java.util.LinkedHashSet;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;

/**
 * Rust's {{@code {MODULE}Scope}}, which {{@link Threads#scope}} gives: the threads that are started with it have ended when that
 * call returns. If one of them panicked and nobody joined it, the call is a Panic.
 */
{tag("ThreadScope")}
public final class ThreadScope {{
    private final RustThread main;
    private final ReentrantLock lock = new ReentrantLock();
    private final Condition empty = lock.newCondition();
    private final LinkedHashSet<JoinInner<?>> threads = new LinkedHashSet<>();      // these and the rest with the lock held
    private int running;
    private boolean over;

    ThreadScope(RustThread main) {{
        this.main = main;
    }}

    void starts(JoinInner<?> thread) {{
        lock.lock();
        try {{
            if (over) throw new Panic("the scope of this thread has ended");
            threads.add(thread);
            running++;
        }} finally {{
            lock.unlock();
        }}
    }}

    void ends(JoinInner<?> thread) {{
        lock.lock();
        if (--running == 0) empty.signalAll();
        lock.unlock();
    }}

    /** Waits for the threads, and those that they started; whether a panic was left. */
    boolean finish() {{
        lock.lock();
        try {{
            while (running > 0) empty.awaitUninterruptibly();
            over = true;
        }} finally {{
            lock.unlock();
        }}
        boolean panicked = false;
        for (JoinInner<?> thread : threads) {{
            panicked |= thread.panicked();
            thread.leave();
        }}
        return panicked;
    }}

{body("ThreadScope")}

    /** {{@link #spawn(Supplier)}} for a body without a value, which is {{@code ()}} in Rust. */
    public ScopedJoinHandle<Tuple0> spawn(Runnable f) {{
        return spawn(Threads.unit(f));
    }}

    /** The text, much as Rust's {{@code Debug}} prints it. */
    @Override public String toString() {{
        lock.lock();
        try {{
            boolean panicked = false;
            for (JoinInner<?> thread : threads) panicked |= thread.panicked();
            return "Scope {{ num_running_threads: " + running + ", a_thread_panicked: " + panicked + ", main_thread: " + main + ", .. }}";
        }} finally {{
            lock.unlock();
        }}
    }}
}}
""",
        "JoinHandle": joined("JoinHandle", "the right to wait for a thread and to take its result. Without it the thread goes on alone."),
        "ScopedJoinHandle": joined("ScopedJoinHandle", "as {@link JoinHandle}, for a thread of a {@link ThreadScope}."),
        "LocalKey": HEAD + f"""import dev.rjc.runtime.Place;
import dev.rjc.runtime.Result;
import dev.rjc.runtime.support.Counted;
import dev.rjc.upstream.Rust;
import java.util.Objects;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Rust's {{@code {MODULE}LocalKey}}: a value that each thread has its own of. It starts when the thread first asks for it. Where Rust
 * writes {{@code thread_local! {{ static COUNT: Cell<i32> = const {{ Cell::new(1) }}; }}}}, Java has a field
 * {{@code static final LocalKey<Cell<Integer>> COUNT = new LocalKey<>(() -> new Cell<>(1))}}.
 *
 * <p>In a thread that {{@link Threads}} started, the values end with it, the last one first. Those of another thread are the garbage
 * collector's.
 */
{tag("LocalKey", missing={f"{MODULE}{CELL}::take": DEFAULT, f"{MODULE}{REFCELL}::take": DEFAULT})}
public final class LocalKey<T> {{
    private final ThreadLocal<T> values = new ThreadLocal<>();
    private final Supplier<T> first;

    /** A key whose value starts as this function gives it. Not a Rust function: it is what {{@code thread_local!}} writes. */
    public LocalKey(Supplier<T> first) {{
        this.first = Objects.requireNonNull(first);
    }}

    private T held() {{
        T value = values.get();
        if (value != null) return value;
        value = first.get();
        start(value);
        return value;
    }}

    /** Starts the value of this thread with the given one; false if it has one. */
    private boolean start(T value) {{
        Objects.requireNonNull(value);
        if (values.get() != null) return false;
        values.set(value);
        RustThread.CURRENT.get().started(this);
        return true;
    }}

    /** The value of this thread ends. */
    void end() {{
        T value = values.get();
        values.remove();
        Counted.drop(value);
    }}

{body("LocalKey")}

    /** The text, as Rust's {{@code Debug}} prints it. */
    @Override public String toString() {{
        return "LocalKey {{ .. }}";
    }}
}}
""",
        "AccessError": HEAD + f"""import dev.rjc.upstream.Rust;

/** Rust's {{@code {MODULE}AccessError}}: the thread-local value has ended. No Java code can see that, so there is none on the JVM. */
{tag("AccessError", "core::clone::Clone", "core::marker::Copy", "core::cmp::PartialEq", "core::cmp::Eq", "core::fmt::Display")}
public final class AccessError {{
    private AccessError() {{}}

{body("AccessError")}

    /** The message, as Rust's {{@code Display}}. */
    @Override public String toString() {{
        return "already destroyed";
    }}
}}
""",
    }


# ---- native forms ------------------------------------------------------------------------------------------

def native_rows():
    return [families.Row("dev.rjc.rust.Threads", name, len(inputs), False, False, f"__rjc_threads_{name.lower()}",
                         families.wrapper(f"__rjc_threads_{name.lower()}", [], inputs, result, code, False))
            for name, inputs, result, code in (("sleep", ["a0: core::time::Duration"], "()", "std::thread::sleep(a0)"),
                                               ("yieldNow", [], "()", "std::thread::yield_now()"),
                                               ("panicking", [], "bool", "std::thread::panicking()"))]


# ---- tests ---------------------------------------------------------------------------------------------------

KEY = "std::thread_local! { static K: %s; } "
CASES = (
    ("spawn", "a result", "let t = thread::spawn(|| 5 * 4); t.join().unwrap().to_string()", "return String.valueOf(Threads.spawn(() -> 5 * 4).join().unwrap());"),
    ("spawn", "without a value", "let n = Arc::new(AtomicI32::new(0)); let m = n.clone(); let t = thread::spawn(move || { m.store(3, SeqCst); }); let r = t.join(); format!(\"{} {}\", r.is_ok(), n.load(SeqCst))",
     "var n = new AtomicInteger(); var t = Threads.spawn(() -> { n.set(3); }); var r = t.join(); return r.isOk() + \" \" + n;"),
    ("spawn", "many", "let t: Vec<_> = (0..8).map(|i| thread::spawn(move || i * i)).collect(); t.into_iter().map(|t| t.join().unwrap()).sum::<i32>().to_string()",
     "var all = new java.util.ArrayList<JoinHandle<Integer>>(); for (int i = 0; i < 8; i++) { int n = i; all.add(Threads.spawn(() -> n * n)); } int sum = 0; for (var t : all) sum += t.join().unwrap(); return String.valueOf(sum);"),
    ("JoinHandle::join", "a panic", "let t = thread::spawn(|| { if true { panic!(\"no luck\"); } 5 }); let e = t.join().unwrap_err(); e.downcast_ref::<&str>().unwrap().to_string()",
     "var t = Threads.spawn(() -> { if (true) throw new Panic(\"no luck\"); return 5; }); return t.join().unwrapErr().getMessage();"),
    ("JoinHandle::join", "an overflow", "let t = thread::spawn(|| { let n = std::hint::black_box(0); 5 / n }); t.join().is_err().to_string()",
     "int[] n = {0}; var t = Threads.spawn(() -> 5 / n[0]); return String.valueOf(t.join().isErr());"),
    ("JoinHandle::join", "twice", "panic!()", "var t = Threads.spawn(() -> 5); t.join(); t.join(); return \"\";"),
    ("JoinHandle::is_finished", "before and after", "let t = thread::spawn(|| { thread::park(); 1 }); let a = t.is_finished(); t.thread().unpark(); while !t.is_finished() { thread::yield_now(); } format!(\"{} {}\", a, t.join().unwrap())",
     "var t = Threads.spawn(() -> { Threads.park(); return 1; }); var a = t.isFinished(); t.thread().unpark(); while (!t.isFinished()) Threads.yieldNow(); return a + \" \" + t.join().unwrap();"),
    ("JoinHandle::thread", "names and ids", "let t = thread::spawn(|| thread::current().id()); let u = t.thread().clone(); let id = t.join().unwrap(); format!(\"{} {} {:?}\", u.id() == id, id == thread::current().id(), u.name())",
     "var t = Threads.spawn(() -> Threads.current().id()); var u = t.thread().clone(); var id = t.join().unwrap(); return u.id().eq(id) + \" \" + id.eq(Threads.current().id()) + \" \" + d(u.name());"),
    ("current", "the same", "format!(\"{}\", thread::current().id() == thread::current().id())", "return String.valueOf(Threads.current().id().eq(Threads.current().id()));"),
    ("Builder::spawn", "Windows refuses a stack of 2^63 bytes", "let e = thread::Builder::new().stack_size(1 << 63).spawn(|| 1).map(|_| ()).unwrap_err(); format!(\"{:?} {:?}\", e.kind(), e.raw_os_error())",
     "var e = new ThreadBuilder().stackSize(Long.MIN_VALUE).spawn(() -> 1).unwrapErr(); return e.kind().name() + \" \" + d(e.rawOsError());"),
    ("Builder::name", "seen in the thread", "let b = thread::Builder::new().name(\"worker\".into()).stack_size(1 << 20); let t = b.spawn(|| thread::current().name().map(|n| n.to_string())).unwrap(); let n = t.thread().name().map(|n| n.to_string()); format!(\"{:?} {:?}\", t.join().unwrap(), n)",
     "var b = new ThreadBuilder().name(\"worker\").stackSize(1 << 20); var t = b.spawn(() -> Threads.current().name()).unwrap(); var n = t.thread().name(); return d(t.join().unwrap()) + \" \" + d(n);"),
    ("Builder::name", "with a zero byte", "let _ = thread::Builder::new().name(\"a\\0b\".into()).spawn(|| 1); String::new()", "new ThreadBuilder().name(\"a\\0b\").spawn(() -> 1); return \"\";"),
    ("Thread::name", "Debug", "let t = thread::Builder::new().name(\"w\".into()).spawn(|| ()).unwrap(); let s = format!(\"{:?}\", t.thread()); let u = thread::spawn(|| ()); let v = format!(\"{:?}\", u.thread()); let at = |s: &str| s[s.find(\"name\").unwrap()..].to_string(); format!(\"{} {} {:?}\", at(&s), at(&v), t)",
     "var s = new ThreadBuilder().name(\"w\").spawn(() -> 1).unwrap(); var u = Threads.spawn(() -> 1); var a = s.thread().toString(); var b = u.thread().toString(); return a.substring(a.indexOf(\"name\")) + \" \" + b.substring(b.indexOf(\"name\")) + \" \" + s;"),
    ("Thread::unpark", "before park", "thread::current().unpark(); thread::current().unpark(); thread::park(); let s = Instant::now(); thread::park_timeout(Duration::from_millis(5)); (s.elapsed() >= Duration::from_millis(4)).to_string()",
     "Threads.current().unpark(); Threads.current().unpark(); Threads.park(); var s = Instant.now(); Threads.parkTimeout(Duration.fromMillis(5)); return String.valueOf(s.elapsed().cmp(Duration.fromMillis(4)) != Ordering.Less);"),
    ("park", "until a thread wakes it", "let n = Arc::new(AtomicI32::new(0)); let m = n.clone(); let me = thread::current(); let t = thread::spawn(move || { thread::sleep(Duration::from_millis(5)); m.store(1, SeqCst); me.unpark(); }); while n.load(SeqCst) == 0 { thread::park(); } t.join().unwrap(); n.load(SeqCst).to_string()",
     "var n = new AtomicInteger(); var me = Threads.current(); var t = Threads.spawn(() -> { Threads.sleep(Duration.fromMillis(5)); n.set(1); me.unpark(); }); while (n.get() == 0) Threads.park(); t.join().unwrap(); return n.toString();"),
    ("park", "interrupted", "\"1 true\".to_string()",
     "var n = new AtomicInteger(); var me = Threads.current(); Thread.currentThread().interrupt(); Threads.spawn(() -> { Threads.sleep(Duration.fromMillis(5)); n.set(1); me.unpark(); }); Threads.park(); return n + \" \" + Thread.interrupted();"),
    ("park_timeout", "none", "thread::park_timeout(Duration::ZERO); String::new()", "Threads.parkTimeout(Duration.ZERO); return \"\";"),
    ("sleep", "at least", "let s = Instant::now(); thread::sleep(Duration::from_millis(3)); thread::sleep(Duration::ZERO); (s.elapsed() >= Duration::from_millis(3)).to_string()",
     "var s = Instant.now(); Threads.sleep(Duration.fromMillis(3)); Threads.sleep(Duration.ZERO); return String.valueOf(s.elapsed().cmp(Duration.fromMillis(3)) != Ordering.Less);"),
    ("sleep", "interrupted", "\"true true\".to_string()",
     "var s = Instant.now(); Thread.currentThread().interrupt(); Threads.sleep(Duration.fromMillis(5)); return (s.elapsed().cmp(Duration.fromMillis(5)) != Ordering.Less) + \" \" + Thread.interrupted();"),
    ("panicking", "not here", "thread::panicking().to_string()", "return String.valueOf(Threads.panicking());"),
    ("available_parallelism", "at least one", "(thread::available_parallelism().unwrap().get() >= 1).to_string()", "return String.valueOf(Threads.availableParallelism().unwrap().get() >= 1);"),
    ("scope", "borrows", "let mut v = vec![1, 2, 3]; let mut n = 0; let r = thread::scope(|s| { s.spawn(|| v.push(4)); let h = s.spawn(|| { n += 7; n }); h.join().unwrap() * 2 }); format!(\"{:?} {} {}\", v, n, r)",
     "var v = new java.util.ArrayList<>(java.util.Arrays.asList(1, 2, 3)); int[] n = {0}; int r = Threads.<Integer>scope(s -> { s.spawn(() -> { v.add(4); }); var h = s.spawn(() -> n[0] += 7); return h.join().unwrap() * 2; }); return v + \" \" + n[0] + \" \" + r;"),
    ("scope", "waits", "let n = AtomicI32::new(0); thread::scope(|s| { for _ in 0..4 { s.spawn(|| { thread::sleep(Duration::from_millis(5)); n.fetch_add(1, SeqCst); }); } }); n.load(SeqCst).to_string()",
     "var n = new AtomicInteger(); Threads.scope(s -> { for (int i = 0; i < 4; i++) s.spawn(() -> { Threads.sleep(Duration.fromMillis(5)); n.incrementAndGet(); }); return Tuple0.UNIT; }); return n.toString();"),
    ("scope", "a thread starts another", "let n = AtomicI32::new(0); thread::scope(|s| { s.spawn(|| { thread::sleep(Duration::from_millis(5)); s.spawn(|| { thread::sleep(Duration::from_millis(5)); n.fetch_add(1, SeqCst); }); }); }); n.load(SeqCst).to_string()",
     "var n = new AtomicInteger(); Threads.scope(s -> { s.spawn(() -> { Threads.sleep(Duration.fromMillis(5)); s.spawn(() -> { Threads.sleep(Duration.fromMillis(5)); n.incrementAndGet(); }); }); return Tuple0.UNIT; }); return n.toString();"),
    ("scope", "a panic left", "thread::scope(|s| { s.spawn(|| { if true { panic!(); } }); 5 }).to_string()", "return String.valueOf(Threads.<Integer>scope(s -> { s.spawn(() -> { if (true) throw new Panic(\"\"); }); return 5; }));"),
    ("scope", "a panic after the handle is dropped", "thread::scope(|s| { let h = s.spawn(|| { thread::park(); if true { panic!(); } }); let t = h.thread().clone(); drop(h); t.unpark(); 5 }).to_string()",
     "return String.valueOf(Threads.<Integer>scope(s -> { var h = s.spawn(() -> { Threads.park(); if (true) throw new Panic(\"\"); }); var t = h.thread(); Mem.drop(h); t.unpark(); return 5; }));"),
    ("scope", "a panic joined", "thread::scope(|s| { let h = s.spawn(|| { if true { panic!(); } }); h.join().is_err() }).to_string()",
     "return String.valueOf(Threads.<Boolean>scope(s -> { var h = s.spawn(() -> { if (true) throw new Panic(\"\"); }); return h.join().isErr(); }));"),
    ("scope", "a panic of its own", "let n = AtomicI32::new(0); let r = catch_unwind(AssertUnwindSafe(|| thread::scope(|s| { s.spawn(|| { thread::sleep(Duration::from_millis(5)); n.store(1, SeqCst); }); if true { panic!(\"own\"); } }))); format!(\"{} {}\", r.unwrap_err().downcast_ref::<&str>().unwrap(), n.load(SeqCst))",
     "var n = new AtomicInteger(); String m = \"\"; try { Threads.scope(s -> { s.spawn(() -> { Threads.sleep(Duration.fromMillis(5)); n.set(1); }); if (true) throw new Panic(\"own\"); return 1; }); } catch (Panic p) { m = p.getMessage(); } return m + \" \" + n;"),
    ("scope", "used when it is over", "panic!()", "var kept = new ThreadScope[1]; Threads.scope(s -> { kept[0] = s; return 1; }); kept[0].spawn(() -> 1); return \"\";"),
    ("Scope::spawn", "Debug", "thread::scope(|s| { let t = format!(\"{:?}\", s); let h = s.spawn(|| 1); let u = format!(\"{:?}\", h); format!(\"{} {}\", &t[..t.find(\"main\").unwrap()], u) })",
     "return Threads.scope(s -> { var t = s.toString(); var h = s.spawn(() -> 1); return t.substring(0, t.indexOf(\"main\")) + \" \" + h; });"),
    ("Builder::spawn_scoped", "a name", "thread::scope(|s| { let h = thread::Builder::new().name(\"w\".into()).spawn_scoped(s, || thread::current().name().unwrap().to_string()).unwrap(); let n = h.thread().name().unwrap().to_string(); while !h.is_finished() { thread::yield_now(); } h.join().unwrap() + &n })",
     "return Threads.scope(s -> { var h = new ThreadBuilder().name(\"w\").spawnScoped(s, () -> Threads.current().name().unwrap()).unwrap(); var n = h.thread().name().unwrap(); while (!h.isFinished()) Threads.yieldNow(); return h.join().unwrap() + n; });"),
    ("LocalKey::with", "each thread its own", KEY % "Cell<i32> = Cell::new(3)" + "K.with(|c| c.set(c.get() + 1)); let o = thread::spawn(|| K.with(|c| { c.set(c.get() * 10); c.get() })).join().unwrap(); format!(\"{} {} {:?}\", K.with(|c| c.get()), o, K)",
     "var k = new LocalKey<>(() -> new Cell<>(3)); k.with(c -> { c.set(c.get() + 1); return 0; }); int o = Threads.spawn(() -> k.with(c -> { c.set(c.get() * 10); return c.get(); })).join().unwrap(); return k.with(c -> c.get()) + \" \" + o + \" \" + k;"),
    ("LocalKey::try_with", "there", KEY % "i32 = 3" + "format!(\"{:?}\", K.try_with(|v| v + 1).ok())", "var k = new LocalKey<>(() -> 3); return d(k.tryWith(v -> v + 1).ok());"),
    (CELL + "::set", "does not start it", "static N: AtomicI32 = AtomicI32::new(0); " + KEY % "Cell<i32> = { N.fetch_add(1, SeqCst); Cell::new(3) }" + "K.set(5); let a = K.get(); K.set(6); let b = K.replace(7); let c = thread::spawn(|| K.replace(8) * 10 + K.get()).join().unwrap(); format!(\"{} {} {} {} {}\", a, b, K.get(), c, N.load(SeqCst))",
     "var n = new AtomicInteger(); var k = new LocalKey<>(() -> { n.incrementAndGet(); return new Cell<>(3); }); LocalKey.set(k, 5); int a = LocalKey.get(k); LocalKey.set(k, 6); int b = LocalKey.replace(k, 7); int c = Threads.spawn(() -> LocalKey.replace(k, 8) * 10 + LocalKey.get(k)).join().unwrap(); return a + \" \" + b + \" \" + LocalKey.get(k) + \" \" + c + \" \" + n;"),
    (REFCELL + "::set", "each function", KEY % "RefCell<i32> = RefCell::new(3)" + "let a = K.with_borrow(|v| *v); K.with_borrow_mut(|v| *v += 1); let b = K.replace(9); K.set(10); format!(\"{} {} {}\", a, b, K.with_borrow(|v| *v))",
     "var k = new LocalKey<>(() -> new RefCell<>(3)); int a = LocalKey.withBorrow(k, v -> v); LocalKey.withBorrowMut(k, v -> { v.set(v.get() + 1); return 0; }); int b = LocalKey.replaceRefCell(k, 9); LocalKey.setRefCell(k, 10); return a + \" \" + b + \" \" + LocalKey.withBorrow(k, v -> v);"),
    ("LocalKey::with_borrow_mut", "inside a borrow", KEY % "RefCell<i32> = RefCell::new(3)" + "K.with_borrow(|_| K.with_borrow_mut(|v| *v = 1)); String::new()",
     "var k = new LocalKey<>(() -> new RefCell<>(3)); LocalKey.withBorrow(k, v -> LocalKey.withBorrowMut(k, w -> { w.set(1); return 0; })); return \"\";"),
    ("LocalKey::with_borrow_mut", "a panic ends the borrow", KEY % "RefCell<i32> = RefCell::new(3)" + "let e = catch_unwind(|| K.with_borrow_mut(|v| { *v = 4; panic!() })).is_err(); format!(\"{} {}\", e, K.with_borrow(|v| *v))",
     "var k = new LocalKey<>(() -> new RefCell<>(3)); var e = false; try { LocalKey.withBorrowMut(k, v -> { v.set(4); throw new Panic(\"\"); }); } catch (Panic p) { e = true; } return e + \" \" + LocalKey.withBorrow(k, v -> v);"),
    ("core::ops::Drop::drop", "a thread-local value ends with its thread", KEY % "RefCell<Option<std::sync::mpsc::Sender<i32>>> = RefCell::new(None)" + "let (s, r) = std::sync::mpsc::channel(); let t = thread::spawn(move || { s.send(1).unwrap(); K.set(Some(s)); }); t.join().unwrap(); format!(\"{:?} {}\", r.recv(), r.recv().is_err())",
     "var k = new LocalKey<>(() -> new RefCell<>(Option.<Sender<Integer>>none())); var c = Mpsc.<Integer>channel(); var t = Threads.spawn(() -> { c._0().send(1).unwrap(); LocalKey.setRefCell(k, Option.some(c._0())); }); t.join().unwrap(); var r = c._1(); return d(r.recv()) + \" \" + r.recv().isErr();"),
    ("core::ops::Drop::drop", "a handle and its result", "let a = Arc::new(1); let b = a.clone(); let t = thread::spawn(move || { thread::park(); b }); let u = t.thread().clone(); drop(t); u.unpark(); while Arc::strong_count(&a) > 1 { thread::yield_now(); } let b = a.clone(); let t = thread::spawn(move || b); while !t.is_finished() { thread::yield_now(); } let n = Arc::strong_count(&a); drop(t); format!(\"{} {}\", n, Arc::strong_count(&a))",
     "var a = new Arc<>(1); var b = a.clone(); var t = Threads.spawn(() -> { Threads.park(); return b; }); var u = t.thread().clone(); Mem.drop(t); u.unpark(); while (Arc.strongCount(a) > 1) Threads.yieldNow(); var x = a.clone(); var y = Threads.spawn(() -> x); while (!y.isFinished()) Threads.yieldNow(); var n = Arc.strongCount(a); Mem.drop(y); return n + \" \" + Arc.strongCount(a);"),
)
HELPERS = """
    /** The cases let threads panic on purpose: nothing is printed for them, as the Rust program does. */
    @org.junit.jupiter.api.BeforeAll static void quiet() {
        Thread.setDefaultUncaughtExceptionHandler((thread, thrown) -> { });
    }

    @org.junit.jupiter.api.AfterAll static void loud() {
        Thread.setDefaultUncaughtExceptionHandler(null);
    }
"""
RUST_PRELUDE = """use std::cell::{Cell, RefCell};
use std::sync::{Arc, atomic::{AtomicI32, Ordering::SeqCst}};
use std::thread;
use std::time::{Duration, Instant};

"""
TABLE = generate_cases.Table(
    TEST, VECTORS, [Case(name if "core::" in name else MODULE + name, label, rust, java.replace("AtomicInteger", "java.util.concurrent.atomic.AtomicInteger"))
                    for name, label, rust, java in CASES],
    "Runs std::thread (tools/generators/generate_thread.py).", rust_prelude=RUST_PRELUDE, java_helpers=HELPERS, system="Windows")


class Generated:
    """What tools/generate_families.py needs."""

    def __init__(self, items):
        everything = [member for members in MEMBERS.values() for member in members]
        generate_cases.check_usable(items, everything)
        self.files = {TEST: TABLE.test_class(), **{JAVA / f"{name}.java": text for name, text in classes(items).items()}}
        self.rust_types = {"Threads": MODULE + "Threads", "JoinInner": MODULE + "JoinInner", **{java: MODULE + rust for java, rust in TYPES.items()}}
        self.count = self.rules = len(everything)
        self.classes = len(TYPES) + 1
        self.rows, self.types = native_rows(), ()

    def rust_program(self):
        return TABLE.rust_programs()
