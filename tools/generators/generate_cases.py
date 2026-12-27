"""Shared machinery for a family written as a table: Java members and rustc-compared test cases.

A family that needs no generator logic of its own lists two things:

- members: `Member(ids, declaration, body, adapted)`, one Java method tagged with its Rust items;
- cases: `Case(item, label, rust, java)`, one test input. `rust` is a Rust block that evaluates to
  a String, `java` Java statements that return one. Both print in Rust's Debug form; the Java side
  has `d(value)` for that, `cell(value)` for a `Place` holding a value, and `guard` turns a `Panic`
  into "panic" as `catch_unwind` does in Rust.

`Table` turns them into the Java members, one Rust program (in parts, so that rustc compiles them
at once) and one JUnit class that compares every case with the program's output. A new family is
a new table; tools/generators/generate_option.py is the first.

Called by the generators; it has no command line of its own.
"""

from dataclasses import dataclass

import platform
import generate_families as families


@dataclass(frozen=True)
class Member:
    """One Java method. `ids` are the Rust items it provides (more than one when Java has one
    form for several, as Option<&T>::copied and Option<&mut T>::copied); `adapted` states how the
    Java form differs from Rust's, empty when it does not."""
    ids: tuple
    declaration: str
    body: str
    adapted: str = ""
    part: str = ""             # the implementing type, for a trait function (IntoIterator::into_iter)
    instance: str = ""         # the trait's arguments, when the type implements it several times (From<u32>)

    def java(self):
        tag = ", ".join(f'"{identifier}"' for identifier in self.ids)
        tag = f"{{{tag}}}" if len(self.ids) > 1 else tag
        note = f"\n     * <p>{self.adapted}." if self.adapted else ""
        adapted = (f', part = "{self.part}"' if self.part else "") + (f', instance = "{self.instance}"' if self.instance else "") + (f', adapted = "{self.adapted}"' if self.adapted else "")
        part = f" for {{@code {self.part}}}" if self.part else ""
        return (f"    /**\n     * {{@code {self.ids[0]}}}" + "".join(f", {{@code {other}}}" for other in self.ids[1:]) + f"{part}.{note}\n     */\n"
                f"    @Rust(value = {tag}{adapted})\n"
                f"    {self.declaration} {{\n        {self.body}\n    }}\n\n")


@dataclass(frozen=True)
class Case:
    """One test input: the Rust item it tests, a label unique for that item, and the code."""
    item: str
    label: str
    rust: str
    java: str


# The Java side's helpers. d gives Rust's Debug text of the library's values.
JAVA_HELPERS = """
    private static <T> Place<T> cell(T value) {
        Object[] held = {value};
        @SuppressWarnings("unchecked") Supplier<T> get = () -> (T) held[0];
        return Place.of(get, next -> held[0] = next);
    }

    /** Rust's Debug text of a value. */
    private static String d(Object value) {
        if (value instanceof Option.Some<?> some) return "Some(" + d(some.value()) + ")";
        if (value instanceof Option.None<?>) return "None";
        if (value instanceof Result.Ok<?, ?> ok) return "Ok(" + d(ok.value()) + ")";
        if (value instanceof Result.Err<?, ?> err) return "Err(" + d(err.error()) + ")";
        if (value instanceof dev.rjc.rust.Tuple2<?, ?> pair) return "(" + d(pair._0()) + ", " + d(pair._1()) + ")";
        if (value instanceof Place<?> place) return d(place.get());
        if (value instanceof String text) return '"' + text + '"';
        return String.valueOf(value);
    }

    private static String guard(Supplier<String> body) {
        try {
            return body.get();
        } catch (Panic panic) {
            return "panic";
        }
    }
"""


class Table:
    """The generated files of one table family."""

    def __init__(self, test, vectors, cases, description, rust_prelude="", java_helpers="", parts=4, system=""):
        self.test, self.vectors, self.cases = test, vectors, list(cases)
        self.description, self.rust_prelude, self.java_helpers, self.parts = description, rust_prelude, java_helpers, parts
        # A case whose label starts with "Windows", "Unix", "Linux" or "Mac" is compared there alone, if this is set. The others give what Rust gives
        # on the system where the expected values were made, so that the tests of another system need values of its own.
        self.system = system
        seen = set()
        for case in self.cases:
            key = (case.item, case.label)
            if key in seen:
                raise ValueError(f"two cases of {case.item} are labelled {case.label}")
            if "\t" in case.label or "|" in case.label:
                raise ValueError(f"the label {case.label!r} of {case.item} has a tab or a bar")
            seen.add(key)

    def left_out(self, case):
        """Whether the case is of another system than this one, where its Rust may not even compile."""
        here = {"Windows": ("Windows",), "Darwin": ("Unix", "Mac")}.get(platform.system(), ("Unix", "Linux"))
        first = case.label.split(" ")[0]
        return bool(self.system) and first in ("Windows", "Unix", "Linux", "Mac") and first not in here

    def rust_programs(self):
        """The program in parts, each its own crate; the joined output lists every case once."""
        parts = max(1, min(self.parts, len(self.cases)))
        programs = []
        for start in range(parts):
            code = ("#![allow(unused_mut, unused_variables, unused_parens, clippy::all)]\n"
                    "use std::panic::{catch_unwind, AssertUnwindSafe};\n\n" + self.rust_prelude +
                    "fn main() {\n    std::panic::set_hook(Box::new(|_| {}));\n")
            for case in self.cases[start::parts]:
                if self.left_out(case):
                    # The test passes over this line here too.
                    code += f"    println!(\"{case.item}\\t{case.label}\\tonly on {case.label.split()[0]}\");\n"
                    continue
                code += (f"    {{\n        let out = catch_unwind(AssertUnwindSafe(|| {{ {case.rust} }})).unwrap_or_else(|_| String::from(\"panic\"));\n"
                         f"        println!(\"{case.item}\\t{case.label}\\t{{}}\", out);\n    }}\n")
            programs.append(code + "}\n")
        return programs

    def test_class(self):
        name = self.test.stem
        arms = "".join(f'            case "{case.item}|{case.label}" -> guard(() -> {{ {case.java} }});\n' for case in self.cases)
        skip = "" if not self.system else f"""                if (elsewhere(fields[1].split(" ")[0])) {{
                    seen.add(fields[0]);
                    cases++;
                    continue;
                }}
"""
        elsewhere = "" if not self.system else """
    /** Whether a case is of another system, by the first word of its label. */
    private static boolean elsewhere(String system) {
        String here = System.getProperty("os.name");
        return switch (system) {
            case "Windows" -> !here.startsWith("Windows");
            case "Unix" -> here.startsWith("Windows");
            case "Linux" -> !here.startsWith("Linux");
            case "Mac" -> !here.startsWith("Mac");
            default -> false;
        };
    }
"""
        # In a thread of its own, whose place is in the message when the time is over.
        limit = "" if not self.system else " @org.junit.jupiter.api.Timeout(value = 300, threadMode = org.junit.jupiter.api.Timeout.ThreadMode.SEPARATE_THREAD)"
        return f"""{families.HEADER}package dev.rjc.rust;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.rjc.runtime.Option;
import dev.rjc.runtime.Place;
import dev.rjc.runtime.Result;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.TreeSet;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;

/**
 * {self.description}
 * Each case's result is compared with what a program compiled with rustc printed ({self.vectors.name}),
 * in Rust's Debug form. Generated from a case table (tools/generators/generate_cases.py).
 */
class {name} {{
    static final int FUNCTIONS = {len({case.item for case in self.cases})};

    @Test{limit} void everyCaseAgreesWithRust() throws Exception {{
        var seen = new TreeSet<String>();
        int cases = 0;
        var wrong = new StringBuilder();
        try (var reader = new BufferedReader(new InputStreamReader(
                {name}.class.getResourceAsStream("{self.vectors.name}"), StandardCharsets.UTF_8))) {{
            for (String line = reader.readLine(); line != null; line = reader.readLine()) {{
                String[] fields = line.split("\\t", -1);
{skip}                String found;
                try {{
                    found = run(fields[0] + "|" + fields[1]);
                }} catch (RuntimeException | Error thrown) {{
                    found = "throws " + thrown + " at " + thrown.getStackTrace()[0];
                }}
                if (!found.equals(fields[2])) wrong.append(fields[0] + " " + fields[1] + ": Rust " + fields[2] + ", Java " + found + "\\n");
                seen.add(fields[0]);
                cases++;
            }}
        }}
        assertEquals("", wrong.toString());
        assertEquals(FUNCTIONS, seen.size());
        assertEquals({len(self.cases)}, cases);
    }}
{elsewhere}{JAVA_HELPERS}{self.java_helpers}
    private static String run(String key) {{
        return switch (key) {{
{arms}            default -> throw new AssertionError("no generated case for " + key);
        }};
    }}
}}
"""


def check_usable(items, members):
    """Every tagged item must be a stable function on every packaged target."""
    for member in members:
        for identifier in member.ids:
            if not families.usable(items, identifier):
                raise ValueError(f"{identifier} has a rule but is not a stable function on every packaged target")
