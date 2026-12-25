#!/usr/bin/env python3
"""Generates the iterators that are not adapters: Rust's ranges and the iterator that owns a Vec,
and the functions that build a Vec from an iterator.

`start..end` is `core::ops::Range<T>`, which is itself the iterator. `Vec::into_iter` gives
`alloc::vec::IntoIter<T>`. Both implement the Java interfaces of tools/generators/generate_iter.py, so every
adapter and every function written there holds for them. `Vec::from_iter` is what `collect` calls:
Java cannot name the result class from the item type, so the class is named at the call
(`VecI32.fromIter(iterator)`, as `Vec::from_iter(iterator)` in Rust).

Java generics cannot hold a primitive, so each integer type has its own classes, as for Vec.

Run through tools/generate_families.py, which writes the files and compiles the Rust program.
"""

import generate_disjoint
import generate_families as families
import generate_iter

JAVA = families.JAVA
TEST = families.TEST.with_name("RustSourcesTest.java")
VECTORS = families.VECTORS.with_name("rust-sources.tsv")
RANGE = "core::ops::Range"
INCLUSIVE = "core::ops::RangeInclusive"
INTO_ITER = "alloc::vec::IntoIter"
ITERATOR = "core::iter::Iterator"
DOUBLE_ENDED = "core::iter::DoubleEndedIterator"
INTO = "core::iter::IntoIterator::into_iter"
FROM = "core::iter::FromIterator::from_iter"
EXTEND = "core::iter::Extend::extend"
MOVED = "Rust moves the iterator; here it is left empty"
VALUE = "Java has no associated type: the item is the boxed element type"
# Rust does not say what capacity collect or extend leave. Here both grow as push does, on the JVM
# and in native code, so that capacity() answers the same in both.
CAPACITY = "the capacity grows as by push: Rust does not specify the capacity this leaves"
COLLECTED = ("the capacity is Rust's, the in-place collect of adapters over a vec::IntoIter included; "
             "Rust's TrustedLen and its in-place traits are tests of the iterator here")
EXTENDED = ("the capacity is Rust's: one reservation for a TrustedLen iterator, else lower + 1 of size_hint when full; "
            "Rust's TrustedLen is a test of the iterator here")
USED = ("core::iter::Iterator::sum", "core::iter::Iterator::product", "core::clone::Clone::clone", "core::cmp::PartialEq::eq", "core::cmp::PartialEq::ne", "core::ops::RangeBounds::contains",
        "core::iter::ExactSizeIterator::len", "core::default::Default::default", f"{RANGE}::is_empty", f"{INCLUSIVE}::new", f"{INCLUSIVE}::is_empty", f"{ITERATOR}::next", f"{ITERATOR}::nth", f"{ITERATOR}::count", f"{ITERATOR}::last", f"{ITERATOR}::size_hint",
        f"{ITERATOR}::max", f"{ITERATOR}::min", f"{DOUBLE_ENDED}::next_back", f"{DOUBLE_ENDED}::nth_back", INTO, FROM, EXTEND,
        *(f"{ITERATOR}::{name}" for name in ("partial_cmp", "cmp", "lt", "le", "gt", "ge", "is_sorted")))


def range_class(integer):
    return "Range" + integer.java_class


def inclusive_class(integer):
    return "RangeInclusive" + integer.java_class


def into_class(integer):
    return "IntoIter" + integer.java_class


def vec_class(integer):
    return "Vec" + integer.java_class


def shown(integer, expression):
    """Java that gives an element the way Rust's Debug prints it."""
    if families.is_float(integer):
        return f"{integer.java_class}.debug({expression})"
    if integer.signed:
        return expression
    if integer.width == 64:
        return f"Long.toUnsignedString({expression})"
    if integer.carrier == "char":
        return f"(int) {expression}"
    return f"({expression} & {integer.mask:#x}{'L' if integer.width == 32 else ''})"


def member(tag, part, declaration, body, note=""):
    """tag: a snapshot id, or a tuple of the ids the one Java method provides."""
    tags = (tag,) if isinstance(tag, str) else tag
    adapted = f', adapted = "{note}"' if note else ""
    value = f'"{tags[0]}"' if len(tags) == 1 else "{" + ", ".join(f'"{each}"' for each in tags) + "}"
    return (f"    /**\n     * {{@code {tags[0]}}} for {{@code {part}}}.\n     */\n"
            f'    @Rust(value = {value}, part = "{part}"{adapted})\n'
            f"    {declaration} {{\n        {body}\n    }}\n")


# The integer types whose ranges know their length as a usize on every target: Rust implements
# ExactSizeIterator for these and no others.
EXACT = {False: ("i8", "u8", "i16", "u16", "i32", "u32", "isize", "usize"), True: ("i8", "u8", "i16", "u16")}
CLONE, PARTIAL_EQ, DEFAULT = "core::clone::Clone", "core::cmp::PartialEq", "core::default::Default"
EXACT_SIZE, BOUNDS = "core::iter::ExactSizeIterator", "core::ops::RangeBounds"
ITEM_ARGUMENT = "Rust takes a reference to any type the bounds compare with; here the item is the range's integer type"


def trait_members(t, inclusive):
    """Clone, PartialEq, RangeBounds::contains, and where Rust has them ExactSizeIterator::len and Default."""
    name = inclusive_class(t) if inclusive else range_class(t)
    part = f"{'RangeInclusive' if inclusive else 'Range'}<{t.rust}>"
    length = f"({t.exact('end')} - {t.exact('start')})" if t.width < 64 else "(end - start)"
    flag = " && exhausted == other.exhausted" if inclusive else ""
    same = f"start == other.start && end == other.end{flag}"
    upper = (f"(exhausted ? {t.compare('item', 'end')} < 0 : {t.compare('item', 'end')} <= 0)" if inclusive
             else f"{t.compare('item', 'end')} < 0")
    copy = (f"var copy = new {name}(start, end);\n        copy.exhausted = exhausted;\n        return copy;" if inclusive
            else f"return new {name}(start, end);")
    empty = f"exhausted || {t.compare('start', 'end')} > 0" if inclusive else f"{t.compare('start', 'end')} >= 0"
    members = [
        member(f"{CLONE}::clone", part, f"@Override public {name} clone()", copy),
        member(f"{PARTIAL_EQ}::eq", part, f"public boolean eq({name} other)", f"return {same};"),
        member(f"{PARTIAL_EQ}::ne", part, f"public boolean ne({name} other)", f"return !({same});"),
        # Range's own contains is RangeBounds::contains (core/src/ops/range.rs 123-129 and 522-528).
        member((f"{BOUNDS}::contains", f"{INCLUSIVE if inclusive else RANGE}::contains"), part, f"public boolean contains({t.carrier} item)",
               f"return {t.compare('start', 'item')} <= 0 && {upper};", ITEM_ARGUMENT),
    ]
    # core/src/iter/range.rs 861-867 and 1264-1271: Step::steps_between, which for these integer
    # types is the exact count (one more for an inclusive range, saturating and checked).
    steps = f"{empty} ? SizeHint.exact(0) : "
    members.append(member(f"{ITERATOR}::size_hint", part, "@Override public Tuple2<Long, Option<Long>> sizeHint()",
                          f"return {steps}SizeHint.of(SizeHint.saturatingAdd({length}, 1), SizeHint.checkedAdd({length}, 1));" if inclusive
                          else f"return {steps}SizeHint.exact({length});"))
    if t.rust in EXACT[inclusive]:
        members.append(member(f"{EXACT_SIZE}::len", part, "public long len()",
                              f"return {empty} ? 0 : {length}{' + 1' if inclusive else ''};"))
    if not inclusive:
        members.append(member(f"{DEFAULT}::default", part, f"public static {name} default_()", f"return new {name}(({t.carrier}) 0, ({t.carrier}) 0);"))
    return members


SUMMED = "Rust names the result type at the call; here it is the item type. " + MOVED


def sum_members(t, part):
    """Iterator::sum and product for a class whose items are one integer type: a + b and a * b, which panic on overflow."""
    c, w, j = t.carrier, t.wrapper, t.java_class
    body = lambda start, function: (f"{c} total = {start};\n        for (Option<{w}> item = next(); item.isSome(); item = next()) "
                                    f"total = {j}.{function}(total, item.unwrap());\n        return total;")
    # Rust's sum of floats starts from -0.0, so that the sum of nothing and of -0.0 alone is -0.0.
    zero = ("-0.0f" if t.width == 32 else "-0.0") if families.is_float(t) else "0"
    return [member(f"{ITERATOR}::sum", part, f"public {c} sum()", body(zero, "add"), SUMMED),
            member(f"{ITERATOR}::product", part, f"public {c} product()", body("1", "mul"), SUMMED)] + order_members(t, part)


ORDERED = ("Rust takes any IntoIterator whose items compare with these; here one of the same item type. "
           "Rust moves both iterators; here they are left where the comparison stopped")
# The functions of Iterator that order items. They are here, on the classes that know their element
# type, and not in the Java interface: an unsigned item is carried by a signed Java box.
ORDER_FUNCTIONS = ("partial_cmp", "cmp", "lt", "le", "gt", "ge", "is_sorted")


def order_members(t, part):
    """Iterator::partial_cmp, cmp (not for floats), lt, le, gt, ge and is_sorted, by Rust's order of the element type.

    As Rust's iter_compare: one item of each at a time, the other's next called after this one's,
    also once after this one ends; the first unequal pair decides, else the shorter is less."""
    c, w = t.carrier, t.wrapper
    floating = families.is_float(t)
    if floating:
        differ = ("if (a < b) return Option.some(Ordering.Less);\n            if (a > b) return Option.some(Ordering.Greater);\n"
                  "            if (a != b) return Option.none();")
        lower = "last <= value"
    else:
        differ = (f"int order = {t.compare('a', 'b')};\n"
                  "            if (order != 0) return Option.some(order < 0 ? Ordering.Less : Ordering.Greater);")
        lower = f"{t.compare('last', 'value')} <= 0"

    def compare(result, differ, wrap):
        return (f"J right = other.intoIter();\n        for (Option<{w}> item = next(); item.isSome(); item = next()) {{\n"
                f"            Option<{w}> theirs = right.next();\n            if (theirs.isNone()) return {wrap('Ordering.Greater')};\n"
                f"            {c} a = item.unwrap(), b = theirs.unwrap();\n            {differ}\n        }}\n"
                f"        return {wrap('right.next().isNone() ? Ordering.Equal : Ordering.Less')};")

    generic = f"<J extends Iterator<{w}, J>>"
    members = [member(f"{ITERATOR}::partial_cmp", part, f"public {generic} Option<Ordering> partialCmp(IntoIterator<{w}, J> other)",
                      compare("Option<Ordering>", differ, lambda value: f"Option.some({value})"), ORDERED)]
    if not floating:
        total = differ.replace("Option.some(order < 0 ? Ordering.Less : Ordering.Greater)", "order < 0 ? Ordering.Less : Ordering.Greater")
        members.append(member(f"{ITERATOR}::cmp", part, f"public {generic} Ordering cmp(IntoIterator<{w}, J> other)",
                              compare("Ordering", total, lambda value: value), ORDERED))
    for name, test in (("lt", "order.unwrap() == Ordering.Less"), ("le", "order.unwrap() != Ordering.Greater"),
                       ("gt", "order.unwrap() == Ordering.Greater"), ("ge", "order.unwrap() != Ordering.Less")):
        members.append(member(f"{ITERATOR}::{name}", part, f"public {generic} boolean {name}(IntoIterator<{w}, J> other)",
                              f"Option<Ordering> order = partialCmp(other);\n        return order.isSome() && {test};", ORDERED))
    members.append(member(f"{ITERATOR}::is_sorted", part, "public boolean isSorted()",
                          f"""Option<{w}> first = next();
        if (first.isNone()) return true;
        {c} last = first.unwrap();
        for (Option<{w}> item = next(); item.isSome(); item = next()) {{
            {c} value = item.unwrap();
            if (!({lower})) return false;
            last = value;
        }}
        return true;""", MOVED))
    if not floating and not t.signed:
        # Adapters over this iterator (filter, take, rev, ...) compare its items with the interface's functions.
        members.append("""    /** The order of the items: unsigned, as Rust orders them. Not a Rust function. */
    @Override public dev.rjc.runtime.support.ItemOrder itemOrder() {
        return dev.rjc.runtime.support.ItemOrder.UNSIGNED;
    }
""")
    return members


def iter_members(t):
    """For the class of core::slice::Iter, which tools/generators/generate_slice.py writes."""
    return "\n" + "\n".join(sum_members(t, f"core::slice::Iter<{t.rust}>"))


def range_file(t):
    name, c, w = range_class(t), t.carrier, t.wrapper
    part = f"Range<{t.rust}>"
    below = f"{t.compare('start', 'end')} < 0"
    length = f"({t.exact('end')} - {t.exact('start')})" if t.width < 64 else "(end - start)"
    methods = [
        member(f"{ITERATOR}::next", part, f"@Override public Option<{w}> next()", f"""if (!({below})) return Option.none();
        {c} value = start;
        start = ({c}) (start + 1);
        return Option.some(value);"""),
        member(f"{DOUBLE_ENDED}::next_back", part, f"@Override public Option<{w}> nextBack()", f"""if (!({below})) return Option.none();
        end = ({c}) (end - 1);
        return Option.some(end);"""),
        member(f"{ITERATOR}::nth", part, f"@Override public Option<{w}> nth(long n)", f"""if ({below} && Long.compareUnsigned(n, {length}) < 0) {{
            {c} value = ({c}) (start + n);
            start = ({c}) (value + 1);
            return Option.some(value);
        }}
        start = end;
        return Option.none();"""),
        member(f"{DOUBLE_ENDED}::nth_back", part, f"@Override public Option<{w}> nthBack(long n)", f"""if ({below} && Long.compareUnsigned(n, {length}) < 0) {{
            end = ({c}) (end - n - 1);
            return Option.some(end);
        }}
        end = start;
        return Option.none();"""),
        member(f"{ITERATOR}::count", part, "@Override public long count()", f"""long count = {below} ? {length} : 0;
        start = end;
        return count;""", MOVED),
        member(f"{ITERATOR}::last", part, f"@Override public Option<{w}> last()", "return nextBack();", MOVED),
        member(f"{ITERATOR}::max", part, f"public Option<{w}> max()", "return nextBack();", MOVED),
        member(f"{ITERATOR}::min", part, f"public Option<{w}> min()", "return next();", MOVED),
    ] + trait_members(t, False) + sum_members(t, part) + [generate_iter.trust_methods("true", "true"), generate_iter.each_method(w, f"""while ({below}) {{
            {c} value = start;
            start = ({c}) (start + 1);
            if (!step.test(value)) return false;
        }}
        return true;""")]
    return f"""{families.HEADER}package dev.rjc.rust;

import dev.rjc.runtime.Option;
import dev.rjc.upstream.Rust;

/**
 * Rust's {{@code core::ops::Range<{t.rust}>}}: {{@code start..end}}, the values from {{@code start}} up to
 * but without {{@code end}}. The range is itself the iterator, as in Rust.
 *
 * <p>The functions written here do not step through the range. The other functions of Rust's
 * {{@code Iterator}} and the adapters come from {{@code Iterator}} and {{@code DoubleEndedIterator}}.
 */
@Rust(value = "{RANGE}", instance = "Range<{t.rust}>", adapted = "{VALUE}")
public final class {name} implements DoubleEndedIterator<{w}, {name}> {{
    private {c} start;
    private {c} end;

    /** Rust's {{@code start..end}}. Rust writes the range with an operator, not a function. */
    public {name}({c} start, {c} end) {{
        this.start = start;
        this.end = end;
    }}

    /** The range as Rust's {{@code Debug}} prints it. */
    @Override public String toString() {{
        return {shown(t, "start")} + ".." + {shown(t, "end")};
    }}

    /**
     * {{@code {RANGE}::is_empty}}.
     */
    @Rust("#is_empty")
    public boolean isEmpty() {{
        return !({below});
    }}
{generate_disjoint.range_members(t, False)}
{chr(10).join(methods)}}}
"""


def inclusive_file(t):
    name, c, w = inclusive_class(t), t.carrier, t.wrapper
    part = f"RangeInclusive<{t.rust}>"
    below = f"{t.compare('start', 'end')} < 0"
    empty = f"exhausted || {t.compare('start', 'end')} > 0"
    length = f"({t.exact('end')} - {t.exact('start')})" if t.width < 64 else "(end - start)"
    methods = [
        member(f"{ITERATOR}::next", part, f"@Override public Option<{w}> next()", f"""if ({empty}) return Option.none();
        {c} value = start;
        if ({below}) {{
            start = ({c}) (start + 1);
        }} else {{
            exhausted = true;
        }}
        return Option.some(value);"""),
        member(f"{DOUBLE_ENDED}::next_back", part, f"@Override public Option<{w}> nextBack()", f"""if ({empty}) return Option.none();
        {c} value = end;
        if ({below}) {{
            end = ({c}) (end - 1);
        }} else {{
            exhausted = true;
        }}
        return Option.some(value);"""),
        member(f"{ITERATOR}::nth", part, f"@Override public Option<{w}> nth(long n)", f"""if ({empty}) return Option.none();
        int order = Long.compareUnsigned(n, {length});
        if (order < 0) {{
            {c} value = ({c}) (start + n);
            start = ({c}) (value + 1);
            return Option.some(value);
        }}
        start = end;
        exhausted = true;
        return order == 0 ? Option.some(end) : Option.none();"""),
        member(f"{DOUBLE_ENDED}::nth_back", part, f"@Override public Option<{w}> nthBack(long n)", f"""if ({empty}) return Option.none();
        int order = Long.compareUnsigned(n, {length});
        if (order < 0) {{
            {c} value = ({c}) (end - n);
            end = ({c}) (value - 1);
            return Option.some(value);
        }}
        end = start;
        exhausted = true;
        return order == 0 ? Option.some(start) : Option.none();"""),
        member(f"{ITERATOR}::count", part, "@Override public long count()", f"""if ({empty}) return 0;
        long steps = {length};
        exhausted = true;
        if (steps == -1L) throw new Panic("count overflowed usize");
        return steps + 1;""", MOVED + "; a range of every value of a 64-bit type has more values than a usize counts, and panics"),
        member(f"{ITERATOR}::last", part, f"@Override public Option<{w}> last()", "return nextBack();", MOVED),
        member(f"{ITERATOR}::max", part, f"public Option<{w}> max()", "return nextBack();", MOVED),
        member(f"{ITERATOR}::min", part, f"public Option<{w}> min()", "return next();", MOVED),
    ] + trait_members(t, True) + sum_members(t, part) + [generate_iter.trust_methods("true", None)]
    return f"""{families.HEADER}package dev.rjc.rust;

import dev.rjc.runtime.Option;
import dev.rjc.upstream.Rust;

/**
 * Rust's {{@code core::ops::RangeInclusive<{t.rust}>}}: {{@code start..=end}}, the values from {{@code start}}
 * up to and with {{@code end}}. The range is itself the iterator, as in Rust.
 *
 * <p>Unlike {{@code start..end}} it can hold every value of the type, so it remembers that its last
 * value was taken instead of moving a bound past it.
 */
@Rust(value = "{INCLUSIVE}", instance = "RangeInclusive<{t.rust}>", adapted = "{VALUE}")
public final class {name} implements DoubleEndedIterator<{w}, {name}> {{
    private {c} start;
    private {c} end;
    private boolean exhausted;

    /**
     * {{@code {INCLUSIVE}::new}}, which {{@code start..=end}} calls.
     */
    @Rust("#new")
    public {name}({c} start, {c} end) {{
        this.start = start;
        this.end = end;
    }}

    /** The range as Rust's {{@code Debug}} prints it. */
    @Override public String toString() {{
        return {shown(t, "start")} + "..=" + {shown(t, "end")} + (exhausted ? " (exhausted)" : "");
    }}

    /**
     * {{@code {INCLUSIVE}::is_empty}}.
     */
    @Rust("#is_empty")
    public boolean isEmpty() {{
        return {empty};
    }}
{generate_disjoint.range_members(t, True)}
{chr(10).join(methods)}}}
"""


def into_file(t):
    name, c, w = into_class(t), t.carrier, t.wrapper
    part = f"IntoIter<{t.rust}>"
    best = f"""if (start == end) return Option.none();
        {c} best = data[start++];
        while (start < end) {{
            {c} value = data[start++];
            if ({{TEST}}) best = value;
        }}
        return Option.some(best);"""
    methods = [
        member(f"{ITERATOR}::next", part, f"@Override public Option<{w}> next()",
               "return start == end ? Option.none() : Option.some(data[start++]);"),
        member(f"{DOUBLE_ENDED}::next_back", part, f"@Override public Option<{w}> nextBack()",
               "return start == end ? Option.none() : Option.some(data[--end]);"),
        # alloc/src/vec/into_iter.rs: the elements left, exactly.
        member(f"{ITERATOR}::size_hint", part, "@Override public Tuple2<Long, Option<Long>> sizeHint()",
               "return SizeHint.exact(end - start);"),
        # TrustedLen (vec/into_iter.rs 447); TrustedRandomAccess only in its NoCoerce form (481).
        generate_iter.trust_methods("true", None),
        # vec/into_iter.rs 525-540: InPlaceIterable and SourceIter, the source of in-place collect.
        f"""    /** This iterator, the source of Rust's in-place collect. Not a Rust function. */
    @Override public Iterator<?, ?> inPlaceSource() {{
        return this;
    }}
""",
        # vec/into_iter.rs 89-110: the elements not yet taken, in the iterator's buffer.
        member(f"{INTO_ITER}::as_slice", part, f"public Slice{t.java_class} asSlice()", f"return new Slice{t.java_class}(data, start, end - start);"),
        member(f"{INTO_ITER}::as_mut_slice", part, f"public SliceMut{t.java_class} asMutSlice()", f"return new SliceMut{t.java_class}(data, start, end - start);"),
        f"""    /**
     * Rust's crate-private {{@code forget_remaining_elements}} (vec/into_iter.rs 163): the elements left
     * now belong to whatever took the buffer, as in VecDeque's from_iter. Not a Rust function.
     */
    public void forgetRemainingElements() {{
        start = end;
    }}
""",
    ] + ([] if families.is_float(t) else [        # a float has no total order: no max and min
        member(f"{ITERATOR}::max", part, f"public Option<{w}> max()", best.replace("{TEST}", f"{t.compare('value', 'best')} >= 0"), MOVED),
        member(f"{ITERATOR}::min", part, f"public Option<{w}> min()", best.replace("{TEST}", f"{t.compare('value', 'best')} < 0"), MOVED),
    ]) + sum_members(t, part)
    return f"""{families.HEADER}package dev.rjc.rust;

import dev.rjc.runtime.Option;
import dev.rjc.upstream.Rust;

/**
 * Rust's {{@code alloc::vec::IntoIter<{t.rust}>}}: the iterator that owns the elements of a vector,
 * which {{@code Vec::into_iter}} returns.
 */
@Rust(value = "{INTO_ITER}", instance = "IntoIter<{t.rust}>", adapted = "{VALUE}")
public final class {name} implements DoubleEndedIterator<{w}, {name}> {{
    // Read by Vec's from_iter, which takes the buffer back as Rust's does (package access).
    final {c}[] data;
    int start;
    int end;

    /** The iterator over a range of a Java array. Not a Rust function. */
    public {name}({c}[] data, int start, int end) {{
        this.data = data;
        this.start = start;
        this.end = end;
    }}

{chr(10).join(methods)}}}
"""


def in_place(t):
    """Rust's in-place collect (alloc/src/vec/in_place_collect.rs 227-300): when the adapters over a
    vec::IntoIter allow it, and the source element has this element's alignment (for these types,
    its size, so the capacity is the same: needs_realloc 192-209 is false), the vector takes the
    source buffer and capacity. The items are written behind the ones read, so a buffer of this
    element's Java type is written in place; another Java type gets a new array of that capacity."""
    c = t.carrier
    arms = ""
    for u in families.ELEMENTS:
        if u.width != t.width:
            continue
        reuse = f"source.data" if u.carrier == c else f"new {c}[source.data.length]"
        arms += (f"if (found instanceof {into_class(u)}) {{\n"
                 f"            var source = ({into_class(u)}) found;\n"
                 f"            var vector = new {vec_class(t)}();\n"
                 f"            vector.data = {reuse};\n"
                 f"            for (Option<{t.wrapper}> item = items.next(); item.isSome(); item = items.next()) vector.data[vector.length++] = item.unwrap();\n"
                 f"            source.forgetRemainingElements();\n"
                 f"            return vector;\n"
                 f"        }}\n        ")
    return "var found = items.inPlaceSource();\n        " + arms


def vec_members(t):
    """The members of the Vec class that use iterators; tools/generators/generate_vec.py puts them in the class."""
    name, c, w = vec_class(t), t.carrier, t.wrapper
    part = f"Vec<{t.rust}>"
    # Rust's == of elements: for a float a NaN equals nothing and -0.0 equals 0.0, which Arrays.equals does not say.
    same = (f"""if (length != other.length) return false;
        for (int index = 0; index < length; index++) {{
            if (data[index] != other.data[index]) return false;
        }}
        return true;""" if families.is_float(t) else "return dev.rjc.runtime.support.Java8.equalPrefix(data, length, other.data, other.length);")
    return "\n" + "\n".join([
        member(f"{CLONE}::clone", part, f"@Override public {name} clone()", f"""var copy = new {name}(length);
        System.arraycopy(data, 0, copy.data, 0, length);
        copy.length = length;
        return copy;""", "Rust does not say what capacity the copy has; here it is the length"),
        member(f"{PARTIAL_EQ}::eq", part, f"public boolean eq({name} other)", same, "Rust compares with any type whose elements compare; here with the same vector type"),
        member(f"{PARTIAL_EQ}::ne", part, f"public boolean ne({name} other)", "return !eq(other);", "Rust compares with any type whose elements compare; here with the same vector type"),
        member(f"{DEFAULT}::default", part, f"public static {name} default_()", f"return new {name}();"),
        member(INTO, part, f"@Override public {into_class(t)} intoIter()", f"""var iterator = new {into_class(t)}(data, 0, length);
        data = new {c}[0];
        length = 0;
        return iterator;""", "Rust moves the vector into the iterator; here the vector is left empty"),
        # Rust's SpecFromIter (alloc/src/vec/spec_from_iter.rs, spec_from_iter_nested.rs): a
        # vec::IntoIter gives its buffer back when it has not advanced or holds at least half of it;
        # a TrustedLen iterator starts at with_capacity(upper); any other at
        # max(MIN_NON_ZERO_CAP, lower + 1) after its first item. Then extend. Adapters over a
        # vec::IntoIter collect in place (in_place_collect.rs) when the elements have the same size.
        member(FROM, part, f"public static <S extends Iterator<{w}, S>> {name} fromIter(IntoIterator<{w}, S> iter)", f"""S items = iter.intoIter();
        if (items instanceof {into_class(t)}) {{
            var into = ({into_class(t)}) items;
            int count = into.end - into.start;
            if (into.start == 0 || count >= into.data.length / 2) {{
                var vector = new {name}();
                vector.data = into.data;
                if (into.start != 0) System.arraycopy(into.data, into.start, into.data, 0, count);
                vector.length = count;
                into.start = into.end;
                return vector;
            }}
            var vector = new {name}();
            vector.extend(items);
            return vector;
        }}
        {in_place(t)}if (items.trustedLen()) {{
            Option<Long> upper = items.sizeHint()._1();
            if (upper.isNone()) throw new Panic("capacity overflow");
            var vector = withCapacity(upper.unwrap());
            vector.extend(items);
            return vector;
        }}
        Option<{w}> first = items.next();
        if (first.isNone()) return new {name}();
        long wanted = SizeHint.saturatingAdd(items.sizeHint()._0(), 1);
        var vector = withCapacity(Long.compareUnsigned(wanted, MIN_CAPACITY) < 0 ? MIN_CAPACITY : wanted);
        vector.data[vector.length++] = first.unwrap();
        vector.extend(items);
        return vector;""", COLLECTED),
        # Rust's SpecExtend (alloc/src/vec/spec_extend.rs): a TrustedLen iterator reserves its exact
        # length once (extend_trusted, vec/mod.rs 3924-3953; vec::IntoIter and slice::Iter append
        # their slice, which reserves the same); any other reserves lower + 1 of size_hint each time
        # the vector is full (extend_desugared, 3897-3919).
        member(EXTEND, part, f"public <S extends Iterator<{w}, S>> void extend(IntoIterator<{w}, S> iter)", f"""S items = iter.intoIter();
        if (items.trustedLen()) {{
            Option<Long> upper = items.sizeHint()._1();
            if (upper.isNone()) throw new Panic("capacity overflow");
            reserve(upper.unwrap());
            for (Option<{w}> item = items.next(); item.isSome(); item = items.next()) data[length++] = item.unwrap();
            return;
        }}
        for (Option<{w}> item = items.next(); item.isSome(); item = items.next()) {{
            if (length == data.length) reserve(SizeHint.saturatingAdd(items.sizeHint()._0(), 1));
            data[length++] = item.unwrap();
        }}""", EXTENDED),
    ])


DEQUE_COLLECTED = ("the capacity and head are Rust's: a vec::IntoIter or a VecDeque's IntoIter gives its buffer as it stands, "
                   "any other iterator is collected by Vec's from_iter, whose buffer becomes the deque's; Rust's TrustedLen is a test of the iterator here")
DEQUE_EXTENDED = ("the capacity and head are Rust's: one reservation for a TrustedLen iterator, else lower + 1 of size_hint "
                  "each time an item is taken while the deque is full or at the first item; Rust's TrustedLen is a test of the iterator here")


def deque_members(t):
    """The members of the VecDeque class that take an iterator; tools/generators/generate_deque.py puts them in the class."""
    name, c, w = "VecDeque" + t.java_class, t.carrier, t.wrapper
    part = f"VecDeque<{t.rust}>"
    return "\n" + "\n".join([
        f"""    /** The deque made of the buffer of a vec::IntoIter: Rust's into_vecdeque (vec/into_iter.rs 171-194). Not a Rust function. */
    private static {name} adopted({into_class(t)} into) {{
        var alive = into.asSlice();
        var deque = new {name}(0);
        deque.data = alive.data;
        deque.head = alive.offset;
        deque.length = alive.length;
        into.forgetRemainingElements();
        return deque;
    }}
""",
        # vec_deque/spec_from_iter.rs: a vec::IntoIter and a VecDeque's IntoIter give their buffer as
        # it stands (head where the elements left start); any other iterator goes through Vec's
        # from_iter and From<Vec>, which keeps the buffer with head 0 (vec_deque/mod.rs 3739-3753).
        member(FROM, part, f"public static <S extends Iterator<{w}, S>> {name} fromIter(IntoIterator<{w}, S> iter)", f"""S items = iter.intoIter();
        if (items instanceof {into_class(t)}) return adopted(({into_class(t)}) items);
        if (items instanceof VecDequeIntoIter && ((VecDequeIntoIter<?>) items).origin() instanceof {name}) {{
            var inner = ({name}) ((VecDequeIntoIter<?>) items).origin();
            var deque = new {name}(0);
            deque.data = inner.data;
            deque.head = inner.head;
            deque.length = inner.length;
            inner.data = new {c}[0];
            inner.head = 0;
            inner.length = 0;
            return deque;
        }}
        return adopted({vec_class(t)}.fromIter(items).intoIter());""", DEQUE_COLLECTED),
        # vec_deque/spec_extend.rs: a TrustedLen iterator (and vec::IntoIter, slice::Iter, which
        # reserve the same) reserves its length once; any other reserves lower + 1 of size_hint for
        # the first item and for each item taken while the deque is full.
        member(EXTEND, part, f"public <S extends Iterator<{w}, S>> void extend(IntoIterator<{w}, S> iter)", f"""S items = iter.intoIter();
        if (items.trustedLen()) {{
            Option<Long> upper = items.sizeHint()._1();
            if (upper.isNone()) throw new Panic("capacity overflow");
            reserve(upper.unwrap());
            for (Option<{w}> item = items.next(); item.isSome(); item = items.next()) {{
                data[physical(length)] = item.unwrap();
                length++;
            }}
            return;
        }}
        for (Option<{w}> item = items.next(); item.isSome(); item = items.next()) {{
            reserve(SizeHint.saturatingAdd(items.sizeHint()._0(), 1));
            data[physical(length)] = item.unwrap();
            length++;
            while (length < data.length) {{
                Option<{w}> next = items.next();
                if (next.isNone()) return;
                data[physical(length)] = next.unwrap();
                length++;
            }}
        }}""", DEQUE_EXTENDED),
    ])


# Rust's String as Extend and FromIterator (alloc/src/string.rs 2366-2577). Java cannot overload on the
# item type, so each implementation has its own name. (Rust item, Java item, name suffix, push.)
STRING_ITEMS = (("char", "Integer", "", "push(item.unwrap())"), ("&str", "String", "Str", "pushStr(item.unwrap())"),
                ("String", "RustString", "String", "pushStr(item.unwrap().asStr())"))
STRING_NAMED = "one Java name for each implementation of the trait: the item type is in the name"


def string_members():
    """The members of RustString that take an iterator; tools/generators/generate_vec.py puts them in the class."""
    members = []
    for rust, java, suffix, push in STRING_ITEMS:
        generic = f"<S extends Iterator<{java}, S>>"
        named = "" if not suffix else STRING_NAMED
        # Extend<char> reserves the lower bound of size_hint once, then pushes (2467-2486); &char is
        # the same Java method. Extend<&str> and Extend<String> push each (2506-2564).
        reserve = "reserve(items.sizeHint()._0());\n        " if rust == "char" else ""
        members.append(member(EXTEND, "String", f"public {generic} void extend{suffix}(IntoIterator<{java}, S> iter)", f"""S items = iter.intoIter();
        {reserve}for (Option<{java}> item = items.next(); item.isSome(); item = items.next()) {push};""",
                              "; ".join(filter(None, [named, "a Rust char is an int code point" if rust == "char" else ""]))).replace(
            'part = "String"', f'part = "String", instance = "Extend<{rust}>"'))
        # FromIterator<String> starts from the first string (2396-2411); the others from String::new.
        body = (f"""S items = iter.intoIter();
        Option<RustString> first = items.next();
        if (first.isNone()) return new RustString(0);
        RustString buffer = first.unwrap();
        buffer.extendString(items);
        return buffer;""" if rust == "String" else f"""RustString buffer = new RustString(0);
        buffer.extend{suffix}(iter);
        return buffer;""")
        note = "; ".join(filter(None, [named, "the first string is the result, as Rust moves it" if rust == "String" else "",
                                       "a Rust char is an int code point" if rust == "char" else ""]))
        members.append(member(FROM, "String", f"public static {generic} RustString fromIter{suffix}(IntoIterator<{java}, S> iter)", body, note).replace(
            'part = "String"', f'part = "String", instance = "FromIterator<{rust}>"'))
    return "\n" + "\n".join(members)


# ---- native form -----------------------------------------------------------------------------

def carrier(t):
    return families.CARRIER[t.carrier][0]


# Functions shared by every class: (table name, Rust function name, source).
SHARED = [
    ("<max>", "__rjc_iterator_max", families.wrapper("__rjc_iterator_max", ["I: Iterator<Item: RjcItem + Ord>"], ["a0: I"],
                                                     "Option<<I::Item as RjcItem>::Java>", "<I::Item as RjcItem>::greatest(a0, |item| RjcItem::java(item))", True)),
    ("<min>", "__rjc_iterator_min", families.wrapper("__rjc_iterator_min", ["I: Iterator<Item: RjcItem + Ord>"], ["a0: I"],
                                                     "Option<<I::Item as RjcItem>::Java>", "<I::Item as RjcItem>::least(a0, |item| RjcItem::java(item))", True)),
    ("<range_is_empty>", "__rjc_range_is_empty",
     families.wrapper("__rjc_range_is_empty", ["T: PartialOrd"], ["a0: &core::ops::Range<T>"], "bool", "a0.is_empty()", False)),
    ("<range_inclusive_is_empty>", "__rjc_rangeinclusive_is_empty",
     families.wrapper("__rjc_rangeinclusive_is_empty", ["T: PartialOrd"], ["a0: &core::ops::RangeInclusive<T>"], "bool",
                      "a0.is_empty()", False)),
    ("<clone>", "__rjc_clone", families.wrapper("__rjc_clone", ["T: Clone"], ["a0: &T"], "T", "a0.clone()", False)),
    ("<eq>", "__rjc_eq", families.wrapper("__rjc_eq", ["T: PartialEq"], ["a0: &T", "a1: &T"], "bool", "*a0 == *a1", False)),
    ("<ne>", "__rjc_ne", families.wrapper("__rjc_ne", ["T: PartialEq"], ["a0: &T", "a1: &T"], "bool", "*a0 != *a1", False)),
    ("<len>", "__rjc_exact_len", families.wrapper("__rjc_exact_len", ["I: ExactSizeIterator"], ["a0: &I"], "i64", "a0.len() as i64", False)),
    ("<vec_into_iter>", "__rjc_vec_into_iter",
     families.wrapper("__rjc_vec_into_iter", ["T"], ["a0: Vec<T>"], "std::vec::IntoIter<T>", "a0.into_iter()", False)),
]
# Java method -> (parameters, moves, the generic function of tools/generators/generate_iter.py or of SHARED).
RANGE_NATIVE = {"next": (0, False, "__rjc_iterator_next"), "nth": (1, False, "__rjc_iterator_nth"),
                "count": (0, True, "__rjc_iterator_count"), "last": (0, True, "__rjc_iterator_last"),
                "nextBack": (0, False, "__rjc_doubleendediterator_nextback"), "nthBack": (1, False, "__rjc_doubleendediterator_nthback"),
                "max": (0, True, "__rjc_iterator_max"), "min": (0, True, "__rjc_iterator_min")}
INTO_NATIVE = {name: RANGE_NATIVE[name] for name in ("next", "nextBack", "max", "min")}
# Iterator's order functions, which these classes declare for their element type: Rust's own,
# by the items' Rust order (generate_iter.NATIVE_ITERATOR); both iterators are moved, as in Rust.
ORDER_NATIVE = {"partialCmp": 1, "cmp": 1, "lt": 1, "le": 1, "gt": 1, "ge": 1, "isSorted": 0}


# RangeInclusive's bounds (core/src/ops/range.rs) and IntoIter's view of what it has left
# (alloc/src/vec/into_iter.rs): Rust's own, the bound crossing as its Java carrier.
BOUND_ROWS = {
    "start": (0, False, "__rjc_rangeinclusive_start", ["T: RjcItem + Copy"], ["a0: &core::ops::RangeInclusive<T>"],
              "T::Java", "RjcItem::java(*a0.start())"),
    "end": (0, False, "__rjc_rangeinclusive_end", ["T: RjcItem + Copy"], ["a0: &core::ops::RangeInclusive<T>"],
            "T::Java", "RjcItem::java(*a0.end())"),
    "intoInner": (0, True, "__rjc_rangeinclusive_into_inner", ["T: RjcItem"], ["a0: core::ops::RangeInclusive<T>"],
                  "(T::Java, T::Java)", "{ let (start, end) = a0.into_inner(); (RjcItem::java(start), RjcItem::java(end)) }"),
}
VIEW_ROWS = {
    "asSlice": ("__rjc_vec_into_iter_as_slice", "&[T]", "a0.as_slice()"),
    "asMutSlice": ("__rjc_vec_into_iter_as_mut_slice", "&mut [T]", "a0.as_mut_slice()"),
}


# Range's public fields, which Java reads through methods: what is left of a range that was iterated.
FIELD_ROWS = {name: (f"__rjc_range_{name}", families.wrapper(f"__rjc_range_{name}", ["T: RjcItem + Copy"], ["a0: &core::ops::Range<T>"],
                                                             "T::Java", f"RjcItem::java(a0.{name})", False)) for name in ("start", "end")}


def field_rows(owner, first):
    return [families.Row(owner, name, 0, True, False, rust, source if first else "") for name, (rust, source) in FIELD_ROWS.items()]


def collect_rows(owner, path, t):
    """fromIter and extend of a Vec or a VecDeque: Rust's own, over the items' Java values.

    The items pass through a Map, which hides a bare vec::IntoIter or VecDeque from the rule Rust has
    for it (the same buffer). `fromIter<own>` takes those as they are; the compiler picks it by the
    argument's type (RustKernelEmitter.ownBuffer)."""
    java, rust = carrier(t), t.rust
    cast = "" if java == rust else f" as {rust}"
    lower = owner.rsplit(".", 1)[-1].lower()
    items = f"I: IntoIterator<Item: RjcItem<Java = {java}>>"
    extend, collect = f"__rjc_{lower}_extend", f"__rjc_{lower}_from_iter"
    source = path.split("<")[0]
    return [families.Row(owner, "fromIter", 1, False, True, collect, f"""#[inline]
fn {collect}<{items}>(a0: I) -> Result<{path}, JavaFault> {{
    let a0 = a0.into_iter();
    __rjc_catch(move || {source}::from_iter(a0.map(|item| RjcItem::java(item){cast})))
}}
""", True),
            families.Row(owner, "fromIter<own>", 1, False, True, f"{collect}_own", families.wrapper(
                f"{collect}_own", [f"I: IntoIterator<Item = {rust}>"], ["a0: I"], path, f"{source}::from_iter(a0)", True), True),
            families.Row(owner, "extend", 1, True, True, extend, f"""#[inline]
fn {extend}<{items}>(a0: &mut {path}, a1: I) -> Result<(), JavaFault> {{
    let a1 = a1.into_iter();
    __rjc_catch(move || a0.extend(a1.map(|item| RjcItem::java(item){cast})))
}}
""", "rest")]


def string_rows():
    """String's Extend and FromIterator. A char is the int of its code point, refused when it is none."""
    rows = []
    char = 'char::from_u32(RjcItem::java(item) as u32).expect("the int is not a Unicode scalar value")'
    for rust, _, suffix, _ in STRING_ITEMS:
        generics = [["I: IntoIterator<Item: RjcItem<Java = i32>>"], ["'a", "I: IntoIterator<Item = &'a str>"], ["I: IntoIterator<Item = String>"]][
            ["char", "&str", "String"].index(rust)]
        items = f".into_iter().map(|item| {char})" if rust == "char" else ""
        name = f"__rjc_rust_string_{{}}{'_' + suffix.lower() if suffix else ''}"
        extend, collect = name.format("extend"), name.format("from_iter")
        rows.append(families.Row("dev.rjc.rust.RustString", f"extend{suffix}", 1, True, True, extend, families.wrapper(
            extend, generics, ["a0: &mut String", "a1: I"], "()", f"a0.extend(a1{items})", True), "rest"))
        rows.append(families.Row("dev.rjc.rust.RustString", f"fromIter{suffix}", 1, False, True, collect, families.wrapper(
            collect, generics, ["a0: I"], "String", f"String::from_iter(a0{items})", True), True))
    return rows


def bound_rows(owner, first):
    return [families.Row(owner, name, parameters, True, False, rust,
                         families.wrapper(rust, generics, inputs, result, body, False) if first else "", moves)
            for name, (parameters, moves, rust, generics, inputs, result, body) in BOUND_ROWS.items()]


def view_rows(owner, first):
    return [families.Row(owner, name, 0, True, False, rust,
                         families.wrapper(rust, ["T"], ["a0: &mut std::vec::IntoIter<T>"], result, body, False) if first else "")
            for name, (rust, result, body) in VIEW_ROWS.items()]


def order_rows(owner, floating):
    return [families.Row(owner, name, parameters, True, True, f"__rjc_iterator_{name.lower()}", "", True)
            for name, parameters in ORDER_NATIVE.items() if not (floating and name == "cmp")]


def trait_rows(t, inclusive):
    java, rust = carrier(t), t.rust
    cast = "" if java == rust else f" as {rust}"
    kind = "RangeInclusive" if inclusive else "Range"
    name = inclusive_class(t) if inclusive else range_class(t)
    owner, lower = f"dev.rjc.rust.{name}", name.lower()
    rows = [families.Row(owner, "clone", 0, True, False, "__rjc_clone", ""),
            families.Row(owner, "eq", 1, True, False, "__rjc_eq", ""), families.Row(owner, "ne", 1, True, False, "__rjc_ne", ""),
            families.Row(owner, "contains", 1, True, False, f"__rjc_{lower}_contains", families.wrapper(
                f"__rjc_{lower}_contains", [], [f"a0: &core::ops::{kind}<{rust}>", f"a1: {java}"], "bool", f"a0.contains(&(a1{cast}))", False))]
    if rust in EXACT[inclusive]:
        rows.append(families.Row(owner, "len", 0, True, False, "__rjc_exact_len", ""))
    if not inclusive:
        rows.append(families.Row(owner, "default_", 0, False, False, f"__rjc_{lower}_default", families.wrapper(
            f"__rjc_{lower}_default", [], [], f"core::ops::Range<{rust}>", "Default::default()", False)))
    return rows


def native_rows():
    rows = []
    for t in families.ELEMENTS:
        java, rust = carrier(t), t.rust
        cast = "" if java == rust else f" as {rust}"
        if not families.is_float(t):
            owner = f"dev.rjc.rust.{range_class(t)}"
            new = f"__rjc_{range_class(t).lower()}_new"
            rows.append(families.Row(owner, "<init>", 2, False, False, new, families.wrapper(
                new, [], [f"a0: {java}", f"a1: {java}"], f"core::ops::Range<{rust}>", f"(a0{cast})..(a1{cast})", False)))
            rows.append(families.Row(owner, "isEmpty", 0, True, False, "__rjc_range_is_empty", ""))
            rows += trait_rows(t, False)
            for name, (parameters, moves, function) in RANGE_NATIVE.items():
                rows.append(families.Row(owner, name, parameters, True, True, function, "", moves))
            owner = f"dev.rjc.rust.{inclusive_class(t)}"
            new = f"__rjc_{inclusive_class(t).lower()}_new"
            rows.append(families.Row(owner, "<init>", 2, False, False, new, families.wrapper(
                new, [], [f"a0: {java}", f"a1: {java}"], f"core::ops::RangeInclusive<{rust}>", f"(a0{cast})..=(a1{cast})", False)))
            rows.append(families.Row(owner, "isEmpty", 0, True, False, "__rjc_rangeinclusive_is_empty", ""))
            rows += trait_rows(t, True)
            for name, (parameters, moves, function) in RANGE_NATIVE.items():
                rows.append(families.Row(owner, name, parameters, True, True, function, "", moves))
            rows += field_rows(f"dev.rjc.rust.{range_class(t)}", not any(row.rust_name == "__rjc_range_start" for row in rows))
            rows += order_rows(f"dev.rjc.rust.{range_class(t)}", False) + order_rows(owner, False)
            rows += bound_rows(owner, not any(row.rust_name == "__rjc_rangeinclusive_start" for row in rows))
        rows += order_rows(f"dev.rjc.rust.{into_class(t)}", families.is_float(t))
        rows += view_rows(f"dev.rjc.rust.{into_class(t)}", not any(row.rust_name == "__rjc_vec_into_iter_as_slice" for row in rows))
        rows += order_rows(f"dev.rjc.rust.Iter{t.java_class}", families.is_float(t))
        # A shared slice as an IntoIterator: the function of iter().
        rows.append(families.Row(f"dev.rjc.rust.Slice{t.java_class}", "intoIter", 0, True, True,
                                 f"__rjc_slice{t.java_class.lower()}_iter", ""))
        for name, (parameters, moves, function) in INTO_NATIVE.items():
            if families.is_float(t) and name in ("max", "min"):
                continue
            rows.append(families.Row(f"dev.rjc.rust.{into_class(t)}", name, parameters, True, True, function, "", moves))
        vec = f"dev.rjc.rust.{vec_class(t)}"
        rows.append(families.Row(vec, "clone", 0, True, False, "__rjc_clone", ""))
        rows.append(families.Row(vec, "eq", 1, True, False, "__rjc_eq", ""))
        rows.append(families.Row(vec, "ne", 1, True, False, "__rjc_ne", ""))
        rows.append(families.Row(vec, "default_", 0, False, False, f"__rjc_{vec_class(t).lower()}_default", families.wrapper(
            f"__rjc_{vec_class(t).lower()}_default", [], [], f"Vec<{rust}>", "Vec::new()", False)))
        rows.append(families.Row(vec, "intoIter", 0, True, False, "__rjc_vec_into_iter", "", True))
        # Rust's own functions, so the capacity is Rust's: Map keeps TrustedLen and is
        # InPlaceIterable, so adapters over a vec::IntoIter collect in place as on the JVM.
        # A panic of the iterator, or Rust's capacity overflow, is a fault.
        rows += collect_rows(vec, f"Vec<{rust}>", t)
        rows += collect_rows(f"dev.rjc.rust.VecDeque{t.java_class}", f"std::collections::VecDeque<{rust}>", t)
    for t in families.ELEMENTS:
        java, rust = carrier(t), t.rust
        cast = "" if java == rust else f" as {java}"
        for name in ("sum", "product"):
            function = f"__rjc_{name}_{rust}"
            for owner in ((into_class(t), "Iter" + t.java_class) if families.is_float(t)
                          else (range_class(t), inclusive_class(t), into_class(t), "Iter" + t.java_class)):
                rows.append(families.Row(f"dev.rjc.rust.{owner}", name, 0, True, True, function, "", True))
            rows.append(families.Row("dev.rjc.rust.Iterator", f"<{name}_{rust}>", -2, False, False, function, f"""#[inline]
fn {function}<I: Iterator>(a0: I) -> Result<{java}, JavaFault> where {rust}: core::iter::{name.capitalize()}<I::Item> {{
    __rjc_catch(move || a0.{name}::<{rust}>(){cast})
}}
"""))
    rows += string_rows()
    for name, function, source in SHARED:
        rows.append(families.Row("dev.rjc.rust.Iterator", name, -2, False, False, function, source))
    return rows


def native_types():
    types = []
    for t in families.ELEMENTS:
        if not families.is_float(t):
            types.append((f"dev.rjc.rust.{range_class(t)}", (f"core::ops::Range<{t.rust}>", "0..0", "owned")))
            types.append((f"dev.rjc.rust.{inclusive_class(t)}", (f"core::ops::RangeInclusive<{t.rust}>",
                                                                 f"core::ops::RangeInclusive::<{t.rust}>::new(1, 0)", "owned")))
        types.append((f"dev.rjc.rust.{into_class(t)}", (f"std::vec::IntoIter<{t.rust}>", f"Vec::<{t.rust}>::new().into_iter()", "owned")))
    return tuple(types)


# ---- the test: the same calls in Rust and in Java --------------------------------------------

def bounds(t):
    low, high = (-(1 << (t.width - 1)), (1 << (t.width - 1)) - 1) if t.signed else (0, t.mask)
    values = {low, low + 1, 0, 1, 3, 10, high - 1, high} | ({-1, -3} if t.signed else set())
    return sorted(value for value in values if low <= value <= high), low, high


def pairs(t):
    if families.is_float(t):
        return []           # a range of floats is not an iterator
    values, _, _ = bounds(t)
    return [(start, end) for start in values for end in values]


def small(t):
    return [(start, end) for start, end in pairs(t) if end - start <= 12]


# Operations that need an integer element: a total order, %, ^.
INTEGER_DATA_OPS = ("intomax", "intomin", "fromfilter", "zipslice", "slicecmpord", "intocmpord")
# The String cases do not depend on the element type: one type runs them.
STRING_DATA_OPS = ("stringextend", "stringfrom")


# In-place collect into another element type: the same size keeps the buffer (a new Java array where
# the Java types differ), another size (i16 to i64) takes Rust's other from_iter rule.
CROSS = {"i32": ("f32", "(float) (int) e"), "f32": ("i32", "(int) (float) e"), "i64": ("f64", "(double) (long) e"),
         "f64": ("i64", "(long) (double) e"), "u32": ("i32", "e"), "i16": ("i64", "(long) (short) e")}


def cross_op(t):
    partner, cast = CROSS[t.rust]
    other = vec_class(families.ELEMENT[partner])
    return ("inplacecross", f'{{ let mut w = v.clone(); w.reserve(5); let x: Vec<{partner}> = w.into_iter().map(|e| e as {partner}).collect(); '
                            f'format!("{{:?}} {{}}", x, x.capacity()) }}',
            f'var w = v.clone(); w.reserve(5L); var x = {other}.fromIter(w.intoIter().map(e -> {cast})); yield x + " " + x.capacity();')


def data_ops(t):
    return [op for op in DATA_OPS if not (families.is_float(t) and op[0] in INTEGER_DATA_OPS)
            and not (t.rust != "i32" and op[0] in STRING_DATA_OPS)] + ([cross_op(t)] if t.rust in CROSS else [])


def data(t):
    if families.is_float(t):
        return [[], [5], [3, 1, 2, 2], [1.5, "NaN", -0.0, 2.5], [-0.0, 0.0]]
    _, low, high = bounds(t)
    return [[], [5], [3, 1, 2, 2], [high, low, 1, high]]


DEBUG = 'format!("{:?}", PIPE)'
JOINED = 'PIPE.map(|v| format!("{:?}", v)).collect::<Vec<_>>().join(";")'
# (name, Rust expression, Java expression). `r` is a fresh range, `d` a slice, `v` a fresh Vec of d.
# In Java SHOW is the type's function for an Option, DRAIN the one that reads an iterator to its end.
RANGE_OPS = [
    ("ends", 'format!("{:?} {:?} {:?} {:?}", r.next(), r.next_back(), r.next(), r)',
     'SHOW(r.next()) + " " + SHOW(r.nextBack()) + " " + SHOW(r.next()) + " " + r'),
] + [(f"nth{n}", f'format!("{{:?}} {{:?}}", r.nth({n}), r)', f'SHOW(r.nth({n}L)) + " " + r') for n in (0, 2, 300)] + [
    (f"nthback{n}", f'format!("{{:?}} {{:?}}", r.nth_back({n}), r)', f'SHOW(r.nthBack({n}L)) + " " + r') for n in (0, 2, 300)] + [
    ("count", DEBUG.replace("PIPE", "r.count()"), "Long.toUnsignedString(r.count())"),
    ("last", DEBUG.replace("PIPE", "r.last()"), "SHOW(r.last())"),
    ("max", DEBUG.replace("PIPE", "r.max()"), "SHOW(r.max())"),
    ("min", DEBUG.replace("PIPE", "r.min()"), "SHOW(r.min())"),
    ("empty", DEBUG.replace("PIPE", "r.is_empty()"), "String.valueOf(r.isEmpty())"),
]
TRAIT_OPS = [
    ("clone", '{ r.next(); let mut c = r.clone(); let same = r == c; c.next_back(); format!("{:?} {:?} {} {} {}", r, c, same, r == c, r != c) }',
     'r.next(); var c = r.clone(); boolean same = r.eq(c); c.nextBack(); yield r + " " + c + " " + same + " " + r.eq(c) + " " + r.ne(c);'),
    ("contains", '{ let a = r.contains(&start); let b = r.contains(&end); let c = r.contains(&0); r.next_back(); let d = r.contains(&end); '
                 'r.nth(300); format!("{} {} {} {} {} {}", a, b, c, d, r.contains(&start), r.contains(&end)) }',
     'boolean a = r.contains(start), b = r.contains(end), c = r.contains(({c}) 0); r.nextBack(); boolean d = r.contains(end); '
     'r.nth(300L); yield a + " " + b + " " + c + " " + d + " " + r.contains(start) + " " + r.contains(end);'),
]
HINT_OP = ("hint", '{ let a = r.size_hint(); r.next(); r.next_back(); format!("{:?} {:?}", a, r.size_hint()) }',
           'String a = SizeHint.debug(r.sizeHint()); r.next(); r.nextBack(); yield a + " " + SizeHint.debug(r.sizeHint());')
LEN_OP = ("len", '{ let a = r.len(); r.next(); r.next_back(); format!("{} {}", a, r.len()) }',
          'long a = r.len(); r.next(); r.nextBack(); yield Long.toUnsignedString(a) + " " + Long.toUnsignedString(r.len());')
DEFAULT_OP = ("default", '{ r = Default::default(); format!("{:?}", r) }', "RANGE.default_().toString()")


def range_ops(t, inclusive):
    """The operations tested on the ranges of one integer type, as start..end or as start..=end."""
    return (RANGE_OPS + TRAIT_OPS + [HINT_OP] + ([LEN_OP] if t.rust in EXACT[inclusive] else []) + ([] if inclusive else [DEFAULT_OP]))


SMALL_OPS = [
    ("drain", JOINED.replace("PIPE", "r"), "DRAIN(r)"),
    ("rev", JOINED.replace("PIPE", "r.rev()"), "DRAIN(r.rev())"),
    ("steps", JOINED.replace("PIPE", "r.skip(1).step_by(2)"), "DRAIN(r.skip(1L).stepBy(2L))"),
    ("collect", '{ let w = Vec::from_iter(r); format!("{:?} {}", w, w.capacity()) }', 'var w = VEC.fromIter(r); yield w + " " + w.capacity();'),
    ("sum", 'format!("{:?}", r.sum::<TYPE>())', "TEXT(r.sum())"),
    ("product", 'format!("{:?}", r.product::<TYPE>())', "TEXT(r.product())"),
    ("order", '{ let a = r.clone().partial_cmp(r.clone().rev()); let b = r.clone().cmp(r.clone().skip(2)); '
              'let c = r.clone().lt(r.clone().skip(1)); let e = r.clone().ge(r.clone().rev()); '
              'format!("{:?} {:?} {:?} {:?} {:?}", a, b, c, e, r.is_sorted()) }',
     'ordered(r.clone().partialCmp(r.clone().rev())) + " " + r.clone().cmp(r.clone().skip(2L)) + " " + r.clone().lt(r.clone().skip(1L)) '
     '+ " " + r.clone().ge(r.clone().rev()) + " " + r.isSorted()'),
]
DATA_OPS = [
    ("into", JOINED.replace("PIPE", "v.into_iter()"), "DRAIN(v.intoIter())"),
    ("intorev", JOINED.replace("PIPE", "v.into_iter().rev()"), "DRAIN(v.intoIter().rev())"),
    ("intomax", DEBUG.replace("PIPE", "v.into_iter().max()"), "SHOW(v.intoIter().max())"),
    ("intomin", DEBUG.replace("PIPE", "v.into_iter().min()"), "SHOW(v.intoIter().min())"),
    ("intomid", '{ let mut it = v.into_iter(); let a = it.next(); let b = it.next_back(); format!("{:?} {:?} {:?}", a, b, it.count()) }',
     "mid(v.intoIter())"),
    ("intohint", '{ let mut it = v.into_iter(); let a = it.size_hint(); it.next(); it.next_back(); format!("{:?} {:?}", a, it.size_hint()) }',
     'var it = v.intoIter(); String a = SizeHint.debug(it.sizeHint()); it.next(); it.nextBack(); yield a + " " + SizeHint.debug(it.sizeHint());'),
    ("slicesum", 'format!("{:?}", d.iter().sum::<TYPE>())', "TEXT(SLICE.of(d).iter().sum())"),
    ("sliceproduct", 'format!("{:?}", d.iter().product::<TYPE>())', "TEXT(SLICE.of(d).iter().product())"),
    ("intosum", 'format!("{:?}", v.into_iter().sum::<TYPE>())', "TEXT(v.intoIter().sum())"),
    ("intoproduct", 'format!("{:?}", v.into_iter().product::<TYPE>())', "TEXT(v.intoIter().product())"),
    ("vecclone", '{ let mut c = v.clone(); c.push(1); let e = c.clone(); format!("{:?} {:?} {} {} {}", v, c, v == c, c == e, v != c) }',
     'var c = v.clone(); c.push(({c}) 1); var e = c.clone(); yield v + " " + c + " " + v.eq(c) + " " + c.eq(e) + " " + v.ne(c);'),
    ("vecdefault", 'format!("{:?} {}", Vec::<TYPE>::default(), Vec::<TYPE>::default().capacity())', 'VEC.default_() + " " + VEC.default_().capacity()'),
    ("fromslice", '{ let w = Vec::from_iter(d.iter().copied()); format!("{:?} {}", w, w.capacity()) }',
     'var w = VEC.fromIter(SLICE.of(d).iter()); yield w + " " + w.capacity();'),
    ("fromfilter", '{ let w = Vec::from_iter(d.iter().copied().filter(|v| v % 2 == 0)); format!("{:?} {}", w, w.capacity()) }',
     'var w = VEC.fromIter(SLICE.of(d).iter().filter(x -> x % 2 == 0)); yield w + " " + w.capacity();'),
    ("fromvec", '{ let w = Vec::from_iter(v); format!("{:?} {}", w, w.capacity()) }', 'var w = VEC.fromIter(v); yield w + " " + w.capacity();'),
    # A vec::IntoIter that has advanced: its buffer is kept while it holds at least half of it.
    ("fromadvanced", '{ let mut w = v.clone(); w.reserve(6); let mut it = w.into_iter(); it.next(); let w = Vec::from_iter(it); '
                     'format!("{:?} {}", w, w.capacity()) }',
     'var w = v.clone(); w.reserve(6L); var it = w.intoIter(); it.next(); var x = VEC.fromIter(it); yield x + " " + x.capacity();'),
    # In-place collect: adapters over a vec::IntoIter with spare capacity keep its buffer; a filter
    # would otherwise start at max(4, 1); enumerate and zip are in-place through their first iterator.
    ("inplace", '{ let mut w = v.clone(); w.reserve(7); let x: Vec<TYPE> = w.into_iter().skip(1).filter(|_| true).collect(); '
                'format!("{:?} {}", x, x.capacity()) }',
     'var w = v.clone(); w.reserve(7L); var x = VEC.fromIter(w.intoIter().skip(1L).filter(e -> true)); yield x + " " + x.capacity();'),
    ("inplacezip", '{ let mut w = v.clone(); w.reserve(3); let x: Vec<TYPE> = w.into_iter().enumerate().map(|(_, e)| e).zip(d.iter()).map(|(a, _)| a).collect(); '
                   'let mut u = v.clone(); u.reserve(2); let y: Vec<TYPE> = u.into_iter().take(1).collect(); '
                   'format!("{:?} {} {:?} {}", x, x.capacity(), y, y.capacity()) }',
     'var w = v.clone(); w.reserve(3L); var x = VEC.fromIter(w.intoIter().enumerate().map(p -> p._1()).zip(SLICE.of(d).iter()).map(p -> p._0())); '
     'var u = v.clone(); u.reserve(2L); var y = VEC.fromIter(u.intoIter().take(1L)); yield x + " " + x.capacity() + " " + y + " " + y.capacity();'),
    ("chainvec", JOINED.replace("PIPE", "d.iter().copied().chain(v)"), "DRAIN(SLICE.of(d).iter().copied().chain(v))"),
    ("zipslice", JOINED.replace("PIPE", "v.into_iter().zip(d).map(|(a, b)| a ^ *b)"),
     "DRAIN(v.intoIter().zip(SLICE.of(d)).map(pair -> ({c}) (pair._0() ^ pair._1())))"),
    # Against itself, a shorter and a reversed copy; for floats NaN has no order and -0.0 equals 0.0.
    ("slicecmp", '{ let a = d.iter().partial_cmp(d.iter()); let b = d.iter().partial_cmp(d.iter().skip(1)); '
                 'let c = d.iter().partial_cmp(d.iter().rev()); format!("{:?} {:?} {:?} {:?} {:?} {:?} {:?} {:?}", a, b, c, '
                 'd.iter().lt(d.iter().rev()), d.iter().le(d.iter().skip(1)), d.iter().gt(d.iter().rev()), d.iter().ge(d.iter()), '
                 'd.iter().is_sorted()) }',
     'ordered(SLICE.of(d).iter().partialCmp(SLICE.of(d).iter())) + " " + ordered(SLICE.of(d).iter().partialCmp(SLICE.of(d).iter().skip(1L))) '
     '+ " " + ordered(SLICE.of(d).iter().partialCmp(SLICE.of(d).iter().rev())) + " " + SLICE.of(d).iter().lt(SLICE.of(d).iter().rev()) '
     '+ " " + SLICE.of(d).iter().le(SLICE.of(d).iter().skip(1L)) + " " + SLICE.of(d).iter().gt(SLICE.of(d).iter().rev()) '
     '+ " " + SLICE.of(d).iter().ge(SLICE.of(d).iter()) + " " + SLICE.of(d).iter().isSorted()'),
    ("slicecmpord", 'format!("{:?} {:?}", d.iter().cmp(d.iter().rev()), d.iter().cmp(d.iter().skip(1)))',
     'SLICE.of(d).iter().cmp(SLICE.of(d).iter().rev()) + " " + SLICE.of(d).iter().cmp(SLICE.of(d).iter().skip(1L))'),
    ("intocmp", '{ let w = v.clone(); let a = v.clone().into_iter().partial_cmp(d.iter().copied().rev()); '
                'format!("{:?} {:?} {:?}", a, w.into_iter().ge(d.iter().copied().skip(1)), v.into_iter().is_sorted()) }',
     'var w = v.clone(); String a = ordered(v.clone().intoIter().partialCmp(SLICE.of(d).iter().rev())); '
     'yield a + " " + w.intoIter().ge(SLICE.of(d).iter().skip(1L)) + " " + v.intoIter().isSorted();'),
    ("intocmpord", 'format!("{:?}", v.into_iter().cmp(d.iter().copied().rev()))', 'v.intoIter().cmp(SLICE.of(d).iter().rev()).toString()'),
    ("extendslice", '{ let mut w = vec![1, 2]; w.extend(d); w.extend(v); format!("{:?} {} {}", w, w.len(), w.capacity()) }', "extendedBoth(d, v)"),
    ("extend", '{ let mut w = vec![1, 2]; w.extend(d.iter().copied()); w.extend(d.iter().rev().copied().take(2)); '
               'format!("{:?} {} {}", w, w.len(), w.capacity()) }', "extended(d)"),
    # Not TrustedLen: filter (lower 0), skip of a vec::IntoIter (no TrustedRandomAccess), and a chain
    # with one (lower from the rest); TrustedLen through skip of a slice iterator and zip.
    ("extendhint", '{ let mut w = vec![1, 2]; w.extend(d.iter().copied().filter(|_| true)); let a = w.capacity(); '
                   'w.extend(v.clone().into_iter().skip(1)); let b = w.capacity(); '
                   'w.extend(d.iter().copied().chain(d.iter().copied().filter(|_| true))); let c = w.capacity(); '
                   'w.extend(d.iter().skip(1).zip(d.iter()).map(|(a, _)| *a)); format!("{:?} {} {} {} {}", w, a, b, c, w.capacity()) }',
     "extendedHint(d, v)"),
    # VecDeque from a head moved to wrap: TrustedLen (copied slice iterator, a Vec, a slice), not
    # TrustedLen (filter: lower 0; skip of a vec::IntoIter: lower exact). from_iter: through Vec, from a
    # vec::IntoIter that has advanced (head kept), from a VecDeque's IntoIter (deque kept).
    ("dequeextend", '{ let mut w = std::collections::VecDeque::with_capacity(3); w.push_back(1 as TYPE); w.push_back(2 as TYPE); '
                    'w.push_back(3 as TYPE); w.pop_front(); w.push_back(4 as TYPE); let a = format!("{:?} {}", w.as_slices(), w.capacity()); '
                    'w.extend(d.iter().copied()); let b = format!("{:?} {}", w.as_slices(), w.capacity()); w.extend(d.iter().copied().filter(|_| true)); let c = format!("{:?} {}", w.as_slices(), w.capacity()); '
                    'w.extend(v.clone().into_iter().skip(1)); let e = format!("{:?} {}", w.as_slices(), w.capacity()); w.extend(v.clone()); let f = format!("{:?} {}", w.as_slices(), w.capacity()); w.extend(d); '
                    'format!("{} | {} | {} | {} | {} | {:?} {}", a, b, c, e, f, w.as_slices(), w.capacity()) }', "dequeExtended(d, v)"),
    # Room for one more, then an iterator whose lower bound after its first item is 2: Rust's deque
    # reserves lower + 1 at once and grows while it still has room (Vec would not).
    ("dequeearly", '{ let mut w = std::collections::VecDeque::with_capacity(4); w.push_back(1 as TYPE); w.push_back(2 as TYPE); '
                   'w.push_back(3 as TYPE); w.extend(v.clone().into_iter().skip(1)); format!("{:?} {}", w.as_slices(), w.capacity()) }',
     "dequeEarly(v)"),
    ("dequefrom", '{ let show = |w: &std::collections::VecDeque<TYPE>| format!("{:?} {}", w.as_slices(), w.capacity()); '
                  'let a = std::collections::VecDeque::from_iter(d.iter().copied()); '
                  'let b = std::collections::VecDeque::from_iter(d.iter().copied().filter(|_| true)); '
                  'let c = std::collections::VecDeque::from_iter(v.clone()); '
                  'let mut w = v.clone(); w.reserve(5); let mut it = w.into_iter(); it.next(); let e = std::collections::VecDeque::from_iter(it); '
                  'let mut q = std::collections::VecDeque::from_iter(v.clone()); q.push_front(9 as TYPE); q.push_back(8 as TYPE); '
                  'let mut qi = q.into_iter(); qi.next(); qi.next_back(); let f = std::collections::VecDeque::from_iter(qi); '
                  'format!("{} | {} | {} | {} | {}", show(&a), show(&b), show(&c), show(&e), show(&f)) }', "dequeFrom(d, v)"),
    # String: Extend<char> reserves the lower bound once; &str and String push each; one char by
    # reference (&char). FromIterator<String> keeps the first string's buffer.
    ("stringextend", '{ let mut s = String::with_capacity(2); s.push(\'a\'); s.extend(d.iter().map(|_| \'\\u{e9}\')); let a = s.capacity(); '
                     's.extend(d.iter().map(|_| \'\\u{20ac}\').filter(|_| true)); let b = s.capacity(); '
                     's.extend(d.iter().map(|_| "\\u{1f600}b")); let c = s.capacity(); '
                     's.extend(d.iter().map(|_| String::from("xy"))); s.extend([\'q\'].iter()); '
                     'format!("{} {} {} {} {}", s, a, b, c, s.capacity()) }', "stringExtended(d)"),
    ("stringfrom", '{ let a = String::from_iter(d.iter().map(|_| \'\\u{e9}\')); let b = String::from_iter(d.iter().map(|_| "ab")); '
                   'let c = String::from_iter(d.iter().map(|_| String::from("xyz"))); '
                   'format!("{} {} {} {} {} {}", a, a.capacity(), b, b.capacity(), c, c.capacity()) }', "stringFrom(d)"),
]


def cases():
    return sum(len(pairs(t)) * (len(range_ops(t, False)) + len(range_ops(t, True))) + 2 * len(small(t)) * len(SMALL_OPS)
               + len(data(t)) * len(data_ops(t)) for t in families.ELEMENTS)


def rust_program():
    code = ("#![allow(unused_parens, unused_mut, unused_variables, clippy::all)]\n"
            "use std::panic::{catch_unwind, AssertUnwindSafe};\n\nfn main() {\n    std::panic::set_hook(Box::new(|_| {}));\n")
    code += "".join(f"    sources_{t.rust}();\n" for t in families.ELEMENTS) + "}\n"
    for t in families.ELEMENTS:
        literal = lambda value: families.element_literal(t, value)
        listed = lambda found: ", ".join(f"({literal(start)}, {literal(end)})" for start, end in found)
        code += f"\n#[inline(never)]\nfn sources_{t.rust}() {{\n"
        for found, exclusive, inclusive in ((pairs(t), range_ops(t, False), range_ops(t, True)), (small(t), SMALL_OPS, SMALL_OPS)):
            if not found:
                continue
            code += f"    for (index, &(start, end)) in [{listed(found)}].iter().enumerate() {{\n"
            for name, rust, _ in exclusive:
                code += (f"        {{ let out = catch_unwind(AssertUnwindSafe(|| {{ let mut r: core::ops::Range<{t.rust}> = start..end; {rust} }}))"
                         f".unwrap_or_else(|_| String::from(\"panic\")); "
                         f"println!(\"{t.rust}|{name}\\t{{}}\\t{{}}\", index, out); }}\n")
            for name, rust, _ in inclusive:
                # start..=end; count panics for a range of every 64-bit value.
                code += (f"        {{ let out = catch_unwind(AssertUnwindSafe(|| {{ let mut r: core::ops::RangeInclusive<{t.rust}> = start..=end; {rust} }}))"
                         f".unwrap_or_else(|_| String::from(\"panic\")); println!(\"{t.rust}|to_{name}\\t{{}}\\t{{}}\", index, out); }}\n")
            code += "    }\n"
        rows = ", ".join("&[" + ", ".join(literal(value) for value in row) + "]" for row in data(t))
        code += f"    let rows: [&[{t.rust}]; {len(data(t))}] = [{rows}];\n    for (index, &d) in rows.iter().enumerate() {{\n"
        for name, rust, _ in data_ops(t):
            if families.is_float(t):
                rust = rust.replace("vec![1, 2]", "vec![1.0, 2.0]").replace("c.push(1)", "c.push(1.0)")
            code += (f"        {{ let out = catch_unwind(AssertUnwindSafe(|| {{ let v: Vec<{t.rust}> = d.to_vec(); {rust} }}))"
                     f".unwrap_or_else(|_| String::from(\"panic\")); "
                     f"println!(\"{t.rust}|{name}\\t{{}}\\t{{}}\", index, out); }}\n")
        code += "    }\n}\n"
        code = code.replace("TYPE", t.rust)
    return code


def test_class():
    methods, dispatch = "", ""
    for t in families.ELEMENTS:
        j, c, w = t.java_class, t.carrier, t.wrapper
        literal = lambda value: families.element_java(t, value)
        listed = lambda found: ", ".join("{" + ", ".join(literal(value) for value in row) + "}" for row in found)
        fill = lambda text: (text.replace("SHOW", f"show{j}").replace("DRAIN", f"drain{j}").replace("VEC", vec_class(t))
                             .replace("SLICE", "Slice" + j).replace("TEXT", f"text{j}"))
        arms = ""
        for found, exclusive, inclusive in (("PAIRS", range_ops(t, False), range_ops(t, True)), ("SMALL", SMALL_OPS, SMALL_OPS)):
            if families.is_float(t):
                break
            for prefix, ops, made in (("", exclusive, range_class(t)), ("to_", inclusive, inclusive_class(t))):
                for name, _, java in ops:
                    java = fill(java).replace("{c}", c).replace("RANGE", made)
                    arms += (f'            case "{prefix}{name}" -> {{ {c} start = {found}_{j}[index][0], end = {found}_{j}[index][1]; '
                             f"var r = new {made}(start, end); {java if 'yield ' in java else f'yield {java};'} }}\n")
        for name, _, java in data_ops(t):
            java = fill(java).replace("mid(", f"mid{j}(").replace("extended(", f"extended{j}(").replace("extendedBoth(", f"extendedBoth{j}(").replace("extendedHint(", f"extendedHint{j}(").replace("dequeExtended(", f"dequeExtended{j}(").replace("dequeFrom(", f"dequeFrom{j}(").replace("dequeEarly(", f"dequeEarly{j}(")
            java = java.replace("{c}", c)
            arms += (f'            case "{name}" -> {{ {c}[] d = DATA_{j}[index]; var v = {vec_class(t)}.fromIter(Slice{j}.of(d).iter()); '
                     f"{java if 'yield ' in java else f'yield {java};'} }}\n")
        dispatch += f'            case "{t.rust}" -> run{j}(operation, index);\n'
        methods += f"""
    private static final {c}[][] PAIRS_{j} = {{{listed(pairs(t))}}};
    private static final {c}[][] SMALL_{j} = {{{listed(small(t))}}};
    private static final {c}[][] DATA_{j} = {{{listed(data(t))}}};

    private static String run{j}(String operation, int index) {{
        return switch (operation) {{
{arms}            default -> throw new AssertionError("no generated operation " + operation);
        }};
    }}

    private static String text{j}({c} value) {{
        return String.valueOf({shown(t, "value")});
    }}

    private static String show{j}(Option<{w}> option) {{
        if (option.isNone()) return "None";
        {c} value = option.unwrap();
        return "Some(" + {shown(t, "value")} + ")";
    }}

    private static <S extends Iterator<{w}, S>> String drain{j}(S iterator) {{
        var out = new ArrayList<String>();
        for (Option<{w}> item = iterator.next(); item.isSome(); item = iterator.next()) {{
            {c} value = item.unwrap();
            out.add(String.valueOf({shown(t, "value")}));
        }}
        return String.join(";", out);
    }}

    private static String mid{j}({into_class(t)} iterator) {{
        String first = show{j}(iterator.next());
        String last = show{j}(iterator.nextBack());
        return first + " " + last + " " + iterator.count();
    }}

    /** Rust's vec![1, 2]: capacity 2. */
    private static {vec_class(t)} oneTwo{j}() {{
        var vector = {vec_class(t)}.withCapacity(2L);
        vector.push(({c}) 1);
        vector.push(({c}) 2);
        return vector;
    }}

    private static String extendedBoth{j}({c}[] d, {vec_class(t)} v) {{
        var vector = oneTwo{j}();
        vector.extend(Slice{j}.of(d));
        vector.extend(v);
        return vector + " " + vector.len() + " " + vector.capacity();
    }}

    private static String extended{j}({c}[] d) {{
        var vector = oneTwo{j}();
        vector.extend(Slice{j}.of(d).iter());
        vector.extend(Slice{j}.of(d).iter().rev().take(2L));
        return vector + " " + vector.len() + " " + vector.capacity();
    }}

    private static String extendedHint{j}({c}[] d, {vec_class(t)} v) {{
        var vector = oneTwo{j}();
        vector.extend(Slice{j}.of(d).iter().filter(x -> true));
        long a = vector.capacity();
        vector.extend(v.clone().intoIter().skip(1L));
        long b = vector.capacity();
        vector.extend(Slice{j}.of(d).iter().chain(Slice{j}.of(d).iter().filter(x -> true)));
        long c = vector.capacity();
        vector.extend(Slice{j}.of(d).iter().skip(1L).zip(Slice{j}.of(d).iter()).map(pair -> pair._0()));
        return vector + " " + a + " " + b + " " + c + " " + vector.capacity();
    }}

    private static String listed{j}(Slice{j} slice) {{
        var out = new ArrayList<String>();
        for (int index = 0; index < slice.length; index++) {{
            {c} value = slice.data[slice.offset + index];
            out.add(String.valueOf({shown(t, "value")}));
        }}
        return "[" + String.join(", ", out) + "]";
    }}

    /** Rust's format!("{{:?}} {{}}", w.as_slices(), w.capacity()). */
    private static String slices{j}(VecDeque{j} deque) {{
        var halves = deque.asSlices();
        return "(" + listed{j}(halves._0()) + ", " + listed{j}(halves._1()) + ") " + deque.capacity();
    }}

    private static String dequeExtended{j}({c}[] d, {vec_class(t)} v) {{
        var w = VecDeque{j}.withCapacity(3L);
        w.pushBack(({c}) 1);
        w.pushBack(({c}) 2);
        w.pushBack(({c}) 3);
        w.popFront();
        w.pushBack(({c}) 4);
        String a = slices{j}(w);
        w.extend(Slice{j}.of(d).iter());
        String b = slices{j}(w);
        w.extend(Slice{j}.of(d).iter().filter(x -> true));
        String c = slices{j}(w);
        w.extend(v.clone().intoIter().skip(1L));
        String e = slices{j}(w);
        w.extend(v.clone());
        String f = slices{j}(w);
        w.extend(Slice{j}.of(d));
        return a + " | " + b + " | " + c + " | " + e + " | " + f + " | " + slices{j}(w);
    }}

    private static String dequeEarly{j}({vec_class(t)} v) {{
        var w = VecDeque{j}.withCapacity(4L);
        w.pushBack(({c}) 1);
        w.pushBack(({c}) 2);
        w.pushBack(({c}) 3);
        w.extend(v.clone().intoIter().skip(1L));
        return slices{j}(w);
    }}

    private static String dequeFrom{j}({c}[] d, {vec_class(t)} v) {{
        var a = VecDeque{j}.fromIter(Slice{j}.of(d).iter());
        var b = VecDeque{j}.fromIter(Slice{j}.of(d).iter().filter(x -> true));
        var c = VecDeque{j}.fromIter(v.clone());
        var w = v.clone();
        w.reserve(5L);
        var it = w.intoIter();
        it.next();
        var e = VecDeque{j}.fromIter(it);
        var q = VecDeque{j}.fromIter(v.clone());
        q.pushFront(({c}) 9);
        q.pushBack(({c}) 8);
        var qi = q.intoIter();
        qi.next();
        qi.nextBack();
        var f = VecDeque{j}.fromIter(qi);
        return slices{j}(a) + " | " + slices{j}(b) + " | " + slices{j}(c) + " | " + slices{j}(e) + " | " + slices{j}(f);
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
 * Ranges, the iterator that owns a vector, and building a vector from an iterator, for every
 * integer type: each result is compared with the same call in Rust. Every range is tested as
 * {{@code start..end}} and as {{@code start..=end}}. The ranges include the edges
 * of the type and ranges that are empty or reversed. The expected values in rust-sources.tsv were
 * printed by a program compiled with rustc.
 */
class RustSourcesTest {{
    private static RustString xyz() {{
        var text = RustString.withCapacity(3L);
        text.pushStr("xyz");
        return text;
    }}

    private static String stringExtended(int[] d) {{
        var s = RustString.withCapacity(2L);
        s.push('a');
        s.extend(SliceI32.of(d).iter().map(x -> 0xE9));
        long a = s.capacity();
        s.extend(SliceI32.of(d).iter().map(x -> 0x20AC).filter(x -> true));
        long b = s.capacity();
        s.extendStr(SliceI32.of(d).iter().map(x -> "\\uD83D\\uDE00b"));
        long c = s.capacity();
        s.extendString(SliceI32.of(d).iter().map(x -> {{
            var text = RustString.withCapacity(2L);
            text.pushStr("xy");
            return text;
        }}));
        s.extend(Once.once((int) 'q'));
        return s + " " + a + " " + b + " " + c + " " + s.capacity();
    }}

    private static String stringFrom(int[] d) {{
        var a = RustString.fromIter(SliceI32.of(d).iter().map(x -> 0xE9));
        var b = RustString.fromIterStr(SliceI32.of(d).iter().map(x -> "ab"));
        var c = RustString.fromIterString(SliceI32.of(d).iter().map(x -> xyz()));
        return a + " " + a.capacity() + " " + b + " " + b.capacity() + " " + c + " " + c.capacity();
    }}

    @Test void everyRangeAndVectorIteratorAgreesWithRust() throws Exception {{
        int cases = 0;
        try (var reader = new BufferedReader(new InputStreamReader(
                RustSourcesTest.class.getResourceAsStream("rust-sources.tsv"), StandardCharsets.UTF_8))) {{
            for (String line = reader.readLine(); line != null; line = reader.readLine()) {{
                String[] fields = line.split("\\t", -1);
                String type = fields[0].substring(0, fields[0].indexOf('|'));
                String operation = fields[0].substring(fields[0].indexOf('|') + 1);
                int index = Integer.parseInt(fields[1]);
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

    /** An Option of an Ordering as Rust's Debug prints it. */
    private static String ordered(Option<Ordering> order) {{
        return order.isSome() ? "Some(" + order.unwrap() + ")" : "None";
    }}
{methods}}}
"""


class Generated:
    """Everything these rules produce, for tools/generate_families.py."""

    def __init__(self, items):
        for path in USED:
            if not families.usable(items, path):
                raise ValueError(f"{path} has a rule but is not a stable function on every packaged target")
        for path in (RANGE, INCLUSIVE, INTO_ITER):
            if items.get(path, {}).get("kind") != "struct":
                raise ValueError(f"{path} is not a struct of the snapshot")
        self.files, self.rust_types = {TEST: test_class()}, {}
        for t in families.ELEMENTS:
            self.files[JAVA / f"{into_class(t)}.java"] = into_file(t)
            self.rust_types[into_class(t)] = INTO_ITER
            if families.is_float(t):
                continue
            self.files[JAVA / f"{range_class(t)}.java"] = range_file(t)
            self.files[JAVA / f"{inclusive_class(t)}.java"] = inclusive_file(t)
            self.rust_types.update({range_class(t): RANGE, inclusive_class(t): INCLUSIVE})
        self.rules = len(USED)                  # one rule per Rust function, applied to each integer type
        # Range: is_empty and eight functions; RangeInclusive: new and those nine; IntoIter: four;
        # Vec: three; a shared slice: into_iter.
        # ... and Clone, eq, ne, contains for both ranges, len where exact, Default for Range.
        # ... and sum and product for the two ranges, IntoIter and the slice iterator.
        self.count = len(families.INTEGERS) * (9 + 10 + 4 + 3 + 1 + 4 + 4 + 1 + 8 + 4) + len(EXACT[False]) + len(EXACT[True])
        # A float type: IntoIter next and next_back, Vec's seven, the slice's into_iter, sum and product twice.
        self.count += len(families.FLOATS) * (2 + 7 + 1 + 4)
        # ... and the order functions on the same four classes (two for a float type, without cmp).
        self.count += len(families.INTEGERS) * 4 * len(ORDER_FUNCTIONS) + len(families.FLOATS) * 2 * (len(ORDER_FUNCTIONS) - 1)
        # ... and size_hint: of both ranges of each integer type and of every IntoIter.
        self.count += len(families.INTEGERS) * 2 + len(families.INTEGERS) + len(families.FLOATS)
        self.classes = len(self.rust_types)
        self.rows, self.types = native_rows(), native_types()

    def rust_program(self):
        return rust_program()
