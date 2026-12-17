#!/usr/bin/env python3
"""Generates Rust's atomic types (core::sync::atomic) and their Ordering as Java classes.

One rule set covers AtomicBool and the ten integer atomics. On the JVM each class holds a
java.util.concurrent.atomic.AtomicInteger (bool and up to 32 bits) or AtomicLong (64 bits), which
Java 8 has. Every operation is a volatile read, a volatile write or a compare-and-set, which is
sequentially consistent: at least as strong as any Rust ordering, so every ordering Rust allows is
honored. An ordering Rust rejects panics with Rust's message (core/src/sync/atomic.rs of the pinned
toolchain: atomic_load, atomic_store, atomic_compare_exchange).

In native code an atomic is Rust's own, in a local of one native method (native_rows). The classes
here are what JVM threads share.

Run through tools/generate_families.py, which writes the files and compiles the Rust program.
"""

import generate_families as families

JAVA = families.JAVA
TEST = families.TEST.with_name("RustAtomicTest.java")
VECTORS = families.VECTORS.with_name("rust-atomic.tsv")
MODULE = "core::sync::atomic"
ORDERING = f"{MODULE}::Ordering"
ORDERING_CLASS = "AtomicOrdering"       # core::cmp::Ordering is Ordering
ORDERS = ["Relaxed", "Release", "Acquire", "AcqRel", "SeqCst"]
CONSUMED = "Rust consumes the atomic; here it stays usable"
NEVER_SPURIOUS = "Rust may fail spuriously; here it fails only when the value differs, which Rust allows"
PLACED = "the &mut is a Place over the value; Java does not check that no other thread uses the atomic meanwhile, as Rust's &mut self does"
SAME_TYPE = "the closure is a java.util.function.Function"

# Rust's panics for orderings an operation cannot have (rust-src core/src/sync/atomic.rs, 1.94.1).
LOAD_PANICS = {"Release": "there is no such thing as a release load", "AcqRel": "there is no such thing as an acquire-release load"}
STORE_PANICS = {"Acquire": "there is no such thing as an acquire store", "AcqRel": "there is no such thing as an acquire-release store"}
FAILURE_PANICS = {"AcqRel": "there is no such thing as an acquire-release failure ordering",
                  "Release": "there is no such thing as a release failure ordering"}


class Bool:
    """bool, in the shape of the integer types for the rules below."""
    rust, java_class, carrier, wrapper, width, signed = "bool", "Bool", "boolean", "Boolean", 1, False


BOOL = Bool()
TYPES = [BOOL] + families.INTEGERS


def class_name(t):
    return {"isize": "AtomicIsize", "usize": "AtomicUsize", "bool": "AtomicBool"}.get(t.rust, "Atomic" + t.rust.upper())


def wide(t):
    return t is not BOOL and t.width == 64


def cell(t):
    return "java.util.concurrent.atomic.AtomicLong" if wide(t) else "java.util.concurrent.atomic.AtomicInteger"


def to_cell(t, value):
    if t is BOOL:
        return f"({value} ? 1 : 0)"
    return value if t.carrier in ("int", "long") else f"(int) {value}"


def from_cell(t, value):
    if t is BOOL:
        return f"{value} != 0"
    return value if t.carrier in ("int", "long") else f"({t.carrier}) {value}"


def shown(t, value):
    """Java that gives a value the way Rust's Debug prints it."""
    if t is BOOL or t.signed:
        return f"String.valueOf({value})"
    if t.width == 64:
        return f"Long.toUnsignedString({value})"
    if t.carrier == "char":
        return f"String.valueOf((int) {value})"
    return f"String.valueOf({value} & {t.mask:#x}{'L' if t.width == 32 else ''})"


# Rust function -> Java body of `next` from `old` and `val`: the read-modify-write operations.
def updates(t):
    c = t.carrier
    if t is BOOL:
        return {"fetch_and": "old && val", "fetch_nand": "!(old && val)", "fetch_or": "old || val", "fetch_xor": "old ^ val"}
    return {"fetch_add": f"({c}) (old + val)", "fetch_sub": f"({c}) (old - val)", "fetch_and": f"({c}) (old & val)",
            "fetch_nand": f"({c}) ~(old & val)", "fetch_or": f"({c}) (old | val)", "fetch_xor": f"({c}) (old ^ val)",
            "fetch_max": f"{t.compare('old', 'val')} >= 0 ? old : val", "fetch_min": f"{t.compare('old', 'val')} <= 0 ? old : val"}


def camel(name):
    head, *rest = name.split("_")
    return head + "".join(part.capitalize() for part in rest)


def method(tag, declaration, body, adapted=""):
    note = f', adapted = "{adapted}"' if adapted else ""
    return (f"    /**\n     * {{@code {MODULE}::{tag.lstrip('#')}}}.\n     */\n"
            f'    @Rust(value = "{tag}"{note})\n    public {declaration} {{\n        {body}\n    }}\n')


def check(kind, panics):
    lines = "".join(f'        if (order == {ORDERING_CLASS}.{name}) throw new Panic("{text}");\n' for name, text in panics.items())
    return f"    /** Rust's panic for an ordering a {kind} cannot have. */\n    private static void {kind}Order({ORDERING_CLASS} order) {{\n{lines}    }}\n"


def members(t):
    """The Rust functions of one atomic type: (Rust name, Java text)."""
    name, c, w = class_name(t), t.carrier, t.wrapper
    found = [
        ("new", method("#new", f"static {name} new_({c} v)", f"return new {name}(v);")),
        ("load", method("#load", f"{c} load({ORDERING_CLASS} order)", f"loadOrder(order);\n        return {from_cell(t, 'cell.get()')};")),
        ("store", method("#store", f"void store({c} val, {ORDERING_CLASS} order)", f"storeOrder(order);\n        cell.set({to_cell(t, 'val')});")),
        ("swap", method("#swap", f"{c} swap({c} val, {ORDERING_CLASS} order)", "return " + from_cell(t, "cell.getAndSet(" + to_cell(t, "val") + ")") + ";")),
    ]
    exchange = f"""failureOrder(failure);
        {'long' if wide(t) else 'int'} expected = {to_cell(t, 'current')};
        while (true) {{
            {'long' if wide(t) else 'int'} seen = cell.get();
            if (seen != expected) return Result.err({from_cell(t, 'seen')});
            if (cell.compareAndSet(seen, {to_cell(t, 'new_')})) return Result.ok(current);
        }}"""
    signature = f"Result<{w}, {w}> %s({c} current, {c} new_, {ORDERING_CLASS} success, {ORDERING_CLASS} failure)"
    found.append(("compare_exchange", method("#compare_exchange", signature % "compareExchange", exchange)))
    found.append(("compare_exchange_weak", method("#compare_exchange_weak", signature % "compareExchangeWeak", exchange, NEVER_SPURIOUS)))
    raw = "long" if wide(t) else "int"
    for rust, next_value in updates(t).items():
        if rust in ("fetch_add", "fetch_sub") and t.carrier in ("int", "long"):
            delta = "val" if rust == "fetch_add" else "-val"
            body = f"return cell.getAndAdd({delta});"
        else:
            body = (f"while (true) {{\n            {raw} seen = cell.get();\n            {c} old = {from_cell(t, 'seen')};\n"
                    f"            {c} next = {next_value};\n            if (cell.compareAndSet(seen, {to_cell(t, 'next')})) return old;\n        }}")
        found.append((rust, method(f"#{rust}", f"{c} {camel(rust)}({c} val, {ORDERING_CLASS} order)", body)))
    if t is BOOL:
        found.append(("fetch_not", method("#fetch_not", f"boolean fetchNot({ORDERING_CLASS} order)", "return fetchXor(true, order);")))
    # Rust: load with fetch_order, then compare_exchange_weak with both orderings until the function gives None.
    found.append(("fetch_update", method("#fetch_update",
                                         f"Result<{w}, {w}> fetchUpdate({ORDERING_CLASS} setOrder, {ORDERING_CLASS} fetchOrder, "
                                         f"java.util.function.Function<{w}, Option<{w}>> f)",
                                         f"""{c} previous = load(fetchOrder);
        while (true) {{
            Option<{w}> next = f.apply(previous);
            if (next.isNone()) return Result.err(previous);
            Result<{w}, {w}> exchanged = compareExchangeWeak(previous, next.unwrap(), setOrder, fetchOrder);
            if (exchanged.isOk()) return exchanged;
            previous = exchanged.err().unwrap();
        }}""", SAME_TYPE)))
    found.append(("get_mut", method("#get_mut", f"Place<{w}> getMut()",
                                    f"return Place.<{w}>of(() -> {from_cell(t, 'cell.get()')}, value -> cell.set({to_cell(t, 'value')}));", PLACED)))
    found.append(("into_inner", method("#into_inner", f"{c} intoInner()", f"return {from_cell(t, 'cell.get()')};", CONSUMED)))
    return found


def atomic_class(t):
    name, c = class_name(t), t.carrier
    body = "\n".join(text for _, text in members(t))
    return f"""{families.HEADER}package dev.rjc.rust;

import dev.rjc.runtime.Option;
import dev.rjc.runtime.Place;
import dev.rjc.upstream.Rust;

/**
 * Rust's {{@code {MODULE}::{name}}}: a {{@code {t.rust}}} that threads may read and change at once.
 *
 * <p>On the JVM the value is held by a {{@code {cell(t).rsplit('.', 1)[1]}}}. Every operation is
 * sequentially consistent, which is at least as strong as the ordering Rust is given; an ordering
 * Rust rejects for the operation panics as in Rust.
 */
@Rust("{MODULE}::{name}")
public final class {name} {{
    private final {cell(t)} cell;

    private {name}({c} v) {{
        cell = new {cell(t)}({to_cell(t, 'v')});
    }}

{check('load', LOAD_PANICS)}
{check('store', STORE_PANICS)}
{check('failure', FAILURE_PANICS)}
{body}
    /** The value as Rust's Debug prints the atomic. */
    @Override public String toString() {{
        {c} value = {from_cell(t, 'cell.get()')};
        return {shown(t, 'value')};
    }}
}}
"""


ORDERING_FILE = f"""{families.HEADER}package dev.rjc.rust;

import dev.rjc.upstream.Rust;

/**
 * Rust's {{@code {ORDERING}}}: how an atomic operation orders the memory accesses around it.
 *
 * <p>Named AtomicOrdering because {{@code core::cmp::Ordering}} is {{@code Ordering}}.
 */
@Rust("{ORDERING}")
public enum {ORDERING_CLASS} {{
""" + ",\n".join(f'    /** {{@code {ORDERING}::{name}}}. */\n    @Rust("#{name}")\n    {name}' for name in ORDERS) + ";\n}\n"


# ---- the test: one operation at a time in Rust and in Java --------------------------------------

def values(t):
    if t is BOOL:
        return [False, True]
    if t.signed:
        low, high = -(1 << (t.width - 1)), (1 << (t.width - 1)) - 1
        return [low, -1, 0, 1, high]
    return [0, 1, 1 << (t.width - 1), t.mask - 1, t.mask]


def rust_value(t, value):
    return ("true" if value else "false") if t is BOOL else families.element_literal(t, value)


def java_value(t, value):
    return ("true" if value else "false") if t is BOOL else families.element_java(t, value)


# (name, pair of orderings, Rust expression on x, v, a, O, P, Java statements ending in String r)
def operations(t):
    change = "Some(!x)" if t is BOOL else "Some(x.wrapping_add(a))"
    java_change = "Option.some(!x)" if t is BOOL else f"Option.some(({t.carrier}) (x + a))"
    found = [
        ("load", False, "format!(\"{:?}\", x.load(ORD1))", "String r = SHOW(x.load(o));"),
        ("store", False, "{ x.store(a, ORD1); String::from(\"()\") }", "x.store(a, o); String r = \"()\";"),
        ("swap", False, "format!(\"{:?}\", x.swap(a, ORD1))", "String r = SHOW(x.swap(a, o));"),
        ("get_mut", False, "{ let p = x.get_mut(); let old = *p; *p = a; let new = *p; format!(\"{:?} {:?} {:?}\", old, new, x.load(ORD1)) }",
         "var place = x.getMut(); var old = place.get(); place.set(a); String r = SHOW(old) + \" \" + SHOW(place.get()) + \" \" + SHOW(x.load(o));"),
    ] + [(rust, False, f"format!(\"{{:?}}\", x.{rust}(a, ORD1))", f"String r = SHOW(x.{camel(rust)}(a, o));") for rust in updates(t)]
    if t is BOOL:
        found.append(("fetch_not", False, "format!(\"{:?}\", x.fetch_not(ORD1))", "String r = SHOW(x.fetchNot(o));"))
    for rust in ("compare_exchange", "compare_exchange_weak"):
        java = camel(rust)
        found.append((rust + "_held", True, f"format!(\"{{:?}}\", x.{rust}(v, a, ORD1, ORD2))", f"String r = RESULT(x.{java}(v, a, o, p));"))
        found.append((rust + "_other", True, f"format!(\"{{:?}}\", x.{rust}(a, v, ORD1, ORD2))", f"String r = RESULT(x.{java}(a, v, o, p));"))
    found.append(("fetch_update", True, f"format!(\"{{:?}}\", x.fetch_update(ORD1, ORD2, |x| if x != a {{ {change} }} else {{ None }}))",
                  f"String r = RESULT(x.fetchUpdate(o, p, x2 -> x2 != a ? {java_change.replace('x', 'x2')} : Option.none()));"))
    return found


def rust_program():
    code = ("#![allow(unused_parens, unused_mut, unused_variables, clippy::all)]\n"
            "use std::panic::{catch_unwind, AssertUnwindSafe};\nuse core::sync::atomic::Ordering;\n\n"
            "fn main() {\n    std::panic::set_hook(Box::new(|_| {}));\n")
    code += "".join(f"    atomic_{t.rust}();\n" for t in TYPES) + "}\n"
    orders = ", ".join(f"Ordering::{name}" for name in ORDERS)
    for t in TYPES:
        name = class_name(t)
        listed = ", ".join(rust_value(t, value) for value in values(t))
        code += (f"\n#[inline(never)]\nfn atomic_{t.rust}() {{\n    let values: [{t.rust}; {len(values(t))}] = [{listed}];\n"
                 f"    let orders = [{orders}];\n"
                 f"    for (i, &v) in values.iter().enumerate() {{ for (j, &a) in values.iter().enumerate() {{\n"
                 f"    for (o, &order) in orders.iter().enumerate() {{ for (p, &other) in orders.iter().enumerate() {{\n")
        for op, pair, rust, _ in operations(t):
            rust = rust.replace("ORD1", "order").replace("ORD2", "other")
            guard = "" if pair else "if p == 0 "
            code += (f"        {guard}{{ let x = core::sync::atomic::{name}::new(v); "
                     f"let out = catch_unwind(AssertUnwindSafe(|| {{ {'let mut x = x; ' if op == 'get_mut' else ''}let r = {rust}; format!(\"{{}} {{:?}}\", r, x.load(Ordering::SeqCst)) }}))"
                     f".unwrap_or_else(|_| String::from(\"panic\")); println!(\"{t.rust}|{op}\\t{{}},{{}},{{}},{{}}\\t{{}}\", i, j, o, p, out); }}\n")
        code += (f"        if o == 0 && p == 0 {{ let x = core::sync::atomic::{name}::new(v); "
                 f"println!(\"{t.rust}|into_inner\\t{{}},{{}},{{}},{{}}\\t{{:?}}\", i, j, o, p, x.into_inner()); }}\n")
        code += "    }}}}\n}\n"
    return code


def cases():
    total = 0
    for t in TYPES:
        n = len(values(t)) ** 2
        for _, pair, _, _ in operations(t):
            total += n * (len(ORDERS) ** 2 if pair else len(ORDERS))
        total += n
    return total


def test_class():
    methods, dispatch = "", ""
    for t in TYPES:
        name, c, w, j = class_name(t), t.carrier, t.wrapper, t.java_class
        arms = ""
        for op, _, _, java in operations(t):
            java = java.replace("SHOW", f"show{j}").replace("RESULT", f"result{j}")
            arms += (f'            case "{op}" -> {{ var x = {name}.new_(v); {java} '
                     f"yield r + \" \" + show{j}(x.load({ORDERING_CLASS}.SeqCst)); }}\n")
        arms += f'            case "into_inner" -> show{j}({name}.new_(v).intoInner());\n'
        dispatch += f'                        case "{t.rust}" -> run{j}(operation, a);\n'
        methods += f"""
    private static final {c}[] VALUES_{j} = {{{', '.join(java_value(t, value) for value in values(t))}}};

    private static String run{j}(String operation, int[] a) {{
        {c} v = VALUES_{j}[a[0]], a1 = VALUES_{j}[a[1]];
        {ORDERING_CLASS} o = ORDERS[a[2]], p = ORDERS[a[3]];
        return run{j}(operation, v, a1, o, p);
    }}

    private static String run{j}(String operation, {c} v, {c} a, {ORDERING_CLASS} o, {ORDERING_CLASS} p) {{
        return switch (operation) {{
{arms}            default -> throw new AssertionError("no generated operation " + operation);
        }};
    }}

    private static String show{j}({c} value) {{
        return {shown(t, 'value')};
    }}

    private static String result{j}(Result<{w}, {w}> result) {{
        return result.isOk() ? "Ok(" + show{j}(result.ok().unwrap()) + ")" : "Err(" + show{j}(result.err().unwrap()) + ")";
    }}
"""
    return f"""{families.HEADER}package dev.rjc.rust;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.rjc.runtime.Option;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import org.junit.jupiter.api.Test;

/**
 * Every operation of every atomic type, from each starting value, with each argument and each
 * ordering (each pair for the operations that take two), compared with the same call in Rust:
 * the result and the value after it, or a panic where Rust panics for the ordering. The expected
 * values in rust-atomic.tsv were printed by a program compiled with rustc. The tests after it run
 * the operations from several threads at once.
 */
class RustAtomicTest {{
    private static final {ORDERING_CLASS}[] ORDERS = {ORDERING_CLASS}.values();

    @Test void everyAtomicOperationAgreesWithRust() throws Exception {{
        int cases = 0;
        try (var reader = new BufferedReader(new InputStreamReader(
                RustAtomicTest.class.getResourceAsStream("rust-atomic.tsv"), StandardCharsets.UTF_8))) {{
            for (String line = reader.readLine(); line != null; line = reader.readLine()) {{
                String[] fields = line.split("\\t", -1);
                String type = fields[0].substring(0, fields[0].indexOf('|'));
                String operation = fields[0].substring(fields[0].indexOf('|') + 1);
                String[] indexes = fields[1].split(",");
                int[] a = new int[indexes.length];
                for (int index = 0; index < a.length; index++) a[index] = Integer.parseInt(indexes[index]);
                String actual;
                try {{
                    actual = switch (type) {{
{dispatch}                        default -> throw new AssertionError("no generated type " + type);
                    }};
                }} catch (Panic panic) {{
                    actual = "panic";
                }}
                assertEquals(fields[2], actual, line);
                cases++;
            }}
        }}
        assertEquals({cases()}, cases);
    }}

    /** Runs body on several threads at once, each the given number of times, and waits for all. */
    private static void together(int threads, int times, Runnable body) throws InterruptedException {{
        var started = new java.util.concurrent.CountDownLatch(1);
        var running = new ArrayList<Thread>();
        for (int thread = 0; thread < threads; thread++) {{
            var worker = new Thread(() -> {{
                try {{
                    started.await();
                }} catch (InterruptedException interrupted) {{
                    throw new AssertionError(interrupted);
                }}
                for (int time = 0; time < times; time++) body.run();
            }});
            worker.start();
            running.add(worker);
        }}
        started.countDown();
        for (var worker : running) worker.join();
    }}

    @Test void noUpdateIsLostBetweenThreads() throws Exception {{
        var counter = AtomicI32.new_(0);
        together(8, 20000, () -> counter.fetchAdd(1, {ORDERING_CLASS}.Relaxed));
        assertEquals(160000, counter.load({ORDERING_CLASS}.SeqCst));
        // A narrow type wraps as Rust's does: 8 * 20000 = 160000 = 625 * 256.
        var narrow = AtomicU8.new_((byte) 0);
        together(8, 20000, () -> narrow.fetchAdd((byte) 1, {ORDERING_CLASS}.AcqRel));
        assertEquals((byte) 0, narrow.load({ORDERING_CLASS}.Acquire));
        var bits = AtomicU64.new_(0L);
        together(8, 64, () -> bits.fetchUpdate({ORDERING_CLASS}.SeqCst, {ORDERING_CLASS}.SeqCst,
                value -> Option.some(value * 2 + 1)));
        assertEquals(-1L, bits.load({ORDERING_CLASS}.SeqCst));
        var flag = AtomicBool.new_(false);
        together(8, 1001, () -> flag.fetchNot({ORDERING_CLASS}.SeqCst));
        assertEquals(false, flag.load({ORDERING_CLASS}.SeqCst));
    }}

    @Test void exactlyOneThreadWinsEachExchange() throws Exception {{
        var owner = AtomicUsize.new_(0L);
        var wins = AtomicI64.new_(0L);
        var highest = AtomicI16.new_((short) -1);
        together(8, 5000, () -> {{
            long seen = owner.load({ORDERING_CLASS}.Acquire);
            if (owner.compareExchange(seen, seen + 1, {ORDERING_CLASS}.AcqRel, {ORDERING_CLASS}.Acquire).isOk()) {{
                wins.fetchAdd(1L, {ORDERING_CLASS}.Relaxed);
            }}
            highest.fetchMax((short) (seen % 30000), {ORDERING_CLASS}.Relaxed);
        }});
        assertEquals(owner.load({ORDERING_CLASS}.SeqCst), wins.load({ORDERING_CLASS}.SeqCst));
        assertEquals(true, highest.load({ORDERING_CLASS}.SeqCst) >= 0);
    }}
{methods}}}
"""


# ---- native form: a local of Rust's own atomic type ---------------------------------------------
#
# The atomic belongs to one native method, so no other thread sees it: a native parameter or result
# cannot be an atomic. An ordering Rust refuses panics in Rust itself.

def native_rows():
    rows = []
    for name in ORDERS:
        rust = f"__rjc_atomicordering_{name.lower()}"
        rows.append(families.Row(f"dev.rjc.rust.{ORDERING_CLASS}", name, -1, False, False, rust,
                                 families.wrapper(rust, [], [], ORDERING, f"{ORDERING}::{name}", False)))
    for t in TYPES:
        name, path = class_name(t), f"{MODULE}::{class_name(t)}"
        carrier = "bool" if t is BOOL else families.carrier_type(families.rust_signature.parse_type(t.rust))
        there, back = ("{0}", "{0}") if carrier == t.rust else (f"{{0}} as {t.rust}", f"{{0}} as {carrier}")
        both = "" if carrier == t.rust else f".map(|value| value as {carrier}).map_err(|value| value as {carrier})"
        value, pair = f"{carrier}", f"core::result::Result<{carrier}, {carrier}>"

        def add(rust, parameters, receiver, generics, inputs, result, body, moves=False):
            java = {"new": "new_"}.get(rust, camel(rust))
            wrapper = f"__rjc_{name.lower()}_{rust}"
            rows.append(families.Row(f"dev.rjc.rust.{name}", java, parameters, receiver, rust not in ("new", "into_inner"), wrapper,
                                     families.wrapper(wrapper, generics, inputs, result, body, rust not in ("new", "into_inner")), moves))

        this = f"a0: &{path}"
        a1 = there.format("a1")
        add("new", 1, False, [], [f"a0: {carrier}"], path, f"{path}::new({there.format('a0')})")
        add("load", 1, True, [], [this, f"a1: {ORDERING}"], value, back.format("a0.load(a1)"))
        add("store", 2, True, [], [this, f"a1: {carrier}", f"a2: {ORDERING}"], "()", f"a0.store({a1}, a2)")
        for rust in ("swap", *updates(t)):
            add(rust, 2, True, [], [this, f"a1: {carrier}", f"a2: {ORDERING}"], value, back.format(f"a0.{rust}({a1}, a2)"))
        if t is BOOL:
            add("fetch_not", 1, True, [], [this, f"a1: {ORDERING}"], value, "a0.fetch_not(a1)")
        for rust in ("compare_exchange", "compare_exchange_weak"):
            add(rust, 4, True, [], [this, f"a1: {carrier}", f"a2: {carrier}", f"a3: {ORDERING}", f"a4: {ORDERING}"], pair,
                f"a0.{rust}({a1}, {there.format('a2')}, a3, a4){both}")
        call = "a3(value)" if carrier == t.rust else f"a3(value as {carrier}).map(|value| value as {t.rust})"
        add("fetch_update", 3, True, [f"F: FnMut({carrier}) -> Option<{carrier}>"],
            [this, f"a1: {ORDERING}", f"a2: {ORDERING}", "mut a3: F"], pair, f"a0.fetch_update(a1, a2, |value| {call}){both}")
        # The place is the atomic's own memory: the items of the iterators convert a &mut u32 the same way.
        add("get_mut", 0, True, [], [f"a0: &mut {path}"], f"&mut {carrier}", "a0.get_mut()" if carrier == t.rust else "RjcItem::java(a0.get_mut())")
        add("into_inner", 0, True, [], [f"a0: {path}"], value, back.format("a0.into_inner()"), True)
    return rows


def native_types():
    return ((f"dev.rjc.rust.{ORDERING_CLASS}", (ORDERING, f"{ORDERING}::SeqCst", "copy")),
            *((f"dev.rjc.rust.{class_name(t)}", (f"{MODULE}::{class_name(t)}", f"{MODULE}::{class_name(t)}::new({'false' if t is BOOL else 0})", "owned"))
              for t in TYPES))


class Generated:
    """Everything these rules produce, for tools/generate_families.py."""

    def __init__(self, items):
        if not families.usable(items, ORDERING):
            raise ValueError(f"{ORDERING} is not stable on every packaged target")
        for name in ORDERS:
            if f"{ORDERING}::{name}" not in items:
                raise ValueError(f"{ORDERING}::{name} is not a variant of the snapshot")
        self.files = {JAVA / f"{ORDERING_CLASS}.java": ORDERING_FILE, TEST: test_class()}
        self.rust_types = {ORDERING_CLASS: ORDERING}
        self.count = 0
        for t in TYPES:
            name = class_name(t)
            path = f"{MODULE}::{name}"
            if not families.usable(items, path):
                raise ValueError(f"{path} is not stable on every packaged target")
            found = members(t)
            for rust, _ in found:
                if not families.usable(items, f"{path}::{rust}"):
                    raise ValueError(f"{path}::{rust} has a rule but is not a stable function on every packaged target")
            self.files[JAVA / f"{name}.java"] = atomic_class(t)
            self.rust_types[name] = path
            self.count += len(found)
        self.rules = len(members(families.INTEGERS[0])) + 1 + 1      # the integer rules, fetch_not, the enum
        self.classes = len(self.rust_types)
        self.rows, self.types = native_rows(), native_types()

    def rust_program(self):
        return rust_program()
