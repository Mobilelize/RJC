"""Generate std::backtrace: Backtrace and BacktraceStatus.

Source, rust-src 1.94.1: std/src/backtrace.rs (BacktraceStatus 116, Debug for Backtrace 175, enabled 253, capture 292,
force_capture 311, disabled 319, status 363, Display 382).

On the JVM a captured Backtrace holds the frames of the Java stack, from the caller of capture or force_capture on, as Rust's
starts at the frame after its own. Rust leaves the text of the frames to the platform, and so does this form: each frame prints
its class, method, file and line in Rust's short layout. Whether capture captures follows Rust's rule exactly:
RUST_LIB_BACKTRACE, else RUST_BACKTRACE, set and not "0", read once for the process. Unsupported never happens on the JVM.
frames is unstable in Rust and not here.

Called by tools/generate_families.py; it has no command line of its own.
"""

import generate_cases
from generate_cases import Case, Member
import generate_families as families

JAVA = families.JAVA
TEST = families.TEST.with_name("RustBacktraceTest.java")
VECTORS = families.VECTORS.with_name("rust-backtrace.tsv")
TRACE, STATUS = "std::backtrace::Backtrace", "std::backtrace::BacktraceStatus"
FRAMES = "the frames are those of the Java stack"


def trace_members():
    def own(name, declaration, body, adapted=""):
        return Member((f"{TRACE}::{name}",), f"public {declaration}", body, adapted)

    return [
        own("capture", "static Backtrace capture()", "return enabled() ? new Backtrace(BacktraceStatus.Captured, frames(\"capture\")) : DISABLED;", FRAMES),
        own("force_capture", "static Backtrace forceCapture()", "return new Backtrace(BacktraceStatus.Captured, frames(\"forceCapture\"));", FRAMES),
        own("disabled", "static Backtrace disabled()", "return DISABLED;"),
        own("status", "BacktraceStatus status()", "return status;"),
        Member(("core::fmt::Debug::fmt",), "@Override public Result<Tuple0, FmtError> debug(Formatter f)", """if (status != BacktraceStatus.Captured) return f.writeStr(status == BacktraceStatus.Disabled ? "<disabled>" : "<unsupported>");
        var written = f.writeStr("Backtrace ");
        if (written.isErr()) return written;
        var list = f.debugList();
        for (StackTraceElement frame : frames) list.entry(new Frame(frame));
        return list.finish();""", FRAMES, TRACE),
        Member(("core::fmt::Display::fmt",), "@Override public Result<Tuple0, FmtError> display(Formatter f)", """if (status != BacktraceStatus.Captured) return f.writeStr(status == BacktraceStatus.Disabled ? "disabled backtrace" : "unsupported backtrace");
        var text = new StringBuilder();
        for (int index = 0; index < frames.length; index++) {
            StackTraceElement frame = frames[index];
            text.append(String.format("%4d: %s.%s", index, frame.getClassName(), frame.getMethodName())).append('\\n');
            if (frame.getFileName() != null) text.append("             at ").append(frame.getFileName()).append(':').append(frame.getLineNumber()).append('\\n');
        }
        return f.writeStr(text.toString());""", FRAMES, TRACE),
    ]


def status_members():
    return [
        Member(("core::cmp::PartialEq::eq",), "public boolean eq(BacktraceStatus other)", "return this == other;", "", STATUS),
        Member(("core::cmp::PartialEq::ne",), "public boolean ne(BacktraceStatus other)", "return this != other;", "", STATUS),
        Member(("core::fmt::Debug::fmt",), "@Override public Result<Tuple0, FmtError> debug(Formatter f)", "return f.writeStr(name());", "", STATUS),
    ]


def trace_class(items):
    impls = families.impl_ids(items, TRACE, ("core::fmt::Debug", "core::fmt::Display"), ("core::fmt::Debug", "core::fmt::Display"))
    return f"""{families.HEADER}package dev.rjc.rust;

import dev.rjc.upstream.Rust;
import java.util.Arrays;

/**
 * Rust's {{@code {TRACE}}}: the stack of the current thread when it was made, or why it was not. {{@link #capture}} captures
 * only when the environment asks for it, as in Rust; {{@link #forceCapture}} always. On the JVM the frames are those of the Java
 * stack, from the caller of the capture on; Rust leaves their text to the platform too.
 */
{families.rust_tag([TRACE] + impls)}
public final class Backtrace implements Debug, Display {{
    private static final Backtrace DISABLED = new Backtrace(BacktraceStatus.Disabled, new StackTraceElement[0]);
    /** Rust reads the environment once for the process: 0 not yet, 1 no, 2 yes. */
    private static volatile int enabled;

    private final BacktraceStatus status;
    private final StackTraceElement[] frames;

    private Backtrace(BacktraceStatus status, StackTraceElement[] frames) {{
        this.status = status;
        this.frames = frames;
    }}

    private static boolean enabled() {{
        int known = enabled;
        if (known != 0) return known == 2;
        String set = System.getenv("RUST_LIB_BACKTRACE");
        if (set == null) set = System.getenv("RUST_BACKTRACE");
        boolean yes = set != null && !set.equals("0");
        enabled = yes ? 2 : 1;
        return yes;
    }}

    /** The stack from the caller of the named method of this class on. */
    private static StackTraceElement[] frames(String method) {{
        StackTraceElement[] all = new Throwable().getStackTrace();
        int start = 0;
        while (start < all.length && !(all[start].getClassName().equals(Backtrace.class.getName()) && all[start].getMethodName().equals(method))) start++;
        return start < all.length ? Arrays.copyOfRange(all, start + 1, all.length) : all;
    }}

    /** One frame, printed as Rust prints a symbol for Debug. */
    private static final class Frame implements Debug {{
        private final StackTraceElement frame;

        Frame(StackTraceElement frame) {{
            this.frame = frame;
        }}

        @Override public Result<Tuple0, FmtError> debug(Formatter f) {{
            String file = frame.getFileName() == null ? "" : ", file: \\"" + frame.getFileName() + "\\"";
            String line = frame.getLineNumber() < 0 ? "" : ", line: " + frame.getLineNumber();
            return f.writeStr("{{ fn: \\"" + frame.getClassName() + "." + frame.getMethodName() + "\\"" + file + line + " }}");
        }}
    }}

{"".join(member.java() for member in trace_members())}    /** As Rust's {{@code Display}} prints it. */
    @Override public String toString() {{
        return Fmt.display(this).toString();
    }}
}}
"""


def status_class(items):
    impls = families.impl_ids(items, STATUS, ("core::cmp::PartialEq", "core::cmp::Eq", "core::fmt::Debug"), ("core::cmp::PartialEq", "core::cmp::Eq", "core::fmt::Debug"))
    return f"""{families.HEADER}package dev.rjc.rust;

import dev.rjc.upstream.Rust;

/** Rust's {{@code {STATUS}}}: whether a {{@link Backtrace}} was captured, and why not. */
{families.rust_tag([STATUS] + impls)}
public enum BacktraceStatus implements Debug {{
    /** Capturing is not supported here. Not on the JVM. */
    @Rust("{STATUS}::Unsupported")
    Unsupported,
    /** RUST_LIB_BACKTRACE or RUST_BACKTRACE turned it off, or it was made by {{@code disabled}}. */
    @Rust("{STATUS}::Disabled")
    Disabled,
    /** The frames are there. */
    @Rust("{STATUS}::Captured")
    Captured;

{"".join(member.java() for member in status_members())}}}
"""


RUST_PRELUDE = """use std::backtrace::{Backtrace, BacktraceStatus};

fn wanted() -> bool {
    match std::env::var("RUST_LIB_BACKTRACE") {
        Ok(s) => s != "0",
        Err(_) => matches!(std::env::var("RUST_BACKTRACE"), Ok(s) if s != "0"),
    }
}

"""

JAVA_HELPERS = """
    private static boolean wanted() {
        String set = System.getenv("RUST_LIB_BACKTRACE");
        if (set == null) set = System.getenv("RUST_BACKTRACE");
        return set != null && !set.equals("0");
    }
"""


def cases():
    table = [
        (f"{TRACE}::disabled", "its texts", 'let b = Backtrace::disabled(); format!("{} {:?} {:?}", b, b, b.status())',
         'var b = Backtrace.disabled(); return Fmt.format("{} {:?} {:?}", b, b, b.status()).toString();'),
        (f"{TRACE}::force_capture", "frames", 'let b = Backtrace::force_capture(); format!("{:?} {}", b.status(), !b.to_string().is_empty() && format!("{:?}", b).starts_with("Backtrace ["))',
         'var b = Backtrace.forceCapture(); return Fmt.format("{:?} ", b.status()) + "" + (!b.toString().isEmpty() && Fmt.format("{:?}", b).toString().startsWith("Backtrace ["));'),
        (f"{TRACE}::capture", "as the environment asks", 'let b = Backtrace::capture(); (b.status() == if wanted() { BacktraceStatus::Captured } else { BacktraceStatus::Disabled }).to_string()',
         'var b = Backtrace.capture(); return "" + b.status().eq(wanted() ? BacktraceStatus.Captured : BacktraceStatus.Disabled);'),
        (f"{TRACE}::status", "of each", 'format!("{:?} {:?}", Backtrace::disabled().status(), Backtrace::force_capture().status())',
         'return Fmt.format("{:?} {:?}", Backtrace.disabled().status(), Backtrace.forceCapture().status()).toString();'),
        ("core::cmp::PartialEq::eq", "statuses", 'format!("{} {} {}", BacktraceStatus::Disabled == BacktraceStatus::Disabled, BacktraceStatus::Disabled == BacktraceStatus::Captured, BacktraceStatus::Unsupported != BacktraceStatus::Captured)',
         'return BacktraceStatus.Disabled.eq(BacktraceStatus.Disabled) + " " + BacktraceStatus.Disabled.eq(BacktraceStatus.Captured) + " " + BacktraceStatus.Unsupported.ne(BacktraceStatus.Captured);'),
    ]
    return [Case(*case) for case in table]


TABLE = generate_cases.Table(TEST, VECTORS, cases(), "Runs Backtrace (tools/generators/generate_backtrace.py).",
                             rust_prelude=RUST_PRELUDE, java_helpers=JAVA_HELPERS)


class Generated:
    """What tools/generate_families.py needs."""

    def __init__(self, items):
        everything = trace_members() + status_members()
        generate_cases.check_usable(items, everything)
        self.vectors = VECTORS
        self.files = {TEST: TABLE.test_class(), JAVA / "Backtrace.java": trace_class(items), JAVA / "BacktraceStatus.java": status_class(items)}
        self.rust_types = {"Backtrace": TRACE, "BacktraceStatus": STATUS}
        self.count = self.rules = len(everything)
        self.classes = 2
        self.rows, self.types = [], ()

    def rust_program(self):
        return TABLE.rust_programs()
