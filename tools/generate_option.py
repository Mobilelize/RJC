"""Generate the Option and Result functions that take `&mut self` or constrain the type argument.

Option and Result are immutable records in Java (tools/generate_families.py, SUMS). Rust's
`&mut self` functions change the Option where it is stored, so in Java they take the place:
`Option.take(place)` for `slot.take()`, with `dev.rjc.runtime.Place` as everywhere else a `&mut`
crosses into Java. A `&mut T` into the payload is a Place that writes a new Some back into the
Option's place. Functions of `Option<Option<T>>`, `Option<Result<T, E>>`, `Option<(T, U)>` and
their Result counterparts cannot be default methods of a generic interface, so they are static
functions over the constrained type. `Option<&T>` is `Option<T>` in Java, so `copied` returns the
same value.

rust-src 1.94.1 core/src/option.rs and core/src/result.rs: each function below is a match on the
variant (take is mem::replace(self, None); insert writes then unwraps; get_or_insert_with writes
only on None; take_if tests the payload through as_mut, then takes). The tests compare each result
and the Option or Result left in the place with rustc's.

Called by tools/generate_families.py; it has no command line of its own.
"""

import generate_families as families

TEST = families.TEST.with_name("RustOptionTest.java")
VECTORS = families.VECTORS.with_name("rust-option.tsv")
OPTION = "core::option::Option"
RESULT = "core::result::Result"

PLACE = "Option is an immutable record; the &mut self is the Place that holds it"
PLACE_RESULT = "Result is an immutable record; the &mut self is the Place that holds it"
NESTED = "a function of {type}: a static function, as a default method cannot constrain the type argument"
BORROW = "a reference to a Java value is the value, so Option<&T> is Option<T> and the copy is the same value"
BORROW_RESULT = "a reference to a Java value is the value, so Result<&T, E> is Result<T, E> and the copy is the same value"

# The &mut T into the payload of the Option in `self`: reads the payload, writes a new Some.
OPTION_PAYLOAD = "Place.of(() -> ((Some<T>) self.get()).value(), written -> self.set(some(written)))"

# (Rust items, adapted, Java declaration, body) per Java member, by the class it belongs to.
MEMBERS = {
    "Option": [
        ([f"{OPTION}::take"], PLACE, "static <T> Option<T> take(Place<Option<T>> self)",
         "Option<T> old = self.get();\n        self.set(none());\n        return old;"),
        ([f"{OPTION}::replace"], PLACE, "static <T> Option<T> replace(Place<Option<T>> self, T value)",
         "Option<T> old = self.get();\n        self.set(some(value));\n        return old;"),
        ([f"{OPTION}::insert"], PLACE, "static <T> Place<T> insert(Place<Option<T>> self, T value)",
         f"self.set(some(value));\n        return {OPTION_PAYLOAD};"),
        ([f"{OPTION}::get_or_insert"], PLACE, "static <T> Place<T> getOrInsert(Place<Option<T>> self, T value)",
         f"if (self.get() instanceof None) self.set(some(value));\n        return {OPTION_PAYLOAD};"),
        ([f"{OPTION}::get_or_insert_with"], PLACE, "static <T> Place<T> getOrInsertWith(Place<Option<T>> self, Supplier<T> f)",
         f"if (self.get() instanceof None) self.set(some(f.get()));\n        return {OPTION_PAYLOAD};"),
        ([f"{OPTION}::take_if"], PLACE + "; the predicate's &mut T is a Place too",
         "static <T> Option<T> takeIf(Place<Option<T>> self, Predicate<Place<T>> predicate)",
         f"if (self.get() instanceof Some && predicate.test({OPTION_PAYLOAD})) return take(self);\n        return none();"),
        ([f"{OPTION}::as_mut"], PLACE, "static <T> Option<Place<T>> asMut(Place<Option<T>> self)",
         f"return self.get() instanceof Some ? some({OPTION_PAYLOAD}) : none();"),
        ([f"{OPTION}::flatten"], NESTED.format(type="Option<Option<T>>"), "static <T> Option<T> flatten(Option<Option<T>> self)",
         "return self instanceof Some<Option<T>> held ? held.value() : none();"),
        ([f"{OPTION}::transpose"], NESTED.format(type="Option<Result<T, E>>"),
         "static <T, E> Result<Option<T>, E> transpose(Option<Result<T, E>> self)",
         "if (!(self instanceof Some<Result<T, E>> held)) return Result.ok(none());\n"
         "        return held.value() instanceof Result.Ok<T, E> ok ? Result.ok(some(ok.value())) : Result.err(((Result.Err<T, E>) held.value()).error());"),
        ([f"{OPTION}::unzip"], NESTED.format(type="Option<(T, U)>"),
         "static <T, U> Tuple2<Option<T>, Option<U>> unzip(Option<Tuple2<T, U>> self)",
         "return self instanceof Some<Tuple2<T, U>> held ? new Tuple2<>(some(held.value()._0()), some(held.value()._1()))"
         " : new Tuple2<>(none(), none());"),
        ([f"{OPTION}<&T>::copied", f"{OPTION}<&mut T>::copied"], BORROW, "default Option<T> copied()", "return this;"),
    ],
    "Result": [
        ([f"{RESULT}::as_mut"], PLACE_RESULT, "static <T, E> Result<Place<T>, Place<E>> asMut(Place<Result<T, E>> self)",
         "if (self.get() instanceof Ok) return ok(Place.of(() -> ((Ok<T, E>) self.get()).value(), value -> self.set(ok(value))));\n"
         "        return err(Place.of(() -> ((Err<T, E>) self.get()).error(), error -> self.set(err(error))));"),
        ([f"{RESULT}::transpose"], NESTED.format(type="Result<Option<T>, E>"),
         "static <T, E> Option<Result<T, E>> transpose(Result<Option<T>, E> self)",
         "if (self instanceof Err<Option<T>, E> held) return Option.some(err(held.error()));\n"
         "        Option<T> value = ((Ok<Option<T>, E>) self).value();\n"
         "        return value instanceof Option.Some<T> some ? Option.some(ok(some.value())) : Option.none();"),
        ([f"{RESULT}::flatten"], NESTED.format(type="Result<Result<T, E>, E>"),
         "static <T, E> Result<T, E> flatten(Result<Result<T, E>, E> self)",
         "return self instanceof Ok<Result<T, E>, E> held ? held.value() : err(((Err<Result<T, E>, E>) self).error());"),
        ([f"{RESULT}<&T, E>::copied", f"{RESULT}<&mut T, E>::copied"], BORROW_RESULT, "default Result<T, E> copied()", "return this;"),
    ],
}


def members(java_class):
    """The Java members for the sealed interface of Option or Result."""
    text = ""
    for ids, adapted, declaration, body in MEMBERS.get(java_class, []):
        tag = ", ".join(f'"{identifier}"' for identifier in ids)
        tag = f"{{{tag}}}" if len(ids) > 1 else tag
        text += (f"    /**\n     * {{@code {ids[0]}}}" + "".join(f", {{@code {other}}}" for other in ids[1:]) + ".\n"
                 f"     * <p>{adapted}.\n     */\n"
                 f"    @Rust(value = {tag}, adapted = \"{adapted}\")\n"
                 f"    {declaration} {{\n        {body}\n    }}\n\n")
    return text


# ---- tests: (Rust item, label, Rust block giving a String, Java statements returning a String) ----

OPTIONS = [("None", "None::<i32>", "Option.<Integer>none()"), ("Some(1)", "Some(1i32)", "Option.some(1)"),
           ("Some(7)", "Some(7i32)", "Option.some(7)")]
RESULTS = [("Ok(1)", "Ok::<i32, i32>(1)", "Result.<Integer, Integer>ok(1)"),
           ("Err(3)", "Err::<i32, i32>(3)", "Result.<Integer, Integer>err(3)")]


def cases():
    found = []
    add = lambda item, label, rust, java: found.append((item, label, rust, java))
    for label, rust, java in OPTIONS:
        add(f"{OPTION}::take", label, f"let mut o = {rust}; let r = o.take(); format!(\"{{:?}}~{{:?}}\", r, o)",
            f"var o = cell({java}); var r = Option.take(o); return d(r) + \"~\" + d(o.get());")
        add(f"{OPTION}::replace", label, f"let mut o = {rust}; let r = o.replace(5); format!(\"{{:?}}~{{:?}}\", r, o)",
            f"var o = cell({java}); var r = Option.replace(o, 5); return d(r) + \"~\" + d(o.get());")
        for name, java_name, rust_argument, java_argument in (("insert", "insert", "5", "5"), ("get_or_insert", "getOrInsert", "5", "5"),
                                                              ("get_or_insert_with", "getOrInsertWith", "|| 9", "() -> 9")):
            add(f"{OPTION}::{name}", label,
                f"let mut o = {rust}; let r = o.{name}({rust_argument}); *r += 10; let r = *r; format!(\"{{:?}}~{{:?}}\", r, o)",
                f"var o = cell({java}); var r = Option.{java_name}(o, {java_argument}); r.set(r.get() + 10); "
                f"return d(r.get()) + \"~\" + d(o.get());")
        for predicate, rust_predicate, java_predicate in (("bump", "|x: &mut i32| { *x += 1; *x > 2 }", "x -> { x.set(x.get() + 1); return x.get() > 2; }"),
                                                          ("never", "|x: &mut i32| *x > 100", "x -> x.get() > 100")):
            add(f"{OPTION}::take_if", f"{label},{predicate}",
                f"let mut o = {rust}; let r = o.take_if({rust_predicate}); format!(\"{{:?}}~{{:?}}\", r, o)",
                f"var o = cell({java}); var r = Option.takeIf(o, {java_predicate}); return d(r) + \"~\" + d(o.get());")
        add(f"{OPTION}::as_mut", label,
            f"let mut o = {rust}; let r = o.as_mut().map(|r| {{ *r += 10; *r }}); format!(\"{{:?}}~{{:?}}\", r, o)",
            f"var o = cell({java}); var r = Option.asMut(o).map(p -> {{ p.set(p.get() + 10); return p.get(); }}); "
            f"return d(r) + \"~\" + d(o.get());")
    for label, rust, java in (("None", "None::<Option<i32>>", "Option.<Option<Integer>>none()"),
                              ("Some(None)", "Some(None::<i32>)", "Option.some(Option.<Integer>none())"),
                              ("Some(Some(4))", "Some(Some(4i32))", "Option.some(Option.some(4))")):
        add(f"{OPTION}::flatten", label, f"format!(\"{{:?}}\", {rust}.flatten())", f"return d(Option.flatten({java}));")
    for label, rust, java in (("None", "None::<Result<i32, i32>>", "Option.<Result<Integer, Integer>>none()"),
                              ("Some(Ok(1))", "Some(Ok::<i32, i32>(1))", "Option.some(Result.<Integer, Integer>ok(1))"),
                              ("Some(Err(3))", "Some(Err::<i32, i32>(3))", "Option.some(Result.<Integer, Integer>err(3))")):
        add(f"{OPTION}::transpose", label, f"format!(\"{{:?}}\", {rust}.transpose())", f"return d(Option.transpose({java}));")
    for label, rust, java in (("None", "None::<(i32, i32)>", "Option.<Tuple2<Integer, Integer>>none()"),
                              ("Some((1, 2))", "Some((1i32, 2i32))", "Option.some(new Tuple2<>(1, 2))")):
        add(f"{OPTION}::unzip", label, f"format!(\"{{:?}}\", {rust}.unzip())", f"return d(Option.unzip({java}));")
    for borrow in ("&", "&mut "):
        for label, rust, java in (("None", f"None::<{borrow}i32>", "Option.<Integer>none()"), ("Some(4)", f"Some({borrow}x)", "Option.some(4)")):
            add(f"{OPTION}<{borrow}T>::copied", label, f"let mut x = 4i32; let o: Option<{borrow}i32> = {rust}; format!(\"{{:?}}\", o.copied())",
                f"return d({java}.copied());")
    for label, rust, java in RESULTS:
        add(f"{RESULT}::as_mut", label,
            f"let mut r = {rust}; let t = match r.as_mut() {{ Ok(v) => {{ *v += 10; format!(\"Ok({{}})\", v) }}, "
            f"Err(e) => {{ *e += 20; format!(\"Err({{}})\", e) }} }}; format!(\"{{}}~{{:?}}\", t, r)",
            f"var r = cell({java}); var m = Result.asMut(r); String t; "
            f"if (m.isOk()) {{ var p = m.unwrap(); p.set(p.get() + 10); t = \"Ok(\" + p.get() + \")\"; }} "
            f"else {{ var p = m.unwrapErr(); p.set(p.get() + 20); t = \"Err(\" + p.get() + \")\"; }} "
            f"return t + \"~\" + d(r.get());")
        for borrow in ("&", "&mut "):
            value = rust.replace("Ok::<i32, i32>(1)", f"Ok::<{borrow}i32, i32>({borrow}x)").replace("Err::<i32, i32>", f"Err::<{borrow}i32, i32>")
            add(f"{RESULT}<{borrow}T, E>::copied", label, f"let mut x = 1i32; let r = {value}; format!(\"{{:?}}\", r.copied())",
                f"return d({java}.copied());")
    for label, rust, java in (("Ok(None)", "Ok::<Option<i32>, i32>(None)", "Result.<Option<Integer>, Integer>ok(Option.none())"),
                              ("Ok(Some(1))", "Ok::<Option<i32>, i32>(Some(1))", "Result.<Option<Integer>, Integer>ok(Option.some(1))"),
                              ("Err(3)", "Err::<Option<i32>, i32>(3)", "Result.<Option<Integer>, Integer>err(3)")):
        add(f"{RESULT}::transpose", label, f"format!(\"{{:?}}\", {rust}.transpose())", f"return d(Result.transpose({java}));")
    for label, rust, java in (("Ok(Ok(1))", "Ok::<Result<i32, i32>, i32>(Ok(1))", "Result.<Result<Integer, Integer>, Integer>ok(Result.ok(1))"),
                              ("Ok(Err(3))", "Ok::<Result<i32, i32>, i32>(Err(3))", "Result.<Result<Integer, Integer>, Integer>ok(Result.err(3))"),
                              ("Err(4)", "Err::<Result<i32, i32>, i32>(4)", "Result.<Result<Integer, Integer>, Integer>err(4)")):
        add(f"{RESULT}::flatten", label, f"format!(\"{{:?}}\", {rust}.flatten())", f"return d(Result.flatten({java}));")
    return found


def rust_program():
    code = ("#![allow(unused_mut, unused_variables, clippy::all)]\nuse std::panic::{catch_unwind, AssertUnwindSafe};\n\n"
            "fn main() {\n    std::panic::set_hook(Box::new(|_| {}));\n")
    for item, label, rust, _ in cases():
        code += (f"    {{\n        let out = catch_unwind(AssertUnwindSafe(|| {{ {rust} }})).unwrap_or_else(|_| String::from(\"panic\"));\n"
                 f"        println!(\"{item}\\t{label}\\t{{}}\", out);\n    }}\n")
    return code + "}\n"


def test_class():
    found = cases()
    arms = "".join(f'            case "{item}|{label}" -> guard(() -> {{ {java} }});\n' for item, label, _, java in found)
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
 * Runs the Option and Result functions that take a place or a nested type (tools/generate_option.py)
 * and compares the result and the value left in the place with rustc's, printed in Rust's Debug form.
 */
class RustOptionTest {{
    static final int FUNCTIONS = {len({item for item, _, _, _ in found})};

    @Test void everyFunctionAgreesWithRust() throws Exception {{
        var seen = new TreeSet<String>();
        int cases = 0;
        try (var reader = new BufferedReader(new InputStreamReader(
                RustOptionTest.class.getResourceAsStream("rust-option.tsv"), StandardCharsets.UTF_8))) {{
            for (String line = reader.readLine(); line != null; line = reader.readLine()) {{
                String[] fields = line.split("\\t", -1);
                assertEquals(fields[2], run(fields[0] + "|" + fields[1]), fields[0] + " " + fields[1]);
                seen.add(fields[0]);
                cases++;
            }}
        }}
        assertEquals(FUNCTIONS, seen.size());
        assertEquals({len(found)}, cases);
    }}

    private static <T> Place<T> cell(T value) {{
        Object[] held = {{value}};
        @SuppressWarnings("unchecked") Supplier<T> get = () -> (T) held[0];
        return Place.of(get, next -> held[0] = next);
    }}

    /** Rust's Debug text of a value. */
    private static String d(Object value) {{
        if (value instanceof Option.Some<?> some) return "Some(" + d(some.value()) + ")";
        if (value instanceof Option.None<?>) return "None";
        if (value instanceof Result.Ok<?, ?> ok) return "Ok(" + d(ok.value()) + ")";
        if (value instanceof Result.Err<?, ?> err) return "Err(" + d(err.error()) + ")";
        if (value instanceof dev.rjc.rust.Tuple2<?, ?> pair) return "(" + d(pair._0()) + ", " + d(pair._1()) + ")";
        return String.valueOf(value);
    }}

    private static String guard(Supplier<String> body) {{
        try {{
            return body.get();
        }} catch (Panic panic) {{
            return "panic";
        }}
    }}

    private static String run(String key) {{
        return switch (key) {{
{arms}            default -> throw new AssertionError("no generated case for " + key);
        }};
    }}
}}
"""


class Generated:
    """What tools/generate_families.py needs: the test, the count and the Rust program."""

    def __init__(self, items):
        for java_class in MEMBERS:
            for ids, _, _, _ in MEMBERS[java_class]:
                for identifier in ids:
                    if not families.usable(items, identifier):
                        raise ValueError(f"{identifier} has a rule but is not a stable function on every packaged target")
        self.files = {TEST: test_class()}
        self.count = sum(len(ids) for group in MEMBERS.values() for ids, _, _, _ in group)
        self.rules = sum(len(group) for group in MEMBERS.values())

    def rust_program(self):
        return rust_program()
