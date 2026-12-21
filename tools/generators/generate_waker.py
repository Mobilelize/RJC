"""Generate the wakers of core::task: Waker, Context, and alloc's Wake trait that makes a Waker of an Arc.

Source, rust-src 1.94.1: core/src/task/wake.rs (Context::from_waker, waker; Waker::wake, wake_by_ref, will_wake 478,
noop 567, Clone, Drop) and alloc/src/task.rs (Wake 90, From<Arc<W>> for Waker 109).

A Java Waker holds the Arc of a value whose class implements Wake, or nothing for Waker::noop (one shared value that waking or dropping leaves as it is): the safe ways Rust has to
make one. Waker::new, from_raw (unsafe), data and vtable (raw pointers) are not here. As in Rust, wake gives the Arc to
the Wake value, which ends it with Mem.drop unless it keeps it; dropping the Waker ends its Arc.
will_wake is Rust's comparison of the data pointer and the vtable: the same Arc, or two noop wakers.

The snapshot has no row for From<Arc<W>> for Waker: rustdoc lists it in alloc, an impl of core's trait for core's type,
and the snapshot extraction does not take such rows. Its member names the trait function and the type.
Called by tools/generate_families.py; it has no command line of its own.
"""

import generate_cases
from generate_cases import Case, Member
import generate_families as families

JAVA = families.JAVA
TEST = families.TEST.with_name("RustWakerTest.java")
VECTORS = families.VECTORS.with_name("rust-waker.tsv")
WAKER, CONTEXT, WAKE = "core::task::Waker", "core::task::Context", "alloc::task::Wake"
ARC_SELF = "self: Arc<Self> is the Arc of the value, passed to the value's method"
MOVED = "use of a moved value: the Waker was woken or dropped"


def waker_members():
    def own(name, declaration, body, adapted=""):
        return Member((f"{WAKER}::{name}",), f"public {declaration}", body, adapted)

    return [
        Member(("core::convert::From::from",), "public static <W extends Wake<W>> Waker from(Arc<W> waker)", "return new Waker(Objects.requireNonNull(waker));",
               "From<Arc<W>> for W: Wake, which the snapshot does not list (see the generator)", WAKER, "Arc<W>"),
        own("noop", "static Waker noop()", "return NOOP;", "the &'static Waker is the one Java value"),
        own("wake", "void wake()", "if (this == NOOP) return;\n        Arc<?> taken = held();\n        handle = null;\n        moved = true;\n        if (taken != null) wake(taken);"),
        own("wake_by_ref", "void wakeByRef()", "Arc<?> held = held();\n        if (held != null) wakeByRef(held);"),
        own("will_wake", "boolean willWake(Waker other)", "Arc<?> mine = held(), theirs = other.held();\n"
            "        return mine == null ? theirs == null : theirs != null && same(mine, theirs);"),
        Member(("core::clone::Clone::clone",), "public Waker clone()", "Arc<?> held = held();\n        return new Waker(held == null ? null : held.clone());", "", WAKER),
    ]


def context_members():
    return [
        Member((f"{CONTEXT}::from_waker",), "public static Context fromWaker(Waker waker)", "return new Context(Objects.requireNonNull(waker));", "a &Waker is the Java value"),
        Member((f"{CONTEXT}::waker",), "public Waker waker()", "return waker;", "a &Waker is the Java value"),
    ]


def waker_class(items):
    impls = families.impl_ids(items, WAKER, ("core::clone::Clone", "core::ops::Drop"), ("core::clone::Clone", "core::ops::Drop"))
    missing = {"#new": "unsafe: its safety conditions are not proven here", "#from_raw": "unsafe: its safety conditions are not proven here",
               "#data": "a raw pointer", "#vtable": "a table of raw function pointers"}
    return f"""{families.HEADER}package dev.rjc.rust;

import dev.rjc.runtime.support.Counted;
import dev.rjc.upstream.Rust;
import java.util.Objects;

/**
 * Rust's {{@code {WAKER}}}: what wakes a task. {{@link #from}} makes one of the Arc of a value whose class implements
 * {{@link Wake}}; {{@link #noop}} wakes nothing. Each Waker holds a count of its Arc, which {{@link Mem#drop}} ends.
 */
{families.rust_tag([WAKER] + impls, "", missing)}
public final class Waker implements Counted {{
    private static final Waker NOOP = new Waker(null);

    private Arc<?> handle;      // null: noop, or woken or dropped when moved
    private boolean moved;

    private Waker(Arc<?> handle) {{
        this.handle = handle;
    }}

    private Arc<?> held() {{
        if (moved) throw new Panic("{MOVED}");
        return handle;
    }}

    @SuppressWarnings({{"unchecked", "rawtypes"}})
    private static void wake(Arc<?> arc) {{
        ((Wake) arc.get()).wake((Arc) arc);
    }}

    @SuppressWarnings({{"unchecked", "rawtypes"}})
    private static boolean same(Arc<?> one, Arc<?> other) {{
        return Arc.ptrEq((Arc) one, (Arc) other);
    }}

    @SuppressWarnings({{"unchecked", "rawtypes"}})
    private static void wakeByRef(Arc<?> arc) {{
        ((Wake) arc.get()).wakeByRef((Arc) arc);
    }}

{"".join(member.java() for member in waker_members())}    /** The end of this Waker, which {{@link Mem#drop}} calls: it ends its count of the Arc. Not a Rust function. */
    @Override public void dropped() {{
        if (this == NOOP) return;
        Arc<?> held = held();
        handle = null;
        moved = true;
        if (held != null) held.dropped();
    }}
}}
"""


def context_class(items):
    return f"""{families.HEADER}package dev.rjc.rust;

import dev.rjc.upstream.Rust;
import java.util.Objects;

/** Rust's {{@code {CONTEXT}}}: what a future's poll is given, which is its Waker. */
{families.rust_tag([CONTEXT])}
public final class Context {{
    private final Waker waker;

    private Context(Waker waker) {{
        this.waker = waker;
    }}

{"".join(member.java() for member in context_members())}}}
"""


def wake_interface():
    return f"""{families.HEADER}package dev.rjc.rust;

import dev.rjc.upstream.Rust;

/**
 * Rust's {{@code {WAKE}}}: a value that a {{@link Waker}} wakes. A class of the program implements it with itself as
 * {{@code W}}, and {{@code Waker.from(arc)}} makes a Waker of an Arc of it.
 */
@Rust("{WAKE}")
public interface Wake<W extends Wake<W>> {{
    /**
     * {{@code {WAKE}::wake}}: wakes the task. The Arc is given to this method, which ends it with Mem.drop unless it keeps it.
     */
    @Rust(value = "{WAKE}::wake", part = "Self", adapted = "{ARC_SELF}")
    void wake(Arc<W> self);

    /**
     * {{@code {WAKE}::wake_by_ref}}: wakes the task without taking the Arc. Rust's default wakes a clone.
     */
    @Rust(value = "{WAKE}::wake_by_ref", part = "Self", adapted = "{ARC_SELF}")
    default void wakeByRef(Arc<W> self) {{
        wake(self.clone());
    }}
}}
"""


RUST_PRELUDE = """use std::{sync::{Arc, atomic::{AtomicUsize, Ordering::SeqCst}}, task::{Context, Wake, Waker}};

struct Flag(AtomicUsize);

impl Wake for Flag {
    fn wake(self: Arc<Self>) {
        self.0.fetch_add(1, SeqCst);
    }
}

fn flag() -> Arc<Flag> {
    Arc::new(Flag(AtomicUsize::new(0)))
}

"""

JAVA_HELPERS = """
    private static final class Flag implements Wake<Flag> {
        int count;

        @Override public void wake(Arc<Flag> self) {
            self.get().count++;
            Mem.drop(self);
        }
    }

    private static Arc<Flag> flag() {
        return new Arc<>(new Flag());
    }
"""


def cases():
    table = [
        (f"{WAKER}::wake", "counts",
         "let f = flag(); let w = Waker::from(f.clone()); w.wake_by_ref(); let c = w.clone(); w.wake(); format!(\"{} {}\", f.0.load(SeqCst), Arc::strong_count(&f))",
         "var f = flag(); var w = Waker.from(f.clone()); w.wakeByRef(); var c = w.clone(); w.wake(); return f.get().count + \" \" + Arc.strongCount(f);"),
        (f"{WAKER}::wake", "used again", "panic!()", "var w = Waker.from(flag()); w.wake(); w.wakeByRef(); return \"\";"),
        (f"{WAKER}::will_wake", "each kind",
         "let f = flag(); let w = Waker::from(f.clone()); let c = w.clone(); let g = Waker::from(flag()); "
         "format!(\"{} {} {} {}\", w.will_wake(&c), w.will_wake(&g), Waker::noop().will_wake(&Waker::noop().clone()), w.will_wake(Waker::noop()))",
         "var f = flag(); var w = Waker.from(f.clone()); var c = w.clone(); var g = Waker.from(flag()); "
         "return w.willWake(c) + \" \" + w.willWake(g) + \" \" + Waker.noop().willWake(Waker.noop().clone()) + \" \" + w.willWake(Waker.noop());"),
        ("core::ops::Drop::drop", "ends the Arc",
         "let f = flag(); let w = Waker::from(f.clone()); let n = Arc::strong_count(&f); drop(w); format!(\"{} {}\", n, Arc::strong_count(&f))",
         "var f = flag(); var w = Waker.from(f.clone()); var n = Arc.strongCount(f); Mem.drop(w); return n + \" \" + Arc.strongCount(f);"),
        (f"{WAKER}::noop", "wakes nothing", "Waker::noop().wake_by_ref(); let c = Waker::noop().clone(); c.wake(); \"done\".to_string()",
         "Waker.noop().wakeByRef(); var c = Waker.noop().clone(); c.wake(); return \"done\";"),
        (f"{CONTEXT}::from_waker", "wakes", "let f = flag(); let w = Waker::from(f.clone()); let cx = Context::from_waker(&w); cx.waker().wake_by_ref(); f.0.load(SeqCst).to_string()",
         "var f = flag(); var w = Waker.from(f.clone()); var cx = Context.fromWaker(w); cx.waker().wakeByRef(); return \"\" + f.get().count;"),
    ]
    return [Case(*case) for case in table]


TABLE = generate_cases.Table(TEST, VECTORS, cases(), "Runs Waker (tools/generators/generate_waker.py).",
                             rust_prelude=RUST_PRELUDE, java_helpers=JAVA_HELPERS)


class Generated:
    """What tools/generate_families.py needs."""

    def __init__(self, items):
        everything = waker_members() + context_members()
        generate_cases.check_usable(items, everything)
        self.vectors = VECTORS
        self.files = {TEST: TABLE.test_class(), JAVA / "Waker.java": waker_class(items), JAVA / "Context.java": context_class(items),
                      JAVA / "Wake.java": wake_interface()}
        self.rust_types = {"Waker": WAKER, "Context": CONTEXT, "Wake": WAKE}
        self.count = self.rules = len(everything) + 2
        self.classes = 3
        self.rows, self.types = [], ()

    def rust_program(self):
        return TABLE.rust_programs()
