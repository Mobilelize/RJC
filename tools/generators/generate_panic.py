"""Generate std::panic: the functions that catch a panic, pass it on and tell of it, and the place it came from.

Source, rust-src 1.94.1: std/src/panic.rs, std/src/panicking.rs (set_hook, take_hook, catch_unwind, resume_unwind) and
core/src/panic/location.rs.

A panic is whatever Java code throws, as for a thread (generate_thread.py): the payload is the Throwable. The panic hook is
Java's default UncaughtExceptionHandler, so one hook hears of a panic that is caught here, of one that ends a thread, and of one
that ends the program. Java has no code that runs when something is thrown: the hook hears of it where it is caught.

JVM only: in native code a panic has no payload. A native method that panics throws a Panic on the JVM, which is caught here.

The test cases are a table (tools/generators/generate_cases.py). Called by tools/generate_families.py; it has
no command line of its own.
"""

import generate_cases
from generate_cases import Case, Member
import generate_families as families

JAVA = families.JAVA
TEST = families.TEST.with_name("RustPanicTest.java")
VECTORS = families.VECTORS.with_name("rust-panic.tsv")
MODULE = "std::panic::"
PLACE = "core::panic::Location"
HEAD = f"{families.HEADER}package dev.rjc.rust;\n\n"
THROWN = "the panic's payload is what was thrown"


def function(path, declaration, body, adapted=""):
    return Member((path,), f"public {declaration}", body, adapted)


def trait(identifier, declaration, body):
    return Member((identifier,), f"public {declaration}", body, "", PLACE)


MEMBERS = {
    "Panics": [
        function(MODULE + "catch_unwind", "static <R> Result<R, Throwable> catchUnwind(Supplier<R> f)",
                 "try {\n            return Result.ok(Objects.requireNonNull(f.get()));\n        } catch (Throwable thrown) {\n"
                 "            PanicHook.tell(thrown);\n            return Result.err(thrown);\n        }",
                 THROWN + ", and Java does not check that f is UnwindSafe"),
        function(MODULE + "resume_unwind", "static <R> R resumeUnwind(Throwable payload)",
                 "PanicHook.resumed(payload);\n        throw Panics.<RuntimeException>any(payload);",
                 THROWN + "; it never returns, and its result fits where a value must stand"),
        function(MODULE + "panic_any", "static <R> R panicAny(Object msg)", "throw new Panic(Objects.requireNonNull(msg));",
                 "Java throws only a Throwable: Panic.payload gives the msg; it never returns, and its result fits where a value must stand"),
        function(MODULE + "set_hook", "static void setHook(Consumer<PanicHookInfo> hook)",
                 "Handler handler = new Handler(Objects.requireNonNull(hook));\n        synchronized (Panics.class) {\n            quiet();\n"
                 "            Thread.setDefaultUncaughtExceptionHandler(handler);\n        }",
                 "a closure is a Consumer"),
        function(MODULE + "take_hook", "static Consumer<PanicHookInfo> takeHook()",
                 "Thread.UncaughtExceptionHandler taken;\n        synchronized (Panics.class) {\n            quiet();\n"
                 "            taken = Thread.getDefaultUncaughtExceptionHandler();\n            Thread.setDefaultUncaughtExceptionHandler(null);\n        }\n"
                 "        if (taken == null) return Panics::print;\n        if (taken instanceof Handler) return ((Handler) taken).hook;\n"
                 "        return info -> taken.uncaughtException(Thread.currentThread(), info.payload());",
                 "a closure is a Consumer"),
    ],
    "PanicHookInfo": [
        function(MODULE + "PanicHookInfo::payload", "Throwable payload()", "return payload;", THROWN),
        function(MODULE + "PanicHookInfo::payload_as_str", "Option<String> payloadAsStr()", "return Option.fromNullable(payload.getMessage());",
                 "the message of what was thrown"),
        function(MODULE + "PanicHookInfo::location", "Option<Location> location()", "return Option.fromNullable(Location.of(payload));",
                 "None where Java kept no stack"),
    ],
    "Location": [
        function(PLACE + "::caller", "static Location caller()", "return of(new Throwable());", "a reference to a Java value is the value"),
        function(PLACE + "::file", "String file()", "return file;"),
        function(PLACE + "::line", "int line()", "return line;"),
        trait("core::clone::Clone::clone", "Location clone()", "return this;"),
        trait("core::cmp::PartialEq::eq", "boolean eq(Location other)", "return line == other.line && file.equals(other.file);"),
        trait("core::cmp::Ord::cmp", "Ordering cmp(Location other)", "Ordering files = Str.cmp(file, other.file);\n        return files != Ordering.Equal ? files : I32.cmp(line, other.line);"),
    ],
}


def body(name):
    return "".join(member.java() for member in MEMBERS[name]).rstrip("\n")


def classes(items):
    def tag(path, *traits, missing=None):
        return families.rust_tag([path] + [identifier for of in traits for identifier in families.impl_ids(items, path, (of,), (of,))], "", missing)

    return {
        "Panics": HEAD + f"""import dev.rjc.runtime.Result;
import dev.rjc.runtime.support.PanicHook;
import dev.rjc.upstream.Rust;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Functions of Rust's module {{@code std::panic}}. A panic is whatever Java code throws, errors of the JVM included.
 *
 * <p>The panic hook is Java's default {{@link Thread.UncaughtExceptionHandler}}, so a hook also hears of what ends a thread or the
 * program. As in Rust it hears of a panic that is caught: unless the program sets another hook, it prints it.
 */
public final class Panics {{
    private Panics() {{}}

    /** A hook of {{@link #setHook}} as Java knows it. */
    private static final class Handler implements Thread.UncaughtExceptionHandler {{
        private final Consumer<PanicHookInfo> hook;

        Handler(Consumer<PanicHookInfo> hook) {{
            this.hook = hook;
        }}

        @Override public void uncaughtException(Thread thread, Throwable thrown) {{
            PanicHook.run(() -> hook.accept(new PanicHookInfo(thrown)));
        }}
    }}

    private static void quiet() {{
        if (PanicHook.running()) throw new Panic("cannot modify the panic hook from a panicking thread");
    }}

    /** The hook of a program that set none: the text that Java prints. */
    private static void print(PanicHookInfo info) {{
        synchronized (System.err) {{
            System.err.print("Exception in thread \\"" + Thread.currentThread().getName() + "\\" ");
            info.payload().printStackTrace();
        }}
    }}

    /** The same Throwable, as one that javac lets a method throw. */
    @SuppressWarnings("unchecked") private static <X extends Throwable> X any(Throwable thrown) throws X {{
        throw (X) Objects.requireNonNull(thrown);
    }}

{body("Panics")}

    /** {{@link #catchUnwind(Supplier)}} for a body without a value, which is {{@code ()}} in Rust. */
    public static Result<Tuple0, Throwable> catchUnwind(Runnable f) {{
        return catchUnwind(() -> {{
            f.run();
            return Tuple0.UNIT;
        }});
    }}
}}
""",
        "PanicHookInfo": HEAD + f"""import dev.rjc.runtime.Option;
import dev.rjc.upstream.Rust;

/** Rust's {{@code {MODULE}PanicHookInfo}}: what the hook of {{@link Panics#setHook}} hears of a panic. */
{tag(MODULE + "PanicHookInfo", "core::fmt::Display")}
public final class PanicHookInfo {{
    private final Throwable payload;

    PanicHookInfo(Throwable payload) {{
        this.payload = payload;
    }}

{body("PanicHookInfo")}

    /** The text, as Rust's {{@code Display}} prints it: the place, and the message if there is one. */
    @Override public String toString() {{
        Location place = Location.of(payload);
        String message = payload.getMessage();
        return "panicked at " + (place == null ? "an unknown place" : place) + (message == null ? "" : ":\\n" + message);
    }}
}}
""",
        "Location": HEAD + f"""import dev.rjc.upstream.Rust;

/**
 * Rust's {{@code {PLACE}}}: a place in the program's source, as the JVM keeps it for a stack trace. The file has the path of its
 * package, such as {{@code app/Main.java}}. Java keeps no column, so two places of one line are the same here.
 */
{tag(PLACE, "core::clone::Clone", "core::marker::Copy", "core::cmp::PartialEq", "core::cmp::Eq", "core::cmp::Ord", "core::hash::Hash", "core::fmt::Display",
     missing={"#column": "the JVM keeps no column of a call", "#file_as_c_str": "java class: CStr"})}
public final class Location {{
    private final String file;
    private final int line;         // 0: not known

    private Location(String file, int line) {{
        this.file = file;
        this.line = line;
    }}

    /** Where the program made this, as Rust's: a method of the library says where it was called. Null: Java kept no stack. Not a Rust function. */
    public static Location of(Throwable made) {{
        for (StackTraceElement at : made.getStackTrace()) {{
            String type = at.getClassName();
            if (library(type)) continue;
            String folder = type.substring(0, type.lastIndexOf('.') + 1).replace('.', '/');
            String file = at.getFileName() == null ? type.substring(folder.length()) : at.getFileName();
            return new Location(folder + file, Math.max(at.getLineNumber(), 0));
        }}
        return null;
    }}

    private static boolean library(String type) {{
        for (String part : new String[] {{"java.", "javax.", "jdk.", "sun.", "dev.rjc.runtime.", "dev.rjc.rust.alloc.", "dev.rjc.rust.core.", "dev.rjc.rust.primitive.", "dev.rjc.rust.std."}}) {{
            if (type.startsWith(part)) return true;
        }}
        return false;
    }}

{body("Location")}

    @Override public boolean equals(Object other) {{
        return other instanceof Location && eq((Location) other);
    }}

    @Override public int hashCode() {{
        return 31 * file.hashCode() + line;
    }}

    /** The text, as Rust's {{@code Display}} prints it, without the column. */
    @Override public String toString() {{
        return file + ":" + line;
    }}
}}
""",
    }


# ---- tests ---------------------------------------------------------------------------------------------------

# A hook for one case, which counts or keeps what it hears; `old` goes back at the end.
R_HOOK = ("let heard = Arc::new(Mutex::new(Vec::<String>::new())); let h = heard.clone(); let old = panic::take_hook(); "
          "panic::set_hook(Box::new(move |info| { let s = %s; h.lock().unwrap().push(s); })); ")
J_HOOK = "var heard = new java.util.ArrayList<String>(); var old = Panics.takeHook(); Panics.setHook(info -> { heard.add(%s); }); try { "
R_TEXT, J_TEXT = 'info.payload_as_str().unwrap_or("none").to_string()', 'info.payloadAsStr().unwrapOr("none")'
R_END, J_END = "panic::set_hook(old); let heard = heard.lock().unwrap().join(\",\"); ", " } finally { Panics.setHook(old); }"
TEXT = 'fn text(e: Box<dyn std::any::Any + Send>) -> String { if let Some(s) = e.downcast_ref::<&str>() { s.to_string() } else { e.downcast_ref::<String>().unwrap().clone() } }\n\n'

CASES = (
    ("catch_unwind", "a value", "catch_unwind(|| 5).unwrap().to_string()", "return String.valueOf(Panics.catchUnwind(() -> 5).unwrap());"),
    ("catch_unwind", "without a value", "let mut n = 0; let r = catch_unwind(AssertUnwindSafe(|| { n += 1; })); format!(\"{} {}\", r.is_ok(), n)",
     "int[] n = {0}; var r = Panics.catchUnwind(() -> { n[0]++; }); return r.isOk() + \" \" + n[0];"),
    ("catch_unwind", "a panic", "text(catch_unwind(|| { if true { panic!(\"no luck\"); } 5 }).unwrap_err())",
     "return Panics.catchUnwind(() -> { if (true) throw new Panic(\"no luck\"); return 5; }).unwrapErr().getMessage();"),
    ("catch_unwind", "a panic of the library", "text(catch_unwind(|| None::<i32>.expect(\"nothing here\")).unwrap_err())",
     "return Panics.catchUnwind(() -> Option.<Integer>none().expect(\"nothing here\")).unwrapErr().getMessage();"),
    ("catch_unwind", "an index", "let v = vec![1, 2]; let i = std::hint::black_box(2); catch_unwind(|| v[i]).is_err().to_string()",
     "int[] v = {1, 2}; return String.valueOf(Panics.catchUnwind(() -> v[2]).isErr());"),
    ("catch_unwind", "what was done stays", "let mut v = vec![1]; let e = catch_unwind(AssertUnwindSafe(|| { v.push(2); if true { panic!(); } v.push(3); })).is_err(); format!(\"{} {:?}\", e, v)",
     "var v = new java.util.ArrayList<>(java.util.Arrays.asList(1)); var e = Panics.catchUnwind(() -> { v.add(2); if (true) throw new Panic(\"\"); v.add(3); }).isErr(); return e + \" \" + v;"),
    ("catch_unwind", "one inside another", "let r = catch_unwind(|| { let a = catch_unwind(|| { if true { panic!(\"in\"); } 1 }); let s = text(a.unwrap_err()); if true { panic!(\"{} out\", s); } 2 }); text(r.unwrap_err())",
     "var r = Panics.catchUnwind(() -> { var a = Panics.catchUnwind(() -> { if (true) throw new Panic(\"in\"); return 1; }); var s = a.unwrapErr().getMessage(); if (true) throw new Panic(s + \" out\"); return 2; }); return r.unwrapErr().getMessage();"),
    ("resume_unwind", "the same payload", "let e = catch_unwind(|| { if true { panic!(\"first\"); } }).unwrap_err(); text(catch_unwind(AssertUnwindSafe(|| { panic::resume_unwind(e); })).unwrap_err())",
     "var e = Panics.catchUnwind(() -> { if (true) throw new Panic(\"first\"); }).unwrapErr(); var f = Panics.catchUnwind(() -> Panics.resumeUnwind(e)).unwrapErr(); return e == f ? f.getMessage() : \"another\";"),
    ("resume_unwind", "not caught", "let e = catch_unwind(|| { if true { panic!(\"first\"); } }).unwrap_err(); panic::resume_unwind(e)",
     "var e = Panics.catchUnwind(() -> { if (true) throw new Panic(\"first\"); }).unwrapErr(); return Panics.resumeUnwind(e);"),
    ("resume_unwind", "from a thread", "let t = thread::spawn(|| { if true { panic!(\"there\"); } }); let e = t.join().unwrap_err(); text(catch_unwind(AssertUnwindSafe(|| { panic::resume_unwind(e); })).unwrap_err())",
     "var t = Threads.spawn(() -> { if (true) throw new Panic(\"there\"); }); var e = t.join().unwrapErr(); return Panics.catchUnwind(() -> Panics.resumeUnwind(e)).unwrapErr().getMessage();"),
    ("resume_unwind", "the hook does not hear of it", R_HOOK % R_TEXT + "let e = catch_unwind(|| { if true { panic!(\"a\"); } }).unwrap_err(); let e = catch_unwind(AssertUnwindSafe(|| { panic::resume_unwind(e); })).unwrap_err(); let t = thread::spawn(|| { panic::resume_unwind(e); }); let _ = t.join(); let _ = catch_unwind(|| { if true { panic!(\"b\"); } }); " + R_END + "heard",
     J_HOOK % J_TEXT + "var e = Panics.catchUnwind(() -> { if (true) throw new Panic(\"a\"); }).unwrapErr(); Panics.catchUnwind(() -> Panics.resumeUnwind(e)); Threads.spawn(() -> Panics.resumeUnwind(e)).join(); Panics.catchUnwind(() -> { if (true) throw new Panic(\"b\"); }); return String.join(\",\", heard);" + J_END),
    ("panic_any", "a number", "let e = catch_unwind(|| { if true { panic::panic_any(5); } }).unwrap_err(); format!(\"{:?}\", e.downcast_ref::<i32>())",
     "var e = Panics.catchUnwind(() -> { if (true) Panics.panicAny(5); }).unwrapErr(); return d(Option.some(((Panic) e).payload()));"),
    ("panic_any", "what the hook hears", R_HOOK % R_TEXT + "let _ = catch_unwind(|| { if true { panic::panic_any(5); } }); let _ = catch_unwind(|| { if true { panic::panic_any(String::from(\"owned\")); } }); " + R_END + "heard",
     J_HOOK % J_TEXT + "Panics.catchUnwind(() -> { if (true) Panics.panicAny(5); }); Panics.catchUnwind(() -> { if (true) Panics.panicAny(\"owned\"); }); return String.join(\",\", heard);" + J_END),
    ("set_hook", "each panic once", R_HOOK % R_TEXT + "let _ = catch_unwind(|| { let _ = catch_unwind(|| { if true { panic!(\"in\"); } }); if true { panic!(\"out\"); } }); let _ = thread::spawn(|| { if true { panic!(\"thread\"); } }).join(); let _ = catch_unwind(|| 1); " + R_END + "heard",
     J_HOOK % J_TEXT + "Panics.catchUnwind(() -> { Panics.catchUnwind(() -> { if (true) throw new Panic(\"in\"); }); if (true) throw new Panic(\"out\"); }); Threads.spawn(() -> { if (true) throw new Panic(\"thread\"); }).join(); Panics.catchUnwind(() -> 1); return String.join(\",\", heard);" + J_END),
    ("set_hook", "a scope that panics", R_HOOK % R_TEXT + "let _ = catch_unwind(|| thread::scope(|s| { s.spawn(|| { if true { panic!(\"in\"); } }); })); " + R_END + "heard",
     J_HOOK % J_TEXT + "Panics.catchUnwind(() -> Threads.scope(s -> { s.spawn(() -> { if (true) throw new Panic(\"in\"); }); return 1; })); return String.join(\",\", heard);" + J_END),
    ("set_hook", "panicking", R_HOOK % "thread::panicking().to_string()" + "let a = thread::panicking(); let _ = catch_unwind(|| { if true { panic!(); } }); let b = thread::panicking(); " + R_END + "format!(\"{} {} {}\", a, heard, b)",
     J_HOOK % "String.valueOf(Threads.panicking())" + "var a = Threads.panicking(); Panics.catchUnwind(() -> { if (true) throw new Panic(\"\"); }); return a + \" \" + String.join(\",\", heard) + \" \" + Threads.panicking();" + J_END),
    ("set_hook", "a plain Java thread", "\"plain\".to_string()",
     J_HOOK % J_TEXT + "var t = new java.lang.Thread(() -> { throw new IllegalStateException(\"plain\"); }); t.start(); try { t.join(); } catch (InterruptedException e) { } return String.join(\",\", heard);" + J_END),
    ("set_hook", "in a hook", "\"cannot modify the panic hook from a panicking thread\".to_string()",
     "var heard = new java.util.ArrayList<String>(); var old = Panics.takeHook(); Panics.setHook(info -> { try { Panics.setHook(i -> { }); } catch (Panic p) { heard.add(p.getMessage()); } }); try { Panics.catchUnwind(() -> { if (true) throw new Panic(\"\"); }); return String.join(\",\", heard);" + J_END),
    ("take_hook", "to call it from another", R_HOOK % R_TEXT + "let first = panic::take_hook(); panic::set_hook(Box::new(move |info| { first(info); first(info); })); let _ = catch_unwind(|| { if true { panic!(\"a\"); } }); " + R_END + "heard",
     J_HOOK % J_TEXT + "var first = Panics.takeHook(); Panics.setHook(info -> { first.accept(info); first.accept(info); }); Panics.catchUnwind(() -> { if (true) throw new Panic(\"a\"); }); return String.join(\",\", heard);" + J_END),
    ("PanicHookInfo::payload", "a number", R_HOOK % "info.payload().downcast_ref::<i32>().unwrap().to_string()" + "let _ = catch_unwind(|| { if true { panic::panic_any(7); } }); " + R_END + "heard",
     J_HOOK % "String.valueOf(((Panic) info.payload()).payload())" + "Panics.catchUnwind(() -> { if (true) Panics.panicAny(7); }); return String.join(\",\", heard);" + J_END),
    ("PanicHookInfo::location", "where the library was called", R_HOOK % "(info.location().unwrap().file() == file!() && info.location().unwrap().line() > 0).to_string()" + "let _ = catch_unwind(|| None::<i32>.unwrap()); " + R_END + "heard",
     J_HOOK % "String.valueOf(info.location().unwrap().file().equals(\"dev/rjc/rust/RustPanicTest.java\") && info.location().unwrap().line() > 0)" + "Panics.catchUnwind(() -> Option.<Integer>none().unwrap()); return String.join(\",\", heard);" + J_END),
    ("PanicHookInfo::location", "Display", R_HOOK % "info.to_string().replace(&info.location().unwrap().to_string(), \"HERE\").replace(\"\\n\", \"/\")" + "let _ = catch_unwind(|| { if true { panic!(\"a\"); } }); let _ = catch_unwind(|| { if true { panic::panic_any(5); } }); " + R_END + "heard",
     J_HOOK % "info.toString().replace(info.location().unwrap().toString(), \"HERE\").replace(\"\\n\", \"/\")" + "Panics.catchUnwind(() -> { if (true) throw new Panic(\"a\"); }); Panics.catchUnwind(() -> { if (true) Panics.panicAny(5); }); return String.join(\",\", heard);" + J_END),
)
PLACES = (
    ("caller", "this file", "let a = Location::caller(); (a.file() == file!() && a.line() == line!()).to_string()",
     "var a = Location.caller(); return String.valueOf(a.file().equals(\"dev/rjc/rust/RustPanicTest.java\") && a.line() == new Throwable().getStackTrace()[0].getLineNumber());"),
    ("caller", "Display starts with file and line", "let a = Location::caller(); a.to_string().starts_with(&format!(\"{}:{}\", a.file(), a.line())).to_string()",
     "var a = Location.caller(); return String.valueOf(a.toString().startsWith(a.file() + \":\" + a.line()));"),
    ("line", "order", "let a = Location::caller();\nlet b = Location::caller(); format!(\"{:?} {:?} {} {}\", a.cmp(b), b.cmp(&a.clone()), a == b, a == a)",
     "var a = Location.caller();\nvar b = Location.caller(); return a.cmp(b) + \" \" + b.cmp(a.clone()) + \" \" + a.eq(b) + \" \" + a.equals(a);"),
)
HELPERS = """
    /** The cases panic on purpose: nothing is printed for them, as the Rust program does. */
    @org.junit.jupiter.api.BeforeAll static void quiet() {
        Thread.setDefaultUncaughtExceptionHandler((thread, thrown) -> { });
    }

    @org.junit.jupiter.api.AfterAll static void loud() {
        Thread.setDefaultUncaughtExceptionHandler(null);
    }

    /** The hook of a program that set none prints what Java prints, and setting it again changes nothing. */
    @org.junit.jupiter.api.Test void printsWithoutAHook() {
        var handler = Thread.getDefaultUncaughtExceptionHandler();
        var err = System.err;
        var bytes = new java.io.ByteArrayOutputStream();
        Thread.setDefaultUncaughtExceptionHandler(null);
        System.setErr(new java.io.PrintStream(bytes));
        try {
            Panics.catchUnwind(() -> { throw new Panic("first"); });
            Panics.setHook(Panics.takeHook());
            Panics.catchUnwind(() -> { throw new Panic("second"); });
        } finally {
            System.setErr(err);
            Thread.setDefaultUncaughtExceptionHandler(handler);
        }
        String start = "Exception in thread \\"" + Thread.currentThread().getName() + "\\" " + Panic.class.getName() + ": ";
        String[] printed = bytes.toString().split("\\\\R");
        assertEquals(start + "first", printed[0]);
        assertEquals(1, java.util.Arrays.stream(printed).filter((start + "second")::equals).count());
    }
"""
TABLE = generate_cases.Table(
    TEST, VECTORS, [Case(prefix + name, label, rust, java) for prefix, cases in ((MODULE, CASES), (PLACE + "::", PLACES)) for name, label, rust, java in cases],
    "Runs std::panic (tools/generators/generate_panic.py).",
    rust_prelude="use std::panic::{self, Location};\nuse std::sync::{Arc, Mutex};\nuse std::thread;\n\n" + TEXT, java_helpers=HELPERS)


class Generated:
    """What tools/generate_families.py needs."""

    def __init__(self, items):
        everything = [member for members in MEMBERS.values() for member in members]
        generate_cases.check_usable(items, everything)
        self.files = {TEST: TABLE.test_class(), **{JAVA / f"{name}.java": text for name, text in classes(items).items()}}
        self.rust_types = {"Panics": MODULE + "Panics", "PanicHookInfo": MODULE + "PanicHookInfo", "Location": PLACE}
        self.count = self.rules = len(everything)
        self.classes = len(MEMBERS)
        self.rows, self.types = [], ()

    def rust_program(self):
        return TABLE.rust_programs()
