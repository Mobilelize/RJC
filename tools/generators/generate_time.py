"""Generate the clocks of std::time: Instant, SystemTime and SystemTimeError.

Source, rust-src 1.94.1: std/src/time.rs and the two systems under it, std/src/sys/pal/windows/time.rs and
std/src/sys/pal/unix/time.rs.

Rust's clocks differ between systems, and the Java classes follow the system they run on, so that native code and the JVM
give the same result there:

- an Instant holds seconds as a u64 on Windows and as an i64 elsewhere, with nanoseconds;
- a SystemTime is a count of 100 ns since 1601 on Windows, where nothing is before it, and i64 seconds with nanoseconds
  since 1970 elsewhere. Windows drops what is finer than 100 ns, also of a Duration that is added.

Rust takes an Instant that is at most one tick of the Windows counter later than the other as equal in a subtraction. Java
cannot ask for that tick; it is taken as 100 ns, the tick of the 10 MHz counter.

The test cases are a table (tools/generators/generate_cases.py), made from UNIX_EPOCH and from differences, as a clock
never gives the same value twice. A case whose label starts with "Windows" holds for that system alone.
Called by tools/generate_families.py; it has no command line of its own.
"""

import generate_cases
from generate_cases import Case, Member
import generate_families as families

JAVA = families.JAVA
TEST = families.TEST.with_name("RustTimeTest.java")
VECTORS = families.VECTORS.with_name("rust-time.tsv")
INSTANT, SYSTEM, ERROR = "std::time::Instant", "std::time::SystemTime", "std::time::SystemTimeError"
TYPES = {"Instant": INSTANT, "SystemTime": SYSTEM, "SystemTimeError": ERROR}
HEAD = f"{families.HEADER}package dev.rjc.rust;\n\n"
TICK = "on Windows a difference of one tick of the counter counts as none; the tick is taken as 100 ns"
NAMED = "the table of native functions knows a function by its name and parameter count: the parameter is in the name"
ADDED, TAKEN = "overflow when adding duration to instant", "overflow when subtracting duration from instant"

# The sum and the difference of (secs, nanos) and a Duration. before(a, b) orders the seconds.
PLUS = """        long more = duration.asSecs(), total = {secs} + more;
        int sum = {nanos} + duration.subsecNanos();
        if ({less}) return Option.none();
        if (sum >= 1_000_000_000) {{
            sum -= 1_000_000_000;
            if ({last}) return Option.none();
            total++;
        }}
        return Option.some(new {java}(total, sum));"""
MINUS = """        long less = duration.asSecs(), total = {secs} - less;
        int left = {nanos} - duration.subsecNanos();
        if ({more}) return Option.none();
        if (left < 0) {{
            left += 1_000_000_000;
            if ({first}) return Option.none();
            total--;
        }}
        return Option.some(new {java}(total, left));"""


def shared(java, path):
    """What both clocks have: the comparisons, the operators and the copy."""
    def trait(identifier, declaration, body, adapted="", instance=""):
        return Member((identifier,), f"public {declaration}", body, adapted, path, instance)

    return [
        trait("core::ops::Add::add", f"{java} add(Duration other)", f'return checkedAdd(other).expect("{ADDED}");', "", "Add<Duration>"),
        trait("core::ops::Sub::sub", f"{java} sub(Duration other)", f'return checkedSub(other).expect("{TAKEN}");', "", "Sub<Duration>"),
        trait("core::clone::Clone::clone", f"{java} clone()", "return this;"),
        trait("core::cmp::PartialEq::eq", f"boolean eq({java} other)", "return compareTo(other) == 0;"),
        trait("core::cmp::Ord::cmp", f"Ordering cmp({java} other)",
              "int order = compareTo(other);\n        return order < 0 ? Ordering.Less : order > 0 ? Ordering.Greater : Ordering.Equal;"),
    ]


def method(path, name, declaration, body, adapted=""):
    return Member((f"{path}::{name}",), f"public {declaration}", body, adapted)


def indented(text):
    return text.strip()


MEMBERS = {
    "Instant": [
        method(INSTANT, "now", "static Instant now()",
               "long nanos = System.nanoTime() - START;\n        return new Instant(Math.floorDiv(nanos, 1_000_000_000L), (int) Math.floorMod(nanos, 1_000_000_000L));"),
        method(INSTANT, "duration_since", "Duration durationSince(Instant earlier)", "return checkedDurationSince(earlier).unwrapOr(Duration.ZERO);"),
        method(INSTANT, "checked_duration_since", "Option<Duration> checkedDurationSince(Instant earlier)",
               """if (compareTo(earlier) < 0) {
            boolean tick = SystemTime.WINDOWS && Duration.fromNanos(100).cmp(earlier.after(this)) != Ordering.Less;
            return tick ? Option.some(Duration.ZERO) : Option.none();
        }
        return Option.some(after(earlier));""", TICK),
        method(INSTANT, "saturating_duration_since", "Duration saturatingDurationSince(Instant earlier)", "return durationSince(earlier);"),
        method(INSTANT, "elapsed", "Duration elapsed()", "return now().durationSince(this);"),
        method(INSTANT, "checked_add", "Option<Instant> checkedAdd(Duration duration)",
               indented(PLUS.format(java="Instant", secs="secs", nanos="nanos", less="before(total, secs)", last="before(total + 1, total)"))),
        method(INSTANT, "checked_sub", "Option<Instant> checkedSub(Duration duration)",
               indented(MINUS.format(java="Instant", secs="secs", nanos="nanos", more="before(secs, total)", first="before(total, total - 1)"))),
        *shared("Instant", INSTANT),
        Member(("core::ops::Sub::sub",), "public Duration subInstant(Instant other)", "return durationSince(other);", NAMED, INSTANT),
    ],
    "SystemTime": [
        method(SYSTEM, "now", "static SystemTime now()",
               """java.time.Instant now = java.time.Instant.now();
        return WINDOWS ? new SystemTime(EPOCH + now.getEpochSecond() * 10_000_000 + now.getNano() / 100, 0)
                : new SystemTime(now.getEpochSecond(), now.getNano());"""),
        method(SYSTEM, "duration_since", "Result<Duration, SystemTimeError> durationSince(SystemTime earlier)",
               "return compareTo(earlier) < 0 ? Result.err(new SystemTimeError(earlier.after(this))) : Result.ok(after(earlier));"),
        method(SYSTEM, "elapsed", "Result<Duration, SystemTimeError> elapsed()", "return now().durationSince(this);"),
        method(SYSTEM, "checked_add", "Option<SystemTime> checkedAdd(Duration duration)",
               """if (WINDOWS) {
            long count = intervals(duration);
            return count < 0 || whole + count < 0 ? Option.none() : Option.some(new SystemTime(whole + count, 0));
        }
""" + PLUS.format(java="SystemTime", secs="whole", nanos="nanos", less="total < whole", last="total == Long.MAX_VALUE")),
        method(SYSTEM, "checked_sub", "Option<SystemTime> checkedSub(Duration duration)",
               """if (WINDOWS) {
            long count = intervals(duration);
            return count < 0 || whole < count ? Option.none() : Option.some(new SystemTime(whole - count, 0));
        }
""" + MINUS.format(java="SystemTime", secs="whole", nanos="nanos", more="total > whole", first="total == Long.MIN_VALUE")),
        *shared("SystemTime", SYSTEM),
    ],
    "SystemTimeError": [
        method(ERROR, "duration", "Duration duration()", "return duration;"),
        Member(("core::clone::Clone::clone",), "public SystemTimeError clone()", "return this;", "", ERROR),
    ],
}
COPIED = ("core::clone::Clone", "core::marker::Copy", "core::cmp::PartialEq", "core::cmp::Eq", "core::cmp::PartialOrd", "core::cmp::Ord")


def body(name):
    return "".join(member.java() for member in MEMBERS[name]).rstrip("\n")


def classes(items):
    def tag(name, *traits):
        return families.rust_tag([TYPES[name]] + families.impl_ids(items, TYPES[name], traits))

    return {
        "Instant": HEAD + f"""import dev.rjc.runtime.Option;
import dev.rjc.upstream.Rust;

/**
 * Rust's {{@code {INSTANT}}}: a moment of a clock that never goes back, for measuring how long something takes. It is no
 * date, and only the difference between two of them says something. The clock is that of {{@link System#nanoTime}}.
 *
 * <p>As in Rust the limits are those of the system: on Windows nothing is before the start of the clock.
 */
{tag("Instant", *COPIED)}
public final class Instant implements Comparable<Instant> {{
    /** Zero, or the first time if that is negative, which Java allows: the seconds are a u64 on Windows. */
    private static final long START = Math.min(System.nanoTime(), 0);

    private final long secs;        // a u64 on Windows, an i64 elsewhere
    private final int nanos;

    private Instant(long secs, int nanos) {{
        this.secs = secs;
        this.nanos = nanos;
    }}

    private static boolean before(long secs, long other) {{
        return SystemTime.WINDOWS ? Long.compareUnsigned(secs, other) < 0 : secs < other;
    }}

    /** The time from an earlier instant to this one. */
    private Duration after(Instant earlier) {{
        int left = nanos - earlier.nanos;
        return left < 0 ? new Duration(secs - earlier.secs - 1, left + 1_000_000_000) : new Duration(secs - earlier.secs, left);
    }}

{body("Instant")}

    /** Rust's order, as {{@link #cmp}}. */
    @Override public int compareTo(Instant other) {{
        return secs != other.secs ? before(secs, other.secs) ? -1 : 1 : Integer.compare(nanos, other.nanos);
    }}

    @Override public boolean equals(Object other) {{
        return other instanceof Instant && compareTo((Instant) other) == 0;
    }}

    @Override public int hashCode() {{
        return Long.hashCode(secs) * 31 + nanos;
    }}

    @Override public String toString() {{
        return "Instant {{ secs: " + (SystemTime.WINDOWS ? Long.toUnsignedString(secs) : Long.toString(secs)) + ", nanos: " + nanos + " }}";
    }}
}}
""",
        "SystemTime": HEAD + f"""import dev.rjc.runtime.Option;
import dev.rjc.runtime.Result;
import dev.rjc.upstream.Rust;

/**
 * Rust's {{@code {SYSTEM}}}: the time of the system's clock, which may be set and so may go back. {{@link #durationSince}}
 * of {{@link #UNIX_EPOCH}} is the time since 1970.
 *
 * <p>As in Rust it depends on the system. On Windows it counts 100 ns from 1601 on, nothing is before that, and a
 * {{@link Duration}} that is added loses what is finer. Elsewhere it has nanoseconds and reaches 292 billion years in
 * both directions. Java 8 reads the clock in milliseconds, later versions finer.
 */
{tag("SystemTime", *COPIED)}
public final class SystemTime implements Comparable<SystemTime> {{
    static final boolean WINDOWS = System.getProperty("os.name", "").startsWith("Windows");
    /** 1970 on Windows, in 100 ns since 1601. */
    private static final long EPOCH = 11_644_473_600L * 10_000_000;

    /** {{@code {SYSTEM}::UNIX_EPOCH}} and {{@code std::time::UNIX_EPOCH}}: the first moment of 1970, in UTC. */
    @Rust({{"#UNIX_EPOCH", "std::time::UNIX_EPOCH"}})
    public static final SystemTime UNIX_EPOCH = new SystemTime(WINDOWS ? EPOCH : 0, 0);

    private final long whole;       // 100 ns since 1601 on Windows, seconds since 1970 elsewhere
    private final int nanos;        // 0 on Windows

    private SystemTime(long whole, int nanos) {{
        this.whole = whole;
        this.nanos = nanos;
    }}

    /** The time of a file as Java has it. Not a Rust function. */
    public static SystemTime of(java.nio.file.attribute.FileTime time) {{
        java.time.Instant at = time.toInstant();
        return WINDOWS ? new SystemTime(EPOCH + at.getEpochSecond() * 10_000_000 + at.getNano() / 100, 0) : new SystemTime(at.getEpochSecond(), at.getNano());
    }}

    /** This time for a file of Java. Not a Rust function. */
    public java.nio.file.attribute.FileTime fileTime() {{
        long since = whole - (WINDOWS ? EPOCH : 0);
        return java.nio.file.attribute.FileTime.from(WINDOWS ? java.time.Instant.ofEpochSecond(Math.floorDiv(since, 10_000_000L), Math.floorMod(since, 10_000_000L) * 100)
                : java.time.Instant.ofEpochSecond(whole, nanos));
    }}

    /** Whether this is the first time of Windows, which a file cannot have. Not a Rust function. */
    public boolean zero() {{
        return WINDOWS && whole == 0;
    }}

    /** A duration in 100 ns, or -1 if an i64 does not hold it. */
    private static long intervals(Duration duration) {{
        long secs = duration.asSecs();
        if (Long.compareUnsigned(secs, Long.MAX_VALUE / 10_000_000) > 0) return -1;
        long count = secs * 10_000_000 + duration.subsecNanos() / 100;
        return count < 0 ? -1 : count;
    }}

    /** The time from an earlier moment to this one. */
    private Duration after(SystemTime earlier) {{
        long between = whole - earlier.whole;
        if (WINDOWS) return new Duration(between / 10_000_000, (int) (between % 10_000_000) * 100);
        int left = nanos - earlier.nanos;
        return left < 0 ? new Duration(between - 1, left + 1_000_000_000) : new Duration(between, left);
    }}

{body("SystemTime")}

    /** Rust's order, as {{@link #cmp}}. */
    @Override public int compareTo(SystemTime other) {{
        return whole != other.whole ? Long.compare(whole, other.whole) : Integer.compare(nanos, other.nanos);
    }}

    @Override public boolean equals(Object other) {{
        return other instanceof SystemTime && compareTo((SystemTime) other) == 0;
    }}

    @Override public int hashCode() {{
        return Long.hashCode(whole) * 31 + nanos;
    }}

    /** The text, as Rust's {{@code Debug}} prints it on this system. */
    @Override public String toString() {{
        return WINDOWS ? "SystemTime {{ intervals: " + whole + " }}" : "SystemTime {{ tv_sec: " + whole + ", tv_nsec: " + nanos + " }}";
    }}
}}
""",
        "SystemTimeError": HEAD + f"""import dev.rjc.upstream.Rust;

/** Rust's {{@code {ERROR}}}: the other time is later. {{@link #duration}} says by how much. */
{tag("SystemTimeError", "core::clone::Clone", "core::fmt::Display")}
public final class SystemTimeError {{
    private final Duration duration;

    SystemTimeError(Duration duration) {{
        this.duration = duration;
    }}

{body("SystemTimeError")}

    /** The text, as Rust's {{@code Display}} prints it. */
    @Override public String toString() {{
        return "second time provided was later than self";
    }}
}}
""",
    }


# ---- native forms ------------------------------------------------------------------------------------------

def native_rows():
    rows, span = [], "core::time::Duration"

    def add(java, name, inputs, result, code, receiver=True, fallible=False):
        rust = f"__rjc_{java.lower()}_{name.lower().strip('_')}"
        rows.append(families.Row(f"dev.rjc.rust.{java}", name, len(inputs) - receiver, receiver, fallible, rust,
                                 families.wrapper(rust, [], inputs, result, code, fallible)))

    for java in ("Instant", "SystemTime"):
        own = TYPES[java]
        a0, a1, other = f"a0: {own}", f"a1: {span}", f"a1: {own}"
        since = span if java == "Instant" else f"core::result::Result<{span}, {ERROR}>"
        add(java, "now", [], own, f"{own}::now()", False, True)
        add(java, "durationSince", [a0, other], since, "a0.duration_since(a1)")
        add(java, "elapsed", [a0], since, "a0.elapsed()", True, True)
        add(java, "checkedAdd", [a0, a1], f"Option<{own}>", "a0.checked_add(a1)")
        add(java, "checkedSub", [a0, a1], f"Option<{own}>", "a0.checked_sub(a1)")
        add(java, "add", [a0, a1], own, "a0 + a1", True, True)
        add(java, "sub", [a0, a1], own, "a0 - a1", True, True)
        add(java, "clone", [a0], own, "a0")
        add(java, "eq", [a0, other], "bool", "a0 == a1")
        add(java, "cmp", [a0, other], "core::cmp::Ordering", "a0.cmp(&a1)")
    add("Instant", "checkedDurationSince", [f"a0: {INSTANT}", f"a1: {INSTANT}"], f"Option<{span}>", "a0.checked_duration_since(a1)")
    add("Instant", "saturatingDurationSince", [f"a0: {INSTANT}", f"a1: {INSTANT}"], span, "a0.saturating_duration_since(a1)")
    add("Instant", "subInstant", [f"a0: {INSTANT}", f"a1: {INSTANT}"], span, "a0 - a1")
    epoch = "__rjc_systemtime_const_unix_epoch"
    rows.append(families.Row("dev.rjc.rust.SystemTime", "UNIX_EPOCH", -1, False, False, epoch,
                             families.wrapper(epoch, [], [], SYSTEM, "std::time::UNIX_EPOCH", False)))
    add("SystemTimeError", "duration", [f"a0: &{ERROR}"], span, "a0.duration()")
    add("SystemTimeError", "clone", [f"a0: &{ERROR}"], ERROR, "a0.clone()")
    return rows


def native_types():
    return (("dev.rjc.rust.Instant", (INSTANT, "<assigned before use>", "copy")),
            ("dev.rjc.rust.SystemTime", (SYSTEM, "std::time::UNIX_EPOCH", "copy")),
            ("dev.rjc.rust.SystemTimeError", (ERROR, "<assigned before use>", "owned")))


# ---- tests ---------------------------------------------------------------------------------------------------

# (seconds, nanoseconds) that every system keeps exactly, and those that only some do.
SPANS = ((0, 0), (0, 100), (1, 0), (1, 999_999_900), (59, 500_000_000), (86_400, 1_000), (1_700_000_000, 123_456_700))
FINE = ((0, 1), (0, 99), (0, 199), (1, 999_999_999))
WIDE = ((11_644_473_600, 0), (11_644_473_600, 100), (11_644_473_601, 0), (910_692_730_085, 477_580_700), (910_692_730_085, 477_580_800),
        (922_337_203_685, 477_580_700), (922_337_203_685, 477_580_800), (922_337_203_686, 0), (2 ** 63 - 1, 999_999_999), (2 ** 63, 0), (2 ** 64 - 1, 999_999_999))
RUST_PRELUDE = """use std::time::{Duration, Instant, SystemTime, SystemTimeError, UNIX_EPOCH};

fn since(a: SystemTime, b: SystemTime) -> String {
    match a.duration_since(b) {
        Ok(d) => format!("{} {}", d.as_secs(), d.subsec_nanos()),
        Err(e) => format!("-{} {} {}", e.duration().as_secs(), e.duration().subsec_nanos(), e.clone()),
    }
}
fn some<T>(value: Option<T>, text: impl Fn(T) -> String) -> String { value.map_or(String::from("none"), text) }

"""
JAVA_HELPERS = """
    private static String text(dev.rjc.rust.Duration d) {
        return Long.toUnsignedString(d.asSecs()) + " " + d.subsecNanos();
    }

    private static String since(SystemTime a, SystemTime b) {
        var r = a.durationSince(b);
        return r.isOk() ? text(r.unwrap()) : "-" + text(r.unwrapErr().duration()) + " " + r.unwrapErr().clone();
    }

    private static <T> String some(Option<T> value, java.util.function.Function<T, String> text) {
        return value.isSome() ? text.apply(value.unwrap()) : "none";
    }
"""


def spans(secs, nanos):
    return f"Duration::new({secs}, {nanos})", f'new Duration(Long.parseUnsignedLong("{secs}"), {nanos})'


def cases():
    found = []

    def add(item, label, rust, java):
        found.append(Case(item, label, rust, java))

    for group, values in (("", SPANS), ("Windows ", FINE), ("Windows ", WIDE)):
        for secs, nanos in values:
            rust, java = spans(secs, nanos)
            label = f"{group}{secs} {nanos}"
            for name, camel, way in (("checked_add", "checkedAdd", "add"), ("checked_sub", "checkedSub", "sub")):
                add(f"{SYSTEM}::{name}", label, f"some(UNIX_EPOCH.{name}({rust}), |t| since(t, UNIX_EPOCH))",
                    f"return some(SystemTime.UNIX_EPOCH.{camel}({java}), t -> since(t, SystemTime.UNIX_EPOCH));")
                # From a later start, so that nanoseconds are carried.
                add(f"core::ops::{way.capitalize()}::{way}", f"SystemTime {label}" if not group else f"{label} SystemTime",
                    f"let a = UNIX_EPOCH + Duration::new(2_000_000_000, 600_000_000); let b = a {'+' if way == 'add' else '-'} {rust}; since(b, a) + \" \" + &since(a, b) + \" \" + &since(b, UNIX_EPOCH)",
                    f"var a = SystemTime.UNIX_EPOCH.add(new Duration(2_000_000_000L, 600_000_000)); var b = a.{way}({java}); return since(b, a) + \" \" + since(a, b) + \" \" + since(b, SystemTime.UNIX_EPOCH);")
    for left, right in ((left, right) for left in SPANS[::2] for right in SPANS[::2]):
        (rust_a, java_a), (rust_b, java_b) = spans(*left), spans(*right)
        label = f"SystemTime {left[0]} {left[1]} {right[0]} {right[1]}"
        add("core::cmp::Ord::cmp", label, f"let a = UNIX_EPOCH + {rust_a}; let b = UNIX_EPOCH - {rust_b}; let c = UNIX_EPOCH + {rust_b}; format!(\"{{:?}} {{:?}} {{:?}} {{}}\", a.cmp(&b), a.cmp(&c), b.cmp(&a), a == c)",
            f"var a = SystemTime.UNIX_EPOCH.add({java_a}); var b = SystemTime.UNIX_EPOCH.sub({java_b}); var c = SystemTime.UNIX_EPOCH.add({java_b}); return a.cmp(b) + \" \" + a.cmp(c) + \" \" + b.cmp(a) + \" \" + a.eq(c);")
    add("impl core::fmt::Debug for std::time::SystemTime", "Windows text", "format!(\"{:?} {:?}\", UNIX_EPOCH, UNIX_EPOCH + Duration::new(5, 250))",
        "return SystemTime.UNIX_EPOCH + \" \" + SystemTime.UNIX_EPOCH.add(new Duration(5, 250));")
    add(f"{SYSTEM}::now", "is after 2020 and before 2200", "let s = SystemTime::now().duration_since(UNIX_EPOCH).unwrap().as_secs(); (s > 1_577_000_000 && s < 7_258_000_000).to_string()",
        "long s = SystemTime.now().durationSince(SystemTime.UNIX_EPOCH).unwrap().asSecs(); return String.valueOf(s > 1_577_000_000L && s < 7_258_000_000L);")
    add(f"{SYSTEM}::elapsed", "past and future", "let t = SystemTime::now(); format!(\"{} {}\", (t - Duration::from_secs(100)).elapsed().unwrap().as_secs() >= 90, (t + Duration::from_secs(100)).elapsed().unwrap_err().duration().as_secs() <= 110)",
        "var t = SystemTime.now(); return (t.sub(Duration.fromSecs(100)).elapsed().unwrap().asSecs() >= 90) + \" \" + (t.add(Duration.fromSecs(100)).elapsed().unwrapErr().duration().asSecs() <= 110);")

    # An Instant has no fixed start: every case is about one that now() gave.
    show = 'format!("{} {}", d.as_secs(), d.subsec_nanos())'
    for secs, nanos in (*SPANS, *FINE, (10 ** 12, 999_999_999)):
        rust, java = spans(secs, nanos)
        label = f"{'Windows ' if (secs, nanos) in FINE or (secs, nanos) == (0, 100) else ''}{secs} {nanos}"
        add(f"{INSTANT}::checked_add", label, f"let a = Instant::now(); some(a.checked_add({rust}), |b| {{ let d = b.duration_since(a); {show} + &format!(\" {{:?}} {{:?}} {{:?}}\", b.checked_sub({rust}) == Some(a), b.cmp(&a), a == b) }})",
            f"var a = Instant.now(); return some(a.checkedAdd({java}), b -> text(b.durationSince(a)) + \" \" + b.checkedSub({java}).unwrap().eq(a) + \" \" + b.cmp(a) + \" \" + a.eq(b));")
        add(f"{INSTANT}::checked_duration_since", label, f"let a = Instant::now(); let b = a + {rust}; some(a.checked_duration_since(b), |d| {show}) + \" \" + &some(b.checked_duration_since(a), |d| {show})",
            f"var a = Instant.now(); var b = a.add({java}); return some(a.checkedDurationSince(b), d -> text(d)) + \" \" + some(b.checkedDurationSince(a), d -> text(d));")
        add(f"{INSTANT}::saturating_duration_since", label, f"let a = Instant::now(); let b = a + {rust}; let d = a.saturating_duration_since(b); {show} + \" \" + &{{ let d = b - a; {show} }}",
            f"var a = Instant.now(); var b = a.add({java}); return text(a.saturatingDurationSince(b)) + \" \" + text(b.subInstant(a));")
    for secs, label in ((2 ** 64 - 1, "the longest"), (2 ** 63 + 5, "Windows more than an i64")):
        rust, java = spans(secs, 0)
        add(f"{INSTANT}::checked_add", label, f"let a = Instant::now(); some(a.checked_add({rust}), |b| (b > a).to_string())",
            f"var a = Instant.now(); return some(a.checkedAdd({java}), b -> String.valueOf(b.compareTo(a) > 0));")
        add("core::ops::Add::add", f"{label} Instant", f"let _ = Instant::now() + {rust}; String::new()", f"Instant.now().add({java}); return \"\";")
    for secs, label in ((2 ** 64 - 1, "the longest"), (10 ** 12, "Windows before the start")):
        rust, java = spans(secs, 0)
        add(f"{INSTANT}::checked_sub", label, f"let a = Instant::now(); some(a.checked_sub({rust}), |b| (b < a).to_string())",
            f"var a = Instant.now(); return some(a.checkedSub({java}), b -> String.valueOf(b.compareTo(a) < 0));")
        add("core::ops::Sub::sub", f"{label} Instant", f"let _ = Instant::now() - {rust}; String::new()", f"Instant.now().sub({java}); return \"\";")
    add(f"{INSTANT}::now", "does not go back", "let mut a = Instant::now(); let mut ok = true; for _ in 0..1000 { let b = Instant::now(); ok &= b >= a; a = b; } ok.to_string()",
        "var a = Instant.now(); boolean ok = true; for (int i = 0; i < 1000; i++) { var b = Instant.now(); ok &= b.compareTo(a) >= 0; a = b; } return String.valueOf(ok);")
    add(f"{INSTANT}::elapsed", "a sleep", "let a = Instant::now(); std::thread::sleep(Duration::from_millis(20)); let d = a.elapsed(); (d >= Duration::from_millis(15) && d < Duration::from_secs(20)).to_string()",
        "var a = Instant.now(); try { Thread.sleep(20); } catch (InterruptedException e) { throw new AssertionError(e); } var d = a.elapsed(); return String.valueOf(d.cmp(Duration.fromMillis(15)) != Ordering.Less && d.cmp(Duration.fromSecs(20)) == Ordering.Less);")
    return found


TABLE = generate_cases.Table(TEST, VECTORS, cases(), "Runs the clocks of std::time (tools/generators/generate_time.py).",
                             RUST_PRELUDE, JAVA_HELPERS, parts=1, system="Windows")


class Generated:
    """What tools/generate_families.py needs."""

    def __init__(self, items):
        everything = [member for members in MEMBERS.values() for member in members]
        generate_cases.check_usable(items, everything)
        self.files = {TEST: TABLE.test_class(), **{JAVA / f"{name}.java": text for name, text in classes(items).items()}}
        self.rust_types = dict(TYPES)
        self.count = self.rules = len(everything)
        self.classes = len(TYPES)
        self.rows, self.types = native_rows(), native_types()

    def rust_program(self):
        return TABLE.rust_programs()
