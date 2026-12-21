"""Generate the Option and Result functions that take `&mut self` or constrain the type argument.

Option and Result are immutable records in Java (tools/generate_families.py, SUMS). Rust's
`&mut self` functions change the Option where it is stored, so in Java they take the place:
`Option.take(place)` for `slot.take()`, with `dev.rjc.runtime.Place` as everywhere else a `&mut`
crosses into Java. A `&mut T` into the payload is a Place that writes a new Some back into the
Option's place. Functions of `Option<Option<T>>`, `Option<Result<T, E>>`, `Option<(T, U)>` and
their Result counterparts cannot be default methods of a generic interface, so they are static
functions over the constrained type. `Option<&T>` is `Option<T>` in Java, so `copied` returns the
same value. `iter`, `iter_mut` and `into_iter` return the iterator classes of
tools/generators/generate_walks.py (OptionIter, ...) over the one payload; an `iter_mut` item is a Place into
the payload, as `as_mut`'s is.

rust-src 1.94.1 core/src/option.rs and core/src/result.rs: each function below is a match on the
variant (take is mem::replace(self, None); insert writes then unwraps; get_or_insert_with writes
only on None; take_if tests the payload through as_mut, then takes). The tests compare each result
and the Option or Result left in the place with rustc's.

Called by tools/generate_families.py; it has no command line of its own.
"""

import generate_cases
from generate_cases import Case, Member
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
RESULT_PAYLOAD = "Place.of(() -> ((Ok<T, E>) self.get()).value(), written -> self.set(ok(written)))"
# rust-src 1.94.1 core/src/option.rs 1390-1419, result.rs 1046-1079: self.as_ref().map(Deref::deref) and
# self.as_mut().map(DerefMut::deref_mut). Java has no Deref trait, so the caller passes T's deref, as fromIter takes f.
DEREF = "Java has no Deref trait: the caller passes T's deref (Box::get), which Rust's body applies to the payload"
DEREF_MUT = ("Java has no DerefMut trait: the caller passes T's deref_mut, from the Place of the payload to a Place of the target "
             "(p -> p.get().asMut())")
INTO = "core::iter::IntoIterator::into_iter"
INTO_NOTE = "Rust moves the value into the iterator; a Java record is immutable, so it stays as it was"

# Per Java member: (Rust items, adapted, Java declaration, body), by the class it belongs to.
_MEMBERS = {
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
        ([f"{OPTION}::as_deref"], DEREF, "static <T, U> Option<U> asDeref(Option<T> self, Function<? super T, ? extends U> deref)",
         "return self instanceof Some<T> held ? some(deref.apply(held.value())) : none();"),
        ([f"{OPTION}::as_deref_mut"], PLACE + "; " + DEREF_MUT,
         "static <T, U> Option<Place<U>> asDerefMut(Place<Option<T>> self, Function<? super Place<T>, ? extends Place<U>> derefMut)",
         "return asMut(self) instanceof Some<Place<T>> held ? some(derefMut.apply(held.value())) : none();"),
        ([f"{OPTION}::as_pin_ref"], "a function of Pin<&Option<T>>: a static function; a &T is the Java value, so Pin<&T> is Pin<T>",
         "static <T> Option<Pin<T>> asPinRef(Pin<Option<T>> self)",
         "return Pin.getRef(self) instanceof Some<T> held ? some(new Pin<>(held.value())) : none();"),
        ([f"{OPTION}::as_pin_mut"], "a function of Pin<&mut Option<T>>: a static function; a &mut T is a Place, so Pin<&mut T> is Pin<Place<T>>",
         "static <T> Option<Pin<Place<T>>> asPinMut(Pin<Place<Option<T>>> self)",
         "return asMut(Pin.getMut(self)) instanceof Some<Place<T>> held ? some(new Pin<>(held.value())) : none();"),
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
        ([f"{OPTION}::iter"], "", "default OptionIter<T> iter()",
         "Option<T> self = this;\n        return new OptionIter<>(Ends.indexed(index -> ((Some<T>) self).value(), 0, this instanceof Some ? 1 : 0));"),
        ([f"{OPTION}::iter_mut"], PLACE + "; the item is a Place into the payload",
         "static <T> OptionIterMut<T> iterMut(Place<Option<T>> self)",
         f"return new OptionIterMut<>(Ends.indexed(index -> {OPTION_PAYLOAD}, 0, self.get() instanceof Some ? 1 : 0));"),
        ([INTO], INTO_NOTE, "@Override default OptionIntoIter<T> intoIter()",
         "Option<T> self = this;\n        return new OptionIntoIter<>(Ends.indexed(index -> ((Some<T>) self).value(), 0, this instanceof Some ? 1 : 0));", "Option<T>"),
    ],
    "Result": [
        ([f"{RESULT}::as_mut"], PLACE_RESULT, "static <T, E> Result<Place<T>, Place<E>> asMut(Place<Result<T, E>> self)",
         "if (self.get() instanceof Ok) return ok(Place.of(() -> ((Ok<T, E>) self.get()).value(), value -> self.set(ok(value))));\n"
         "        return err(Place.of(() -> ((Err<T, E>) self.get()).error(), error -> self.set(err(error))));"),
        ([f"{RESULT}::as_deref"], DEREF, "static <T, E, U> Result<U, E> asDeref(Result<T, E> self, Function<? super T, ? extends U> deref)",
         "return self instanceof Ok<T, E> held ? ok(deref.apply(held.value())) : err(((Err<T, E>) self).error());"),
        ([f"{RESULT}::as_deref_mut"], PLACE_RESULT + "; " + DEREF_MUT,
         "static <T, E, U> Result<Place<U>, Place<E>> asDerefMut(Place<Result<T, E>> self, Function<? super Place<T>, ? extends Place<U>> derefMut)",
         "Result<Place<T>, Place<E>> places = asMut(self);\n"
         "        return places instanceof Ok<Place<T>, Place<E>> held ? ok(derefMut.apply(held.value())) : err(((Err<Place<T>, Place<E>>) places).error());"),
        ([f"{RESULT}::transpose"], NESTED.format(type="Result<Option<T>, E>"),
         "static <T, E> Option<Result<T, E>> transpose(Result<Option<T>, E> self)",
         "if (self instanceof Err<Option<T>, E> held) return Option.some(err(held.error()));\n"
         "        Option<T> value = ((Ok<Option<T>, E>) self).value();\n"
         "        return value instanceof Option.Some<T> some ? Option.some(ok(some.value())) : Option.none();"),
        ([f"{RESULT}::flatten"], NESTED.format(type="Result<Result<T, E>, E>"),
         "static <T, E> Result<T, E> flatten(Result<Result<T, E>, E> self)",
         "return self instanceof Ok<Result<T, E>, E> held ? held.value() : err(((Err<Result<T, E>, E>) self).error());"),
        ([f"{RESULT}<&T, E>::copied", f"{RESULT}<&mut T, E>::copied"], BORROW_RESULT, "default Result<T, E> copied()", "return this;"),
        ([f"{RESULT}::iter"], "", "default ResultIter<T> iter()",
         "Result<T, E> self = this;\n        return new ResultIter<>(Ends.indexed(index -> ((Ok<T, E>) self).value(), 0, this instanceof Ok ? 1 : 0));"),
        ([f"{RESULT}::iter_mut"], PLACE_RESULT + "; the item is a Place into the Ok value",
         "static <T, E> ResultIterMut<T> iterMut(Place<Result<T, E>> self)",
         f"return new ResultIterMut<>(Ends.indexed(index -> {RESULT_PAYLOAD}, 0, self.get() instanceof Ok ? 1 : 0));"),
        ([INTO], INTO_NOTE, "@Override default ResultIntoIter<T> intoIter()",
         "Result<T, E> self = this;\n        return new ResultIntoIter<>(Ends.indexed(index -> ((Ok<T, E>) self).value(), 0, this instanceof Ok ? 1 : 0));", "Result<T, E>"),
    ],
}


# FromIterator, Sum and Product of Option and Result are all `iter::try_process(iter, f)`
# (rust-src 1.94.1 core/src/option.rs 2643, result.rs 2111, iter/traits/accum.rs 200-320): f
# collects a GenericShunt, which yields the payloads and stops at the first None or Err, kept as
# the residual (iter/adapters/mod.rs 144-229). Java names no FromIterator, Sum or Product by type,
# so the caller passes f: VecI32::fromIter, or a fold.
TRY_PROCESS = ("the collect, sum or product of the payloads is the function f that Rust picks by the result type; "
               "f receives Rust's GenericShunt")
SHUNTS = {
    "Option": ("A, V", "Option<A>", "Tuple0", "item instanceof Some<A> held ? Result.ok(held.value()) : Result.err(Tuple0.UNIT)",
               "shunt.residual().isSome() ? none() : some(value)", "Option<V>", "Option<V>", "Option<T>"),
    "Result": ("A, E, V", "Result<A, E>", "E", "item",
               "shunt.residual() instanceof Option.Some<E> held ? err(held.value()) : ok(value)", "Result<V, E>", "Result<V, E>", "Result<T, E>"),
}
for _java_class, (_generics, _item, _residual, _branch, _answer, _result, _collected, _summed) in SHUNTS.items():
    for _trait, _name, _part in (("core::iter::FromIterator::from_iter", "fromIter", _collected),
                                 ("core::iter::Sum::sum", "sum", _summed), ("core::iter::Product::product", "product", _summed)):
        _MEMBERS[_java_class].append((
            [_trait], TRY_PROCESS,
            f"static <{_generics}, S extends Iterator<{_item}, S>> {_result} {_name}(IntoIterator<{_item}, S> iter, "
            f"Function<? super GenericShunt<A, {_residual}>, ? extends V> f)",
            f"var shunt = new GenericShunt<A, {_residual}>(iter.intoIter(), item -> {_branch});\n"
            f"        V value = f.apply(shunt);\n        return {_answer};", _part))

SHUNT_CLASS = f"""{families.HEADER}package dev.rjc.rust;

import dev.rjc.runtime.Option;
import dev.rjc.runtime.Result;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Rust's {{@code core::iter::adapters::GenericShunt}}, which is private to core: the iterator that
 * {{@code try_process}} hands to the collect, sum or product of {{@code Option}} and {{@code Result}}.
 * It yields the payloads of the inner iterator's items and stops at the first item that breaks
 * (a {{@code None}} or an {{@code Err}}), which it keeps as the residual (rust-src 1.94.1
 * core/src/iter/adapters/mod.rs 144-229). Its {{@code size_hint}} and in-place traits are Rust's.
 * Not a public Rust type.
 */
public final class GenericShunt<T, R> implements Iterator<T, GenericShunt<T, R>> {{
    private final Iterator<?, ?> iter;
    private final Supplier<Option<Result<T, R>>> pull;
    private Option<R> residual = Option.none();

    /** A shunt over {{@code iter}}; {{@code branch}} is Rust's {{@code Try::branch}}: Ok to go on, Err to stop. */
    public <I> GenericShunt(Iterator<I, ?> iter, Function<I, Result<T, R>> branch) {{
        this.iter = iter;
        this.pull = () -> iter.next().map(branch);
    }}

    /** The residual, once an item has broken. */
    public Option<R> residual() {{
        return residual;
    }}

    @Override public Option<T> next() {{
        Option<Result<T, R>> item = pull.get();
        if (item.isNone()) return Option.none();
        Result<T, R> branch = item.unwrap();
        if (branch.isOk()) return Option.some(branch.unwrap());
        residual = Option.some(branch.unwrapErr());
        return Option.none();
    }}

    @Override public Tuple2<Long, Option<Long>> sizeHint() {{
        return residual.isSome() ? SizeHint.exact(0) : SizeHint.of(0, iter.sizeHint()._1());
    }}

    /** SourceIter and InPlaceIterable where the inner iterator is both (mod.rs 205-229). */
    @Override public Iterator<?, ?> inPlaceSource() {{
        return iter.inPlaceSource();
    }}
}}
"""


MEMBERS = {java_class:[Member(tuple(ids), declaration, body, adapted, *rest) for ids, adapted, declaration, body, *rest in group]
           for java_class, group in _MEMBERS.items()}


def members(java_class):
    """The Java members for the sealed interface of Option or Result."""
    return "".join(member.java() for member in MEMBERS.get(java_class, []))


# ---- tests: (Rust item, label, Rust block giving a String, Java statements returning a String) ----

OPTIONS = [("None", "None::<i32>", "Option.<Integer>none()"), ("Some(1)", "Some(1i32)", "Option.some(1)"),
           ("Some(7)", "Some(7i32)", "Option.some(7)")]
RESULTS = [("Ok(1)", "Ok::<i32, i32>(1)", "Result.<Integer, Integer>ok(1)"),
           ("Err(3)", "Err::<i32, i32>(3)", "Result.<Integer, Integer>err(3)")]


def cases():
    found = []
    add = lambda item, label, rust, java: found.append(Case(item, label, rust, java))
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
    box = "dev.rjc.rust.alloc.boxed.Box"
    for label, rust, java in (("None", "None::<Box<i32>>", f"Option.<{box}<Integer>>none()"), ("Some(4)", "Some(Box::new(4i32))", f"Option.some(new {box}<>(4))")):
        add(f"{OPTION}::as_deref", label, f"let o = {rust}; format!(\"{{:?}}~{{:?}}\", o.as_deref(), o)", f"var o = {java}; return d(Option.asDeref(o, {box}::get)) + \"~\" + d(Option.asDeref(o, {box}::get));")
        add(f"{OPTION}::as_deref_mut", label,
            f"let mut o = {rust}; let r = o.as_deref_mut().map(|r| {{ *r += 10; *r }}); format!(\"{{:?}}~{{:?}}\", r, o.as_deref())",
            f"var o = cell({java}); var r = Option.asDerefMut(o, p -> p.get().asMut()).map(p -> {{ p.set(p.get() + 10); return p.get(); }}); "
            f"return d(r) + \"~\" + d(Option.asDeref(o.get(), {box}::get));")
    for label, rust, java in (("Ok(4)", "Ok::<Box<i32>, i32>(Box::new(4))", f"Result.<{box}<Integer>, Integer>ok(new {box}<>(4))"),
                              ("Err(3)", "Err::<Box<i32>, i32>(3)", f"Result.<{box}<Integer>, Integer>err(3)")):
        add(f"{RESULT}::as_deref", label, f"let r = {rust}; format!(\"{{:?}}\", r.as_deref())", f"return d(Result.asDeref({java}, {box}::get));")
        add(f"{RESULT}::as_deref_mut", label,
            f"let mut r = {rust}; let t = match r.as_deref_mut() {{ Ok(v) => {{ *v += 10; format!(\"Ok({{}})\", v) }}, "
            f"Err(e) => {{ *e += 20; format!(\"Err({{}})\", e) }} }}; format!(\"{{}}~{{:?}}\", t, r.as_deref())",
            f"var r = cell({java}); var m = Result.asDerefMut(r, p -> p.get().asMut()); String t; "
            f"if (m.isOk()) {{ var p = m.unwrap(); p.set(p.get() + 10); t = \"Ok(\" + p.get() + \")\"; }} "
            f"else {{ var p = m.unwrapErr(); p.set(p.get() + 20); t = \"Err(\" + p.get() + \")\"; }} "
            f"return t + \"~\" + d(Result.asDeref(r.get(), {box}::get));")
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
    # The iterators: len, size_hint before and after the first step, the two steps, from either end.
    # An iter_mut item is written, and the value left behind shows the write.
    for kind, values in ((OPTION, OPTIONS), (RESULT, RESULTS)):
        short = kind.rsplit("::", 1)[1]
        for label, rust, java in values:
            for end, rust_end, java_end in (("front", "next", "next"), ("back", "next_back", "nextBack")):
                for item, rust_call, java_call in ((f"{kind}::iter", "o.iter()", "o.iter()"), (INTO, "o.into_iter()", "o.intoIter()")):
                    add(item, f"{short} {label},{end}",
                        f"let o = {rust}; let mut it = {rust_call}; let n = it.len(); let h0 = it.size_hint(); let a = it.{rust_end}(); "
                        f"let h1 = it.size_hint(); let b = it.{rust_end}(); format!(\"{{}} {{:?}} {{:?}} {{:?}} {{:?}}\", n, h0, a, h1, b)",
                        f"var o = {java}; var it = {java_call}; long n = it.len(); String h0 = SizeHint.debug(it.sizeHint()); var a = it.{java_end}(); "
                        f"String h1 = SizeHint.debug(it.sizeHint()); var b = it.{java_end}(); "
                        f"return n + \" \" + h0 + \" \" + d(a) + \" \" + h1 + \" \" + d(b);")
                add(f"{kind}::iter_mut", f"{label},{end}",
                    f"let mut o = {rust}; let mut it = o.iter_mut(); let n = it.len(); while let Some(x) = it.{rust_end}() {{ *x += 10; }} "
                    f"format!(\"{{}}~{{:?}}\", n, o)",
                    f"var o = cell({java}); var it = {short}.iterMut(o); long n = it.len(); "
                    f"for (var x = it.{java_end}(); x.isSome(); x = it.{java_end}()) {{ var p = x.unwrap(); p.set(p.get() + 10); }} "
                    f"return n + \"~\" + d(o.get());")
    # try_process: each input through from_fn (size_hint (0, None) on both sides), counting the
    # items pulled, so the stop at the first None or Err shows; the Vec's capacity shows that
    # Vec's from_iter saw the shunt's size_hint. One in-place case: a Vec's own IntoIter under the shunt.
    shunt_inputs = {
        OPTION: ("Option<i32>", "Option<Integer>", [("[]", []), ("[1,2,3]", ["Some(1)", "Some(2)", "Some(3)"]),
                                                    ("[1,2,3,4,5]", ["Some(1)", "Some(2)", "Some(3)", "Some(4)", "Some(5)"]),
                                                    ("[1,None,3]", ["Some(1)", "None", "Some(3)"]), ("[None]", ["None"])]),
        RESULT: ("Result<i32, i32>", "Result<Integer, Integer>", [("[]", []), ("[1,2,3]", ["Ok(1)", "Ok(2)", "Ok(3)"]),
                                                                  ("[1,Err(5),Err(6)]", ["Ok(1)", "Err(5)", "Err(6)"]), ("[Err(4)]", ["Err(4)"])]),
    }
    java_value = {"Some": "Option.some", "Ok": "Result.ok", "Err": "Result.err"}
    for kind, (rust_item, java_item, inputs) in shunt_inputs.items():
        short = kind.rsplit("::", 1)[1]
        collected = "Option<Vec<i32>>" if kind == OPTION else "Result<Vec<i32>, i32>"
        summed = "Option<i32>" if kind == OPTION else "Result<i32, i32>"
        for label, values in inputs:
            java_values = ", ".join(f"Option.<Integer>none()" if value == "None"
                                    else f"{short}.<Integer{'' if kind == OPTION else ', Integer'}>{java_value[value.split('(')[0]].split('.')[1]}({value.split('(')[1]}"
                                    for value in values)
            rust_source = (f"let src: &[{rust_item}] = &[{', '.join(values)}]; let mut i = 0; let mut pulled = 0; "
                           f"let it = core::iter::from_fn(|| {{ let x = src.get(i).copied(); i += 1; if x.is_some() {{ pulled += 1; }} x }}); ")
            java_source = (f"java.util.List<{java_item}> src = java.util.Arrays.asList({java_values}); int[] i = {{0}}, pulled = {{0}}; "
                           f"var it = FromFn.fromFn(() -> {{ if (i[0] >= src.size()) {{ i[0]++; return Option.<{java_item}>none(); }} "
                           f"pulled[0]++; return Option.some(src.get(i[0]++)); }}); ")
            add("core::iter::FromIterator::from_iter", f"{short} {label}",
                rust_source + f"let r: {collected} = it.collect(); format!(\"{{:?}} {{:?}} {{}}\", r, r.as_ref().map(|v| v.capacity()).ok(), pulled)"
                if kind == RESULT else
                rust_source + f"let r: {collected} = it.collect(); format!(\"{{:?}} {{:?}} {{}}\", r, r.as_ref().map(|v| v.capacity()), pulled)",
                java_source + f"var r = {short}.fromIter(it, VecI32::fromIter); "
                f"return d(r) + \" \" + d(r.map(v -> v.capacity()){'.ok()' if kind == RESULT else ''}) + \" \" + pulled[0];")
            for trait, name, start, rust_op, java_op in (("core::iter::Sum::sum", "sum", "0", "", "Integer::sum"),
                                                          ("core::iter::Product::product", "product", "1", "", "(a, b) -> a * b")):
                add(trait, f"{short} {label}",
                    rust_source + f"let r: {summed} = it.{name}(); format!(\"{{:?}} {{}}\", r, pulled)",
                    java_source + f"var r = {short}.{name}(it, s -> s.fold({start}, {java_op})); return d(r) + \" \" + pulled[0];")
        add("core::iter::FromIterator::from_iter", f"{short} in place",
            f"let mut v = Vec::with_capacity(10); v.extend([1i32, 2, 3]); "
            f"let r: {collected} = v.into_iter().map({'Some' if kind == OPTION else 'Ok'}).collect(); "
            f"format!(\"{{:?}} {{:?}}\", r, r.as_ref().map(|v| v.capacity()){'.ok()' if kind == RESULT else ''})",
            f"var v = VecI32.withCapacity(10); v.push(1); v.push(2); v.push(3); "
            f"var r = {short}.fromIter(v.intoIter().map(x -> {short}.<Integer{'' if kind == OPTION else ', Integer'}>{'some' if kind == OPTION else 'ok'}(x)), VecI32::fromIter); "
            f"return d(r) + \" \" + d(r.map(w -> w.capacity()){'.ok()' if kind == RESULT else ''});")
    return found


TABLE =generate_cases.Table(TEST, VECTORS, cases(), "Runs the Option and Result functions that take a place or a nested type (tools/generators/generate_option.py).")


# Items not provided yet, by class: id -> what they wait for (written into the class's @Rust(missing)).
DEFAULT = "T: Default; Java cannot make a value of a type parameter, so the JVM body has no Default of T"
CLONED = ("T: Clone; Java has no Clone of a type parameter, and a Java class with a clone of its own (a Vec) "
          "is not copied by returning the same value, as copied does")
MISSING = {
    "Option": {"#unwrap_or_default": DEFAULT, "#get_or_insert_default": DEFAULT,
               f"{OPTION}<&T>::cloned": CLONED, f"{OPTION}<&mut T>::cloned": CLONED},
    "Result": {"#unwrap_or_default": DEFAULT, f"{RESULT}<&T, E>::cloned": CLONED, f"{RESULT}<&mut T, E>::cloned": CLONED},
}

# Native forms: Rust's own function on the value, which native code holds as Rust's Option or
# Result (Copy when its payload is). Each takes its argument by value, as Rust does.
# (Java class, Java method, receiver, generics, parameter, result, body)
NATIVE = (
    ("Option", "flatten", False, "T", "Option<Option<T>>", "Option<T>", "a0.flatten()"),
    ("Option", "transpose", False, "T, E", "Option<core::result::Result<T, E>>", "core::result::Result<Option<T>, E>", "a0.transpose()"),
    ("Option", "unzip", False, "T, U", "Option<(T, U)>", "(Option<T>, Option<U>)", "a0.unzip()"),
    # Option<&T> is Option<T> in Java: native code holds the value, which copied returns as it is.
    ("Option", "copied", True, "T: Copy", "Option<T>", "Option<T>", "a0"),
    # &self of a value whose payload is Copy: the payload itself stands for Rust's &T, as with copied.
    # rustc refuses a payload that is not Copy (a String, a Place).
    ("Option", "asRef", True, "T: Copy", "Option<T>", "Option<T>", "a0"),
    ("Option", "iter", True, "T: Copy", "Option<T>", "core::option::IntoIter<T>", "a0.into_iter()"),
    # Moved, so any payload: a String or a Place too.
    ("Option", "intoIter", True, "T", "Option<T>", "core::option::IntoIter<T>", "a0.into_iter()"),
    ("Result", "intoIter", True, "T, E", "core::result::Result<T, E>", "core::result::IntoIter<T>", "a0.into_iter()"),
    ("Result", "asRef", True, "T: Copy, E: Copy", "core::result::Result<T, E>", "core::result::Result<T, E>", "a0"),
    ("Result", "iter", True, "T: Copy, E: Copy", "core::result::Result<T, E>", "core::result::IntoIter<T>", "a0.into_iter()"),
    ("Result", "transpose", False, "T, E", "core::result::Result<Option<T>, E>", "Option<core::result::Result<T, E>>", "a0.transpose()"),
    ("Result", "flatten", False, "T, E", "core::result::Result<core::result::Result<T, E>, E>", "core::result::Result<T, E>", "a0.flatten()"),
    ("Result", "copied", True, "T: Copy, E", "core::result::Result<T, E>", "core::result::Result<T, E>", "a0"),
)
R = "core::result::Result"
# Functions that take a closure: (class, Java name, Java parameters, generics, Rust parameters after
# a0, result, body). The Java function is a Rust closure over the payload's native value (the Java
# carrier, as the Option or Result holds it). Where Rust's closure gets &T, the payload is copied.
NATIVE_CLOSURES = (
    ("Option", "map", 1, "T, U, F: FnOnce(T) -> U", ["a1: F"], "Option<U>", "a0.map(a1)"),
    ("Option", "mapOr", 2, "T, U, F: FnOnce(T) -> U", ["a1: U", "a2: F"], "U", "a0.map_or(a1, a2)"),
    ("Option", "mapOrElse", 2, "T, U, D: FnOnce() -> U, F: FnOnce(T) -> U", ["a1: D", "a2: F"], "U", "a0.map_or_else(a1, a2)"),
    ("Option", "andThen", 1, "T, U, F: FnOnce(T) -> Option<U>", ["a1: F"], "Option<U>", "a0.and_then(a1)"),
    ("Option", "filter", 1, "T: Copy, P: FnOnce(T) -> bool", ["a1: P"], "Option<T>", "a0.filter(|value| a1(*value))"),
    ("Option", "unwrapOrElse", 1, "T, F: FnOnce() -> T", ["a1: F"], "T", "a0.unwrap_or_else(a1)"),
    ("Option", "isSomeAnd", 1, "T, F: FnOnce(T) -> bool", ["a1: F"], "bool", "a0.is_some_and(a1)"),
    ("Option", "isNoneOr", 1, "T, F: FnOnce(T) -> bool", ["a1: F"], "bool", "a0.is_none_or(a1)"),
    ("Option", "okOrElse", 1, "T, E, F: FnOnce() -> E", ["a1: F"], f"{R}<T, E>", "a0.ok_or_else(a1)"),
    ("Option", "orElse", 1, "T, F: FnOnce() -> Option<T>", ["a1: F"], "Option<T>", "a0.or_else(a1)"),
    ("Option", "inspect", 1, "T: Copy, F: FnOnce(T)", ["a1: F"], "Option<T>", "a0.inspect(|value| a1(*value))"),
    ("Result", "map", 1, "T, E, U, F: FnOnce(T) -> U", ["a1: F"], f"{R}<U, E>", "a0.map(a1)"),
    ("Result", "mapErr", 1, "T, E, O, F: FnOnce(E) -> O", ["a1: F"], f"{R}<T, O>", "a0.map_err(a1)"),
    ("Result", "andThen", 1, "T, E, U, F: FnOnce(T) -> {R}<U, E>", ["a1: F"], f"{R}<U, E>", "a0.and_then(a1)"),
    ("Result", "orElse", 1, "T, E, O, F: FnOnce(E) -> {R}<T, O>", ["a1: F"], f"{R}<T, O>", "a0.or_else(a1)"),
    ("Result", "unwrapOrElse", 1, "T, E, F: FnOnce(E) -> T", ["a1: F"], "T", "a0.unwrap_or_else(a1)"),
    ("Result", "isOkAnd", 1, "T, E, F: FnOnce(T) -> bool", ["a1: F"], "bool", "a0.is_ok_and(a1)"),
    ("Result", "isErrAnd", 1, "T, E, F: FnOnce(E) -> bool", ["a1: F"], "bool", "a0.is_err_and(a1)"),
    ("Result", "mapOr", 2, "T, E, U, F: FnOnce(T) -> U", ["a1: U", "a2: F"], "U", "a0.map_or(a1, a2)"),
    ("Result", "mapOrElse", 2, "T, E, U, D: FnOnce(E) -> U, F: FnOnce(T) -> U", ["a1: D", "a2: F"], "U",
     "a0.map_or_else(a1, a2)"),
    ("Result", "inspect", 1, "T: Copy, E, F: FnOnce(T)", ["a1: F"], f"{R}<T, E>", "a0.inspect(|value| a1(*value))"),
    ("Result", "inspectErr", 1, "T, E: Copy, F: FnOnce(E)", ["a1: F"], f"{R}<T, E>", "a0.inspect_err(|error| a1(*error))"),
)
# Functions of &mut self: the Java function is static and takes the Place that holds the value.
# (class, Java name, Java parameters, generics, Rust parameters after a0, result, body)
NATIVE_PLACES = (
    ("Option", "take", 1, "T", [], "Option<T>", "a0.take()"),
    ("Option", "replace", 2, "T", ["a1: T"], "Option<T>", "a0.replace(a1)"),
    ("Option", "insert", 2, "T", ["a1: T"], "&mut T", "a0.insert(a1)"),
    ("Option", "getOrInsert", 2, "T", ["a1: T"], "&mut T", "a0.get_or_insert(a1)"),
    ("Option", "getOrInsertWith", 2, "T, F: FnOnce() -> T", ["a1: F"], "&mut T", "a0.get_or_insert_with(a1)"),
    ("Option", "takeIf", 2, "T, P: FnOnce(&mut T) -> bool", ["a1: P"], "Option<T>", "a0.take_if(a1)"),
    ("Option", "asMut", 1, "T", [], "Option<&mut T>", "a0.as_mut()"),
    ("Option", "iterMut", 1, "T", [], "core::option::IterMut<'_, T>", "a0.iter_mut()"),
    ("Result", "asMut", 1, "T, E", [], "core::result::Result<&mut T, &mut E>", "a0.as_mut()"),
    ("Result", "iterMut", 1, "T, E", [], "core::result::IterMut<'_, T>", "a0.iter_mut()"),
)
# Rust's GenericShunt is private to core, and collect, sum and product pick their function by the
# result type. The Java form gives that function as a closure, so native code needs the shunt as a
# type of its own: the same next and size_hint (core/src/iter/adapters/mod.rs 144-229).
SHUNT_NATIVE = """/// One item of try_process: the payload, or the residual that ends the iteration.
trait RjcTry<T, R> { fn branch(self) -> Result<T, R>; }
impl<T> RjcTry<T, ()> for Option<T> { #[inline] fn branch(self) -> Result<T, ()> { self.ok_or(()) } }
impl<T, E> RjcTry<T, E> for Result<T, E> { #[inline] fn branch(self) -> Result<T, E> { self } }
/// Rust's GenericShunt: the payloads of `iter`, up to the first residual, which it keeps.
pub struct RjcShunt<'a, I, T, R> { iter: &'a mut I, residual: &'a mut Option<R>, payload: std::marker::PhantomData<T> }
impl<'a, I, T, R> RjcShunt<'a, I, T, R> {
    #[inline] fn over(iter: &'a mut I, residual: &'a mut Option<R>) -> Self { RjcShunt { iter, residual, payload: std::marker::PhantomData } }
}
impl<I: Iterator<Item: RjcTry<T, R>>, T, R> Iterator for RjcShunt<'_, I, T, R> {
    type Item = T;
    #[inline] fn next(&mut self) -> Option<T> {
        match self.iter.next()?.branch() {
            Ok(payload) => Some(payload),
            Err(residual) => { *self.residual = Some(residual); None }
        }
    }
    #[inline] fn size_hint(&self) -> (usize, Option<usize>) {
        if self.residual.is_some() { (0, Some(0)) } else { (0, self.iter.size_hint().1) }
    }
}
"""
# Java class -> (residual, extra generics, item, result, value with a residual, value without).
SHUNT_RULES = {"Option": ("()", [], "Option<T>", "Option<V>", "None", "Some(value)"),
               "Result": ("E", ["E"], "core::result::Result<T, E>", "core::result::Result<V, E>", "Err(residual)", "Ok(value)")}


def shunt_rows():
    """fromIter, sum and product of Option and Result, and after them the shunt they name."""
    rows = []
    for java_class, (residual, extra, item, result, stopped, done) in SHUNT_RULES.items():
        for java_name in ("fromIter", "sum", "product"):
            name = f"__rjc_{java_class.lower()}_{java_name.lower()}_shunt"
            kept = "_" if java_class == "Option" else "residual"
            body = ("{ let mut iter = a0.into_iter(); let mut residual = None; "
                    "let value = a1(RjcShunt::over(&mut iter, &mut residual)); "
                    f"match residual {{ Some({kept}) => {stopped}, None => {done} }} }}")
            rows.append(families.Row(f"dev.rjc.runtime.{java_class}", java_name, 2, False, True, name, families.wrapper(
                name, ["T", *extra, "V", f"I: IntoIterator<Item = {item}>", f"F: FnOnce(RjcShunt<'_, I::IntoIter, T, {residual}>) -> V"],
                ["a0: I", "a1: F"], result, body, True), True))
    rows.append(families.Row("dev.rjc.rust.GenericShunt", "<shunt>", -2, False, False, "RjcShunt::over", SHUNT_NATIVE))
    return rows


def split_generics(text):
    """The generic parameters of a list, split at the commas outside angle brackets."""
    parts, depth, current = [], 0, ""
    for character in text:
        depth += character == "<"
        depth -= character == ">" and current[-1:] != "-"
        if character == "," and depth == 0:
            parts.append(current)
            current = ""
        else:
            current += character
    return parts + [current]


def native_rows():
    rows = []
    for java_class, java_name, receiver, generics, parameter, result, body in NATIVE:
        name = f"__rjc_{java_class.lower()}_{java_name.lower()}_value"
        source = f"#[inline]\nfn {name}<{generics}>(a0: {parameter}) -> {result} {{\n    {body}\n}}\n"
        rows.append(families.Row(f"dev.rjc.runtime.{java_class}", java_name, 0 if receiver else 1, receiver, False, name, source, True))
    for java_class, java_name, parameters, generics, inputs, result, body in NATIVE_CLOSURES:
        # A fault in the closure ends the call with that fault: every one is fallible.
        name = f"__rjc_{java_class.lower()}_{java_name.lower()}_closure"
        own = f"Option<T>" if java_class == "Option" else f"{R}<T, E>"
        rows.append(families.Row(f"dev.rjc.runtime.{java_class}", java_name, parameters, True, True, name,
                                 families.wrapper(name, [g.strip() for g in split_generics(generics.replace("{R}", R))],
                                                  [f"a0: {own}"] + inputs, result, body.replace("{R}", R), True), True))
    for java_class, java_name, parameters, generics, inputs, result, body in NATIVE_PLACES:
        name = f"__rjc_{java_class.lower()}_{java_name.lower()}_place"
        own = "Option<T>" if java_class == "Option" else f"{R}<T, E>"
        rows.append(families.Row(f"dev.rjc.runtime.{java_class}", java_name, parameters, False, True, name,
                                 families.wrapper(name, split_generics(generics), [f"a0: &mut {own}"] + inputs, result, body, True)))
    return rows + shunt_rows()


class Generated:
    """What tools/generate_families.py needs: the test, the count and the Rust program."""

    def __init__(self, items):
        everything = [member for group in MEMBERS.values() for member in group]
        generate_cases.check_usable(items, everything)
        self.files = {TEST: TABLE.test_class(), families.JAVA / "GenericShunt.java": SHUNT_CLASS}
        # Placed beside the iterator adapters of core::iter; Rust's own path is private.
        self.rust_types = {"GenericShunt": "core::iter::GenericShunt"}
        self.count = sum(len(member.ids) for member in everything)
        self.rules = len(everything)
        self.rows = native_rows()

    def rust_program(self):
        return TABLE.rust_programs()
