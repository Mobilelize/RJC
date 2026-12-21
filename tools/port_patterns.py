"""Port patterns: recurring situations of a Rust port, each with a signal, a recipe and an example.

One canonical definition per pattern. The inventory (rust_inventory.py) tags each function row
with the patterns whose signal matches it; docs/PORT-PATTERNS.md is generated from this file
(`python tools/port_patterns.py --write`; test_port_patterns checks it is current).

A signal is a test on an inventory row: the signature shape, the owner's traits and the source
leads. It says which recipe to read first, not that the recipe is enough: a port is done when its
rustc comparison passes.
"""

import argparse
from dataclasses import dataclass
from pathlib import Path
import re

ROOT = Path(__file__).resolve().parents[1]
DOCUMENT = ROOT / "docs" / "PORT-PATTERNS.md"


def has(row, *labels):
    return any(row.get(label) for label in labels)


def result(row):
    return row.get("result", "")


def owner_short(row):
    return row.get("owner", "").rsplit("::", 1)[-1]


@dataclass(frozen=True)
class Pattern:
    id: str
    name: str
    signal: str        # the signal, in words, as the matcher tests it
    matches: object    # row -> bool
    recipe: str
    examples: str
    pitfalls: str


PATTERNS = (
    Pattern("P01", "One shape on many types",
            "family_size of 4 or more: the same name and signature shape (widths removed) on several types",
            lambda row: row.get("family_size", "0").isdigit() and int(row.get("family_size", "0")) >= 4,
            "Write one generator rule for the whole family, not one member. List it with "
            "`python tools/rjc_dev.py ports --families <prefix>`; add the rule to tools/generate_families.py "
            "(or the family's generator) and regenerate with --rustc, which computes the expected values per type.",
            "Integer families (wrapping_*, checked_*, overflowing_*) in tools/generate_families.py; "
            "try_reserve on every collection (D-2026-12-10-18).",
            "Types of one family still differ: signed vs unsigned, float NaN, width-dependent panics. "
            "The per-type rustc cases catch it; do not special-case by hand without them."),
    Pattern("P02", "One-call delegate",
            "delegates_to is set: the body is a single call",
            lambda row: bool(row.get("delegates_to")),
            "Port the callee first, or together: the delegate takes the callee's rules (allocation, panics, "
            "native form). Its row in the inventory says which group it is in.",
            "Vec::dedup_by_key -> dedup_by; Vec::retain -> retain_mut.",
            "The delegate may adapt the arguments (a closure wrapping another), which changes the Java shape."),
    Pattern("P03", "Copy value in or out",
            "the result is an Option, a Bound, a tuple or an Ordering",
            lambda row: bool(re.match(r"(?:core::option::)?Option<|(?:core::ops::)?Bound<|\((?!\)$)|(?:core::cmp::)?Ordering$",
                                      result(row))),
            "A Copy Rust value is an immutable Java object passed by value: a NATIVE_TYPES entry with access "
            "\"copy\" (tools/generate_families.py); in native code it is passed and returned by value, also "
            "through helper methods.",
            "Bound and tuples (D-2026-12-10-19); helper results (D-2026-12-10-28).",
            "An Option of an owned value is owned (valueType propagates it, D-2026-12-10-27): it is no longer "
            "passed by value."),
    Pattern("P04", "Growing an owned value",
            "&mut self, with an allocation lead in the body or a callee",
            lambda row: row.get("receiver") == "&mut self" and has(row, "allocates", "callee_allocates"),
            "Native wrappers reserve first, so an allocation failure is a Java fault and never an abort "
            "(D-2026-12-07): compute the growth Rust's own steps will ask for, reserve it, then call std. The "
            "row is fallible.",
            "String::replace_range reserves Splice's growth (STRING_NATIVE_BODIES, D-2026-12-10-25); "
            "from_utf16_lossy reserves before each push (D-2026-12-10-26).",
            "Count every growth site, including callees (callee_allocates): splice can grow twice; push grows "
            "by Rust's amortized rule, not by one. Capacity is observable: compare it with rustc."),
    Pattern("P05", "Consumes self",
            "receiver is self and the owner is not Copy",
            lambda row: row.get("receiver") == "self" and "Copy" not in row.get("owner_traits", ""),
            "The native row moves its receiver (Row(..., moves=True)): a moved local is passed by name and "
            "rustc rejects any later use. On the JVM the Java object stays; say so with an adapted note when "
            "Java keeps it usable.",
            "into_iter rows (generate_walks.into_rows, D-2026-12-10-23); Option/Result self methods "
            "(SumMember.row in tools/generate_families.py); FromUtf8Error::into_bytes.",
            "A Java caller may use the object again; the native form must not. Keep the example's later uses "
            "out of native code or the build fails, as it should."),
    Pattern("P06", "&self on Option or Result",
            "the owner is Option or Result and the receiver is &self",
            lambda row: owner_short(row) in ("Option", "Result") and row.get("receiver") == "&self",
            "The wrapper takes `A0: core::borrow::Borrow<Option<T>>` and calls through "
            "`core::borrow::Borrow::borrow(&a0)`, so it accepts the value and a borrow alike.",
            "SumMember.wrapper in tools/generate_families.py.",
            "An owned payload makes the Option owned (P03 pitfall)."),
    Pattern("P07", "Borrowing iterator",
            "the result is an Iter, Keys, Values or Range with a borrowed lifetime",
            lambda row: bool(re.search(r"::(?:Iter|Keys|Values|Range|Chars|Bytes)<'", result(row))),
            "A walk class: an entry in NATIVE_WALKS (tools/generators/generate_walks.py) with initial Default::default(); "
            "rows next, nextBack when DoubleEndedIterator, len when ExactSizeIterator, from the impl rows. "
            "ITERATOR_RESULT (tools/generators/generate_vec.py) maps the result to the std type; SET_OPERATION one that borrows two collections.",
            "Collection iterators (D-2026-12-10-20); ranges (D-2026-12-10-21); slice chunks and windows, "
            "typed `core::slice::Chunks<'_, _>` and unassigned (D-2026-12-10-29).",
            "The iterator borrows its collection: the collection is not changed while it lives (rustc E0502)."),
    Pattern("P08", "Drain: an iterator that holds &mut",
            "the result is a Drain",
            lambda row: "Drain<" in result(row),
            "NATIVE_DRAINS with initial ASSIGNED (it has no Default); its Java local lives in a Java block, "
            "which is its Rust block (D-2026-12-10-22), so the borrow ends there.",
            "Vec::drain, String::drain (D-2026-12-10-24); VecDeque/HashSet/HashMap drains (D-2026-12-10-21).",
            "Using the collection while the drain lives is rustc E0499: put the drain in a block. A dropped "
            "Drain removes the rest of its range: test partly consumed drains."),
    Pattern("P09", "Into an iterator",
            "named into_iter, or the result is an IntoIter",
            lambda row: row.get("name") == "into_iter" or "IntoIter" in result(row),
            "NATIVE_INTO and into_rows (tools/generators/generate_walks.py): one generic wrapper "
            "`__rjc_collection_into_iter<C: IntoIterator>`, moving.",
            "Seven collections (D-2026-12-10-23).",
            "See P05: the collection is moved."),
    Pattern("P10", "A range parameter",
            "a generic bound is RangeBounds",
            lambda row: "RangeBounds" in row.get("bounds", ""),
            "Java passes a Tuple2 of two Bounds (the carrier); native_row in tools/generators/generate_vec.py turns it "
            "into Rust's (Bound, Bound), which is a RangeBounds.",
            "extend_from_within, drain, replace_range, BTreeMap::range (D-2026-12-10-19, -21).",
            "slice::range panics in a fixed order with fixed messages (start > end, end > len, overflow of "
            "an included end): copy the order; test every Bound kind against rustc."),
    Pattern("P11", "Error type without a class",
            "the result is a Result whose error type has no Java class yet",
            lambda row: row.get("java_rule") == "a Java class for a Rust type" and "Error" in row.get("java_reason", ""),
            "Generate the error class with its accessors (tools/generators/generate_utf.py: utf8_error_class and the "
            "others); a Copy error is a copy native type, an owned one ASSIGNED.",
            "Utf8Error, FromUtf8Error, FromUtf16Error (D-2026-12-10-26, -27); TryReserveError (D-2026-12-09-22).",
            "The Java check must find the same error position as Rust (valid_up_to, error_len): compare on "
            "invalid inputs at every position."),
    Pattern("P12", "Cow result",
            "the result is a Cow",
            lambda row: "Cow<" in result(row),
            "The owned and borrowed cases carry the same value: Java returns the value (a String for "
            "Cow<str>), by the translator's Cow rule (tools/rust_signature.py: str, Path, OsStr, CStr). JVM-only until a native Cow exists.",
            "String::from_utf8_lossy (D-2026-12-10-26).",
            "Nothing observable differs in Java; do not invent a borrowed/owned flag."),
    Pattern("P13", "Panics with a message",
            "a panic lead in the body or a callee",
            lambda row: has(row, "panics", "callee_panics"),
            "Java throws dev.rjc.runtime.Panic with Rust's exact message, checked in Rust's order; "
            "assert!(cond) without a message panics with \"assertion failed: cond\". The generated tests "
            "compare the message with rustc.",
            "NOT_BOUNDARY and String::drain's boundary checks in tools/generators/generate_vec.py.",
            "Two checks can fail at once: the first in Rust's order wins. Panics inside callees count too."),
    Pattern("P14", "Allocates before it can fail",
            "the result is a Result and the body or a callee allocates",
            lambda row: bool(re.match(r"(?:core::result::)?Result<", result(row))) and has(row, "allocates", "callee_allocates"),
            "Read where std allocates relative to the error. If the growth is known before the call, reserve "
            "it (P04). If std allocates before deciding the error and the amount is not known, the function "
            "is JVM-only with a NOT_NATIVE reason.",
            "String::from_utf16 is JVM-only for this reason (NOT_NATIVE in tools/generators/generate_utf.py); "
            "from_utf8 is native (D-2026-12-10-27).",
            "An OOM on the JVM plays Rust's AllocError: match Rust's outcome (D-2026-12-10-04)."),
    Pattern("P15", "Closure parameter",
            "a generic bound is a closure (Fn, FnMut, FnOnce)",
            lambda row: "closure" in row.get("bounds", ""),
            "Java takes the java.util.function type the translator picks; native closures follow "
            "'Closures in native code' (docs/DEVELOPMENT-INFRASTRUCTURE.md). The native row is a wrapper "
            "generic in F: FnOnce/FnMut over the payload's native value (RustKernelEmitter.FUNCTIONS gives "
            "each java.util.function shape); where Rust's closure gets &T, require T: Copy and pass *value. "
            "Owned collections derive the wrapper from the bound itself (generate_vec.closure_shape): add an "
            "input or result form there, not a per-function entry.",
            "Option::map and friends (D-2026-12-10-05; native D-2026-12-10-35); Iterator::fold; Vec::retain.",
            "A closure may panic or call back into the collection; the JVM form must not observe a "
            "half-changed collection where Rust would not."),
    Pattern("P16", "Node collection allocation",
            "the owner is a BTreeMap, BTreeSet or LinkedList and it allocates",
            lambda row: owner_short(row) in ("BTreeMap", "BTreeSet", "LinkedList") and has(row, "allocates", "callee_allocates"),
            "Their native forms may abort on out of memory, as in Rust: node allocation cannot be "
            "reserved first (owner decision D-2026-12-10-15).",
            "tools/generators/generate_btree.py, tools/generators/generate_linked.py.",
            "Only these collections; every other native allocation reserves first (P04)."),
    Pattern("P17", "Borrowed result",
            "the result is a reference",
            lambda row: result(row).startswith("&"),
            "A library row returns the borrow as the value (D-2026-12-10-05); a native helper method may not "
            "return a borrow (D-2026-12-10-28).",
            "Vec::first via slices; String::as_str.",
            "A Java caller keeps the reference beyond the Rust lifetime: it is a copy or a view, say which."),
)

PATTERNS += (
    Pattern("P18", "Order of unsigned values",
            "an order function (cmp, partial_cmp, lt, le, gt, ge, max, min, clamp, is_sorted, sort)",
            lambda row: row.get("name", "").split("#")[0] in ("cmp", "partial_cmp", "lt", "le", "gt", "ge", "max", "min",
                                                               "clamp", "is_sorted", "sort", "sort_unstable"),
            "Compare by the Rust type's own order: in Java by the element type's compare (t.compare in "
            "generate_families.py), in native code on the Rust values, never on the Java carriers.",
            "Iterator::cmp and friends (D-2026-12-10-31): Java bodies per element type, native rows on Rust items.",
            "An unsigned value is carried by a signed Java value: u32::MAX is -1 in Java. Keep the Rust "
            "item type inside an iterator and use RjcItem::java when yielding to Java code. "
            "Test with the type's MAX."),
)

PATTERNS += (
    Pattern("P19", "A &mut into a collection (Place)",
            "the result is a &mut, or holds one (Option<&mut V>, an Entry)",
            lambda row: "&mut" in result(row) or bool(re.search(r"(?:Occupied|Vacant)?Entry<'", result(row))),
            "Java's Place<T> is Rust's &mut T in native code (generate_entries.native_types): get and set "
            "rows, reborrowed per call; a value that holds one is owned. A wrapper whose result borrows a "
            "borrowed receiver names that lifetime ('b), a moved receiver gives the map's ('a).",
            "Map entries, get_mut (D-2026-12-10-32).",
            "The Place's type comes from the Java type argument: exact for a map's V, not for an unsigned "
            "element (its carrier differs). The collection must not change while the Place lives (E0499)."),
)

CHECKLIST = (
    "Find the row: `python tools/rjc_dev.py inventory --prefix <path>`, and its plan group and patterns "
    "in build/rust-inventory/inventory.tsv.",
    "Read the patterns' recipes below, then the source leads' lines in the pinned rust-src "
    "(body_at, allocates, panics, callee_*).",
    "Port by a generator rule, never hand-written Java (AGENTS.md); one rule per family (P01).",
    "Regenerate: `python tools/generate_families.py --rustc rustc`, or `python tools/rjc_dev.py quick <TestClass>`.",
    "Compare with rustc: the generated runtime tests (RustVecTest and the others) must pass.",
    "Native form: add the example to examples/native-jar and run NativeExecutionTest (plain Java equals native).",
    "Record: a decision in docs/ARCHITECTURE.md, the progress line in docs/EXECUTION-PLAN.md, then "
    "`python tools/rjc_dev.py generate`.",
    "Verify: `./gradlew rjcVerifyLocal` (and `:compiler:test` when the compiler changed).",
)

# Failures met in earlier ports and what fixed them. Add a row when a new one costs time.
FAILURES = (
    ("rustc E0499 / E0502: a drain or iterator borrow lives to the function's end",
     "Put the Java local in a block: its Rust block ends the borrow (D-2026-12-10-22)."),
    ("rustc E0505: a value borrowed, then moved",
     "Use the borrow first (format, compare), then move."),
    ("InvalidIr \"a Rust value needs a type and an initial value\"",
     "A type without Default gets initial ASSIGNED (`<assigned before use>`); rustc checks assignment."),
    ("Structure test: \"declares ... but ... translates to ...\"",
     "State the difference with an ADAPTED note (or fix the generated signature)."),
    ("\"this constructor parameter type has no native form\"",
     "A type-variable parameter takes the argument's attributed type (constructor lowering)."),
    ("A NATIVE_TYPES or iterator regex picks the wrong group",
     "Each regex alternative has its own groups: pick by the alternative that matched."),
    ("An empty test label breaks the Java case table",
     "Use \"-\" for the empty input in BYTES/UNITS-style case lists."),
    ("Backslashes in a Bash heredoc break Java strings",
     "Write the patch script with the Write tool and assert each match is unique."),
    ("A NameError at generator import: a constant used before its definition",
     "Use the literal or move the definition up."),
    ("rustc \"expected named lifetime parameter\" in a generated wrapper",
     "Two borrowed inputs and a borrowed result: name the receiver's lifetime on it (generate_slice row)."),
    ("RustIntrinsic fails to load: \"duplicate element: <class>\"",
     "A row's Java class must use the package the other rows of that class use before layout "
     "(dev.rjc.runtime.Option, not dev.rjc.rust.Option)."),
    ("A ported function has Java but no native row and no reason",
     "Give it a native form, or record why in its generator's native_reason() or NOT_NATIVE (D-2026-12-10-30)."),
    ("Native order differs from plain Java on unsigned items",
     "Compare Rust values, not RjcItem's Java values (P18)."),
    ("rustc E0405 \"cannot find trait RjcItem\" in a packaged program",
     "Name RjcItem only in wrappers that call RjcItem::java( (the compiler adds the trait on that call); "
     "tools/test_native_table.py checks it."),
    ("javac \"cannot find symbol import dev.rjc.runtime.X\" in the generated bindings",
     "A runtime support class used by generated classes must be staged (NativeJarPackager.supportClasses)."),
    ("A patch script writes a real line break into a Python f-string",
     "In a patch file, code that should contain \\n must escape it, or the generator no longer parses."),
    ("A helper or entry with a library value is refused",
     "Entries keep boundary types; helpers take values and lend owned ones (D-2026-12-10-28), and return what they made (D-2026-12-17-02)."),
)


def tag(row):
    """The ids of the patterns whose signal matches an inventory row."""
    return [pattern.id for pattern in PATTERNS if pattern.matches(row)]


def render():
    lines = ["# Port patterns", "",
             "Generated from `tools/port_patterns.py` by `python tools/port_patterns.py --write`; edit that file, "
             "not this one. `python tools/rjc_dev.py inventory` tags each Rust function with these ids "
             "(column `patterns`) and counts them.", "",
             "A signal says which recipe to read first. A port is done when its rustc comparison passes.", "",
             "## Checklist for every port", ""]
    lines += [f"{index}. {step}" for index, step in enumerate(CHECKLIST, 1)]
    lines += ["", "## Patterns", ""]
    for pattern in PATTERNS:
        lines += [f"### {pattern.id} — {pattern.name}", "",
                  f"- **Signal:** {pattern.signal}.",
                  f"- **Recipe:** {pattern.recipe}",
                  f"- **Example:** {pattern.examples}",
                  f"- **Pitfalls:** {pattern.pitfalls}", ""]
    lines += ["## Failures met before", "", "| Failure | Fix |", "|---|---|"]
    lines += [f"| {failure} | {fix} |" for failure, fix in FAILURES]
    return "\n".join(lines) + "\n"


def main():
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--write", action="store_true", help=f"write {DOCUMENT.relative_to(ROOT).as_posix()}")
    arguments = parser.parse_args()
    current = DOCUMENT.read_text(encoding="utf-8") if DOCUMENT.is_file() else ""
    if arguments.write:
        if current != render():
            DOCUMENT.write_text(render(), encoding="utf-8", newline="\n")
        return 0
    if current != render():
        print(f"{DOCUMENT.relative_to(ROOT).as_posix()} is stale; run python tools/port_patterns.py --write")
        return 1
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
