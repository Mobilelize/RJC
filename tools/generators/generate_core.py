"""Generate small types and module functions of core: ControlFlow, Cell, OnceCell, and the functions of
core::mem, core::cmp and core::hint that have a meaning in Java.

Source, rust-src 1.94.1:
- core/src/ops/control_flow.rs 82-400: ControlFlow<B, C> and its six stable functions. A sealed
  interface with a record per variant, as Option and Result are.
- core/src/cell.rs 401-582 and core/src/cell/once.rs: both change through `&self`. A Java object
  already does, so each is a class with one field. In native code it is Rust's own cell, which two
  lambdas may share.
- core/src/mem/mod.rs (swap, replace, drop), core/src/cmp.rs 1566-1742 (min, max and their _by and
  _by_key forms), core/src/hint.rs 268, 478, 782. A module has no Java form, so its functions are
  static functions of a class named after it: Mem, Cmp, Hint.

The test cases are a table (tools/generators/generate_cases.py). Called by tools/generate_families.py; it has
no command line of its own.
"""

import generate_cases
from generate_cases import Case, Member
import generate_families as families
import generate_layout

JAVA = families.JAVA
TEST = families.TEST.with_name("RustCoreTest.java")
VECTORS = families.VECTORS.with_name("rust-core.tsv")
FLOW, CELL, ONCE = "core::ops::ControlFlow", "core::cell::Cell", "core::cell::OnceCell"
POLL = "core::task::Poll"
POLL_RESULT, POLL_OPTION = f"{POLL}<core::result::Result<T, E>>", f"{POLL}<Option<core::result::Result<T, E>>>"

REFERENCE = "a reference to a Java value is the value"
CONSUMED = "Rust consumes the cell; here it stays usable"
PLACED = "the &mut is a Place over the value"
STATIC = "a function of some Polls only: a static function, as a default method cannot constrain the type argument"
DEFAULT = "T: Default; Java cannot make a value of a type parameter, so the JVM body has no Default of T"
NO_VIEW = "a &Cell made from a &mut or from a slice of one is a view of memory that a Java object does not have"

# Per Java class: (Rust items, adapted, Java declaration, body).
_MEMBERS = {
    "ControlFlow": [
        ([f"{FLOW}::is_break"], "", "default boolean isBreak()", "return this instanceof Break;"),
        ([f"{FLOW}::is_continue"], "", "default boolean isContinue()", "return this instanceof Continue;"),
        ([f"{FLOW}::break_value"], "", "default Option<B> breakValue()",
         "return this instanceof Break<B, C> held ? Option.some(held.value()) : Option.none();"),
        ([f"{FLOW}::continue_value"], "", "default Option<C> continueValue()",
         "return this instanceof Continue<B, C> held ? Option.some(held.value()) : Option.none();"),
        ([f"{FLOW}::map_break"], "", "default <T> ControlFlow<T, C> mapBreak(Function<B, T> f)",
         "return this instanceof Break<B, C> held ? break_(f.apply(held.value())) : continue_(((Continue<B, C>) this).value());"),
        ([f"{FLOW}::map_continue"], "", "default <T> ControlFlow<B, T> mapContinue(Function<C, T> f)",
         "return this instanceof Continue<B, C> held ? continue_(f.apply(held.value())) : break_(((Break<B, C>) this).value());"),
    ],
    "Poll": [
        ([f"{POLL}::is_ready"], "", "default boolean isReady()", "return this instanceof Ready;"),
        ([f"{POLL}::is_pending"], "", "default boolean isPending()", "return this instanceof Pending;"),
        ([f"{POLL}::map"], "", "default <U> Poll<U> map(Function<T, U> f)",
         "return this instanceof Ready<T> held ? ready(f.apply(held.value())) : pending();"),
        ([f"{POLL_RESULT}::map_ok"], STATIC, "static <T, E, U> Poll<Result<U, E>> mapOk(Poll<Result<T, E>> self, Function<T, U> f)",
         "return self.map(result -> result.map(f));"),
        ([f"{POLL_RESULT}::map_err"], STATIC, "static <T, E, U> Poll<Result<T, U>> mapErr(Poll<Result<T, E>> self, Function<E, U> f)",
         "return self.map(result -> result.mapErr(f));"),
        ([f"{POLL_OPTION}::map_ok"], STATIC, "static <T, E, U> Poll<Option<Result<U, E>>> mapOkOption(Poll<Option<Result<T, E>>> self, Function<T, U> f)",
         "return self.map(item -> item.map(result -> result.map(f)));"),
        ([f"{POLL_OPTION}::map_err"], STATIC, "static <T, E, U> Poll<Option<Result<T, U>>> mapErrOption(Poll<Option<Result<T, E>>> self, Function<E, U> f)",
         "return self.map(item -> item.map(result -> result.mapErr(f)));"),
    ],
    "Cell": [
        ([f"{CELL}::new"], "", "public Cell(T value)", "this.value = Objects.requireNonNull(value);"),
        ([f"{CELL}::get"], "", "public T get()", "return value;"),
        ([f"{CELL}::set"], "", "public void set(T val)", "value = Objects.requireNonNull(val);"),
        ([f"{CELL}::replace"], "", "public T replace(T val)", "T old = value;\n        set(val);\n        return old;"),
        ([f"{CELL}::swap"], "", "public void swap(Cell<T> other)", "T held = value;\n        value = other.value;\n        other.value = held;"),
        ([f"{CELL}::update"], "", "public void update(Function<T, T> f)", "set(f.apply(value));"),
        ([f"{CELL}::get_mut"], PLACED, "public Place<T> getMut()", "return Place.of(this::get, this::set);"),
        ([f"{CELL}::into_inner"], CONSUMED, "public T intoInner()", "return value;"),
    ],
    "OnceCell": [
        ([f"{ONCE}::new"], "", "public OnceCell()", "// Not written yet."),
        ([f"{ONCE}::get"], REFERENCE, "public Option<T> get()", "return Option.fromNullable(value);"),
        ([f"{ONCE}::get_mut"], PLACED, "public Option<Place<T>> getMut()",
         "return value == null ? Option.none() : Option.some(Place.<T>of(() -> value, written -> value = Objects.requireNonNull(written)));"),
        ([f"{ONCE}::set"], "", "public Result<Tuple0, T> set(T value)",
         "if (this.value != null) return Result.err(value);\n        this.value = Objects.requireNonNull(value);\n        return Result.ok(Tuple0.UNIT);"),
        # once.rs try_init: a function that fills the cell itself panics, and the cell keeps that value.
        ([f"{ONCE}::get_or_init"], REFERENCE, "public T getOrInit(Supplier<T> f)",
         "if (value != null) return value;\n        T made = Objects.requireNonNull(f.get());\n"
         "        if (value != null) throw new Panic(\"reentrant init\");\n        value = made;\n        return made;"),
        ([f"{ONCE}::into_inner"], CONSUMED, "public Option<T> intoInner()", "return Option.fromNullable(value);"),
        ([f"{ONCE}::take"], "", "public Option<T> take()", "Option<T> old = get();\n        value = null;\n        return old;"),
    ],
    "Mem": [
        (["core::mem::swap"], "each &mut is a Place", "public static <T> void swap(Place<T> x, Place<T> y)",
         "T held = x.get();\n        x.set(y.get());\n        y.set(held);"),
        (["core::mem::replace"], "the &mut is a Place", "public static <T> T replace(Place<T> dest, T src)",
         "T old = dest.get();\n        dest.set(src);\n        return old;"),
        (["core::mem::drop"], "native code frees the value here; on the JVM it ends the handles of an Rc or an Arc in the value, the garbage collector frees the memory, and Java does not refuse a later use",
         "public static <T> void drop(T _x)", "Counted.drop(_x);"),
        *generate_layout.MEM,
    ],
    "Cmp": [
        (["core::cmp::min"], "", "public static <T extends Comparable<? super T>> T min(T v1, T v2)",
         "return RustItems.partialCompare(v2, v1) < 0 ? v2 : v1;"),
        (["core::cmp::max"], "", "public static <T extends Comparable<? super T>> T max(T v1, T v2)",
         "return RustItems.partialCompare(v2, v1) < 0 ? v1 : v2;"),
        (["core::cmp::min_by"], "", "public static <T> T minBy(T v1, T v2, BiFunction<T, T, Ordering> compare)",
         "return compare.apply(v1, v2) != Ordering.Greater ? v1 : v2;"),
        (["core::cmp::max_by"], "", "public static <T> T maxBy(T v1, T v2, BiFunction<T, T, Ordering> compare)",
         "return compare.apply(v1, v2) == Ordering.Greater ? v1 : v2;"),
        # Rust asks for the key of v2 first.
        (["core::cmp::min_by_key"], "", "public static <T, K extends Comparable<? super K>> T minByKey(T v1, T v2, Function<T, K> f)",
         "K second = f.apply(v2);\n        return RustItems.partialCompare(second, f.apply(v1)) < 0 ? v2 : v1;"),
        (["core::cmp::max_by_key"], "", "public static <T, K extends Comparable<? super K>> T maxByKey(T v1, T v2, Function<T, K> f)",
         "K second = f.apply(v2);\n        return RustItems.partialCompare(second, f.apply(v1)) < 0 ? v1 : v2;"),
    ],
    "Hint": [
        (["core::hint::black_box"], "the JVM has no such barrier: there the value is returned and the JIT may see through it",
         "public static <T> T blackBox(T dummy)", "return dummy;"),
        (["core::hint::select_unpredictable"], "", "public static <T> T selectUnpredictable(boolean condition, T true_val, T false_val)",
         "return condition ? true_val : false_val;"),
        (["core::hint::spin_loop"], "Java 8 has no such hint: on the JVM this does nothing", "public static void spinLoop()", ""),
    ],
}
MEMBERS = {name: [Member(tuple(ids), declaration, body, adapted) for ids, adapted, declaration, body in rows] for name, rows in _MEMBERS.items()}
HEAD = f"{families.HEADER}package dev.rjc.rust;\n\n"


def body(name):
    return "".join(member.java() for member in MEMBERS[name]).rstrip("\n")


def module_class(name, module, about):
    imports = {"Mem": ["dev.rjc.runtime.support.Counted", "dev.rjc.runtime.Place"], "Hint": [],
               "Cmp": ["dev.rjc.runtime.support.RustItems"]}[name] + ["dev.rjc.upstream.Rust"] \
        + (["java.util.function.BiFunction", "java.util.function.Function"] if name == "Cmp" else [])
    return HEAD + "".join(f"import {item};\n" for item in imports) + f"""
/**
 * Functions of Rust's module {{@code {module}}}. {about}
 */
public final class {name} {{
    private {name}() {{}}

{generate_layout.java_table() + chr(10) if name == "Mem" else ""}{body(name)}
}}
"""


def files(items):
    flow_impls = families.impl_ids(items, FLOW, ("core::clone::Clone", "core::cmp::PartialEq", "core::cmp::Eq"))
    return {
        JAVA / "ControlFlow.java": HEAD + f"""import dev.rjc.runtime.Option;
import dev.rjc.runtime.RjcMustUse;
import dev.rjc.runtime.Try;
import dev.rjc.upstream.Rust;
import java.util.Objects;
import java.util.function.Function;

/**
 * Rust's {{@code {FLOW}}}: whether a computation goes on or stops, each with a value. A function
 * given to {{@code tryFold}} or {{@code tryForEach}} may return it.
 */
{families.rust_tag([FLOW] + flow_impls, "payloads are non-null Java references")}
@RjcMustUse
public sealed interface ControlFlow<B, C> extends Try<C> permits ControlFlow.Continue, ControlFlow.Break {{
    /** {{@code {FLOW}::Continue}}. */
    @Rust("#Continue")
    @RjcMustUse
    record Continue<B, C>(C value) implements ControlFlow<B, C> {{
        public Continue {{ Objects.requireNonNull(value, "value"); }}
    }}

    /** {{@code {FLOW}::Break}}. */
    @Rust("#Break")
    @RjcMustUse
    record Break<B, C>(B value) implements ControlFlow<B, C> {{
        public Break {{ Objects.requireNonNull(value, "value"); }}
    }}

    /** The variant Continue; {{@code continue}} is a Java keyword. */
    static <B, C> ControlFlow<B, C> continue_(C value) {{
        return new Continue<>(value);
    }}

    /** The variant Break; {{@code break}} is a Java keyword. */
    static <B, C> ControlFlow<B, C> break_(B value) {{
        return new Break<>(value);
    }}

{body("ControlFlow")}
}}
""",
        JAVA / "Poll.java": HEAD + f"""import dev.rjc.runtime.Option;
import dev.rjc.runtime.Result;
import dev.rjc.runtime.RjcMustUse;
import dev.rjc.upstream.Rust;
import java.util.Objects;
import java.util.function.Function;

/**
 * Rust's {{@code {POLL}}}: a value that is ready, or is not there yet.
 */
{families.rust_tag([POLL] + families.impl_ids(items, POLL + "<T>", ("core::clone::Clone", "core::cmp::PartialEq", "core::cmp::Eq", "core::convert::From<T>")), "payloads are non-null Java references")}
@RjcMustUse
public sealed interface Poll<T> permits Poll.Ready, Poll.Pending {{
    /** {{@code {POLL}::Ready}}. */
    @Rust("#Ready")
    @RjcMustUse
    record Ready<T>(T value) implements Poll<T> {{
        public Ready {{ Objects.requireNonNull(value, "value"); }}
    }}

    /** {{@code {POLL}::Pending}}. */
    @Rust("#Pending")
    @RjcMustUse
    record Pending<T>() implements Poll<T> {{}}

    /** The variant Ready. */
    static <T> Poll<T> ready(T value) {{
        return new Ready<>(value);
    }}

    /** The variant Pending. */
    static <T> Poll<T> pending() {{
        return new Pending<>();
    }}

    /** The value if it is ready. Not a Rust function: Rust writes a {{@code match}}, which native code does not take from Java. */
    default Option<T> readyValue() {{
        return this instanceof Ready<T> held ? Option.some(held.value()) : Option.none();
    }}

{body("Poll")}
}}
""",
        JAVA / "Cell.java": HEAD + f"""import dev.rjc.runtime.Place;
import dev.rjc.upstream.Rust;
import java.util.Objects;
import java.util.function.Function;

/**
 * Rust's {{@code {CELL}}}: a value that changes through a shared reference, so that two lambdas may
 * hold the same cell. As in Rust it is for one thread. In native code T must be a Copy type for
 * {{@link #get}} and {{@link #update}}.
 */
{families.rust_tag([CELL], "", {"#take": DEFAULT, "#from_mut": NO_VIEW, "#as_slice_of_cells": NO_VIEW, "#as_array_of_cells": NO_VIEW})}
public final class Cell<T> {{
    private T value;

{body("Cell")}
}}
""",
        JAVA / "OnceCell.java": HEAD + f"""import dev.rjc.runtime.Option;
import dev.rjc.runtime.Place;
import dev.rjc.runtime.Result;
import dev.rjc.upstream.Rust;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * Rust's {{@code {ONCE}}}: a place that is written once through a shared reference. As in Rust it is
 * for one thread. In native code {{@link #get}} and {{@link #getOrInit}} need a Copy type.
 */
@Rust("{ONCE}")
public final class OnceCell<T> {{
    private T value;        // null: not written yet

{body("OnceCell")}
}}
""",
        JAVA / "Mem.java": module_class("Mem", "core::mem", "A {@code &mut} argument is a {@link Place}."),
        JAVA / "Cmp.java": module_class("Cmp", "core::cmp", "An unsigned integer is carried by a signed Java type, whose\n"
                                        " * order {@code min} and {@code max} use; the classes U8 to USize have the unsigned forms. Rust has no\n"
                                        " * order for floats here, and native code refuses them."),
        JAVA / "Hint.java": module_class("Hint", "core::hint", "They tell the compiler about the code around them."),
    }


# ---- native forms ---------------------------------------------------------------------------------------
#
# (Java class, Java name, Java parameters, receiver, generics, Rust parameters, result, body, moves).
# A `&` parameter is lent shared, so a cell may be read while another lambda holds it.
# A ControlFlow is a Copy value in a local, or a place: Borrow takes either, as for Option.isSome.
_C, _O = f"a0: &{CELL}<T>", f"a0: &{ONCE}<T>"
NATIVE = (
    ("ControlFlow", "continue_", 1, False, ["B", "C"], ["a0: C"], f"{FLOW}<B, C>", f"{FLOW}::Continue(a0)", True),
    ("ControlFlow", "break_", 1, False, ["B", "C"], ["a0: B"], f"{FLOW}<B, C>", f"{FLOW}::Break(a0)", True),
    ("ControlFlow", "isBreak", 0, True, ["B", "C", f"A0: core::borrow::Borrow<{FLOW}<B, C>>"], ["a0: A0"], "bool", "a0.borrow().is_break()", False),
    ("ControlFlow", "isContinue", 0, True, ["B", "C", f"A0: core::borrow::Borrow<{FLOW}<B, C>>"], ["a0: A0"], "bool", "a0.borrow().is_continue()", False),
    ("ControlFlow", "breakValue", 0, True, ["B", "C"], [f"a0: {FLOW}<B, C>"], "Option<B>", "a0.break_value()", True),
    ("ControlFlow", "continueValue", 0, True, ["B", "C"], [f"a0: {FLOW}<B, C>"], "Option<C>", "a0.continue_value()", True),
    ("ControlFlow", "mapBreak", 1, True, ["B", "C", "T", "F: FnOnce(B) -> T"], [f"a0: {FLOW}<B, C>", "a1: F"], f"{FLOW}<T, C>", "a0.map_break(a1)", True),
    ("ControlFlow", "mapContinue", 1, True, ["B", "C", "T", "F: FnOnce(C) -> T"], [f"a0: {FLOW}<B, C>", "a1: F"], f"{FLOW}<B, T>", "a0.map_continue(a1)", True),
    ("Poll", "ready", 1, False, ["T"], ["a0: T"], f"{POLL}<T>", f"{POLL}::Ready(a0)", True),
    ("Poll", "pending", 0, False, ["T"], [], f"{POLL}<T>", f"{POLL}::Pending", False),
    ("Poll", "isReady", 0, True, ["T", f"A0: core::borrow::Borrow<{POLL}<T>>"], ["a0: A0"], "bool", "a0.borrow().is_ready()", False),
    ("Poll", "isPending", 0, True, ["T", f"A0: core::borrow::Borrow<{POLL}<T>>"], ["a0: A0"], "bool", "a0.borrow().is_pending()", False),
    ("Poll", "readyValue", 0, True, ["T"], [f"a0: {POLL}<T>"], "Option<T>", f"if let {POLL}::Ready(value) = a0 {{ Some(value) }} else {{ None }}", True),
    ("Poll", "map", 1, True, ["T", "U", "F: FnOnce(T) -> U"], [f"a0: {POLL}<T>", "a1: F"], f"{POLL}<U>", "a0.map(a1)", True),
    ("Poll", "mapOk", 2, False, ["T", "E", "U", "F: FnOnce(T) -> U"], [f"a0: {POLL_RESULT}", "a1: F"], f"{POLL}<core::result::Result<U, E>>", "a0.map_ok(a1)", True),
    ("Poll", "mapErr", 2, False, ["T", "E", "U", "F: FnOnce(E) -> U"], [f"a0: {POLL_RESULT}", "a1: F"], f"{POLL}<core::result::Result<T, U>>", "a0.map_err(a1)", True),
    ("Poll", "mapOkOption", 2, False, ["T", "E", "U", "F: FnOnce(T) -> U"], [f"a0: {POLL_OPTION}", "a1: F"], f"{POLL}<Option<core::result::Result<U, E>>>", "a0.map_ok(a1)", True),
    ("Poll", "mapErrOption", 2, False, ["T", "E", "U", "F: FnOnce(E) -> U"], [f"a0: {POLL_OPTION}", "a1: F"], f"{POLL}<Option<core::result::Result<T, U>>>", "a0.map_err(a1)", True),
    ("Cell", "<init>", 1, False, ["T"], ["a0: T"], f"{CELL}<T>", f"{CELL}::new(a0)", True),
    ("Cell", "get", 0, True, ["T: Copy"], [_C], "T", "a0.get()", False),
    ("Cell", "set", 1, True, ["T"], [_C, "a1: T"], "()", "a0.set(a1)", "rest"),
    ("Cell", "replace", 1, True, ["T"], [_C, "a1: T"], "T", "a0.replace(a1)", "rest"),
    ("Cell", "swap", 1, True, ["T"], [_C, f"a1: &{CELL}<T>"], "()", "a0.swap(a1)", False),
    ("Cell", "update", 1, True, ["T: Copy", "F: FnOnce(T) -> T"], [_C, "a1: F"], "()", "a0.update(a1)", False),
    ("Cell", "getMut", 0, True, ["T"], [f"a0: &mut {CELL}<T>"], "&mut T", "a0.get_mut()", False),
    ("Cell", "intoInner", 0, True, ["T"], [f"a0: {CELL}<T>"], "T", "a0.into_inner()", True),
    ("OnceCell", "<init>", 0, False, ["T"], [], f"{ONCE}<T>", f"{ONCE}::new()", False),
    ("OnceCell", "get", 0, True, ["T: Copy"], [_O], "Option<T>", "a0.get().copied()", False),
    ("OnceCell", "getMut", 0, True, ["T"], [f"a0: &mut {ONCE}<T>"], "Option<&mut T>", "a0.get_mut()", False),
    ("OnceCell", "set", 1, True, ["T"], [_O, "a1: T"], "core::result::Result<(), T>", "a0.set(a1)", "rest"),
    ("OnceCell", "getOrInit", 1, True, ["T: Copy", "F: FnOnce() -> T"], [_O, "a1: F"], "T", "*a0.get_or_init(a1)", False),
    ("OnceCell", "intoInner", 0, True, ["T"], [f"a0: {ONCE}<T>"], "Option<T>", "a0.into_inner()", True),
    ("OnceCell", "take", 0, True, ["T"], [f"a0: &mut {ONCE}<T>"], "Option<T>", "a0.take()", False),
    ("Mem", "swap", 2, False, ["T"], ["a0: &mut T", "a1: &mut T"], "()", "core::mem::swap(a0, a1)", False),
    ("Mem", "replace", 2, False, ["T"], ["a0: &mut T", "a1: T"], "T", "core::mem::replace(a0, a1)", "rest"),
    ("Mem", "drop", 1, False, ["T"], ["a0: T"], "()", "core::mem::drop(a0)", True),
    *generate_layout.MEM_NATIVE,
    ("Cmp", "min", 2, False, ["T: Ord"], ["a0: T", "a1: T"], "T", "core::cmp::min(a0, a1)", True),
    ("Cmp", "max", 2, False, ["T: Ord"], ["a0: T", "a1: T"], "T", "core::cmp::max(a0, a1)", True),
    ("Cmp", "minBy", 3, False, ["T: Copy", "F: FnOnce(T, T) -> core::cmp::Ordering"], ["a0: T", "a1: T", "a2: F"], "T",
     "core::cmp::min_by(a0, a1, |left, right| a2(*left, *right))", True),
    ("Cmp", "maxBy", 3, False, ["T: Copy", "F: FnOnce(T, T) -> core::cmp::Ordering"], ["a0: T", "a1: T", "a2: F"], "T",
     "core::cmp::max_by(a0, a1, |left, right| a2(*left, *right))", True),
    ("Cmp", "minByKey", 3, False, ["T: Copy", "K: Ord", "F: FnMut(T) -> K"], ["a0: T", "a1: T", "mut a2: F"], "T",
     "core::cmp::min_by_key(a0, a1, |value| a2(*value))", True),
    ("Cmp", "maxByKey", 3, False, ["T: Copy", "K: Ord", "F: FnMut(T) -> K"], ["a0: T", "a1: T", "mut a2: F"], "T",
     "core::cmp::max_by_key(a0, a1, |value| a2(*value))", True),
    ("Hint", "blackBox", 1, False, ["T"], ["a0: T"], "T", "core::hint::black_box(a0)", True),
    ("Hint", "selectUnpredictable", 3, False, ["T"], ["a0: bool", "a1: T", "a2: T"], "T", "core::hint::select_unpredictable(a0, a1, a2)", True),
    ("Hint", "spinLoop", 0, False, [], [], "()", "core::hint::spin_loop()", False),
)
# Functions that only move or read a value: nothing in them panics. The others run a closure, an
# order of the program's own type, or drop a value.
PLAIN = {"continue_", "break_", "isBreak", "isContinue", "<init>", "get", "getMut", "swap", "blackBox", "spinLoop",
         "ready", "pending", "isReady", "isPending", "sizeOf", "alignOf", "sizeOfVal", "alignOfVal", "needsDrop"}


def native_rows():
    rows = []
    for java_class, java_name, parameters, receiver, generics, inputs, result, text, moves in NATIVE:
        fallible = java_name not in PLAIN
        rust = f"__rjc_{java_class.lower()}_{java_name.lower().strip('_<>')}"
        rows.append(families.Row(f"dev.rjc.rust.{java_class}", java_name, parameters, receiver, fallible, rust,
                                 families.wrapper(rust, generics, inputs, result, text, fallible), moves))
    return rows


def native_types():
    return (("dev.rjc.rust.ControlFlow", (f"{FLOW}<{{0}}, {{1}}>", f"{FLOW}::Break({{0}})", "copy")),
            ("dev.rjc.rust.Poll", (f"{POLL}<{{0}}>", f"{POLL}::Pending", "copy")),
            ("dev.rjc.rust.Cell", (f"{CELL}<{{0}}>", "<assigned before use>", "owned")),
            ("dev.rjc.rust.OnceCell", (f"{ONCE}<{{0}}>", "<assigned before use>", "owned")))


# ---- tests ----------------------------------------------------------------------------------------------

JAVA_HELPERS = """
    private static String f(ControlFlow<?, ?> flow) {
        return flow instanceof ControlFlow.Break<?, ?> held ? "Break(" + d(held.value()) + ")" : "Continue(" + d(((ControlFlow.Continue<?, ?>) flow).value()) + ")";
    }

    private static String p(Poll<?> poll) {
        return poll.isReady() ? "Ready(" + d(poll.readyValue().unwrap()) + ")" : "Pending";
    }

    private static Ordering order(int left, int right) {
        return left < right ? Ordering.Less : left > right ? Ordering.Greater : Ordering.Equal;
    }
"""


def cases():
    found = []

    def add(item, label, rust, java):
        found.append(Case(item, label, rust, java))

    for label, rust, java in (("Break(3)", "core::ops::ControlFlow::<i32, i32>::Break(3)", "ControlFlow.<Integer, Integer>break_(3)"),
                              ("Continue(4)", "core::ops::ControlFlow::<i32, i32>::Continue(4)", "ControlFlow.<Integer, Integer>continue_(4)")):
        for name, java_name in (("is_break", "isBreak"), ("is_continue", "isContinue"), ("break_value", "breakValue"), ("continue_value", "continueValue")):
            add(f"{FLOW}::{name}", label, f"format!(\"{{:?}}\", {rust}.{name}())", f"return d({java}.{java_name}());")
        for name, java_name in (("map_break", "mapBreak"), ("map_continue", "mapContinue")):
            add(f"{FLOW}::{name}", label, f"format!(\"{{:?}}\", {rust}.{name}(|v| v as i64 * 10))", f"return f({java}.{java_name}(v -> v * 10L));")
        add("core::cmp::PartialEq::eq", label, f"format!(\"{{}} {{}}\", {rust} == {rust}, {rust} == core::ops::ControlFlow::Break(4))",
            f"return {java}.equals({java}) + \" \" + {java}.equals(ControlFlow.<Integer, Integer>break_(4));")
    ready, pending = ("std::task::Poll::Ready(4)", "Poll.ready(4)"), ("std::task::Poll::<i32>::Pending", "Poll.<Integer>pending()")
    for label, (rust, java) in (("ready", ready), ("pending", pending)):
        add(f"{POLL}::is_ready", label, f"{rust}.is_ready().to_string()", f"return String.valueOf({java}.isReady());")
        add(f"{POLL}::is_pending", label, f"{rust}.is_pending().to_string()", f"return String.valueOf({java}.isPending());")
        add(f"{POLL}::map", label, f"format!(\"{{:?}}\", {rust}.map(|v| v as i64 * 10))", f"return p({java}.map(v -> v * 10L));")
        add("core::cmp::PartialEq::eq", f"poll {label}", f"format!(\"{{}} {{}} {{}}\", {rust} == {rust}, {rust} == {ready[0]}, {rust} == {pending[0]})",
            f"return {java}.equals({java}) + \" \" + {java}.equals({ready[1]}) + \" \" + {java}.equals({pending[1]});")
    for label, rust, java in (("ok", "Ready(Ok(4))", "Poll.<Result<Integer, Integer>>ready(Result.ok(4))"), ("err", "Ready(Err(5))", "Poll.<Result<Integer, Integer>>ready(Result.err(5))"),
                              ("pending", "Pending", "Poll.<Result<Integer, Integer>>pending()")):
        for name, java_name in (("map_ok", "mapOk"), ("map_err", "mapErr")):
            add(f"{POLL_RESULT}::{name}", label, f"let p: std::task::Poll<Result<i32, i32>> = std::task::Poll::{rust}; format!(\"{{:?}}\", p.{name}(|v| v as i64 * 10))",
                f"return p(Poll.{java_name}({java}, v -> v * 10L));")
    for label, rust, java in (("ok", "Ready(Some(Ok(4)))", "Poll.<Option<Result<Integer, Integer>>>ready(Option.some(Result.ok(4)))"),
                              ("err", "Ready(Some(Err(5)))", "Poll.<Option<Result<Integer, Integer>>>ready(Option.some(Result.err(5)))"),
                              ("none", "Ready(None)", "Poll.<Option<Result<Integer, Integer>>>ready(Option.none())"), ("pending", "Pending", "Poll.<Option<Result<Integer, Integer>>>pending()")):
        for name, java_name in (("map_ok", "mapOkOption"), ("map_err", "mapErrOption")):
            add(f"{POLL_OPTION}::{name}", label, f"let p: std::task::Poll<Option<Result<i32, i32>>> = std::task::Poll::{rust}; format!(\"{{:?}}\", p.{name}(|v| v as i64 * 10))",
                f"return p(Poll.{java_name}({java}, v -> v * 10L));")
    # The answer of try_fold's function: stopped with a value, at the end, and over no item.
    for label, values in (("stopped", "3, 1, 9, 2"), ("to the end", "3, 1, 2"), ("empty", "")):
        for name, java_name in (("try_fold", "tryFold"), ("try_rfold", "tryRfold")):
            trait = "Iterator" if name == "try_fold" else "DoubleEndedIterator"
            add(f"core::iter::{trait}::{name}", label,
                f"let v: Vec<i32> = vec![{values}]; let mut it = v.iter(); "
                f"let r = it.{name}(0i32, |sum, x| if *x > 5 {{ core::ops::ControlFlow::Break(sum * 100 + x) }} else {{ core::ops::ControlFlow::Continue(sum + x) }}); "
                "format!(\"{:?} {}\", r, it.count())",
                f"var it = SliceI32.of({values}).iter(); "
                f"ControlFlow<Integer, Integer> r = it.{java_name}(ControlFlow.continue_(0), (sum, x) -> x > 5 ? ControlFlow.break_(sum * 100 + x) : ControlFlow.continue_(sum + x)); "
                "return f(r) + \" \" + it.count();")
    for first, second in ((1, 2), (5, 5), (-3, -8)):
        label = f"{first} {second}"
        cells = f"let a = core::cell::Cell::new({first}i32); let b = core::cell::Cell::new({second}i32); "
        java_cells = f"var a = new Cell<>({first}); var b = new Cell<>({second}); "
        add(f"{CELL}::new", label, cells + "format!(\"{} {}\", a.get(), b.get())", java_cells + "return a.get() + \" \" + b.get();")
        add(f"{CELL}::get", label, cells + "a.get().to_string()", java_cells + "return String.valueOf(a.get());")
        add(f"{CELL}::set", label, cells + "a.set(b.get()); b.set(9); format!(\"{} {}\", a.get(), b.get())",
            java_cells + "a.set(b.get()); b.set(9); return a.get() + \" \" + b.get();")
        add(f"{CELL}::replace", label, cells + "let r = a.replace(8); format!(\"{} {}\", r, a.get())", java_cells + "var r = a.replace(8); return r + \" \" + a.get();")
        add(f"{CELL}::swap", label, cells + "a.swap(&b); let first = format!(\"{} {}\", a.get(), b.get()); a.swap(&a); format!(\"{} {}\", first, a.get())",
            java_cells + "a.swap(b); var first = a.get() + \" \" + b.get(); a.swap(a); return first + \" \" + a.get();")
        # The function sees the old value in the cell, and what it writes there is overwritten.
        add(f"{CELL}::update", label, cells + "a.update(|v| { b.set(a.get()); a.set(100); v * 3 }); format!(\"{} {}\", a.get(), b.get())",
            java_cells + "a.update(v -> { b.set(a.get()); a.set(100); return v * 3; }); return a.get() + \" \" + b.get();")
        add(f"{CELL}::get_mut", label, "let mut a = core::cell::Cell::new(" + str(first) + "i32); *a.get_mut() += " + str(second) + "; a.get().to_string()",
            java_cells + "var place = a.getMut(); place.set(place.get() + b.get()); return String.valueOf(a.get());")
        add(f"{CELL}::into_inner", label, cells + "(a.into_inner() - b.into_inner()).to_string()", java_cells + "return String.valueOf(a.intoInner() - b.intoInner());")
        # core::mem over two variables, and core::cmp with payloads that tell equal keys apart.
        add("core::mem::swap", label, f"let (mut x, mut y) = ({first}i32, {second}i32); core::mem::swap(&mut x, &mut y); format!(\"{{}} {{}}\", x, y)",
            f"var x = cell({first}); var y = cell({second}); Mem.swap(x, y); return x.get() + \" \" + y.get();")
        add("core::mem::replace", label, f"let mut x = {first}i32; let old = core::mem::replace(&mut x, {second}); format!(\"{{}} {{}}\", old, x)",
            f"var x = cell({first}); var old = Mem.replace(x, {second}); return old + \" \" + x.get();")
        for name in ("min", "max"):
            add(f"core::cmp::{name}", label, f"core::cmp::{name}({first}i32, {second}i32).to_string()", f"return String.valueOf(Cmp.{name}({first}, {second}));")
            add(f"core::cmp::{name}_by", label, f"format!(\"{{:?}}\", core::cmp::{name}_by(({first}i32, 'a'), ({second}i32, 'b'), |x, y| x.0.cmp(&y.0)).0)"
                f" + &core::cmp::{name}_by(({first}i32, 1), ({second}i32, 2), |x, y| x.0.cmp(&y.0)).1.to_string()",
                f"var r = Cmp.{name}By(new Tuple2<>({first}, 1), new Tuple2<>({second}, 2), (x, y) -> order(x._0(), y._0())); return r._0() + \"\" + r._1();")
            add(f"core::cmp::{name}_by_key", label,
                f"let mut seen = String::new(); let r = core::cmp::{name}_by_key(({first}i32, 1), ({second}i32, 2), |x| {{ seen += &x.1.to_string(); x.0 / 2 }}); format!(\"{{:?}} {{}}\", r, seen)",
                f"var seen = new StringBuilder(); var r = Cmp.{name}ByKey(new Tuple2<>({first}, 1), new Tuple2<>({second}, 2), x -> {{ seen.append(x._1()); return x._0() / 2; }}); return d(r) + \" \" + seen;")
        for condition in ("true", "false"):
            add("core::hint::select_unpredictable", f"{condition} {label}", f"core::hint::select_unpredictable({condition}, {first}i32, {second}i32).to_string()",
                f"return String.valueOf(Hint.selectUnpredictable({condition}, {first}, {second}));")
        add("core::hint::black_box", label, f"core::hint::black_box({first}i32).to_string()", f"return String.valueOf(Hint.blackBox({first}));")
    # The order of texts is that of their chars, which Java's compareTo does not give.
    for left, right in (("a", "b"), ("\\u{1F600}", "\\u{FF5E}"), ("ab", "a")):
        label = f"text {left} {right}".translate(str.maketrans("", "", "\\{}"))
        java_text = lambda text: '"' + text.replace("\\u{1F600}", "\\uD83D\\uDE00").replace("\\u{FF5E}", "\\uFF5E") + '"'
        add("core::cmp::min", label, f"let r = core::cmp::min(\"{left}\", \"{right}\"); format!(\"{{}} {{}}\", r.len(), r.chars().next().unwrap() as u32)",
            f"var r = Cmp.min({java_text(left)}, {java_text(right)}); return r.getBytes(StandardCharsets.UTF_8).length + \" \" + r.codePointAt(0);")
    once = "let mut c = core::cell::OnceCell::<i32>::new(); "
    java_once = "var c = new OnceCell<Integer>(); "
    for label, rust_set, java_set in (("empty", "", ""), ("set", "c.set(5).unwrap(); ", "c.set(5).unwrap(); ")):
        add(f"{ONCE}::new", label, once + rust_set + "c.get().is_none().to_string()", java_once + java_set + "return String.valueOf(c.get().isNone());")
        add(f"{ONCE}::get", label, once + rust_set + "format!(\"{:?}\", c.get())", java_once + java_set + "return d(c.get());")
        add(f"{ONCE}::get_mut", label, once + rust_set + "if let Some(p) = c.get_mut() { *p += 2; } format!(\"{:?}\", c.get())",
            java_once + java_set + "var p = c.getMut(); if (p.isSome()) p.unwrap().set(p.unwrap().get() + 2); return d(c.get());")
        add(f"{ONCE}::set", label, once + rust_set + "let r = c.set(7); format!(\"{:?} {:?}\", r.is_ok(), r.err()) + &format!(\"{:?}\", c.get())",
            java_once + java_set + "var r = c.set(7); return r.isOk() + \" \" + d(r.err()) + d(c.get());")
        add(f"{ONCE}::get_or_init", label, once + rust_set + "let mut ran = 0; let a = *c.get_or_init(|| { ran += 1; 8 }); let b = *c.get_or_init(|| { ran += 1; 9 }); format!(\"{} {} {}\", a, b, ran)",
            java_once + java_set + "int[] ran = {0}; int a = c.getOrInit(() -> { ran[0]++; return 8; }); int b = c.getOrInit(() -> { ran[0]++; return 9; }); return a + \" \" + b + \" \" + ran[0];")
        add(f"{ONCE}::into_inner", label, once + rust_set + "format!(\"{:?}\", c.into_inner())", java_once + java_set + "return d(c.intoInner());")
        add(f"{ONCE}::take", label, once + rust_set + "let r = c.take(); format!(\"{:?} {:?} {:?}\", r, c.get(), c.set(1))",
            java_once + java_set + "var r = c.take(); return d(r) + \" \" + d(c.get()) + \" \" + d(c.set(1));")
    add(f"{ONCE}::get_or_init", "reentrant", once + "(*c.get_or_init(|| { let _ = c.set(1); 2 })).to_string()",
        java_once + "return String.valueOf(c.getOrInit(() -> { c.set(1); return 2; }));")
    return found


TABLE = generate_cases.Table(TEST, VECTORS, cases(), "Runs the small types and module functions of core (tools/generators/generate_core.py).",
                             java_helpers=JAVA_HELPERS)


class Generated:
    """What tools/generate_families.py needs."""

    def __init__(self, items):
        everything = [member for group in MEMBERS.values() for member in group]
        generate_cases.check_usable(items, everything)
        self.files = {TEST: TABLE.test_class(), **files(items)}
        self.rust_types = {"ControlFlow": FLOW, "Poll": POLL, "Cell": CELL, "OnceCell": ONCE,
                           "Mem": "core::mem::Mem", "Cmp": "core::cmp::Cmp", "Hint": "core::hint::Hint"}
        self.count = self.rules = len(everything)
        self.classes = len(self.rust_types)
        self.rows, self.types = native_rows(), native_types()

    def rust_program(self):
        return TABLE.rust_programs()
