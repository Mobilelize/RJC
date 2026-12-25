#!/usr/bin/env python3
"""Generates Rust's iterator traits as Java interfaces and its adapters as generic classes.

A provided function of a Rust trait is written once and every implementor has it. A Java
interface with default methods is the same thing, so a rule here is one Java body that only calls
`next()`, and it holds for every iterator class: the slice iterators, the adapters below, and any
iterator generated later.

Rust's `Self` and `Self::Item` have no Java form. Every iterator type therefore has two leading
type parameters: T, the item, and the iterator's own type. `iter.skip(2)` on an `IterI32` is a
`Skip<Integer, IterI32>`, as it is a `Skip<Iter<'_, i32>>` in Rust; the Java type names the whole
chain, which native code needs to name the Rust type. Callers write `var`.

Run through tools/generate_families.py, which writes the files and compiles the Rust program.
"""

import re

import generate_families as families

JAVA = families.JAVA
TEST = families.TEST.with_name("RustIterTest.java")
VECTORS = families.VECTORS.with_name("rust-iter.tsv")
ITERATOR = "core::iter::Iterator"
DOUBLE_ENDED = "core::iter::DoubleEndedIterator"
ITEM = "Java has no associated type: the item type is the type parameter T, and S is the iterator's own type"
# Not provided yet: name -> what it waits for (written into Iterator's @Rust(missing)).
MISSING = {"#collect": "B: FromIterator, chosen by the type the result goes to, which Java does not infer from; "
                       "each collection's fromIter takes the iterator",
           "#partition": "B: Default + Extend, chosen by the type the result goes to, as for collect; filter keeps one of the two halves",
           "#unzip": "FromA and FromB: Default + Extend, chosen by the type the result goes to, as for collect"}
MOVED = "Rust moves the iterator into the result; here the result reads from it"

# try_fold, try_for_each and try_rfold: the function's result says whether to go on (Try.output).
TRY_LOOP = """R result = init;
        for (Option<B> accumulated = Try.output(result); accumulated.isSome(); accumulated = Try.output(result)) {{
            Option<T> item = {step}();
            if (item.isNone()) return result;
            result = {call};
        }}
        return result;"""
TRY_NOTE = ("Rust starts from init and wraps it as Some, Ok or Continue where the iterator ends; Java cannot know which type R is, "
            "so init is given wrapped: Option.some(0), Result.ok(0) or ControlFlow.continue_(0). An init that says to stop is returned at once")
# Rust function of Iterator -> (Java declaration, Java body). The body calls next(), or each(), which does the same.
CONSUMERS = {
    "count": ("long count()", """var items = new Steps.Count<T>();
        each(items);
        return items.count;"""),
    "last": ("Option<T> last()", """Option<T> last = Option.none();
        for (Option<T> item = next(); item.isSome(); item = next()) last = item;
        return last;"""),
    "nth": ("Option<T> nth(long n)", """for (long skipped = 0; skipped != n; skipped++) {
            if (next().isNone()) return Option.none();
        }
        return next();"""),
    "all": ("boolean all(Predicate<T> f)", """for (Option<T> item = next(); item.isSome(); item = next()) {
            if (!f.test(item.unwrap())) return false;
        }
        return true;"""),
    "any": ("boolean any(Predicate<T> f)", """for (Option<T> item = next(); item.isSome(); item = next()) {
            if (f.test(item.unwrap())) return true;
        }
        return false;"""),
    "position": ("Option<Long> position(Predicate<T> predicate)", """long index = 0;
        for (Option<T> item = next(); item.isSome(); item = next(), index++) {
            if (predicate.test(item.unwrap())) return Option.some(index);
        }
        return Option.none();"""),
    "find": ("Option<T> find(Predicate<T> predicate)", """for (Option<T> item = next(); item.isSome(); item = next()) {
            if (predicate.test(item.unwrap())) return item;
        }
        return Option.none();"""),
    "fold": ("<B> B fold(B init, BiFunction<B, T, B> f)", """var folded = new Steps.Fold<>(init, f);
        each(folded);
        return folded.value;"""),
    "reduce": ("Option<T> reduce(BiFunction<T, T, T> f)", """Option<T> first = next();
        if (first.isNone()) return first;
        T accumulated = first.unwrap();
        for (Option<T> item = next(); item.isSome(); item = next()) accumulated = f.apply(accumulated, item.unwrap());
        return Option.some(accumulated);"""),
    "find_map": ("<B> Option<B> findMap(Function<T, Option<B>> f)", """for (Option<T> item = next(); item.isSome(); item = next()) {
            Option<B> found = f.apply(item.unwrap());
            if (found.isSome()) return found;
        }
        return Option.none();"""),
    # Rust keeps the last of several greatest items and the first of several least ones.
    "max_by_key": ("<B extends Comparable<B>> Option<T> maxByKey(Function<T, B> f)", """Option<T> best = next();
        if (best.isNone()) return best;
        B greatest = f.apply(best.unwrap());
        for (Option<T> item = next(); item.isSome(); item = next()) {
            B key = f.apply(item.unwrap());
            if (key.compareTo(greatest) >= 0) {
                best = item;
                greatest = key;
            }
        }
        return best;"""),
    "min_by_key": ("<B extends Comparable<B>> Option<T> minByKey(Function<T, B> f)", """Option<T> best = next();
        if (best.isNone()) return best;
        B least = f.apply(best.unwrap());
        for (Option<T> item = next(); item.isSome(); item = next()) {
            B key = f.apply(item.unwrap());
            if (key.compareTo(least) < 0) {
                best = item;
                least = key;
            }
        }
        return best;"""),
    "max_by": ("Option<T> maxBy(BiFunction<T, T, Ordering> compare)", """Option<T> best = next();
        if (best.isNone()) return best;
        for (Option<T> item = next(); item.isSome(); item = next()) {
            if (compare.apply(best.unwrap(), item.unwrap()) != Ordering.Greater) best = item;
        }
        return best;"""),
    "min_by": ("Option<T> minBy(BiFunction<T, T, Ordering> compare)", """Option<T> best = next();
        if (best.isNone()) return best;
        for (Option<T> item = next(); item.isSome(); item = next()) {
            if (compare.apply(best.unwrap(), item.unwrap()) == Ordering.Greater) best = item;
        }
        return best;"""),
    "for_each": ("void forEach(Consumer<T> f)", "each(item -> {\n            f.accept(item);\n            return true;\n        });"),
    # Rust reads both one item at a time and stops at the first difference; the other's next is
    # called after this one's, also when this one has ended.
    "eq": ("<U, J extends Iterator<U, J>> boolean eq(IntoIterator<U, J> other)", """J right = other.intoIter();
        while (true) {
            Option<T> left = next();
            Option<U> item = right.next();
            if (left.isNone()) return item.isNone();
            if (item.isNone() || !RustItems.equal(left.unwrap(), item.unwrap())) return false;
        }"""),
    "ne": ("<U, J extends Iterator<U, J>> boolean ne(IntoIterator<U, J> other)", "return !eq(other);"),
    "is_sorted_by": ("boolean isSortedBy(BiPredicate<T, T> compare)", """Option<T> first = next();
        if (first.isNone()) return true;
        T last = first.unwrap();
        for (Option<T> item = next(); item.isSome(); item = next()) {
            if (!compare.test(last, item.unwrap())) return false;
            last = item.unwrap();
        }
        return true;"""),
    # Rust: self.map(f).is_sorted(), each key <= the next by partial_cmp; a NaN key is not.
    "is_sorted_by_key": ("<K extends Comparable<? super K>> boolean isSortedByKey(Function<T, K> f)", """Option<T> first = next();
        if (first.isNone()) return true;
        K last = f.apply(first.unwrap());
        for (Option<T> item = next(); item.isSome(); item = next()) {
            K key = f.apply(item.unwrap());
            int order = RustItems.partialCompare(last, key);
            if (order != -1 && order != 0) return false;
            last = key;
        }
        return true;"""),
    "by_ref": ("S byRef()", "return self();"),
    # Rust: `accum = f(accum, x)?` until an item is missing, then from_output(accum).
    "try_fold": ("<B, R extends Try<B>> R tryFold(R init, BiFunction<B, T, R> f)", TRY_LOOP.format(step="next", call="f.apply(accumulated.unwrap(), item.unwrap())")),
    "try_for_each": ("<R extends Try<Tuple0>> R tryForEach(R init, Function<T, R> f)", TRY_LOOP.replace("<B>", "<Tuple0>").format(step="next", call="f.apply(item.unwrap())")),
}
# What a consumer does differently from Rust, beyond the item type.
CONSUMER_NOTES = {
    "try_fold": TRY_NOTE,
    "try_for_each": TRY_NOTE,
    "by_ref": "Rust returns a &mut to the iterator; here the iterator itself, which an adapter made from it then reads",
    "is_sorted_by_key": "Rust's key is any PartialOrd; here a Comparable, compared as Rust's partial_cmp (a NaN key is unordered)",
}


class Adapter:
    """One adapter: the function of Iterator that makes it and the class it returns."""

    def __init__(self, function, name, parameters, declaration, creation, fields, constructor, next_body, panics="", extra="",
                 bound="", nested=""):
        self.function, self.name, self.extra = function, name, extra    # extra: the class's own Rust functions
        self.parameters = parameters            # the class's type parameters after T
        self.declaration = declaration          # the Java declaration of the function in Iterator
        self.creation = creation                # the expression that makes the adapter
        self.fields, self.constructor, self.next_body, self.panics = fields, constructor, next_body, panics
        # A function of the trait that constrains Self::Item: a static Java function, the reason, and the bound of the class's T.
        self.bound, self.nested = bound, nested

    @property
    def rust(self):
        return f"core::iter::{self.name}"


ADAPTERS = [
    Adapter("skip", "Skip", "I extends Iterator<T, I>", "Skip<T, S> skip(long n)", "new Skip<>(self(), n)",
            "private final I iter;\n    private long n;", "Skip(I iter, long n) {\n        this.iter = iter;\n        this.n = n;\n    }",
            """if (n != 0) {
            long first = n;
            n = 0;
            return iter.nth(first);
        }
        return iter.next();"""),
    # cycle.rs: a copy of the iterator is kept, and another made of it whenever the items end.
    Adapter("cycle", "Cycle", "I extends Iterator<T, I>", "Cycle<T, S> cycle()", "new Cycle<>(self())",
            "private final I orig;\n    private I iter;", "Cycle(I iter) {\n        this.orig = dev.rjc.runtime.support.RustClone.of(iter);\n        this.iter = iter;\n    }",
            """Option<T> item = iter.next();
        if (item.isSome()) return item;
        iter = dev.rjc.runtime.support.RustClone.of(orig);
        return iter.next();"""),
    Adapter("take", "Take", "I extends Iterator<T, I>", "Take<T, S> take(long n)", "new Take<>(self(), n)",
            "private final I iter;\n    private long n;", "Take(I iter, long n) {\n        this.iter = iter;\n        this.n = n;\n    }",
            """if (n == 0) return Option.none();
        n--;
        return iter.next();"""),
    Adapter("step_by", "StepBy", "I extends Iterator<T, I>", "StepBy<T, S> stepBy(long step)", "new StepBy<>(self(), step)",
            "private final I iter;\n    private final long step;\n    private boolean first = true;",
            'StepBy(I iter, long step) {\n        if (step == 0) throw new Panic("assertion failed: step != 0");\n'
            "        this.iter = iter;\n        this.step = step;\n    }",
            """if (first) {
            first = false;
            return iter.next();
        }
        return iter.nth(step - 1);""", "a step of zero panics"),
    Adapter("chain", "Chain", "A extends Iterator<T, A>, B extends Iterator<T, B>",
            "<U extends Iterator<T, U>> Chain<T, S, U> chain(IntoIterator<T, U> other)", "new Chain<>(self(), other.intoIter())",
            "private A a;\n    private B b;                        // null once next_back found it empty, as in Rust\n    private final boolean trusted;      // Rust's bound on both, kept when a ends",
            "Chain(A a, B b) {\n        this.a = a;\n        this.b = b;\n        this.trusted = a.trustedLen() && b.trustedLen();\n    }",
            """if (a != null) {
            Option<T> item = a.next();
            if (item.isSome()) return item;
            a = null;
        }
        return b == null ? Option.none() : b.next();""", extra="""
    /**
     * {@code core::iter::chain}: the items of a, then those of b.
     */
    @Rust("core::iter::chain")
    public static <T, A extends Iterator<T, A>, B extends Iterator<T, B>> Chain<T, A, B> chain(IntoIterator<T, A> a, IntoIterator<T, B> b) {
        return new Chain<>(a.intoIter(), b.intoIter());
    }
"""),
    Adapter("enumerate", "Enumerate", "I extends Iterator<T, I>", "Enumerate<T, S> enumerate()", "new Enumerate<>(self())",
            "private final I iter;\n    private long count;", "Enumerate(I iter) {\n        this.iter = iter;\n    }",
            """Option<T> item = iter.next();
        if (item.isNone()) return Option.none();
        return Option.some(new Tuple2<>(count++, item.unwrap()));"""),
    Adapter("zip", "Zip", "U, A extends Iterator<T, A>, B extends Iterator<U, B>",
            "<U, J extends Iterator<U, J>> Zip<T, U, S, J> zip(IntoIterator<U, J> other)", "new Zip<>(self(), other.intoIter())",
            "private final A a;\n    private final B b;", "Zip(A a, B b) {\n        this.a = a;\n        this.b = b;\n    }",
            """Option<T> left = a.next();
        if (left.isNone()) return Option.none();
        Option<U> right = b.next();
        if (right.isNone()) return Option.none();
        return Option.some(new Tuple2<>(left.unwrap(), right.unwrap()));""", extra="""
    /**
     * {@code core::iter::zip}: pairs of the items of a and b, until either ends.
     */
    @Rust("core::iter::zip")
    public static <T, U, A extends Iterator<T, A>, B extends Iterator<U, B>> Zip<T, U, A, B> zip(IntoIterator<T, A> a, IntoIterator<U, B> b) {
        return new Zip<>(a.intoIter(), b.intoIter());
    }
"""),
    Adapter("map", "Map", "B, I extends Iterator<T, I>", "<B> Map<T, B, S> map(Function<T, B> f)", "new Map<>(self(), f)",
            "private final I iter;\n    private final Function<T, B> f;",
            "Map(I iter, Function<T, B> f) {\n        this.iter = iter;\n        this.f = f;\n    }",
            "return iter.next().map(f);"),
    Adapter("filter", "Filter", "I extends Iterator<T, I>", "Filter<T, S> filter(Predicate<T> predicate)", "new Filter<>(self(), predicate)",
            "private final I iter;\n    private final Predicate<T> predicate;",
            "Filter(I iter, Predicate<T> predicate) {\n        this.iter = iter;\n        this.predicate = predicate;\n    }",
            "return iter.find(predicate);"),
    Adapter("copied", "Copied", "I extends Iterator<T, I>", "Copied<T, S> copied()", "new Copied<>(self())",
            "private final I iter;", "Copied(I iter) {\n        this.iter = iter;\n    }", "return iter.next();"),
    Adapter("cloned", "Cloned", "I extends Iterator<T, I>", "Cloned<T, S> cloned()", "new Cloned<>(self())",
            "private final I iter;", "Cloned(I iter) {\n        this.iter = iter;\n    }", "return iter.next();",
            "Java has no Clone: the item is the same Java value"),
    # Rust keeps the iterator of the current item until it ends, then takes the next item. The outer
    # iterator is fused (flatten.rs: FlattenCompat holds Fuse<Map<I, F>>): once it gives None it is
    # not called again.
    Adapter("flat_map", "FlatMap", "U, J extends Iterator<U, J>, I extends Iterator<T, I>",
            "<U, J extends Iterator<U, J>> FlatMap<T, U, J, S> flatMap(Function<T, ? extends IntoIterator<U, J>> f)",
            "new FlatMap<>(self(), f)",
            "private final I iter;\n    private final Function<T, ? extends IntoIterator<U, J>> f;\n    private J current;\n    private boolean outerDone;\n    private J back;                     // the inner iterator that next_back reads (Rust's backiter)",
            "FlatMap(I iter, Function<T, ? extends IntoIterator<U, J>> f) {\n        this.iter = iter;\n        this.f = f;\n    }",
            """while (true) {
            if (current != null) {
                Option<U> item = current.next();
                if (item.isSome()) return item;
                current = null;
            }
            if (outerDone) return fromBack();
            Option<T> outer = iter.next();
            if (outer.isNone()) {
                outerDone = true;
                return fromBack();
            }
            current = f.apply(outer.unwrap()).intoIter();
        }"""),
    # Flatten is FlattenCompat over the iterator itself (flatten.rs), the same steps as FlatMap.
    Adapter("flatten", "Flatten", "U, J extends Iterator<U, J>, I extends Iterator<T, I>",
            "<X extends IntoIterator<U, J>, U, J extends Iterator<U, J>, I extends Iterator<X, I>> Flatten<X, U, J, I> flatten(I self)",
            "new Flatten<>(self)",
            "private final I iter;\n    private J current;\n    private boolean outerDone;\n    private J back;                     // the inner iterator that next_back reads (Rust's backiter)",
            "Flatten(I iter) {\n        this.iter = iter;\n    }",
            """while (true) {
            if (current != null) {
                Option<U> item = current.next();
                if (item.isSome()) return item;
                current = null;
            }
            if (outerDone) return fromBack();
            Option<T> outer = iter.next();
            if (outer.isNone()) {
                outerDone = true;
                return fromBack();
            }
            current = outer.unwrap().intoIter();
        }""", bound=" extends IntoIterator<U, J>",
            nested="Self::Item: IntoIterator: a static function, as a default method cannot constrain the item type"),
    # The closure's &mut St is a Place over the state this iterator keeps.
    Adapter("scan", "Scan", "St, B, I extends Iterator<T, I>",
            "<St, B> Scan<T, St, B, S> scan(St initialState, BiFunction<Place<St>, T, Option<B>> f)", "new Scan<>(self(), initialState, f)",
            "private final I iter;\n    private final BiFunction<Place<St>, T, Option<B>> f;\n    private St state;\n"
            "    private final Place<St> place = Place.of(() -> state, value -> state = value);",
            "Scan(I iter, St state, BiFunction<Place<St>, T, Option<B>> f) {\n        this.iter = iter;\n        this.state = state;\n        this.f = f;\n    }",
            """Option<T> item = iter.next();
        return item.isNone() ? Option.none() : f.apply(place, item.unwrap());"""),
    Adapter("take_while", "TakeWhile", "I extends Iterator<T, I>", "TakeWhile<T, S> takeWhile(Predicate<T> predicate)",
            "new TakeWhile<>(self(), predicate)",
            "private final I iter;\n    private final Predicate<T> predicate;\n    private boolean done;",
            "TakeWhile(I iter, Predicate<T> predicate) {\n        this.iter = iter;\n        this.predicate = predicate;\n    }",
            """if (done) return Option.none();
        Option<T> item = iter.next();
        if (item.isSome() && predicate.test(item.unwrap())) return item;
        if (item.isSome()) done = true;
        return Option.none();"""),
    Adapter("skip_while", "SkipWhile", "I extends Iterator<T, I>", "SkipWhile<T, S> skipWhile(Predicate<T> predicate)",
            "new SkipWhile<>(self(), predicate)",
            "private final I iter;\n    private final Predicate<T> predicate;\n    private boolean started;",
            "SkipWhile(I iter, Predicate<T> predicate) {\n        this.iter = iter;\n        this.predicate = predicate;\n    }",
            """for (Option<T> item = iter.next(); item.isSome(); item = iter.next()) {
            if (started || !predicate.test(item.unwrap())) {
                started = true;
                return item;
            }
        }
        return Option.none();"""),
    Adapter("map_while", "MapWhile", "B, I extends Iterator<T, I>", "<B> MapWhile<T, B, S> mapWhile(Function<T, Option<B>> predicate)",
            "new MapWhile<>(self(), predicate)",
            "private final I iter;\n    private final Function<T, Option<B>> predicate;",
            "MapWhile(I iter, Function<T, Option<B>> predicate) {\n        this.iter = iter;\n        this.predicate = predicate;\n    }",
            "return iter.next().andThen(predicate);"),
    Adapter("filter_map", "FilterMap", "B, I extends Iterator<T, I>", "<B> FilterMap<T, B, S> filterMap(Function<T, Option<B>> f)",
            "new FilterMap<>(self(), f)",
            "private final I iter;\n    private final Function<T, Option<B>> f;",
            "FilterMap(I iter, Function<T, Option<B>> f) {\n        this.iter = iter;\n        this.f = f;\n    }",
            "return iter.findMap(f);"),
    Adapter("fuse", "Fuse", "I extends Iterator<T, I>", "Fuse<T, S> fuse()", "new Fuse<>(self())",
            "private final I iter;\n    private boolean done;", "Fuse(I iter) {\n        this.iter = iter;\n    }",
            """if (done) return Option.none();
        Option<T> item = iter.next();
        done = item.isNone();
        return item;"""),
    Adapter("inspect", "Inspect", "I extends Iterator<T, I>", "Inspect<T, S> inspect(Consumer<T> f)", "new Inspect<>(self(), f)",
            "private final I iter;\n    private final Consumer<T> f;",
            "Inspect(I iter, Consumer<T> f) {\n        this.iter = iter;\n        this.f = f;\n    }",
            """Option<T> item = iter.next();
        if (item.isSome()) f.accept(item.unwrap());
        return item;"""),
    Adapter("peekable", "Peekable", "I extends Iterator<T, I>", "Peekable<T, S> peekable()", "new Peekable<>(self())",
            "private final I iter;\n    private Option<T> peeked;      // null: nothing was read ahead",
            "Peekable(I iter) {\n        this.iter = iter;\n    }",
            """if (peeked == null) return iter.next();
        Option<T> item = peeked;
        peeked = null;
        return item;""", extra="""
    /**
     * {@code core::iter::Peekable::peek}: the next item, without taking it.
     *
     * <p>Rust yields a reference to the item; here the value.
     */
    @Rust("#peek")
    public Option<T> peek() {
        if (peeked == null) peeked = iter.next();
        return peeked;
    }

    /**
     * {@code core::iter::Peekable::next_if}: the next item if the function accepts it; else it stays.
     */
    @Rust("#next_if")
    public Option<T> nextIf(Predicate<T> func) {
        Option<T> item = next();
        if (item.isSome() && func.test(item.unwrap())) return item;
        peeked = item;
        return Option.none();
    }

    /**
     * {@code core::iter::Peekable::peek_mut}: the place of the next item, without taking it.
     */
    @Rust(value = "#peek_mut", adapted = "the &mut to the item is a Place over the item read ahead")
    public Option<Place<T>> peekMut() {
        if (peek().isNone()) return Option.none();
        return Option.some(Place.<T>of(() -> peeked.unwrap(), value -> peeked = Option.some(value)));
    }

    /**
     * {@code core::iter::Peekable::next_if_eq}: the next item if it equals the expected one; else it stays.
     */
    @Rust(value = "#next_if_eq", adapted = "Rust compares with any type the item compares with; here with another item")
    public Option<T> nextIfEq(T expected) {
        return nextIf(item -> RustItems.equal(item, expected));
    }

    /**
     * {@code core::iter::Peekable::next_if_map}: takes the next item and gives the function's Ok; the
     * item of an Err becomes the next one again.
     */
    @Rust("#next_if_map")
    public <R> Option<R> nextIfMap(Function<T, Result<R, T>> f) {
        Option<T> item = next();
        if (item.isSome()) {
            Result<R, T> mapped = f.apply(item.unwrap());
            if (mapped.isOk()) return mapped.ok();
            item = mapped.err();
        }
        peeked = item;
        return Option.none();
    }

    /**
     * {@code core::iter::Peekable::next_if_map_mut}: takes the next item if the function gives Some;
     * else the item, as the function left it, is the next one again.
     */
    @Rust(value = "#next_if_map_mut", adapted = "the &mut to the item is a Place")
    public <R> Option<R> nextIfMapMut(Function<Place<T>, Option<R>> f) {
        Option<T> item = next();
        if (item.isSome()) {
            Place<T> place = Place.holding(item.unwrap());
            Option<R> mapped = f.apply(place);
            if (mapped.isSome()) return mapped;
            item = Option.some(place.get());
        }
        peeked = item;
        return Option.none();
    }
"""),
]
# Rust's size_hint of each adapter (core/src/iter/adapters/<name>.rs, 1.94.1): skip.rs 91, take.rs
# 60, step_by.rs 230-249, chain.rs 182-201 (Rust clears only `a`), enumerate.rs 87, zip.rs 220-234,
# map.rs 111, filter.rs 118, copied.rs 64, cloned.rs, flatten.rs 531-549 (the outer iterator is
# fused there; this class has no back iterator), take_while.rs 59, skip_while.rs 65, map_while.rs 49,
# filter_map.rs 126, fuse.rs 75, inspect.rs 83, peekable.rs 76-89. usize::MAX is -1 in a long.
HINT = "Tuple2<Long, Option<Long>>"
UPPER = "Option<Long> upper = iter.sizeHint()._1();\n        return SizeHint.of(0, upper);"
# flatten.rs size_hint: the front and back inner iterators, and the outer one only when it is known to be empty.
FLAT_HINT = """var front = current == null ? SizeHint.exact(0) : current.sizeHint();
        var rear = back == null ? SizeHint.exact(0) : back.sizeHint();
        var outer = outerDone ? SizeHint.exact(0) : iter.sizeHint();
        boolean empty = outer._0() == 0 && outer._1().isSome() && outer._1().unwrap() == 0;
        Option<Long> upper = empty && front._1().isSome() && rear._1().isSome() ? SizeHint.checkedAdd(front._1().unwrap(), rear._1().unwrap()) : Option.none();
        return SizeHint.of(SizeHint.saturatingAdd(front._0(), rear._0()), upper);"""
HINTS = {
    "Cycle": """var hint = orig.sizeHint();
        boolean ended = hint._0() == 0 && hint._1().isSome() && hint._1().unwrap() == 0;
        return ended ? SizeHint.exact(0) : SizeHint.of(hint._0() == 0 ? 0 : -1L, Option.none());""",
    "Skip": """var hint = iter.sizeHint();
        return SizeHint.of(SizeHint.saturatingSub(hint._0(), n), hint._1().map(upper -> SizeHint.saturatingSub(upper, n)));""",
    "Take": """if (n == 0) return SizeHint.exact(0);
        var hint = iter.sizeHint();
        Option<Long> upper = hint._1();
        return SizeHint.of(SizeHint.min(hint._0(), n), Option.some(upper.isSome() && Long.compareUnsigned(upper.unwrap(), n) < 0 ? upper.unwrap() : n));""",
    "StepBy": """var hint = iter.sizeHint();
        java.util.function.LongUnaryOperator size = first
            ? count -> count == 0 ? 0 : 1 + Long.divideUnsigned(count - 1, step)
            : count -> Long.divideUnsigned(count, step);
        return SizeHint.of(size.applyAsLong(hint._0()), hint._1().map(size::applyAsLong));""",
    "Chain": """if (a == null) return b == null ? SizeHint.exact(0) : b.sizeHint();
        if (b == null) return a.sizeHint();
        var left = a.sizeHint();
        var right = b.sizeHint();
        Option<Long> upper = left._1().isSome() && right._1().isSome() ? SizeHint.checkedAdd(left._1().unwrap(), right._1().unwrap()) : Option.none();
        return SizeHint.of(SizeHint.saturatingAdd(left._0(), right._0()), upper);""",
    "Enumerate": "return iter.sizeHint();",
    "Zip": """var left = a.sizeHint();
        var right = b.sizeHint();
        Option<Long> upper = left._1().isSome() && right._1().isSome() ? Option.some(SizeHint.min(left._1().unwrap(), right._1().unwrap()))
            : left._1().isSome() ? left._1() : right._1();
        return SizeHint.of(SizeHint.min(left._0(), right._0()), upper);""",
    "Map": "return iter.sizeHint();",
    "Filter": UPPER,
    "Copied": "return iter.sizeHint();",
    "Cloned": "return iter.sizeHint();",
    "FlatMap": FLAT_HINT,
    # flatten.rs 682: an item that gives at most one item (Option) has a tighter hint in Rust, by its type.
    "Flatten": FLAT_HINT,
    "Scan": UPPER,
    "TakeWhile": "if (done) return SizeHint.exact(0);\n        " + UPPER,
    "SkipWhile": UPPER,
    "MapWhile": UPPER,
    "FilterMap": UPPER,
    "Fuse": "return done ? SizeHint.exact(0) : iter.sizeHint();",
    "Inspect": "return iter.sizeHint();",
    "Peekable": """if (peeked == null) return iter.sizeHint();
        if (peeked.isNone()) return SizeHint.exact(0);
        var hint = iter.sizeHint();
        return SizeHint.of(SizeHint.saturatingAdd(hint._0(), 1), hint._1().isSome() ? SizeHint.checkedAdd(hint._1().unwrap(), 1) : Option.none());""",
}
# The sources (core/src/iter/sources/*.rs): from_fn has no size_hint of its own.
SOURCE_HINTS = {
    "Empty": "return SizeHint.exact(0);",
    "Once": "return SizeHint.exact(value.isSome() ? 1 : 0);",
    "OnceWith": "return SizeHint.exact(make != null ? 1 : 0);",
    "Repeat": "return SizeHint.of(-1L, Option.none());",
    "RepeatN": "return SizeHint.exact(count);",
    "RepeatWith": "return SizeHint.of(-1L, Option.none());",
    "Successors": "return following.isSome() ? SizeHint.of(1, Option.none()) : SizeHint.exact(0);",
}


# Rust's unstable marker traits TrustedLen and TrustedRandomAccess, by implementing type
# (core/src/iter/adapters/*.rs and sources/*.rs, 1.94.1). Rust chooses specializations by them, as
# Vec's extend does (alloc/src/vec/spec_extend.rs). Java cannot implement an interface on a
# condition, so each class answers a test; an adapter's answer follows its Rust bounds.
# (TrustedLen, TrustedRandomAccess) as Java expressions; None is false.
TRUSTED = {
    "Skip": ("iter.trustedRandomAccess()", "iter.trustedRandomAccess()"),
    "Take": ("iter.trustedLen()", None),
    "StepBy": ("iter.trustedRandomAccess()", None),
    "Chain": ("trusted", None),
    "Enumerate": ("iter.trustedLen()", "iter.trustedRandomAccess()"),
    "Zip": ("a.trustedLen() && b.trustedLen()", "a.trustedRandomAccess() && b.trustedRandomAccess()"),
    "Map": ("iter.trustedLen()", "iter.trustedRandomAccess()"),
    "Copied": ("iter.trustedLen()", "iter.trustedRandomAccess()"),
    "Cloned": ("iter.trustedLen()", "iter.trustedRandomAccess()"),
    "Fuse": ("iter.trustedLen()", "iter.trustedRandomAccess()"),
    "Peekable": ("iter.trustedLen()", None),
}
# Iterator.each of the adapters where it was measured to be faster than next() (docs/BENCHMARK-RESULTS.md, "Iterator chains
# on the JVM"). The others, Chain among them, keep the interface's loop over next(). Each leaves the iterator as next() would:
# an item is taken, and the adapter's own state is changed, before the step sees the item.
EACH = {
    "Map": """var f = this.f;
        return iter.each(item -> step.test(f.apply(item)));""",
    "Filter": """var predicate = this.predicate;
        return iter.each(item -> !predicate.test(item) || step.test(item));""",
    "FilterMap": """var f = this.f;
        return iter.each(item -> {
            Option<B> made = f.apply(item);
            return made.isNone() || step.test(made.unwrap());
        });""",
    "Enumerate": "return iter.each(item -> step.test(new Tuple2<>(count++, item)));",
    "Skip": """if (n != 0) {
            long first = n;
            n = 0;
            if (iter.nth(first - 1).isNone()) return true;
        }
        return iter.each(step);""",
    # Zip ends with either iterator, and only a step that stops makes the answer false.
    "Zip": """var stopped = new boolean[1];
        a.each(left -> {
            Option<U> right = b.next();
            if (right.isNone()) return false;
            if (step.test(new Tuple2<>(left, right.unwrap()))) return true;
            stopped[0] = true;
            return false;
        });
        return !stopped[0];""",
    "FlatMap": """if (current != null) {
            if (!current.each(step)) return false;
            current = null;
        }
        if (!outerDone) {
            boolean ended = iter.each(outer -> {
                current = f.apply(outer).intoIter();
                if (!current.each(step)) return false;
                current = null;
                return true;
            });
            if (!ended) return false;
            outerDone = true;
        }
        if (back != null) {
            if (!back.each(step)) return false;
            back = null;
        }
        return true;""",
}


def each_method(item, body):
    if not body:
        return ""
    return (f"\n    /** The items one after the other, without an Option for each. Not a Rust function. */\n"
            f"    @Override public boolean each(java.util.function.Predicate<? super {item}> step) {{\n        {body}\n    }}\n")


SOURCE_TRUSTED = {"Empty", "Once", "OnceWith", "Repeat", "RepeatN", "RepeatWith"}
# The adapters that are both SourceIter and InPlaceIterable (core/src/iter/adapters: cloned.rs 173-187,
# copied.rs 264-278, enumerate.rs 286-300, filter.rs 205-219, filter_map.rs 196-210, inspect.rs
# 157-171, map.rs 224-238, map_while.rs 73-87, skip.rs 252-266, skip_while.rs 113-127, take.rs
# 131-145, take_while.rs 114-128, zip.rs 469-484 by its first iterator). Flatten, FlatMap, Fuse and
# Peekable are SourceIter only; Chain, StepBy and Rev are neither.
IN_PLACE = {"Cloned": "iter", "Copied": "iter", "Enumerate": "iter", "Filter": "iter", "FilterMap": "iter", "Inspect": "iter",
            "Map": "iter", "MapWhile": "iter", "Scan": "iter", "Skip": "iter", "SkipWhile": "iter", "Take": "iter", "TakeWhile": "iter", "Zip": "a"}


def in_place_method(inner):
    if not inner:
        return ""
    return (f"\n    /** The vec::IntoIter of Rust's in-place collect under this adapter. Not a Rust function. */\n"
            f"    @Override public Iterator<?, ?> inPlaceSource() {{\n        return {inner}.inPlaceSource();\n    }}\n")


def trust_methods(trusted_len, random_access):
    """The overrides of Iterator's two tests, for the ones that are not false."""
    text = ""
    for name, value, trait in (("trustedLen", trusted_len, "TrustedLen"), ("trustedRandomAccess", random_access, "TrustedRandomAccess")):
        if value:
            text += (f"\n    /** Whether Rust's {{@code core::iter::{trait}}} holds for this iterator. Not a Rust function. */\n"
                     f"    @Override public boolean {name}() {{\n        return {value};\n    }}\n")
    return text


def hint_method(rust_type, body):
    """Rust's size_hint for one iterator type, as a method of its class."""
    return (f"\n    /**\n     * {{@code {ITERATOR}::size_hint}} for {{@code {rust_type}}}.\n     */\n"
            f'    @Rust(value = "{ITERATOR}::size_hint", part = "{rust_type.rsplit("::", 1)[-1]}")\n'
            f"    @Override public {HINT} sizeHint() {{\n        {body}\n    }}\n")


SIZE_HINT_CLASS = f"""{families.HEADER}package dev.rjc.rust;

import dev.rjc.runtime.Option;

/**
 * The value of Rust's {{@code Iterator::size_hint}}, {{@code (usize, Option<usize>)}}, and the unsigned
 * arithmetic Rust's adapters do on it. A {{@code usize}} is carried in a {{@code long}}, so
 * {{@code usize::MAX}} is -1. Not a Rust item.
 */
public final class SizeHint {{
    private SizeHint() {{
    }}

    /** {{@code (lower, upper)}}. */
    public static {HINT} of(long lower, Option<Long> upper) {{
        return new Tuple2<>(lower, upper);
    }}

    /** {{@code (n, Some(n))}}. */
    public static {HINT} exact(long n) {{
        return new Tuple2<>(n, Option.some(n));
    }}

    /** {{@code usize::saturating_add}}. */
    public static long saturatingAdd(long a, long b) {{
        long sum = a + b;
        return Long.compareUnsigned(sum, a) < 0 ? -1L : sum;
    }}

    /** {{@code usize::saturating_sub}}. */
    public static long saturatingSub(long a, long b) {{
        return Long.compareUnsigned(a, b) <= 0 ? 0 : a - b;
    }}

    /** {{@code usize::checked_add}}. */
    public static Option<Long> checkedAdd(long a, long b) {{
        long sum = a + b;
        return Long.compareUnsigned(sum, a) < 0 ? Option.none() : Option.some(sum);
    }}

    /** {{@code cmp::min}} of two usize. */
    public static long min(long a, long b) {{
        return Long.compareUnsigned(a, b) <= 0 ? a : b;
    }}

    /** The text of Rust's {{@code Debug}} of the pair. */
    public static String debug({HINT} hint) {{
        return "(" + Long.toUnsignedString(hint._0()) + ", "
            + (hint._1().isSome() ? "Some(" + Long.toUnsignedString(hint._1().unwrap()) + ")" : "None") + ")";
    }}
}}
"""


# The item of an adapter, where it is not T.
ITEMS = {"Enumerate": "Tuple2<Long, T>", "Zip": "Tuple2<T, U>", "Map": "B", "MapWhile": "B", "FilterMap": "B", "FlatMap": "U", "Flatten": "U", "Scan": "B"}
IMPORTS = """import dev.rjc.runtime.Option;
import dev.rjc.runtime.support.Backward;
import dev.rjc.runtime.support.ItemOrder;
import dev.rjc.runtime.Place;
import dev.rjc.runtime.Result;
import dev.rjc.runtime.support.RustItems;
import dev.rjc.runtime.support.Steps;
import dev.rjc.runtime.Try;
import dev.rjc.upstream.Rust;
import java.util.function.BiFunction;
import java.util.function.BiPredicate;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
"""


class Source:
    """An iterator that no other iterator feeds: the function of core::iter that makes it and its class."""

    def __init__(self, function, name, declaration, creation, fields, next_body, back=False, note=""):
        self.function, self.name, self.declaration, self.creation = function, name, declaration, creation
        self.fields, self.next_body, self.back, self.note = fields, next_body, back, note

    @property
    def rust(self):
        return f"core::iter::{self.name}"


CLONE = "Java has no Clone: every item is the same Java value"
# A double-ended source yields the same items from its end; for these, in the same order.
SOURCES_ITER = [
    Source("empty", "Empty", "<T> Empty<T> empty()", "new Empty<>()", "", "return Option.none();", back=True),
    Source("once", "Once", "<T> Once<T> once(T value)", "new Once<>(Option.some(value))",
           "private Option<T> value;", """Option<T> item = value;
        value = Option.none();
        return item;""", back=True),
    Source("once_with", "OnceWith", "<T> OnceWith<T> onceWith(Supplier<T> make)", "new OnceWith<>(make)",
           "private Supplier<T> make;      // null once called", """if (make == null) return Option.none();
        Supplier<T> called = make;
        make = null;
        return Option.some(called.get());""", back=True),
    Source("repeat", "Repeat", "<T> Repeat<T> repeat(T elt)", "new Repeat<>(elt)", "private final T elt;",
           "return Option.some(elt);", back=True, note=CLONE),
    # The count is a usize: compared with zero and decremented, it is unsigned.
    Source("repeat_n", "RepeatN", "<T> RepeatN<T> repeatN(T element, long count)", "new RepeatN<>(element, count)",
           "private final T element;\n    private long count;", """if (count == 0) return Option.none();
        count--;
        return Option.some(element);""", back=True, note=CLONE),
    Source("repeat_with", "RepeatWith", "<T> RepeatWith<T> repeatWith(Supplier<T> repeater)", "new RepeatWith<>(repeater)",
           "private final Supplier<T> repeater;", "return Option.some(repeater.get());", back=False),
    Source("from_fn", "FromFn", "<T> FromFn<T> fromFn(Supplier<Option<T>> f)", "new FromFn<>(f)",
           "private final Supplier<Option<T>> f;", "return f.get();"),
    # Rust takes the next item first and computes the one after from it.
    Source("successors", "Successors", "<T> Successors<T> successors(Option<T> first, Function<T, Option<T>> succ)",
           "new Successors<>(first, succ)", "private Option<T> following;\n    private final Function<T, Option<T>> succ;",
           """if (following.isNone()) return following;
        T item = following.unwrap();
        following = succ.apply(item);
        return Option.some(item);"""),
]


def source_impls(source, items):
    """The trait implementations of a source's Rust type that its Java class provides: Iterator,
    DoubleEndedIterator where it has next_back, FusedIterator (each class, once exhausted, stays
    so) and TrustedLen where trustedLen() says true. Not ExactSizeIterator: no len here."""
    traits = [ITERATOR] + ([DOUBLE_ENDED] if source.back else [])
    return families.impl_ids(items, source.rust, traits, required=traits) + families.impl_ids(
        items, source.rust, ["core::iter::FusedIterator"] + (["core::iter::TrustedLen"] if source.name in SOURCE_TRUSTED else []))


def source_class(source, items):
    interface = "DoubleEndedIterator" if source.back else "Iterator"
    # The private constructor takes every field, in order.
    fields = [field[:-1] for field in re.findall(r"private (?:final )?([^;]*;)", source.fields)]
    parameters = ", ".join(fields)
    constructor = "".join(f"\n        this.{field.split()[-1]} = {field.split()[-1]};" for field in fields)
    back = f"""
    /**
     * {{@code {DOUBLE_ENDED}::next_back}} for {{@code {source.rust}}}.
     */
    @Rust(value = "{DOUBLE_ENDED}::next_back", part = "{source.name}")
    @Override public Option<T> nextBack() {{
        return next();
    }}
""" if source.back else ""
    tag = f'@Rust(value = "core::iter::{source.function}", adapted = "{source.note}")' if source.note else f'@Rust("core::iter::{source.function}")'
    creation = source.creation
    return f"""{families.HEADER}package dev.rjc.rust;

{IMPORTS}
/**
 * Rust's {{@code {source.rust}}}, which {{@code core::iter::{source.function}}} returns.
 */
{families.rust_tag([source.rust] + source_impls(source, items), ITEM)}
public final class {source.name}<T> implements {interface}<T, {source.name}<T>> {{
    {source.fields}

    private {source.name}({parameters}) {{{constructor}
    }}

    /**
     * {{@code core::iter::{source.function}}}.
     */
    {tag}
    public static {source.declaration} {{
        return {creation};
    }}

    /**
     * {{@code {ITERATOR}::next}} for {{@code {source.rust}}}.
     */
    @Rust(value = "{ITERATOR}::next", part = "{source.name}")
    @Override public Option<T> next() {{
        {source.next_body}
    }}
{hint_method(source.rust, SOURCE_HINTS[source.name]) if source.name in SOURCE_HINTS else ""}{trust_methods("true" if source.name in SOURCE_TRUSTED else None, None)}{back}}}
"""


def method(tag, declaration, body, note="", modifier="default ", adapted=""):
    note = f"\n     * <p>{note}." if note else ""
    value = f'value = "{tag}", adapted = "{adapted}"' if adapted else f'"{tag}"'
    return (f"    /**\n     * {{@code {tag}}}.{note}\n     */\n    @Rust({value})\n"
            f"    {modifier}{declaration} {{\n        {body}\n    }}\n")


def iterator_interface(items):
    for name in list(CONSUMERS) + [adapter.function for adapter in ADAPTERS] + ["next"]:
        if not families.usable(items, f"{ITERATOR}::{name}"):
            raise ValueError(f"{ITERATOR}::{name} has a rule but is not a stable function on every packaged target")
    methods = [method(f"{ITERATOR}::{name}", declaration, body, CONSUMER_NOTES.get(name, ""))
               for name, (declaration, body) in CONSUMERS.items()]
    methods += [method(f"{ITERATOR}::{name}", declaration, body, adapted=adapted) for name, (declaration, body, adapted) in ORDERED.items()]
    methods.append("""    /**
     * The order of the items, which the comparing functions (cmp, lt, max, ...) use: Rust's order of the Java values,
     * unless the items come from unsigned integers, whose Java boxes are signed. A source of such items and every
     * adapter that keeps the items answer for themselves. Not a Rust function.
     */
    default ItemOrder itemOrder() {
        return ItemOrder.JAVA;
    }
""")
    methods += [method(f"{ITERATOR}::{adapter.function}", adapter.declaration, f"return {adapter.creation};",
                       MOVED + (f"; {adapter.panics}" if adapter.panics else ""), "static " if adapter.nested else "default ", adapter.nested)
                for adapter in ADAPTERS]
    return f"""{families.HEADER}package dev.rjc.rust;

{IMPORTS}
/**
 * Rust's {{@code core::iter::Iterator}}. A class implements {{@link #next}}; every other function is
 * written here once, as Rust's provided functions are, and only calls {{@code next()}}.
 *
 * <p>{{@code T}} is Rust's {{@code Self::Item}} and {{@code S}} is {{@code Self}}, the implementing class.
 * A slice iterator yields {{@code &T}} in Rust; here it yields the value. The functions that compare
 * items ({{@code cmp}}, {{@code max}}, ...) use the order that the iterator knows of its items ({{@link #itemOrder}}).
 */
@Rust(value = {{"{ITERATOR}", "{ITERATOR}::Item"}}, adapted = "{ITEM}"{families.missing_tag(MISSING)})
public interface Iterator<T, S extends Iterator<T, S>> extends IntoIterator<T, S> {{
    /**
     * {{@code core::iter::IntoIterator::into_iter}} for an iterator: the iterator itself.
     */
    @Rust(value = "core::iter::IntoIterator::into_iter", part = "I", adapted = "{ITEM}")
    @Override default S intoIter() {{
        return self();
    }}

    /**
     * {{@code {ITERATOR}::next}}: {{@code {items[ITERATOR + '::next']['signature']}}}.
     */
    @Rust("{ITERATOR}::next")
    Option<T> next();

    /**
     * {{@code {ITERATOR}::size_hint}}: {{@code {items[ITERATOR + '::size_hint']['signature']}}}. Rust's default,
     * which every class whose Rust type gives a better one replaces.
     */
    @Rust("{ITERATOR}::size_hint")
    default Tuple2<Long, Option<Long>> sizeHint() {{
        return new Tuple2<>(0L, Option.none());
    }}

    /**
     * Gives the items to the step, one after the other, until it answers false. True if the items ended.
     * The same as calling {{@link #next}}, and the iterator goes on after the last item given; the classes
     * that chains are made of do it without an Option for each item. Not a Rust function.
     */
    default boolean each(Predicate<? super T> step) {{
        for (Option<T> item = next(); item.isSome(); item = next()) {{
            if (!step.test(item.unwrap())) return false;
        }}
        return true;
    }}

    /**
     * Whether Rust's unstable {{@code core::iter::TrustedLen}} holds: {{@link #sizeHint}} is exact, or
     * has no upper bound for more than {{@code usize::MAX}} items. Rust's specializations, such as
     * Vec's extend, choose by it. Not a Rust function.
     */
    default boolean trustedLen() {{
        return false;
    }}

    /**
     * Whether Rust's unstable {{@code core::iter::TrustedRandomAccess}} holds, on which Rust makes
     * Skip and StepBy TrustedLen. Not a Rust function.
     */
    default boolean trustedRandomAccess() {{
        return false;
    }}

    /**
     * The vec::IntoIter under this iterator when Rust's in-place collect applies to it: every
     * adapter down to it is both {{@code SourceIter}} and {{@code InPlaceIterable}}
     * (alloc/src/vec/in_place_collect.rs), so Vec's from_iter may reuse its buffer. Null otherwise.
     * Not a Rust function.
     */
    default Iterator<?, ?> inPlaceSource() {{
        return null;
    }}

    /** This iterator as its own type. Not a Rust function. */
    @SuppressWarnings("unchecked")
    default S self() {{
        return (S) this;
    }}

{chr(10).join(methods)}}}
"""


INTO_ITERATOR = f"""{families.HEADER}package dev.rjc.rust;

import dev.rjc.upstream.Rust;

/**
 * Rust's {{@code core::iter::IntoIterator}}: what can be turned into an iterator. A vector, a shared
 * slice and every iterator are; a function that takes an {{@code IntoIterator}} takes any of them.
 *
 * <p>{{@code T}} is Rust's {{@code Item}} and {{@code I}} is {{@code IntoIter}}, the iterator's class.
 */
@Rust(value = {{"core::iter::IntoIterator", "core::iter::IntoIterator::Item", "core::iter::IntoIterator::IntoIter"}},
      adapted = "Java has no associated type: T is Item and I is IntoIter")
public interface IntoIterator<T, I extends Iterator<T, I>> {{
    /**
     * {{@code core::iter::IntoIterator::into_iter}}: {{@code fn(self) -> Self::IntoIter}}.
     */
    @Rust("core::iter::IntoIterator::into_iter")
    I intoIter();
}}
"""


def double_ended_interface(items):
    for name in ("next_back", "nth_back", "rfind", "rfold", "try_rfold"):
        if not families.usable(items, f"{DOUBLE_ENDED}::{name}"):
            raise ValueError(f"{DOUBLE_ENDED}::{name} has a rule but is not a stable function on every packaged target")
    for name in ("rev", "rposition"):
        if not families.usable(items, f"{ITERATOR}::{name}"):
            raise ValueError(f"{ITERATOR}::{name} has a rule but is not a stable function on every packaged target")
    return f"""{families.HEADER}package dev.rjc.rust;

{IMPORTS}
/**
 * Rust's {{@code core::iter::DoubleEndedIterator}}: an iterator that also yields from its end.
 *
 * <p>{{@code rev}} and {{@code rposition}} are functions of {{@code Iterator}} in Rust, with the bound
 * {{@code Self: DoubleEndedIterator}}; Java has no such bound on one method, so they are here. Of the
 * adapters only {{@code Rev}} is double-ended here; in Rust most are when their source is.
 */
@Rust(value = "{DOUBLE_ENDED}", adapted = "{ITEM}")
public interface DoubleEndedIterator<T, S extends DoubleEndedIterator<T, S>> extends Iterator<T, S> {{
    /**
     * {{@code {DOUBLE_ENDED}::next_back}}: {{@code {items[DOUBLE_ENDED + '::next_back']['signature']}}}.
     */
    @Rust("{DOUBLE_ENDED}::next_back")
    Option<T> nextBack();

{method(f"{DOUBLE_ENDED}::nth_back", "Option<T> nthBack(long n)", '''for (long skipped = 0; skipped != n; skipped++) {
            if (nextBack().isNone()) return Option.none();
        }
        return nextBack();''')}
{method(f"{DOUBLE_ENDED}::rfind", "Option<T> rfind(Predicate<T> predicate)", '''for (Option<T> item = nextBack(); item.isSome(); item = nextBack()) {
            if (predicate.test(item.unwrap())) return item;
        }
        return Option.none();''')}
{method(f"{DOUBLE_ENDED}::rfold", "<B> B rfold(B init, BiFunction<B, T, B> f)", '''B accumulated = init;
        for (Option<T> item = nextBack(); item.isSome(); item = nextBack()) accumulated = f.apply(accumulated, item.unwrap());
        return accumulated;''')}
{method(f"{DOUBLE_ENDED}::try_rfold", "<B, R extends Try<B>> R tryRfold(R init, BiFunction<B, T, R> f)", TRY_LOOP.format(step="nextBack", call="f.apply(accumulated.unwrap(), item.unwrap())"), TRY_NOTE)}
{method(f"{ITERATOR}::rposition", "Option<Long> rposition(Predicate<T> predicate)", '''Tuple2<Long, Option<Long>> hint = sizeHint();
        long index = hint._0();
        if (hint._1().isNone() || hint._1().unwrap() != index) throw new Panic("rposition needs an iterator of known length");
        for (Option<T> item = nextBack(); item.isSome(); item = nextBack()) {
            index--;
            if (predicate.test(item.unwrap())) return Option.some(index);
        }
        return Option.none();''', "Rust has the bound ExactSizeIterator; here an iterator whose size_hint is not exact panics")}
{method(f"{ITERATOR}::rev", "Rev<T, S> rev()", "return new Rev<>(self());", MOVED)}}}
"""


def adapter_impls(rust, items, double_ended=False, trusted=(None, None)):
    """The trait implementations of an adapter's Rust type that its Java class provides: Iterator
    (and DoubleEndedIterator for Rev); FusedIterator, which Rust implements when the inner iterator
    is fused and the Java class, calling the same inner functions, is then too; TrustedLen and
    TrustedRandomAccess where the Java tests of the same name follow Rust's conditions."""
    traits = [ITERATOR] + ([DOUBLE_ENDED] if double_ended else [])
    optional = ["core::iter::FusedIterator"] + (["core::iter::TrustedLen"] if trusted[0] else []) \
        + (["core::iter::TrustedRandomAccess"] if trusted[1] else [])
    return families.impl_ids(items, rust, traits, required=traits) + families.impl_ids(items, rust, optional)


# DoubleEndedIterator::next_back of the adapters that Rust makes double-ended where the inner iterator is
# (core/src/iter/adapters/*.rs, 1.94.1); Skip, Take, Enumerate and StepBy also need its exact length. Backward refuses on
# the JVM what rustc refuses when it compiles. Zip (which trims the longer side first), Scan, TakeWhile, SkipWhile and
# MapWhile are not double-ended here: the last four are not in Rust either.
NEXT_BACK = {
    "Map": "return Backward.of(iter).nextBack().map(f);",
    "Filter": "return Backward.of(iter).rfind(predicate);",
    "FilterMap": """DoubleEndedIterator<T, ?> back = Backward.of(iter);
        for (Option<T> item = back.nextBack(); item.isSome(); item = back.nextBack()) {
            Option<B> made = f.apply(item.unwrap());
            if (made.isSome()) return made;
        }
        return Option.none();""",
    "Copied": "return Backward.of(iter).nextBack();",
    "Cloned": "return Backward.of(iter).nextBack();",
    "Inspect": """Option<T> item = Backward.of(iter).nextBack();
        if (item.isSome()) f.accept(item.unwrap());
        return item;""",
    "Fuse": """if (done) return Option.none();
        Option<T> item = Backward.of(iter).nextBack();
        done = item.isNone();
        return item;""",
    # peekable.rs: a peeked item is the last one left when the back runs out; a peeked None ends both ends.
    "Peekable": """if (peeked == null) return Backward.of(iter).nextBack();
        if (peeked.isNone()) return peeked;
        Option<T> item = Backward.of(iter).nextBack();
        if (item.isSome()) return item;
        item = peeked;
        peeked = Option.none();
        return item;""",
    # chain.rs: b from the back until it is empty, then cleared; then a, which is not cleared.
    "Chain": """if (b != null) {
            Option<T> item = Backward.of(b).nextBack();
            if (item.isSome()) return item;
            b = null;
        }
        return a == null ? Option.none() : Backward.of(a).nextBack();""",
    "Enumerate": """Option<T> item = Backward.of(iter).nextBack();
        if (item.isNone()) return Option.none();
        return Option.some(new Tuple2<>(count + Backward.exact(iter), item.unwrap()));""",
    "Skip": "return Backward.minus(Backward.exact(iter), n) != 0 ? Backward.of(iter).nextBack() : Option.none();",
    "Take": """if (n == 0) return Option.none();
        long taken = n;
        n--;
        return Backward.of(iter).nthBack(Backward.minus(Backward.exact(iter), taken));""",
    # step_by.rs next_back_index: the steps counted from the back, so that the same items come.
    "StepBy": """long left = Long.remainderUnsigned(Backward.exact(iter), step);
        return Backward.of(iter).nthBack(first ? (left == 0 ? step - 1 : left - 1) : left);""",
}
# flatten.rs: the back inner iterator, then the next from the back of the outer one; when that has ended, the front one.
FLAT = """while (true) {
            if (back != null) {
                Option<U> item = Backward.of(back).nextBack();
                if (item.isSome()) return item;
                back = null;
            }
            Option<T> outer = outerDone ? Option.none() : Backward.of(iter).nextBack();
            if (outer.isNone()) {
                outerDone = true;
                if (current == null) return Option.none();
                Option<U> item = Backward.of(current).nextBack();
                if (item.isNone()) current = null;
                return item;
            }
            back = MAKE;
        }"""
NEXT_BACK["FlatMap"] = FLAT.replace("MAKE", "f.apply(outer.unwrap()).intoIter()")
NEXT_BACK["Flatten"] = FLAT.replace("MAKE", "outer.unwrap().intoIter()")
# The front of a flattening reads the back inner iterator last, when the outer one has ended (flatten.rs next).
FROM_BACK = """
    /** The rest of the back inner iterator, read from the front. Not a Rust function. */
    private Option<U> fromBack() {
        if (back == null) return Option.none();
        Option<U> item = back.next();
        if (item.isNone()) back = null;
        return item;
    }
"""


def back_method(adapter):
    body = NEXT_BACK.get(adapter.name)
    if not body:
        return ""
    item = ITEMS.get(adapter.name, "T")
    return f"""
    /**
     * {{@code {DOUBLE_ENDED}::next_back}} for {{@code {adapter.rust}}}, where the inner iterator is double-ended.
     */
    @Rust(value = "{DOUBLE_ENDED}::next_back", part = "{adapter.name}")
    @Override public Option<{item}> nextBack() {{
        {body}
    }}
{FROM_BACK if adapter.name in ("FlatMap", "Flatten") else ""}"""


# The adapters whose items are the items of their inner iterators, or pairs of them, order them as those do (ItemOrder).
# The others make new items in Java code: Java values, ordered as such.
ORDER_OF = {**{name: "iter.itemOrder()" for name in ("Skip", "Take", "StepBy", "Filter", "Copied", "Cloned", "TakeWhile",
                                                      "SkipWhile", "Fuse", "Inspect", "Peekable", "Cycle")},
            "Chain": "(a != null ? a : (Iterator<T, ?>) b).itemOrder()", "Enumerate": "ItemOrder.pair(ItemOrder.JAVA, iter.itemOrder())",
            "Zip": "ItemOrder.pair(a.itemOrder(), b.itemOrder())"}


def order_method(expression):
    if not expression:
        return ""
    return f"""
    /** The order of the items: {expression}. Not a Rust function. */
    @Override public ItemOrder itemOrder() {{
        return {expression};
    }}
"""


# The functions that compare items, by the order the iterator knows (itemOrder): as Rust's iter_compare, one item of each
# at a time, the other's next called after this one's, also once after this one ends; the first unequal pair decides,
# else the shorter is less. cmp, max and min need Ord: a float item is refused when two meet (ItemOrder.total).
COMPARED = "Rust takes any IntoIterator whose items compare with these; here one of the same item type. Rust moves both iterators; here they are left where the comparison stopped"
WALK = """J right = other.intoIter();
        ItemOrder order = itemOrder();
        for (Option<T> item = next(); item.isSome(); item = next()) {
            Option<T> theirs = right.next();
            if (theirs.isNone()) return RESULT(Ordering.Greater);
            int compared = order.COMPARE(item.unwrap(), theirs.unwrap());
            UNORDEREDif (compared != 0) return RESULT(compared < 0 ? Ordering.Less : Ordering.Greater);
        }
        return RESULT(right.next().isNone() ? Ordering.Equal : Ordering.Less);"""
ORDERED = {
    "partial_cmp": ("<J extends Iterator<T, J>> Option<Ordering> partialCmp(IntoIterator<T, J> other)",
                    WALK.replace("RESULT", "Option.some").replace("COMPARE", "partial")
                    .replace("UNORDERED", "if (compared == RustItems.UNORDERED) return Option.none();\n            "), COMPARED),
    "cmp": ("<J extends Iterator<T, J>> Ordering cmp(IntoIterator<T, J> other)",
            WALK.replace("RESULT", "").replace("COMPARE", "total").replace("UNORDERED", ""), COMPARED),
    **{name: (f"<J extends Iterator<T, J>> boolean {name}(IntoIterator<T, J> other)",
              f"Option<Ordering> order = partialCmp(other);\n        return order.isSome() && {test};", COMPARED)
       for name, test in (("lt", "order.unwrap() == Ordering.Less"), ("le", "order.unwrap() != Ordering.Greater"),
                          ("gt", "order.unwrap() == Ordering.Greater"), ("ge", "order.unwrap() != Ordering.Less"))},
    "is_sorted": ("boolean isSorted()", """ItemOrder order = itemOrder();
        Option<T> first = next();
        if (first.isNone()) return true;
        T last = first.unwrap();
        for (Option<T> item = next(); item.isSome(); item = next()) {
            int compared = order.partial(last, item.unwrap());
            if (compared == RustItems.UNORDERED || compared > 0) return false;
            last = item.unwrap();
        }
        return true;""", "Rust moves the iterator; here it is left empty"),
    # Rust's max keeps the last of equal items, min the first (max_by and min_by with Ord::cmp).
    "max": ("Option<T> max()", """ItemOrder order = itemOrder();
        Option<T> best = next();
        if (best.isNone()) return best;
        for (Option<T> item = next(); item.isSome(); item = next()) {
            if (order.total(best.unwrap(), item.unwrap()) <= 0) best = item;
        }
        return best;""", "Rust moves the iterator; here it is left empty"),
    "min": ("Option<T> min()", """ItemOrder order = itemOrder();
        Option<T> best = next();
        if (best.isNone()) return best;
        for (Option<T> item = next(); item.isSome(); item = next()) {
            if (order.total(best.unwrap(), item.unwrap()) > 0) best = item;
        }
        return best;""", "Rust moves the iterator; here it is left empty"),
}


def adapter_class(adapter, items):
    item = ITEMS.get(adapter.name, "T")
    arguments = ", ".join(part.split(" ")[0] for part in re.sub(r"<[^<>]*>", "", adapter.parameters).split(", "))
    own = f"{adapter.name}<T, {arguments}>"
    return f"""{families.HEADER}package dev.rjc.rust;

{IMPORTS}
/**
 * Rust's {{@code {adapter.rust}}}, which {{@code Iterator::{adapter.function}}} returns.
 */
{families.rust_tag([adapter.rust] + adapter_impls(adapter.rust, items, trusted=TRUSTED.get(adapter.name, (None, None))), ITEM)}
public final class {adapter.name}<T{adapter.bound}, {adapter.parameters}> implements {"DoubleEndedIterator" if adapter.name in NEXT_BACK else "Iterator"}<{item}, {own}> {{
    {adapter.fields}

    /** Made by {{@code {adapter.function}}}. Not a Rust function. */
    public {adapter.constructor}

    /**
     * {{@code {ITERATOR}::next}} for {{@code {adapter.rust}}}.
     */
    @Rust(value = "{ITERATOR}::next", part = "{adapter.name}")
    @Override public Option<{item}> next() {{
        {adapter.next_body}
    }}
{back_method(adapter)}{hint_method(adapter.rust, HINTS[adapter.name])}{trust_methods(*TRUSTED.get(adapter.name, (None, None)))}{in_place_method(IN_PLACE.get(adapter.name))}{each_method(item, EACH.get(adapter.name))}{order_method(ORDER_OF.get(adapter.name))}{adapter.extra}}}
"""


REV = f"""{families.HEADER}package dev.rjc.rust;

{IMPORTS}
/**
 * Rust's {{@code core::iter::Rev}}, which {{@code Iterator::rev}} returns: the same items from the other end.
 */
@Rust(value = "core::iter::Rev", adapted = "{ITEM}")
public final class Rev<T, I extends DoubleEndedIterator<T, I>> implements DoubleEndedIterator<T, Rev<T, I>> {{
    private final I iter;

    /** Made by {{@code rev}}. Not a Rust function. */
    public Rev(I iter) {{
        this.iter = iter;
    }}

    /** The order of the items: those of the inner iterator. Not a Rust function. */
    @Override public ItemOrder itemOrder() {{
        return iter.itemOrder();
    }}

    /**
     * {{@code {ITERATOR}::next}} for {{@code core::iter::Rev}}.
     */
    @Rust(value = "{ITERATOR}::next", part = "Rev")
    @Override public Option<T> next() {{
        return iter.nextBack();
    }}

    /**
     * {{@code {DOUBLE_ENDED}::next_back}} for {{@code core::iter::Rev}}.
     */
    @Rust(value = "{DOUBLE_ENDED}::next_back", part = "Rev")
    @Override public Option<T> nextBack() {{
        return iter.next();
    }}
{hint_method("core::iter::Rev", "return iter.sizeHint();")}{trust_methods("iter.trustedLen()", None)}}}
"""


# ---- the test: the same pipelines in Rust and in Java ----------------------------------------

SOURCES = [[], [5], [1, 2, 3], [3, 1, 2, 2], [7, 7, 9, 4, 1, -2]]
OTHER = [9, 8, -3]
# (name, Rust call, Java call, what it needs of the pipeline before it, what the item is after it)
# Items: "element" (&i32 in Rust, Integer in Java) or "other". A pipeline is double-ended in Java
# only as the source or after rev.
STEPS = [
    ("skip0", ".skip(0)", ".skip(0L)", None, None), ("skip2", ".skip(2)", ".skip(2L)", None, None),
    ("take0", ".take(0)", ".take(0L)", None, None), ("take2", ".take(2)", ".take(2L)", None, None),
    ("take9", ".take(9)", ".take(9L)", None, None),
    ("step1", ".step_by(1)", ".stepBy(1L)", None, None), ("step2", ".step_by(2)", ".stepBy(2L)", None, None),
    ("step0", ".step_by(0)", ".stepBy(0L)", None, None),
    ("chain", ".chain(OTHER.iter())", ".chain(other())", "element", None),
    ("zip", ".zip(OTHER.iter())", ".zip(other())", None, "other"),
    ("enumerate", ".enumerate()", ".enumerate()", None, "other"),
    ("map", ".map(|v| v.val() * 2)", ".map(v -> val(v) * 2)", None, "other"),
    ("filter", ".filter(|v| v.val() % 2 != 0)", ".filter(v -> val(v) % 2 != 0)", None, None),
    ("rev", ".rev()", ".rev()", "ends", None),
    ("copied", ".copied()", ".copied()", "element", "other"),
    ("takewhile", ".take_while(|v| v.val() < 7)", ".takeWhile(v -> val(v) < 7)", None, None),
    ("skipwhile", ".skip_while(|v| v.val() < 3)", ".skipWhile(v -> val(v) < 3)", None, None),
    ("mapwhile", ".map_while(|v| if v.val() < 7 { Some(v.val() + 1) } else { None })", ".mapWhile(v -> when(val(v) < 7, val(v) + 1))", None, "other"),
    ("filtermap", ".filter_map(|v| if v.val() % 2 != 0 { Some(v.val() * 3) } else { None })",
     ".filterMap(v -> when(val(v) % 2 != 0, val(v) * 3))", None, "other"),
    ("fuse", ".fuse()", ".fuse()", None, None),
    ("inspect", ".inspect(|v| SEEN.with(|seen| seen.set(seen.get().wrapping_mul(7).wrapping_add(v.val()))))",
     ".inspect(v -> seen = seen * 7 + val(v))", None, None),
    ("peekable", ".peekable()", ".peekable()", None, None),
    ("cloned", ".cloned()", ".cloned()", "element", "other"),
    # Each item gives 0, 1 or 2 items of OTHER, so the inner iterators end at different places.
    ("flatmap", ".flat_map(|v| OTHER.iter().take(v.val().rem_euclid(3) as usize))",
     ".flatMap(v -> other().take(Math.floorMod(val(v), 3L)))", None, "element"),
    ("flatten", ".map(|v| OTHER.iter().skip(v.val().rem_euclid(3) as usize)).flatten()",
     "Iterator.flatten(@.map(v -> other().skip(Math.floorMod(val(v), 3L))))", None, "element"),
    ("scan", ".scan(1i64, |sum, v| { *sum = sum.wrapping_mul(2).wrapping_add(v.val()); if *sum < 40 { Some(*sum) } else { None } })",
     ".scan(1L, (sum, v) -> { sum.set(sum.get() * 2 + val(v)); return when(sum.get() < 40, sum.get()); })", None, "other"),
]
KINDS = ["skip2", "take2", "step2", "chain", "zip", "enumerate", "map", "filter", "rev", "takewhile", "skipwhile", "filtermap", "peekable",
         "flatmap", "flatten", "scan"]
# Iterators that no other feeds: (name, Rust, Java, item, double-ended in Java). Each is read from
# data, so that the five sources give five different iterators.
STARTS = [
    ("empty", "core::iter::empty::<i32>()", "Empty.<Integer>empty()", "other", True),
    ("once", "core::iter::once(data.len() as i32)", "Once.once(data.length)", "other", True),
    ("oncewith", "core::iter::once_with(|| data.len() as i32 * 2)", "OnceWith.onceWith(() -> data.length * 2)", "other", True),
    ("repeat", "core::iter::repeat(data.len() as i32).take(3)", "Repeat.repeat(data.length).take(3L)", "other", False),
    ("repeatn", "core::iter::repeat_n(5i32, data.len())", "RepeatN.repeatN(5, (long) data.length)", "other", True),
    ("repeatwith", "{ let mut n = 0i32; core::iter::repeat_with(move || { n += 2; n }).take(data.len()) }",
     "RepeatWith.repeatWith(counter()).take((long) data.length)", "other", False),
    ("fromfn", "{ let mut i = 0usize; core::iter::from_fn(move || { i += 1; data.get(i - 1).map(|v| v * 2) }) }",
     "FromFn.fromFn(doubled(data))", "other", False),
    ("successors", "core::iter::successors(data.first().copied(), |v: &i32| if v.abs() < 40 { Some(v * 2 + 1) } else { None })",
     "Successors.successors(first(data), v -> Math.abs(v) < 40 ? Option.some(v * 2 + 1) : Option.<Integer>none())", "other", False),
    ("chainfn", "core::iter::chain(data.iter(), OTHER.iter())", "Chain.chain(source(data), other())", "element", False),
    ("zipfn", "core::iter::zip(data.iter(), OTHER.iter())", "Zip.zip(source(data), other())", "other", False),
]
# (name, Rust expression on PIPE, Java expression on PIPE)
ENDS = [
    ("count", "format!(\"{:?}\", PIPE.count())", "show(PIPE.count())"),
    ("last", "format!(\"{:?}\", PIPE.last())", "show(PIPE.last())"),
    ("nth0", "format!(\"{:?}\", PIPE.nth(0))", "show(PIPE.nth(0L))"),
    ("nth2", "format!(\"{:?}\", PIPE.nth(2))", "show(PIPE.nth(2L))"),
    ("all", "format!(\"{:?}\", PIPE.all(|v| v.val() > 1))", "show(PIPE.all(v -> val(v) > 1))"),
    ("any", "format!(\"{:?}\", PIPE.any(|v| v.val() > 6))", "show(PIPE.any(v -> val(v) > 6))"),
    ("position", "format!(\"{:?}\", PIPE.position(|v| v.val() > 2))", "show(PIPE.position(v -> val(v) > 2))"),
    ("find", "format!(\"{:?}\", PIPE.find(|v| v.val() > 2))", "show(PIPE.find(v -> val(v) > 2))"),
    ("fold", "format!(\"{:?}\", PIPE.fold(0i64, |sum, v| sum.wrapping_mul(3).wrapping_add(v.val())))",
     "show(PIPE.fold(0L, (sum, v) -> sum * 3 + val(v)))"),
    ("reduce", "format!(\"{:?}\", PIPE.reduce(|a, b| if a.val() >= b.val() { a } else { b }))",
     "show(PIPE.reduce((a, b) -> val(a) >= val(b) ? a : b))"),
    ("find_map", "format!(\"{:?}\", PIPE.find_map(|v| if v.val() > 2 { Some(v.val() * 2) } else { None }))",
     "show(PIPE.findMap(v -> when(val(v) > 2, val(v) * 2)))"),
    ("max_by_key", "format!(\"{:?}\", PIPE.max_by_key(|v| v.val() % 3))", "show(PIPE.maxByKey(v -> val(v) % 3))"),
    ("min_by_key", "format!(\"{:?}\", PIPE.min_by_key(|v| v.val() % 3))", "show(PIPE.minByKey(v -> val(v) % 3))"),
    ("max_by", "format!(\"{:?}\", PIPE.max_by(|a, b| (a.val() / 2).cmp(&(b.val() / 2))))", "show(PIPE.maxBy((a, b) -> order(val(a) / 2, val(b) / 2)))"),
    ("min_by", "format!(\"{:?}\", PIPE.min_by(|a, b| (a.val() / 2).cmp(&(b.val() / 2))))", "show(PIPE.minBy((a, b) -> order(val(a) / 2, val(b) / 2)))"),
    ("for_each", "{ let mut out: Vec<i64> = Vec::new(); PIPE.for_each(|v| out.push(v.val())); format!(\"{:?}\", out) }",
     "forEach(PIPE)"),
    ("drain", "{ let mut it = PIPE; let mut out: Vec<String> = Vec::new(); while let Some(v) = it.next() { out.push(format!(\"{:?}\", v)); } "
              "out.join(\";\") }", "drain(PIPE)"),
    # What inspect saw while the chain was read to its end; 0 for a chain without inspect.
    ("seen", "{ SEEN.with(|seen| seen.set(0)); let _ = PIPE.count(); format!(\"{:?}\", SEEN.with(|seen| seen.get())) }", "seen(PIPE)"),
    ("eq", "format!(\"{:?} {:?} {:?}\", PIPE.eq(PIPE), PIPE.eq(PIPE.skip(1)), PIPE.ne(PIPE.take(2)))",
     "show(PIPE.eq(PIPE)) + \" \" + show(PIPE.eq(PIPE.skip(1L))) + \" \" + show(PIPE.ne(PIPE.take(2L)))"),
    ("cmp", "format!(\"{:?} {:?} {:?}\", PIPE.cmp(PIPE), PIPE.cmp(PIPE.skip(1)), PIPE.partial_cmp(PIPE.take(2)))",
     "show(PIPE.cmp(PIPE)) + \" \" + show(PIPE.cmp(PIPE.skip(1L))) + \" \" + show(PIPE.partialCmp(PIPE.take(2L)))"),
    ("lt", "format!(\"{:?} {:?} {:?} {:?}\", PIPE.lt(PIPE.skip(1)), PIPE.le(PIPE), PIPE.gt(PIPE.take(1)), PIPE.ge(PIPE.skip(2)))",
     "show(PIPE.lt(PIPE.skip(1L))) + \" \" + show(PIPE.le(PIPE)) + \" \" + show(PIPE.gt(PIPE.take(1L))) + \" \" + show(PIPE.ge(PIPE.skip(2L)))"),
    ("max", "format!(\"{:?} {:?} {:?}\", PIPE.max(), PIPE.min(), PIPE.is_sorted())",
     "show(PIPE.max()) + \" \" + show(PIPE.min()) + \" \" + show(PIPE.isSorted())"),
    ("by_ref", "{ let mut it = PIPE; let first: Vec<i64> = it.by_ref().take(2).map(|v| v.val()).collect(); "
               "format!(\"{:?} {:?}\", first, it.count()) }", "byRef(PIPE)"),
    ("is_sorted_by", "format!(\"{:?}\", PIPE.is_sorted_by(|a, b| a.val() <= b.val()))", "show(PIPE.isSortedBy((a, b) -> val(a) <= val(b)))"),
    ("is_sorted_by_key", "format!(\"{:?}\", PIPE.is_sorted_by_key(|v| v.val() % 4))", "show(PIPE.isSortedByKey(v -> val(v) % 4))"),
    # Stopped by an item and not, and what is left; then with a Result.
    ("try_fold", "{ let mut it = PIPE; let a = it.try_fold(0i64, |sum, v| if v.val() == 2 { None } else { Some(sum.wrapping_mul(3).wrapping_add(v.val())) }); "
                 "let b: Result<i64, i64> = it.try_fold(1i64, |sum, v| if v.val() > 7 { Err(v.val()) } else { Ok(sum.wrapping_mul(5).wrapping_add(v.val())) }); "
                 "format!(\"{:?} {:?} {:?}\", a, b, it.count()) }", "tryFold(PIPE)"),
    ("try_for_each", "{ let mut it = PIPE; let mut sum = 0i64; "
                     "let a = it.try_for_each(|v| { sum = sum.wrapping_mul(3).wrapping_add(v.val()); if v.val() == 2 { None } else { Some(()) } }); "
                     "let b: Result<(), i64> = it.try_for_each(|v| if v.val() > 7 { Err(v.val()) } else { Ok(()) }); "
                     "format!(\"{:?} {:?} {:?} {:?}\", a, b, sum, it.count()) }", "tryForEach(PIPE)"),
    # size_hint before any item, after one, and after two more.
    ("size_hint", "{ let mut it = PIPE; let a = it.size_hint(); it.next(); let b = it.size_hint(); let _ = it.nth(1); "
                  "format!(\"{:?} {:?} {:?}\", a, b, it.size_hint()) }", "hints(PIPE)"),
]
# Ends that need something of the chain: (name, Rust, Java, "ends" or the last step's name).
SPECIAL_ENDS = [
    ("rfind", "format!(\"{:?}\", PIPE.rfind(|v| v.val() < 3))", "show(PIPE.rfind(v -> val(v) < 3))", "ends"),
    ("rfold", "format!(\"{:?}\", PIPE.rfold(0i64, |sum, v| sum.wrapping_mul(3).wrapping_add(v.val())))",
     "show(PIPE.rfold(0L, (sum, v) -> sum * 3 + val(v)))", "ends"),
    ("peek", "{ let mut it = PIPE; let first = format!(\"{:?}\", it.peek()); let again = format!(\"{:?}\", it.peek()); "
             "format!(\"{} {} {:?} {:?} {:?} {:?}\", first, again, it.next_if(|v| v.val() > 2), it.next_if(|v| v.val() > 2), it.next(), it.count()) }",
     "peeked(PIPE)", "peekable"),
    ("next_if_eq", "{ let mut it = PIPE; let first = it.clone().next(); let other = it.clone().nth(1); let mut out = String::new(); "
                   "if let Some(v) = other { out += &format!(\"{:?} \", it.next_if_eq(&v)); } "
                   "if let Some(v) = first { out += &format!(\"{:?} \", it.next_if_eq(&v)); out += &format!(\"{:?} \", it.next_if_eq(&v)); } "
                   "format!(\"{}{:?}\", out, it.count()) }", "nextIfEq(PIPE, PIPE, PIPE)", "peekable"),
    ("next_if_map", "{ let mut it = PIPE; let mut out = String::new(); for _ in 0..3 { "
                    "out += &format!(\"{:?} \", it.next_if_map(|v| if v.val() % 2 != 0 { Ok(v.val() * 2) } else { Err(v) })); } "
                    "format!(\"{}{:?} {:?}\", out, it.next(), it.count()) }", "nextIfMap(PIPE)", "peekable"),
    # The place gets the second item, so that what is written shows in the item that stays.
    ("peek_mut", "{ let mut it = PIPE; let other = it.clone().nth(1); let mut out = String::new(); "
                 "if let (Some(place), Some(v)) = (it.peek_mut(), other.clone()) { out += &format!(\"{:?} \", place); *place = v; } "
                 "out += &format!(\"{:?} \", it.peek()); out += &format!(\"{:?} \", it.next()); out += &format!(\"{:?} \", it.peek_mut()); "
                 "out += &format!(\"{:?} \", it.next_if_map_mut(|p| { let old = p.val(); if let Some(v) = other.clone() { *p = v; } if old % 2 != 0 { Some(old) } else { None } })); "
                 "format!(\"{}{:?} {:?}\", out, it.next(), it.count()) }", "peekMut(PIPE, PIPE)", "peekable"),
    ("try_rfold", "{ let mut it = PIPE; let a = it.try_rfold(0i64, |sum, v| if v.val() == 2 { None } else { Some(sum.wrapping_mul(3).wrapping_add(v.val())) }); "
                  "let b: Result<i64, i64> = it.try_rfold(1i64, |sum, v| if v.val() > 7 { Err(v.val()) } else { Ok(sum.wrapping_mul(5).wrapping_add(v.val())) }); "
                  "format!(\"{:?} {:?} {:?}\", a, b, it.count()) }", "tryRfold(PIPE)", "ends"),
    ("rposition", "{ let mut it = PIPE; let a = it.rposition(|v| v.val() < 3); let b = it.rposition(|v| v.val() > 100); format!(\"{:?} {:?} {:?}\", a, b, it.count()) }",
     "rposition(PIPE)", "ends"),
]


def ends_of(pipeline):
    """The endings a chain is tested with."""
    return [end[:3] for end in ENDS] + [end[:3] for end in SPECIAL_ENDS if end[3] in pipeline[3]]


def pipelines():
    """(name, Rust text, Java text): every step alone and every ordered pair of two kinds of step."""
    by_name = {step[0]: step for step in STEPS}
    chains = [[step] for step in STEPS] + [[by_name[first], by_name[second]] for first in KINDS for second in KINDS]
    slice = ("", "data.iter()", "source(data)", "element", True)
    # The slice with every chain; each other source alone and with one step of each kind.
    started = [(slice, chain) for chain in chains] + [(start, []) for start in STARTS] \
        + [(start, [by_name[kind]]) for start in STARTS for kind in KINDS]
    result = []
    for (prefix, rust, java, item, ends), chain in started:
        # A double-ended source stays so only until a step other than rev.
        for name, rust_call, java_call, needs, after in chain:
            if needs == "element" and item != "element" or needs == "ends" and not ends:
                break
            rust, java = rust + rust_call, java_call.replace("@", java) if "@" in java_call else java + java_call
            item = after or item
            ends = ends and name == "rev"
        else:
            name = "_".join([prefix] * bool(prefix) + [step[0] for step in chain])
            result.append((name, rust, java, (["ends"] if ends else []) + [chain[-1][0] if chain else prefix]))
    return result


def rust_programs(parts=8):
    """The Rust program in independent parts, which rustc compiles at once: rustc checks one crate
    on one thread, and this program is the largest. Each part runs every source through its own
    pipelines, so the joined output is the same for any number of parts."""
    count = len(pipelines())
    return [rust_program(range(start, count, parts)) for start in range(parts)]


def rust_program(positions=None):
    positions = list(range(len(pipelines()))) if positions is None else list(positions)
    code = f"""#![allow(unused_parens, unused_mut, unused_variables, clippy::all)]
use std::panic::{{catch_unwind, AssertUnwindSafe}};

static OTHER: [i32; {len(OTHER)}] = {OTHER};
thread_local! {{ static SEEN: std::cell::Cell<i64> = const {{ std::cell::Cell::new(0) }}; }}

/// One number for an item of any pipeline, so that one closure text fits them all.
trait Val {{ fn val(&self) -> i64; }}
impl Val for i32 {{ fn val(&self) -> i64 {{ *self as i64 }} }}
impl Val for i64 {{ fn val(&self) -> i64 {{ *self }} }}
impl Val for usize {{ fn val(&self) -> i64 {{ *self as i64 }} }}
impl<T: Val> Val for &T {{ fn val(&self) -> i64 {{ (**self).val() }} }}
impl<A: Val, B: Val> Val for (A, B) {{ fn val(&self) -> i64 {{ self.0.val().wrapping_mul(31).wrapping_add(self.1.val()) }} }}

fn main() {{
    std::panic::set_hook(Box::new(|_| {{}}));
    let sources: [&[i32]; {len(SOURCES)}] = [{', '.join('&' + str(source) for source in SOURCES)}];
{''.join(f'    for (index, data) in sources.iter().enumerate() {{{{ pipeline_{position}(index, data); }}}}{chr(10)}' for position in positions)}}}
"""
    for position, pipeline in enumerate(pipelines()):
        if position not in positions:
            continue
        name, rust = pipeline[0], pipeline[1]
        code += f"\n#[inline(never)]\nfn pipeline_{position}(index: usize, data: &[i32]) {{\n"
        for end, expression, _ in ends_of(pipeline):
            code += (f"    let out = catch_unwind(AssertUnwindSafe(|| {expression.replace('PIPE', rust)}))"
                     f".unwrap_or_else(|_| String::from(\"panic\"));\n"
                     f"    println!(\"{name}|{end}\\t{{}}\\t{{}}\", index, out);\n")
        code += "}\n"
    return code


PART = 100     # chains in one nested class of the test


def test_class():
    found = pipelines()
    dispatch = "".join(f'            case "{pipeline[0]}" -> Part{position // PART}.pipeline{position}(end, data);\n' for position, pipeline in enumerate(found))
    methods = ""
    cases = sum(len(ends_of(pipeline)) for pipeline in found) * len(SOURCES)
    for position, pipeline in enumerate(found):
        if position % PART == 0:        # a class holds at most 65535 constants
            methods += ("    }\n" if position else "") + f"\n    private static final class Part{position // PART} {{"
        java = pipeline[2]
        arms = "".join(f'            case "{end}" -> {expression.replace("PIPE", java)};\n' for end, _, expression in ends_of(pipeline))
        methods += f"""
    private static String pipeline{position}(String end, int[] data) {{
        return switch (end) {{
{arms}            default -> throw new AssertionError("no generated end " + end);
        }};
    }}
"""
    methods += "    }\n"
    sources = ", ".join("{" + ", ".join(map(str, source)) + "}" for source in SOURCES)
    return f"""{families.HEADER}package dev.rjc.rust;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.rjc.runtime.Option;
import dev.rjc.runtime.Place;
import dev.rjc.runtime.Result;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;

/**
 * Runs chains of iterator functions on the slice iterator and compares every result with the same
 * chain in Rust: each adapter alone and each ordered pair of two kinds, ended by every consuming
 * function and by calling next() until None. A chain that panics in Rust must throw Panic here.
 * The expected values in rust-iter.tsv were printed by a program compiled with rustc.
 */
class RustIterTest {{
    static final int PIPELINES = {len(found)};
    private static final int[][] SOURCES = {{{sources}}};
    private static final int[] OTHER = {{{', '.join(map(str, OTHER))}}};

    @Test void everyIteratorChainAgreesWithRust() throws Exception {{
        var seen = new TreeSet<String>();
        int cases = 0;
        try (var reader = new BufferedReader(new InputStreamReader(
                RustIterTest.class.getResourceAsStream("rust-iter.tsv"), StandardCharsets.UTF_8))) {{
            for (String line = reader.readLine(); line != null; line = reader.readLine()) {{
                String[] fields = line.split("\\t", -1);
                String pipeline = fields[0].substring(0, fields[0].indexOf('|'));
                String end = fields[0].substring(fields[0].indexOf('|') + 1);
                int[] data = SOURCES[Integer.parseInt(fields[1])];
                String actual;
                try {{
                    actual = run(pipeline, end, data);
                }} catch (Panic panic) {{
                    actual = "panic";
                }}
                assertEquals(fields[2], actual, line);
                seen.add(pipeline);
                cases++;
            }}
        }}
        assertEquals(PIPELINES, seen.size(), "every generated chain needs cases");
        assertEquals({cases}, cases);
    }}

    private static String run(String pipeline, String end, int[] data) {{
        return switch (pipeline) {{
{dispatch}            default -> throw new AssertionError("no generated chain " + pipeline);
        }};
    }}

    /** What the function given to inspect saw, as the Rust program's SEEN. */
    private static long seen;

    private static <T, S extends Iterator<T, S>> String seen(Iterator<T, S> iterator) {{
        seen = 0;
        iterator.count();
        return String.valueOf(seen);
    }}

    private static Option<Long> when(boolean condition, long value) {{
        return condition ? Option.some(value) : Option.none();
    }}

    private static Ordering order(long left, long right) {{
        return left < right ? Ordering.Less : left > right ? Ordering.Greater : Ordering.Equal;
    }}

    private static <T, I extends Iterator<T, I>> String peeked(Peekable<T, I> iterator) {{
        String first = show(iterator.peek());
        String again = show(iterator.peek());
        return first + " " + again + " " + show(iterator.nextIf(v -> val(v) > 2)) + " " + show(iterator.nextIf(v -> val(v) > 2))
                + " " + show(iterator.next()) + " " + show(iterator.count());
    }}

    private static Option<Long> foldOption(Long sum, Object item) {{
        return when(val(item) != 2, sum * 3 + val(item));
    }}

    private static Result<Long, Long> foldResult(Long sum, Object item) {{
        return val(item) > 7 ? Result.err(val(item)) : Result.ok(sum * 5 + val(item));
    }}

    private static <T, I extends Iterator<T, I>> String tryFold(Iterator<T, I> iterator) {{
        Option<Long> a = iterator.tryFold(Option.some(0L), (sum, v) -> foldOption(sum, v));
        Result<Long, Long> b = iterator.tryFold(Result.ok(1L), (sum, v) -> foldResult(sum, v));
        return show(a) + " " + show(b) + " " + iterator.count();
    }}

    private static <T, I extends DoubleEndedIterator<T, I>> String tryRfold(DoubleEndedIterator<T, I> iterator) {{
        Option<Long> a = iterator.tryRfold(Option.some(0L), (sum, v) -> foldOption(sum, v));
        Result<Long, Long> b = iterator.tryRfold(Result.ok(1L), (sum, v) -> foldResult(sum, v));
        return show(a) + " " + show(b) + " " + iterator.count();
    }}

    private static <T, I extends Iterator<T, I>> String tryForEach(Iterator<T, I> iterator) {{
        long[] sum = {{0}};
        Option<Tuple0> a = iterator.tryForEach(Option.some(Tuple0.UNIT), v -> {{
            sum[0] = sum[0] * 3 + val(v);
            return val(v) == 2 ? Option.none() : Option.some(Tuple0.UNIT);
        }});
        Result<Tuple0, Long> b = iterator.tryForEach(Result.ok(Tuple0.UNIT), v -> val(v) > 7 ? Result.err(val(v)) : Result.ok(Tuple0.UNIT));
        return show(a) + " " + show(b) + " " + sum[0] + " " + iterator.count();
    }}

    private static <T, I extends DoubleEndedIterator<T, I>> String rposition(DoubleEndedIterator<T, I> iterator) {{
        return show(iterator.rposition(v -> val(v) < 3)) + " " + show(iterator.rposition(v -> val(v) > 100)) + " " + iterator.count();
    }}

    private static <T, I extends Iterator<T, I>> String nextIfEq(Peekable<T, I> iterator, Peekable<T, I> again, Peekable<T, I> other) {{
        Option<T> first = again.next();
        Option<T> second = other.nth(1L);
        String out = "";
        if (second.isSome()) out += show(iterator.nextIfEq(second.unwrap())) + " ";
        if (first.isSome()) out += show(iterator.nextIfEq(first.unwrap())) + " " + show(iterator.nextIfEq(first.unwrap())) + " ";
        return out + iterator.count();
    }}

    private static <T, I extends Iterator<T, I>> String nextIfMap(Peekable<T, I> iterator) {{
        String out = "";
        for (int turn = 0; turn < 3; turn++) {{
            Option<Long> mapped = iterator.nextIfMap(v -> val(v) % 2 != 0 ? Result.ok(val(v) * 2) : Result.err(v));
            out += show(mapped) + " ";
        }}
        return out + show(iterator.next()) + " " + iterator.count();
    }}

    private static <T, I extends Iterator<T, I>> String peekMut(Peekable<T, I> iterator, Peekable<T, I> again) {{
        Option<T> other = again.nth(1L);
        String out = "";
        Option<Place<T>> place = iterator.peekMut();
        if (place.isSome() && other.isSome()) {{
            out += show(place.unwrap().get()) + " ";
            place.unwrap().set(other.unwrap());
        }}
        out += show(iterator.peek()) + " " + show(iterator.next()) + " ";
        out += show(iterator.peekMut().map(next -> next.get())) + " ";
        Option<Long> mapped = iterator.nextIfMapMut(p -> {{
            long old = val(p.get());
            if (other.isSome()) p.set(other.unwrap());
            return when(old % 2 != 0, old);
        }});
        return out + show(mapped) + " " + show(iterator.next()) + " " + iterator.count();
    }}

    private static IterI32 source(int[] data) {{
        return new IterI32(data, 0, data.length);
    }}

    private static IterI32 other() {{
        return new IterI32(OTHER, 0, OTHER.length);
    }}

    /** One number for an item of any chain, as the trait Val of the Rust program gives it. */
    private static long val(Object item) {{
        if (item instanceof Tuple2<?, ?> pair) return val(pair._0()) * 31 + val(pair._1());
        if (item instanceof Number number) return number.longValue();
        throw new AssertionError("no value for " + item);
    }}

    /** A value as Rust's Debug prints it. */
    private static String show(Object value) {{
        if (value instanceof Option.Some<?> some) return "Some(" + show(some.value()) + ")";
        if (value instanceof Option.None<?> none) return "None";
        if (value instanceof Result.Ok<?, ?> ok) return "Ok(" + show(ok.value()) + ")";
        if (value instanceof Result.Err<?, ?> err) return "Err(" + show(err.error()) + ")";
        if (value instanceof Tuple2<?, ?> pair) return "(" + show(pair._0()) + ", " + show(pair._1()) + ")";
        return String.valueOf(value);
    }}

    private static <T, S extends Iterator<T, S>> String drain(Iterator<T, S> iterator) {{
        var out = new ArrayList<String>();
        for (Option<T> item = iterator.next(); item.isSome(); item = iterator.next()) out.add(show(item.unwrap()));
        return String.join(";", out);
    }}

    private static <T, S extends Iterator<T, S>> String forEach(Iterator<T, S> iterator) {{
        var out = new ArrayList<Long>();
        iterator.forEach(item -> out.add(val(item)));
        return out.toString();
    }}

    /** Two items through by_ref, then what is left: Rust's it.by_ref().take(2) then it.count(). */
    private static <T, S extends Iterator<T, S>> String byRef(Iterator<T, S> iterator) {{
        var first = new ArrayList<Long>();
        iterator.byRef().take(2L).forEach(item -> first.add(val(item)));
        return first + " " + iterator.count();
    }}

    /** size_hint before any item, after next(), and after nth(1). */
    private static <T, S extends Iterator<T, S>> String hints(Iterator<T, S> iterator) {{
        String before = SizeHint.debug(iterator.sizeHint());
        iterator.next();
        String after = SizeHint.debug(iterator.sizeHint());
        iterator.nth(1L);
        return before + " " + after + " " + SizeHint.debug(iterator.sizeHint());
    }}

    /** 2, 4, 6, ...: the closure of the Rust program's repeat_with. */
    private static java.util.function.Supplier<Integer> counter() {{
        int[] n = {{0}};
        return () -> n[0] += 2;
    }}

    /** Each element times two, then None forever: the closure of the Rust program's from_fn. */
    private static java.util.function.Supplier<Option<Integer>> doubled(int[] data) {{
        int[] i = {{0}};
        return () -> i[0]++ < data.length ? Option.some(data[i[0] - 1] * 2) : Option.none();
    }}

    private static Option<Integer> first(int[] data) {{
        return data.length == 0 ? Option.none() : Option.some(data[0]);
    }}
{methods}}}
"""


# ---- native form -----------------------------------------------------------------------------
#
# In native code an iterator is the Rust iterator. A function written once in the Java interface
# is one Rust function generic over the iterator type, and rustc makes the instance for each chain.
# A Rust function that takes `self` moves the Java local: rustc rejects a later use of it.

# What a Java value of an iterator's item is: a reference is read, an unsigned integer is carried
# by the signed Java type of its width, usize and isize by long.
SIGNED = (("u8", "i8"), ("u32", "i32"), ("u64", "i64"), ("isize", "i64"), ("usize", "i64"))     # carried by another type of the same bits
# max and min over references to numbers, for the numbers that Rust orders.
BY_VALUE = "".join(f" #[inline] fn {name}_read<'a, I: Iterator<Item = &'a Self>>(items: I) -> Option<Self::Read<'a>> {{ items.copied().{function}().map(RjcItem::java) }}"
                   for name, function in (("greatest", "max"), ("least", "min")))
ITEM_TRAIT = """/// The Java value of an item a Rust iterator yields.
#[allow(dead_code)]
trait RjcItem {
    type Java;
    fn java(self) -> Self::Java;
    /// The greatest and the least item as Rust orders them. Numbers behind references are compared as values: LLVM has no
    /// vector code for a loop that keeps a reference to the best one so far (D-2026-12-24-01).
    #[inline]
    fn greatest<I: Iterator<Item = Self>>(items: I, java: fn(Self) -> Self::Java) -> Option<Self::Java> where Self: Ord + Sized { items.max().map(java) }
    #[inline]
    fn least<I: Iterator<Item = Self>>(items: I, java: fn(Self) -> Self::Java) -> Option<Self::Java> where Self: Ord + Sized { items.min().map(java) }
}
""" + "".join(f"impl RjcItem for {rust} {{ type Java = {java}; #[inline] fn java(self) -> {java} {{ self{'' if rust == java else f' as {java}'} }} }}\n"
              for rust, java in (("i8", "i8"), ("u8", "i8"), ("i16", "i16"), ("u16", "u16"), ("i32", "i32"), ("u32", "i32"),
                                 ("i64", "i64"), ("u64", "i64"), ("isize", "i64"), ("usize", "i64"), ("f32", "f32"),
                                 ("f64", "f64"), ("bool", "bool"), ("char", "i32"))) + """/// What native code gets of an item behind a reference: a copy of a value that Rust copies, a collection as the reference itself.
#[allow(dead_code)]
trait RjcRead {
    type Read<'a> where Self: 'a;
    fn read<'a>(&'a self) -> Self::Read<'a>;
    #[inline]
    fn greatest_read<'a, I: Iterator<Item = &'a Self>>(items: I) -> Option<Self::Read<'a>> where Self: 'a, &'a Self: Ord { items.max().map(Self::read) }
    #[inline]
    fn least_read<'a, I: Iterator<Item = &'a Self>>(items: I) -> Option<Self::Read<'a>> where Self: 'a, &'a Self: Ord { items.min().map(Self::read) }
}
impl<'a, T: RjcRead> RjcItem for &'a T {
    type Java = T::Read<'a>;
    #[inline]
    fn java(self) -> T::Read<'a> { self.read() }
    #[inline]
    fn greatest<I: Iterator<Item = Self>>(items: I, _: fn(Self) -> Self::Java) -> Option<Self::Java> where Self: Ord { T::greatest_read(items) }
    #[inline]
    fn least<I: Iterator<Item = Self>>(items: I, _: fn(Self) -> Self::Java) -> Option<Self::Java> where Self: Ord { T::least_read(items) }
}
impl<'b, T: RjcRead> RjcRead for &'b T { type Read<'a> = T::Read<'b> where Self: 'a; #[inline] fn read<'a>(&'a self) -> T::Read<'b> { T::read(*self) } }
impl<A: RjcRead, B: RjcRead> RjcRead for (A, B) { type Read<'a> = (A::Read<'a>, B::Read<'a>) where Self: 'a; #[inline] fn read<'a>(&'a self) -> Self::Read<'a> { (self.0.read(), self.1.read()) } }
impl<T: RjcRead> RjcRead for Option<T> { type Read<'a> = Option<T::Read<'a>> where Self: 'a; #[inline] fn read<'a>(&'a self) -> Self::Read<'a> { self.as_ref().map(T::read) } }
impl<T: RjcSame> RjcItem for Option<T> { type Java = Self; #[inline] fn java(self) -> Self { self } }
""" + "".join(f"impl RjcRead for {rust} {{ type Read<'a> = {java}; #[inline] fn read<'a>(&'a self) -> {java} {{ RjcItem::java(*self) }}{'' if rust in ('f32', 'f64') else BY_VALUE} }}\n"
              for rust, java in (*((name, name) for name in ("i8", "i16", "u16", "i32", "i64", "f32", "f64", "bool")), *SIGNED, ("char", "i32"))) + "".join(
    f"impl{generics} RjcRead for {rust} {{ type Read<'a> = Self where Self: 'a; #[inline] fn read<'a>(&'a self) -> Self {{ *self }} }}\n"
    for generics, rust in (("<'b>", "&'b str"), ("<'b, T>", "&'b [T]"), ("<'b>", "&'b std::ffi::OsStr"), ("<'b>", "&'b std::path::Path"), ("<'b>", "std::path::Component<'b>"), ("", "core::net::SocketAddr"))) + "".join(
    f"impl{generics} RjcRead for {rust} {{ type Read<'a> = &'a Self where Self: 'a; #[inline] fn read<'a>(&'a self) -> &'a Self {{ self }} }}\n"
    for generics, rust in (("", "String"), ("", "std::path::PathBuf"), ("", "std::ffi::OsString"), ("<T>", "Vec<T>"), ("<T>", "std::collections::VecDeque<T>"),
                           ("<T>", "std::collections::LinkedList<T>"), ("<T>", "std::collections::BTreeSet<T>"), ("<T>", "std::collections::HashSet<T>"),
                           ("<K, V>", "std::collections::BTreeMap<K, V>"), ("<K, V>", "std::collections::HashMap<K, V>"))) + """\
impl<'a> RjcItem for &'a str { type Java = &'a str; #[inline] fn java(self) -> &'a str { self } }
impl RjcItem for String { type Java = String; #[inline] fn java(self) -> String { self } }
impl<'a, T> RjcItem for &'a [T] { type Java = &'a [T]; #[inline] fn java(self) -> &'a [T] { self } }
impl<'a, T, const N: usize> RjcItem for &'a [T; N] { type Java = &'a [T]; #[inline] fn java(self) -> &'a [T] { self } }
impl<'a, T> RjcItem for &'a mut [T] { type Java = &'a mut [T]; #[inline] fn java(self) -> &'a mut [T] { self } }
/// A type native code holds as Java's value of it, so that a &mut of it is a Place as it is.
#[allow(dead_code)]
trait RjcSame {}
impl RjcSame for i8 {} impl RjcSame for i16 {} impl RjcSame for u16 {} impl RjcSame for i32 {} impl RjcSame for i64 {}
impl RjcSame for f32 {} impl RjcSame for f64 {} impl RjcSame for bool {} impl RjcSame for core::cmp::Ordering {}
impl<T: RjcSame> RjcSame for Option<T> {}
impl<T: RjcSame, E: RjcSame> RjcSame for Result<T, E> {}
impl<A: RjcSame, B: RjcSame> RjcSame for (A, B) {}
impl RjcSame for String {} impl<T> RjcSame for Vec<T> {} impl<T> RjcSame for std::collections::VecDeque<T> {}
impl<T> RjcSame for std::collections::LinkedList<T> {} impl<T> RjcSame for std::collections::BinaryHeap<T> {}
impl<T> RjcSame for std::collections::BTreeSet<T> {} impl<T> RjcSame for std::collections::HashSet<T> {}
impl<K, V> RjcSame for std::collections::BTreeMap<K, V> {} impl<K, V> RjcSame for std::collections::HashMap<K, V> {}
impl<T> RjcItem for Vec<T> { type Java = Vec<T>; #[inline] fn java(self) -> Vec<T> { self } }
impl<T> RjcItem for std::collections::VecDeque<T> { type Java = Self; #[inline] fn java(self) -> Self { self } }
impl<T> RjcItem for std::collections::LinkedList<T> { type Java = Self; #[inline] fn java(self) -> Self { self } }
impl<T> RjcItem for std::collections::BTreeSet<T> { type Java = Self; #[inline] fn java(self) -> Self { self } }
impl<T> RjcItem for std::collections::HashSet<T> { type Java = Self; #[inline] fn java(self) -> Self { self } }
impl<K, V> RjcItem for std::collections::BTreeMap<K, V> { type Java = Self; #[inline] fn java(self) -> Self { self } }
impl<K, V> RjcItem for std::collections::HashMap<K, V> { type Java = Self; #[inline] fn java(self) -> Self { self } }
impl<'a, T: RjcSame> RjcItem for &'a mut T { type Java = &'a mut T; #[inline] fn java(self) -> &'a mut T { self } }
""" + "".join(f"""// SAFETY: {rust} and {java} have one size and alignment (asserted) and every bit pattern is a value of both;
// the reference is given up for the new one, which has its lifetime.
const _: () = assert!(size_of::<{rust}>() == size_of::<{java}>() && align_of::<{rust}>() == align_of::<{java}>());
impl<'a> RjcItem for &'a mut {rust} {{ type Java = &'a mut {java}; #[inline] fn java(self) -> &'a mut {java} {{ unsafe {{ &mut *(self as *mut {rust} as *mut {java}) }} }} }}
""" for rust, java in SIGNED) + """impl<A: RjcItem, B: RjcItem> RjcItem for (A, B) { type Java = (A::Java, B::Java); #[inline] fn java(self) -> Self::Java { (RjcItem::java(self.0), RjcItem::java(self.1)) } }
"""
# What Peekable needs of an item beside its Java value. The first is part of the item trait's row, as it calls nothing of it.
BACK_TRAIT = """/// A type whose Java value gives the type back: the item a function returns to the iterator.
#[allow(dead_code)]
trait RjcBack: RjcItem { fn rust(value: Self::Java) -> Self; }
impl<T: RjcSame + RjcItem<Java = T>> RjcBack for T { #[inline] fn rust(value: T) -> T { value } }
""" + "".join(f"impl RjcBack for {rust} {{ #[inline] fn rust(value: {java}) -> {rust} {{ value as {rust} }} }}\n" for rust, java in SIGNED) + """\
impl RjcBack for char { #[inline] fn rust(value: i32) -> char { char::from_u32(value as u32).expect("the int is not a Unicode scalar value") } }

impl<'a> RjcBack for &'a str { #[inline] fn rust(value: &'a str) -> &'a str { value } }
"""
SLOT_TRAIT = """/// A type whose memory is that of its Java value, so that a &mut of it is a Place.
trait RjcSlot { type Java; fn slot(&mut self) -> &mut Self::Java; }
impl<T: RjcSame> RjcSlot for T { type Java = T; #[inline] fn slot(&mut self) -> &mut T { self } }
""" + "".join(f"impl RjcSlot for {rust} {{ type Java = {java}; #[inline] fn slot(&mut self) -> &mut {java} {{ RjcItem::java(self) }} }}\n" for rust, java in SIGNED)
# What try_fold and its relatives ask of Option, Result and ControlFlow: core::ops::Try is unstable, so the
# function's answer is turned into a Result whose error is the answer itself.
TRY_TRAIT = """/// What the unstable core::ops::Try says of Option, Result and ControlFlow.
trait RjcAnswer: Sized { type Output; fn answer(self) -> Result<Self::Output, Self>; fn output(value: Self::Output) -> Self; }
impl<B> RjcAnswer for Option<B> { type Output = B; #[inline] fn answer(self) -> Result<B, Self> { self.ok_or(None) } #[inline] fn output(value: B) -> Self { Some(value) } }
impl<B, E> RjcAnswer for Result<B, E> { type Output = B; #[inline] fn answer(self) -> Result<B, Self> { self.map_err(Err) } #[inline] fn output(value: B) -> Self { Ok(value) } }
impl<B, C> RjcAnswer for core::ops::ControlFlow<B, C> { type Output = C; #[inline] fn answer(self) -> Result<C, Self> { match self { Self::Continue(value) => Ok(value), stopped => Err(stopped) } } #[inline] fn output(value: C) -> Self { Self::Continue(value) } }
"""
ITEMS_OF = "Iterator<Item: RjcItem>"
SOME = "Option<<I::Item as RjcItem>::Java>"
CARRY = ".map(|item| RjcItem::java(item))"
# Java class -> (Rust type, the value a local starts with); {n} is the n-th Java type argument.
NATIVE_TYPES = {
    "Skip": ("core::iter::Skip<{1}>", "Iterator::skip({1}, 0)"),
    "Cycle": ("core::iter::Cycle<{1}>", "Iterator::cycle({1})"),
    "Take": ("core::iter::Take<{1}>", "Iterator::take({1}, 0)"),
    "StepBy": ("core::iter::StepBy<{1}>", "Iterator::step_by({1}, 1)"),
    "Chain": ("core::iter::Chain<{1}, {2}>", "Iterator::chain({1}, {2})"),
    "Enumerate": ("core::iter::Enumerate<{1}>", "Iterator::enumerate({1})"),
    "Zip": ("core::iter::Zip<{2}, {3}>", "Iterator::zip({2}, {3})"),
    "Rev": ("core::iter::Rev<{1}>", "Iterator::rev({1})"),
    "Flatten": ("core::iter::Flatten<{3}>", "Iterator::flatten({3})"),
    "Copied": ("core::iter::Copied<{1}>", "Iterator::copied({1})"),
    # The sources of core::iter (core/src/iter/sources), generic in their item only.
    "Empty": ("core::iter::Empty<{0}>", "core::iter::empty()"),
    "Once": ("core::iter::Once<{0}>", "core::iter::once({0})"),
    "Repeat": ("core::iter::Repeat<{0}>", "core::iter::repeat({0})"),
    "RepeatN": ("core::iter::RepeatN<{0}>", "core::iter::repeat_n({0}, 0)"),
}
# core::iter functions without a native form, and why (definitions/native-exclusions.tsv).
NOT_NATIVE = {}
# The free functions core::iter::{chain, zip} (core/src/iter/adapters): Java class -> row as NATIVE_SOURCES.
NATIVE_FREE = {
    "Chain": ("chain", 2, ["A: IntoIterator", "B: IntoIterator<Item = A::Item>"], ["a0: A", "a1: B"],
              "core::iter::Chain<A::IntoIter, B::IntoIter>", "core::iter::chain(a0, a1)"),
    "Zip": ("zip", 2, ["A: IntoIterator", "B: IntoIterator"], ["a0: A", "a1: B"],
            "core::iter::Zip<A::IntoIter, B::IntoIter>", "core::iter::zip(a0, a1)"),
}
# The functions that make a source: Java class -> (Java name, Java parameters, generics, Rust parameters, result, body).
NATIVE_SOURCES = {
    "Empty": ("empty", 0, ["T"], [], "core::iter::Empty<T>", "core::iter::empty()"),
    "Once": ("once", 1, ["T"], ["a0: T"], "core::iter::Once<T>", "core::iter::once(a0)"),
    "Repeat": ("repeat", 1, ["T: Clone"], ["a0: T"], "core::iter::Repeat<T>", "core::iter::repeat(a0)"),
    # A source that holds a function; the items are the Java values the function gives.
    "FromFn": ("fromFn", 1, ["T", "F: FnMut() -> Option<T>"], ["a0: F"], "core::iter::FromFn<F>", "core::iter::from_fn(a0)"),
    "OnceWith": ("onceWith", 1, ["T", "F: FnOnce() -> T"], ["a0: F"], "core::iter::OnceWith<F>", "core::iter::once_with(a0)"),
    "RepeatWith": ("repeatWith", 1, ["T", "F: FnMut() -> T"], ["a0: F"], "core::iter::RepeatWith<F>", "core::iter::repeat_with(a0)"),
    "Successors": ("successors", 2, ["T: Copy", "F: FnMut(T) -> Option<T>"], ["a0: Option<T>", "mut a1: F"],
                   "core::iter::Successors<T, impl FnMut(&T) -> Option<T>>", "core::iter::successors(a0, move |item: &T| a1(*item))"),
    "RepeatN": ("repeatN", 2, ["T: Clone"], ["a0: T", "a1: i64"], "core::iter::RepeatN<T>", "core::iter::repeat_n(a0, a1 as usize)"),
}
# Function of the Java interface -> (Java parameter count, moves, generics, Rust parameters, result, body).
NATIVE_ITERATOR = {
    "next": (0, False, [f"I: {ITEMS_OF}"], ["a0: &mut I"], SOME, f"a0.next(){CARRY}"),
    "nth": (1, False, [f"I: {ITEMS_OF}"], ["a0: &mut I", "a1: i64"], SOME, f"a0.nth(a1 as usize){CARRY}"),
    "count": (0, True, ["I: Iterator"], ["a0: I"], "i64", "a0.count() as i64"),
    "last": (0, True, [f"I: {ITEMS_OF}"], ["a0: I"], SOME, f"a0.last(){CARRY}"),
    "skip": (1, True, ["I: Iterator"], ["a0: I", "a1: i64"], "core::iter::Skip<I>", "a0.skip(a1 as usize)"),
    "take": (1, True, ["I: Iterator"], ["a0: I", "a1: i64"], "core::iter::Take<I>", "a0.take(a1 as usize)"),
    "stepBy": (1, True, ["I: Iterator"], ["a0: I", "a1: i64"], "core::iter::StepBy<I>", "a0.step_by(a1 as usize)"),
    "enumerate": (0, True, ["I: Iterator"], ["a0: I"], "core::iter::Enumerate<I>", "a0.enumerate()"),
    "chain": (1, True, ["I: Iterator", "U: IntoIterator<Item = I::Item>"], ["a0: I", "a1: U"],
              "core::iter::Chain<I, U::IntoIter>", "a0.chain(a1)"),
    "zip": (1, True, ["I: Iterator", "U: IntoIterator"], ["a0: I", "a1: U"], "core::iter::Zip<I, U::IntoIter>", "a0.zip(a1)"),
    "intoIter": (0, True, ["I: Iterator"], ["a0: I"], "I", "a0"),
    "copied": (0, True, ["'a", "T: Copy + 'a", "I: Iterator<Item = &'a T>"], ["a0: I"], "core::iter::Copied<I>", "a0.copied()"),
}
# Functions that take a closure. The Java lambda is a Rust closure over the Java value of an item,
# so the wrapper gives it RjcItem::java(item). Where Rust's closure gets `&Item`, the item is copied.
JAVA_ITEM = "<I::Item as RjcItem>::Java"
COPIED = "Iterator<Item: RjcItem + Copy>"
PREDICATE = f"F: FnMut({JAVA_ITEM}) -> bool"
NATIVE_ITERATOR.update({
    "all": (1, False, [f"I: {ITEMS_OF}", PREDICATE], ["a0: &mut I", "mut a1: F"], "bool", "a0.all(|item| a1(RjcItem::java(item)))"),
    "any": (1, False, [f"I: {ITEMS_OF}", PREDICATE], ["a0: &mut I", "mut a1: F"], "bool", "a0.any(|item| a1(RjcItem::java(item)))"),
    "position": (1, False, [f"I: {ITEMS_OF}", PREDICATE], ["a0: &mut I", "mut a1: F"], "Option<i64>",
                 "a0.position(|item| a1(RjcItem::java(item))).map(|index| index as i64)"),
    "find": (1, False, [f"I: {COPIED}", PREDICATE], ["a0: &mut I", "mut a1: F"], SOME,
             f"a0.find(|item| a1(RjcItem::java(*item))){CARRY}"),
    "fold": (2, True, [f"I: {ITEMS_OF}", "B", f"F: FnMut(B, {JAVA_ITEM}) -> B"], ["a0: I", "a1: B", "mut a2: F"], "B",
             "a0.fold(a1, |accumulated, item| a2(accumulated, RjcItem::java(item)))"),
    # Rust's closure yields an Item (&i32), which a Java value cannot become: the items are carried first.
    "reduce": (1, True, [f"I: {ITEMS_OF}", f"F: FnMut({JAVA_ITEM}, {JAVA_ITEM}) -> {JAVA_ITEM}"], ["a0: I", "a1: F"], SOME,
               "a0.map(|item| RjcItem::java(item)).reduce(a1)"),
    "forEach": (1, True, [f"I: {ITEMS_OF}", f"F: FnMut({JAVA_ITEM})"], ["a0: I", "mut a1: F"], "()",
                "a0.for_each(|item| a1(RjcItem::java(item)))"),
    "inspect": (1, True, [f"I: {COPIED}", f"F: FnMut({JAVA_ITEM})"], ["a0: I", "mut a1: F"],
                "core::iter::Inspect<I, impl FnMut(&I::Item)>", "a0.inspect(move |item| a1(RjcItem::java(*item)))"),
    "map": (1, True, [f"I: {ITEMS_OF}", "B", f"F: FnMut({JAVA_ITEM}) -> B"], ["a0: I", "mut a1: F"],
            "core::iter::Map<I, impl FnMut(I::Item) -> B>", "a0.map(move |item| a1(RjcItem::java(item)))"),
    "filter": (1, True, [f"I: {COPIED}", PREDICATE], ["a0: I", "mut a1: F"],
               "core::iter::Filter<I, impl FnMut(&I::Item) -> bool>", "a0.filter(move |item| a1(RjcItem::java(*item)))"),
})
OPTIONAL = f"F: FnMut({JAVA_ITEM}) -> Option<B>"
COMPARE = f"F: FnMut({JAVA_ITEM}, {JAVA_ITEM}) -> core::cmp::Ordering"
NATIVE_ITERATOR.update({
    "findMap": (1, False, [f"I: {ITEMS_OF}", "B", OPTIONAL], ["a0: &mut I", "mut a1: F"], "Option<B>",
                "a0.find_map(|item| a1(RjcItem::java(item)))"),
    "maxByKey": (1, True, [f"I: {COPIED}", "B: Ord", f"F: FnMut({JAVA_ITEM}) -> B"], ["a0: I", "mut a1: F"], SOME,
                 f"a0.max_by_key(|item| a1(RjcItem::java(*item))){CARRY}"),
    "minByKey": (1, True, [f"I: {COPIED}", "B: Ord", f"F: FnMut({JAVA_ITEM}) -> B"], ["a0: I", "mut a1: F"], SOME,
                 f"a0.min_by_key(|item| a1(RjcItem::java(*item))){CARRY}"),
    "maxBy": (1, True, [f"I: {COPIED}", COMPARE], ["a0: I", "mut a1: F"], SOME,
              f"a0.max_by(|left, right| a1(RjcItem::java(*left), RjcItem::java(*right))){CARRY}"),
    "minBy": (1, True, [f"I: {COPIED}", COMPARE], ["a0: I", "mut a1: F"], SOME,
              f"a0.min_by(|left, right| a1(RjcItem::java(*left), RjcItem::java(*right))){CARRY}"),
    "takeWhile": (1, True, [f"I: {COPIED}", PREDICATE], ["a0: I", "mut a1: F"],
                  "core::iter::TakeWhile<I, impl FnMut(&I::Item) -> bool>", "a0.take_while(move |item| a1(RjcItem::java(*item)))"),
    "skipWhile": (1, True, [f"I: {COPIED}", PREDICATE], ["a0: I", "mut a1: F"],
                  "core::iter::SkipWhile<I, impl FnMut(&I::Item) -> bool>", "a0.skip_while(move |item| a1(RjcItem::java(*item)))"),
    "mapWhile": (1, True, [f"I: {ITEMS_OF}", "B", OPTIONAL], ["a0: I", "mut a1: F"],
                 "core::iter::MapWhile<I, impl FnMut(I::Item) -> Option<B>>", "a0.map_while(move |item| a1(RjcItem::java(item)))"),
    "filterMap": (1, True, [f"I: {ITEMS_OF}", "B", OPTIONAL], ["a0: I", "mut a1: F"],
                  "core::iter::FilterMap<I, impl FnMut(I::Item) -> Option<B>>", "a0.filter_map(move |item| a1(RjcItem::java(item)))"),
    # Java's function gets the Place of the state, Rust's closure the &mut St itself.
    "scan": (2, True, [f"I: {ITEMS_OF}", "St", "B", f"F: FnMut(&mut St, {JAVA_ITEM}) -> Option<B>"], ["a0: I", "a1: St", "mut a2: F"],
             "core::iter::Scan<I, St, impl FnMut(&mut St, I::Item) -> Option<B>>",
             "a0.scan(a1, move |state, item| a2(state, RjcItem::java(item)))"),
    "fuse": (0, True, ["I: Iterator"], ["a0: I"], "core::iter::Fuse<I>", "a0.fuse()"),
    "cycle": (0, True, ["I: Iterator + Clone"], ["a0: I"], "core::iter::Cycle<I>", "a0.cycle()"),
    "peekable": (0, True, ["I: Iterator"], ["a0: I"], "core::iter::Peekable<I>", "a0.peekable()"),
})
# Items compare by their Java values, as RustItems compares them on the JVM: a view of a slice by
# its elements on both sides.
JAVA_EQ = "Iterator<Item: RjcItem<Java: PartialEq>>"
NATIVE_ITERATOR.update({
    "eq": (1, True, [f"I: {JAVA_EQ}", f"U: IntoIterator<Item: RjcItem<Java = {JAVA_ITEM}>>"], ["a0: I", "a1: U"], "bool",
           "a0.map(|item| RjcItem::java(item)).eq(a1.into_iter().map(|item| RjcItem::java(item)))"),
    "ne": (1, True, [f"I: {JAVA_EQ}", f"U: IntoIterator<Item: RjcItem<Java = {JAVA_ITEM}>>"], ["a0: I", "a1: U"], "bool",
           "a0.map(|item| RjcItem::java(item)).ne(a1.into_iter().map(|item| RjcItem::java(item)))"),
    "isSortedBy": (1, True, [f"I: {COPIED}", f"F: FnMut({JAVA_ITEM}, {JAVA_ITEM}) -> bool"], ["a0: I", "mut a1: F"], "bool",
                   "a0.is_sorted_by(|left, right| a1(RjcItem::java(*left), RjcItem::java(*right)))"),
    "isSortedByKey": (1, True, [f"I: {ITEMS_OF}", "K: PartialOrd", f"F: FnMut({JAVA_ITEM}) -> K"], ["a0: I", "mut a1: F"], "bool",
                      "a0.is_sorted_by_key(|item| a1(RjcItem::java(item)))"),
    "cloned": (0, True, ["'a", "T: Clone + 'a", "I: Iterator<Item = &'a T>"], ["a0: I"], "core::iter::Cloned<I>", "a0.cloned()"),
})
# Lexicographic comparison by Rust's own order of the items (core/src/iter/traits/iterator.rs
# cmp, partial_cmp, lt/le/gt/ge, is_sorted). Not by the Java values: an unsigned item is carried
# by a signed Java value, whose order differs. The classes that declare these in Java
# (generate_sources.ORDER_FUNCTIONS) name these wrappers; items rustc cannot order fail the build.
ORDERED_BY = "I: Iterator<Item: PartialOrd<<U as IntoIterator>::Item>>"
NATIVE_ITERATOR.update({
    "cmp": (1, True, ["I: Iterator<Item: Ord>", "U: IntoIterator<Item = I::Item>"], ["a0: I", "a1: U"],
            "core::cmp::Ordering", "a0.cmp(a1)"),
    **{name: (1, True, [ORDERED_BY, "U: IntoIterator"], ["a0: I", "a1: U"], result, f"a0.{rust}(a1)")
       for name, rust, result in (("partialCmp", "partial_cmp", "Option<core::cmp::Ordering>"), ("lt", "lt", "bool"),
                                  ("le", "le", "bool"), ("gt", "gt", "bool"), ("ge", "ge", "bool"))},
    "isSorted": (0, True, ["I: Iterator<Item: PartialOrd>"], ["a0: I"], "bool", "a0.is_sorted()"),
})
# The functions an adapter class has of its own.
NATIVE_OWN = {
    "Peekable": {
        "peek": (0, False, [f"I: {COPIED}"], ["a0: &mut core::iter::Peekable<I>"], SOME, f"a0.peek().map(|item| RjcItem::java(*item))"),
        "nextIf": (1, False, [f"I: {COPIED}", PREDICATE], ["a0: &mut core::iter::Peekable<I>", "mut a1: F"], SOME,
                   f"a0.next_if(|item| a1(RjcItem::java(*item))){CARRY}"),
        # The Java value compares as Rust's item does: the same bits, or the same f32, str or slice.
        "nextIfEq": (1, False, ["I: Iterator<Item: RjcItem<Java: PartialEq> + Copy>"], ["a0: &mut core::iter::Peekable<I>", f"a1: {JAVA_ITEM}"], SOME,
                     f"a0.next_if(|item| RjcItem::java(*item) == a1){CARRY}"),
        "nextIfMap": (1, False, ["I: Iterator<Item: RjcBack>", "R", f"F: FnOnce({JAVA_ITEM}) -> core::result::Result<R, {JAVA_ITEM}>"],
                      ["a0: &mut core::iter::Peekable<I>", "a1: F"], "Option<R>",
                      "a0.next_if_map(|item| a1(RjcItem::java(item)).map_err(|item| RjcBack::rust(item)))"),
        "nextIfMapMut": (1, False, ["I: Iterator<Item: RjcSlot>", "R", "F: FnOnce(&mut <I::Item as RjcSlot>::Java) -> Option<R>"],
                         ["a0: &mut core::iter::Peekable<I>", "a1: F"], "Option<R>", "a0.next_if_map_mut(|item| a1(RjcSlot::slot(item)))"),
        "peekMut": (0, False, ["I: Iterator<Item: RjcSlot>"], ["a0: &mut core::iter::Peekable<I>"], "Option<&mut <I::Item as RjcSlot>::Java>",
                    "a0.peek_mut().map(|item| RjcSlot::slot(item))"),
    },
}
NATIVE_TYPES.update({
    "Fuse": ("core::iter::Fuse<{1}>", "Iterator::fuse({1})"),
    "Peekable": ("core::iter::Peekable<{1}>", "Iterator::peekable({1})"),
    "Cloned": ("core::iter::Cloned<{1}>", "Iterator::cloned({1})"),
})
# The closure's type has no name: rustc infers that part of the type of a local.
NATIVE_TYPES.update({
    "Inspect": ("core::iter::Inspect<{1}, _>", "unreachable!()"),
    "TakeWhile": ("core::iter::TakeWhile<{1}, _>", "unreachable!()"),
    "SkipWhile": ("core::iter::SkipWhile<{1}, _>", "unreachable!()"),
    "MapWhile": ("core::iter::MapWhile<{2}, _>", "unreachable!()"),
    "FilterMap": ("core::iter::FilterMap<{2}, _>", "unreachable!()"),
    "Map": ("core::iter::Map<{2}, _>", "unreachable!()"),
    "Scan": ("core::iter::Scan<{3}, {1}, _>", "unreachable!()"),
    "Filter": ("core::iter::Filter<{1}, _>", "unreachable!()"),
    **{name: (f"core::iter::{name}<_>", "<assigned before use>") for name in ("FromFn", "OnceWith", "RepeatWith")},
    "Successors": ("core::iter::Successors<{0}, _>", "unreachable!()"),
    # The closure's IntoIterator and the closure are both left to rustc.
    "FlatMap": ("core::iter::FlatMap<{3}, _, _>", "unreachable!()"),
    # What Option and Result give the function of sum, product and fromIter (generate_option.SHUNT_NATIVE).
    "GenericShunt": ("RjcShunt<'_, _, {0}, {1}>", "<assigned before use>"),
})
NATIVE_ITERATOR["flatMap"] = (1, True, [f"I: {ITEMS_OF}", "U: IntoIterator", f"F: FnMut({JAVA_ITEM}) -> U"], ["a0: I", "mut a1: F"],
                              f"core::iter::FlatMap<I, U, impl FnMut(I::Item) -> U>", "a0.flat_map(move |item| a1(RjcItem::java(item)))")
# The compiler gives the result its type: a reborrow of the receiver (RustKernelEmitter.byRef).
NATIVE_ITERATOR["byRef"] = (0, False, ["I: Iterator"], ["a0: &mut I"], "&mut I", "a0.by_ref()")


def try_rule(rust, step, bound=ITEMS_OF, output="", taken="R::Output, "):
    """try_fold and its relatives: Rust's own function over the answers turned into Results."""
    call = "a2(RjcItem::java(item))" if not taken else "a2(accumulated, RjcItem::java(item))"
    return (2, "rest", [f"I: {bound}", f"R: RjcAnswer{output}", f"F: FnMut({taken}{JAVA_ITEM}) -> R"], ["a0: &mut I", "a1: R", "mut a2: F"], "R",
            f"match RjcAnswer::answer(a1) {{ Err(stopped) => stopped, Ok({'first' if taken else '()'}) => match a0.{rust}({step} RjcAnswer::answer({call})) "
            "{ Ok(value) => R::output(value), Err(stopped) => stopped } }")


NATIVE_ITERATOR["tryFold"] = try_rule("try_fold", "first, |accumulated, item|")
NATIVE_ITERATOR["tryForEach"] = try_rule("try_for_each", "|item|", output="<Output = ()>", taken="")
BACK = "DoubleEndedIterator<Item: RjcItem>"
NATIVE_DOUBLE_ENDED = {
    "nextBack": (0, False, [f"I: {BACK}"], ["a0: &mut I"], SOME, f"a0.next_back(){CARRY}"),
    "nthBack": (1, False, [f"I: {BACK}"], ["a0: &mut I", "a1: i64"], SOME, f"a0.nth_back(a1 as usize){CARRY}"),
    "rev": (0, True, ["I: DoubleEndedIterator"], ["a0: I"], "core::iter::Rev<I>", "a0.rev()"),
    "rfind": (1, False, ["I: DoubleEndedIterator<Item: RjcItem + Copy>", "F: FnMut(<I::Item as RjcItem>::Java) -> bool"],
              ["a0: &mut I", "mut a1: F"], SOME, f"a0.rfind(|item| a1(RjcItem::java(*item))){CARRY}"),
    "rfold": (2, True, [f"I: {BACK}", "B", "F: FnMut(B, <I::Item as RjcItem>::Java) -> B"], ["a0: I", "a1: B", "mut a2: F"], "B",
              "a0.rfold(a1, |accumulated, item| a2(accumulated, RjcItem::java(item)))"),
    "tryRfold": try_rule("try_rfold", "first, |accumulated, item|", BACK),
    "rposition": (1, False, [f"I: {BACK} + ExactSizeIterator", PREDICATE], ["a0: &mut I", "mut a1: F"], "Option<i64>",
                  "a0.rposition(|item| a1(RjcItem::java(item))).map(|index| index as i64)"),
}


def native_rows(slice_iterators):
    """Table rows: the functions of the interfaces, next of every adapter class, and the item trait.

    `slice_iterators` are the classes that write all, any and position themselves (they read the
    array directly on the JVM); in native code these are the same Rust functions."""
    import generate_text_iter
    import generate_path
    import generate_stream
    import generate_fs
    import generate_env
    import generate_socket
    import generate_process
    rows = []

    def add(owner, java_name, rule):
        parameters, moves, generics, inputs, result, body = rule
        name = f"__rjc_{owner.lower()}_{java_name.lower()}"
        # Every one is fallible: an iterator may panic, and no proof says these do not.
        rows.append(families.Row(f"dev.rjc.rust.{owner}", java_name, parameters, True, True, name,
                                 families.wrapper(name, generics, inputs, result, body, True), moves))

    for java_name, rule in NATIVE_ITERATOR.items():
        add("Iterator", java_name, rule)
    for java_name, rule in NATIVE_DOUBLE_ENDED.items():
        add("DoubleEndedIterator", java_name, rule)
    # max and min of any iterator: the wrappers that generate_sources.SHARED writes once (items that rustc orders).
    for java_name in ("max", "min"):
        rows.append(families.Row("dev.rjc.rust.Iterator", java_name, 0, True, True, f"__rjc_iterator_{java_name}", "", True))
    # Rust counts what a filter lets through with a checked addition where overflow checks are on, and LLVM makes no vector code
    # of that. An i64 cannot overflow here: that would take 2^63 items. The compiler takes `count<Filter>` for a receiver of that class.
    counted = families.wrapper("__rjc_iterator_count_each", ["I: Iterator"], ["a0: I"], "i64", "a0.fold(0_i64, |count, _| count.wrapping_add(1))", True)
    for owner in ("Filter", "FilterMap"):
        rows.append(families.Row("dev.rjc.rust.Iterator", f"count<{owner}>", 0, True, True, "__rjc_iterator_count_each",
                                 counted if owner == "Filter" else "", True))
    # Chars has a count of its own, in Rust (core/src/str/count.rs) and here.
    add("StrChars", "count", NATIVE_ITERATOR["count"])
    # An adapter class declares next itself, so javac names the class as the owner of the call.
    for name in NATIVE_TYPES:
        add(name, "next", NATIVE_ITERATOR["next"])
    add("Rev", "nextBack", NATIVE_DOUBLE_ENDED["nextBack"])
    # The adapters that declare next_back; rustc refuses one whose inner iterator Rust does not walk from the back.
    for name in sorted(NEXT_BACK):
        if name in NATIVE_TYPES:
            add(name, "nextBack", NATIVE_DOUBLE_ENDED["nextBack"])
    for name, (java_name, parameters, generics, inputs, result, body) in NATIVE_SOURCES.items():
        # A source class declares next_back too, where Rust has it; it is made by a static function of
        # its class, which is fallible when it takes a function (a fault in one leaves through a call).
        holds = any("Fn" in generic for generic in generics)
        if name not in ("FromFn", "RepeatWith", "Successors"):
            add(name, "nextBack", NATIVE_DOUBLE_ENDED["nextBack"])
        rust = f"__rjc_{name.lower()}_{java_name.lower()}"
        rows.append(families.Row(f"dev.rjc.rust.{name}", java_name, parameters, False, holds, rust,
                                 families.wrapper(rust, generics, inputs, result, body, holds)))
    for name, (java_name, parameters, generics, inputs, result, body) in NATIVE_FREE.items():
        # Both arguments move; IntoIterator::into_iter may panic, and no proof says it does not.
        rust = f"__rjc_{name.lower()}_{java_name.lower()}_free"
        rows.append(families.Row(f"dev.rjc.rust.{name}", java_name, parameters, False, True, rust,
                                 families.wrapper(rust, generics, inputs, result, body, True), True))
    # Iterator.flatten is a static function: the iterator is its argument.
    rows.append(families.Row("dev.rjc.rust.Iterator", "flatten", 1, False, True, "__rjc_iterator_flatten",
                             families.wrapper("__rjc_iterator_flatten", ["I: Iterator<Item: IntoIterator>"], ["a0: I"],
                                              "core::iter::Flatten<I>", "a0.flatten()", True), True))
    for owner, rules in NATIVE_OWN.items():
        for java_name, rule in rules.items():
            add(owner, java_name, rule)
    for name in slice_iterators:
        for java_name in ("all", "any", "position"):
            parameters, moves, generics, inputs, result, body = NATIVE_ITERATOR[java_name]
            rows.append(families.Row(f"dev.rjc.rust.{name}", java_name, parameters, True, True,
                                     f"__rjc_iterator_{java_name}", "", moves))
    # After the wrappers: the compiler adds a table entry when the code before it names it,
    # so this one, which calls the item trait, stands before it.
    rows.append(families.Row("dev.rjc.rust.Peekable", "<slot>", -2, False, False, "RjcSlot::slot", SLOT_TRAIT))
    rows.append(families.Row("dev.rjc.rust.Iterator", "<item>", -2, False, False, "RjcItem::java", ITEM_TRAIT + BACK_TRAIT + generate_text_iter.ITEM_IMPLS + "".join(
        f"impl<'a> RjcItem for {rust} {{ type Java = Self; #[inline] fn java(self) -> Self {{ self }} }}\n" for rust in generate_path.ITEMS + generate_fs.ITEMS + generate_env.ITEMS + generate_socket.ITEMS + generate_process.ITEMS) + generate_stream.ITEM_IMPLS))
    rows.append(families.Row("dev.rjc.rust.Iterator", "<answer>", -2, False, False, "RjcAnswer::answer", TRY_TRAIT))
    return rows


def native_types():
    return tuple((f"dev.rjc.rust.{name}", (rust, initial, "owned")) for name, (rust, initial) in NATIVE_TYPES.items())


def size_hint_rows(files, rows):
    """Give sizeHint one Rust wrapper. Alias Java overrides on iterators that already lower next."""
    wrapper = "__rjc_iterator_sizehint"
    result = "(i64, Option<i64>)"
    body = "{ let (lower, upper) = a0.size_hint(); (lower as i64, upper.map(|size| size as i64)) }"
    source = families.wrapper(wrapper, ["I: Iterator"], ["a0: &I"], result, body, True)
    interface = "dev.rjc.rust.Iterator"
    hint = re.compile(r"\bpublic\s+(?:final\s+)?Tuple2<\s*Long\s*,\s*Option<\s*Long\s*>\s*>\s+sizeHint\s*\(\s*\)")
    owners = sorted({row.java_class for row in rows if row.receiver and row.java_name == "next"} - {interface})
    aliases = [families.Row(owner, "sizeHint", 0, True, True, wrapper, "") for owner in owners
               if hint.search(files.get(JAVA / f"{owner.rsplit('.', 1)[-1]}.java", ""))]
    return [families.Row(interface, "sizeHint", 0, True, True, wrapper, source), *aliases]


class Generated:
    """Everything the iterator rules produce, for tools/generate_families.py."""

    def __init__(self, items, slice_iterators=()):
        self.files = {JAVA / "Iterator.java": iterator_interface(items), JAVA / "DoubleEndedIterator.java": double_ended_interface(items),
                      JAVA / "IntoIterator.java": INTO_ITERATOR,
                      JAVA / "Rev.java": REV.replace(f'@Rust(value = "core::iter::Rev", adapted = "{ITEM}")', families.rust_tag(
                          ["core::iter::Rev"] + adapter_impls("core::iter::Rev", items, True, ("iter.trustedLen()", None)), ITEM), 1), TEST: test_class(), JAVA / "SizeHint.java": SIZE_HINT_CLASS}
        self.rust_types = {"Iterator": ITERATOR, "DoubleEndedIterator": DOUBLE_ENDED, "Rev": "core::iter::Rev",
                           "IntoIterator": "core::iter::IntoIterator", "SizeHint": ""}
        for adapter in ADAPTERS:
            if items.get(adapter.rust, {}).get("kind") != "struct":
                raise ValueError(f"{adapter.rust} is not a struct of the snapshot")
            self.files[JAVA / f"{adapter.name}.java"] = adapter_class(adapter, items)
            self.rust_types[adapter.name] = adapter.rust
        # Rules: the functions of the two traits, and next of each adapter.
        for adapter in ADAPTERS:
            for name in re.findall(r'@Rust\("#(\w+)"\)', adapter.extra):
                if not families.usable(items, f"{adapter.rust}::{name}"):
                    raise ValueError(f"{adapter.rust}::{name} has a rule but is not a stable function on every packaged target")
        own = sum(adapter.extra.count("@Rust(") for adapter in ADAPTERS)
        for adapter in ADAPTERS:
            for path in re.findall(r'@Rust\("(core::iter::\w+)"\)', adapter.extra):
                if not families.usable(items, path):
                    raise ValueError(f"{path} has a rule but is not a stable function on every packaged target")
        # The sources: the function that makes each, its next, and next_back where Rust has one.
        for source in SOURCES_ITER:
            for path in (source.rust, f"core::iter::{source.function}"):
                if not families.usable(items, path):
                    raise ValueError(f"{path} has a rule but is not stable on every packaged target")
            self.files[JAVA / f"{source.name}.java"] = source_class(source, items)
            self.rust_types[source.name] = source.rust
        sourced = sum(2 + source.back for source in SOURCES_ITER)
        # ... and into_iter, of the trait and of every iterator.
        # ... and size_hint: the default, each adapter's, Rev's and the sources'.
        self.rules = len(CONSUMERS) + len(ADAPTERS) + 7 + len(ADAPTERS) + 2 + own + 2 + sourced + 1 + len(HINTS) + 1 + len(SOURCE_HINTS)
        self.count = self.rules + 1         # next of Iterator itself
        self.classes = len(self.rust_types)
        self.rows, self.types = native_rows(slice_iterators), native_types()

    def rust_program(self):
        return rust_programs()
