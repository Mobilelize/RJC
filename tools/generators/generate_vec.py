"""Generate Rust's Vec<T> for every primitive element type, with tests against real Rust.

Java generics cannot hold primitives, so one generic Rust type becomes one Java class per element
type: Vec<i32> is VecI32. A rule gives the Java body of a Vec function once; the generator applies
it to every element type. As for the integer families, the Java signature comes from the signature
translator and the expected test values from a program compiled with rustc.

A Rust panic is a dev.rjc.rust.Panic on the JVM. The capacity follows Rust's growth rule, which the
differential test compares with the real Vec on every case.

Called by tools/generate_families.py; it has no command line of its own.
"""

import re

import generate_families as families
import generate_shrink
import generate_sources
import rust_signature

JAVA = families.JAVA
TEST = families.TEST.with_name("RustVecTest.java")
VECTORS = families.VECTORS.with_name("rust-vec.tsv")
VEC = "alloc::vec::Vec"

# Rust function -> Java body. {C} is the element carrier, {V} the class.
RULES = {
    "new": "this(0);",
    "with_capacity": "return new {V}(checked(capacity));",
    "len": "return length;",
    "capacity": "return data.length;",
    "is_empty": "return length == 0;",
    "push": "if (length == data.length) grow(length + 1L); data[length++] = value;",
    "pop": "return length == 0 ? Option.none() : Option.some(data[--length]);",
    "insert": """if (Long.compareUnsigned(index, length) > 0) throw new Panic("insertion index (is " + Long.toUnsignedString(index) + ") should be <= len (is " + length + ")");
        if (length == data.length) grow(length + 1L);
        System.arraycopy(data, (int) index, data, (int) index + 1, length - (int) index);
        data[(int) index] = element;
        length++;""",
    "remove": """if (Long.compareUnsigned(index, length) >= 0) throw new Panic("removal index (is " + Long.toUnsignedString(index) + ") should be < len (is " + length + ")");
        {C} value = data[(int) index];
        System.arraycopy(data, (int) index + 1, data, (int) index, length - (int) index - 1);
        length--;
        return value;""",
    "swap_remove": """if (Long.compareUnsigned(index, length) >= 0) throw new Panic("swap_remove index (is " + Long.toUnsignedString(index) + ") should be < len (is " + length + ")");
        {C} value = data[(int) index];
        data[(int) index] = data[--length];
        return value;""",
    "truncate": "if (Long.compareUnsigned(len, length) < 0) length = (int) len;",
    "clear": "length = 0;",
    "reserve": "if (Long.compareUnsigned(additional, data.length - length) > 0) grow(required(additional));",
    "reserve_exact": "if (Long.compareUnsigned(additional, data.length - length) > 0) data = Arrays.copyOf(data, checked(required(additional)));",
    "shrink_to_fit": "if (data.length > length) data = Arrays.copyOf(data, length);",
    "shrink_to": "if (Long.compareUnsigned(data.length, minCapacity) > 0) data = Arrays.copyOf(data, (int) Math.max(length, minCapacity));",
    "resize": """if (Long.compareUnsigned(newLen, length) > 0) {
            reserve(newLen - length);
            Arrays.fill(data, length, (int) newLen, value);
        }
        length = (int) newLen;""",
    "append": """if (other == this) throw new IllegalArgumentException("a vector cannot be appended to itself");
        reserve(other.length);
        System.arraycopy(other.data, 0, data, length, other.length);
        length += other.length;
        other.length = 0;""",
    "split_off": """if (Long.compareUnsigned(at, length) > 0) throw new Panic("`at` split index (is " + Long.toUnsignedString(at) + ") should be <= len (is " + length + ")");
        {V} tail = new {V}(length - (int) at);
        tail.length = tail.data.length;
        System.arraycopy(data, (int) at, tail.data, 0, tail.length);
        length = (int) at;
        return tail;""",
    "extend_from_slice": """reserve(other.length);
        System.arraycopy(other.data, other.offset, data, length, other.length);
        length += other.length;""",
    "as_slice": "return new {S}(data, 0, length);",
    "as_mut_slice": "return new {M}(data, 0, length);",
    "dedup": """if (length < 2) return;
        int kept = 1;
        for (int index = 1; index < length; index++) {
            if (data[index] != data[kept - 1]) data[kept++] = data[index];
        }
        length = kept;""",
    "retain": """int kept = 0;
        for (int index = 0; index < length; index++) {
            if (f.test(data[index])) data[kept++] = data[index];
        }
        length = kept;""",
}

# ---- native forms ---------------------------------------------------------------------------------
# Native code calls the real Vec function. Rust aborts the process when an allocation fails, so a
# function that may allocate first reserves with try_reserve, which reports the failure instead.
# try_reserve grows by the same rule as the function it precedes, so the capacity is unchanged.
# Rust function -> (additional elements, exact). a0 is the receiver.
RESERVE = {
    "push": ("1", False), "insert": ("1", False),
    "reserve": ("a1 as usize", False), "reserve_exact": ("a1 as usize", True),
    "resize": ("(a1 as usize).saturating_sub(a0.len())", False),
    "append": ("a1.len()", False),
    "extend_from_slice": ("a1.len()", False),
}
# Functions whose allocation is inside the std function, so the native form is written here from
# calls that cannot allocate after the reservation. The JVM tests pin the same results and capacities.
NATIVE_BODIES = {
    "with_capacity": "let mut vector = Vec::new();\n    __rjc_reserve(&mut vector, a0 as usize, true)?;\n    Ok(vector)",
    "split_off": ("let mut tail = Vec::new();\n    __rjc_reserve(&mut tail, a0.len().saturating_sub(a1 as usize), true)?;\n"
                  "    __rjc_catch(move || { tail.extend(a0.drain(a1 as usize..)); tail })"),
}
NATIVE_BODIES.update(generate_shrink.VEC_BODIES)
NOT_NATIVE = {}

# Test inputs. A vector state is written capacity:elements.
STATES = [("0:", 0, []), ("1:5", 1, [5]), ("3:1;2;3", 3, [1, 2, 3]), ("8:7;7;9", 8, [7, 7, 9])]
# A float vector also starts with values that do not equal themselves or equal another bit pattern.
FLOAT_STATES = [("6:NaN;NaN;-0.0;0.0;1.5", 6, ["NaN", "NaN", -0.0, 0.0, 1.5])]
DEBUG_VALUES = [1e16, 9.999999e15, 1e-4, 9.9e-5, 0.1, 0.3, 123456.789, 1e-7, 16777216.0, 2.5e-3, 1e21, 4.9e-324, 3.4e38]


def states(element):
    return STATES + (FLOAT_STATES if families.is_float(element) else [])

SIZES = [0, 1, 2, 3, 5, 9]
HUGE = [2 ** 63 - 1, 2 ** 64 - 1]     # shrink_to a capacity above the present one does nothing
SLICES = [[], [4], [4, 5, 6]]
PREDICATES = {"gt2": ("*x > TWO", "x > 2"), "even": ("*x % TWO == ZERO", "x % 2 == 0")}


# iter's result, whose walk class is native (tools/generators/generate_walks.py NATIVE_WALKS).
# The Rust type's allocator parameter is the global one, which Rust's default names.
ITERATOR_RESULT = re.compile(r"(?:alloc|std)::collections::(vec_deque|binary_heap|btree_set|hash_set|linked_list)::(Iter|IterMut|Range|Drain)<'_, T(?:, A)?>"
                             r"|(?:alloc|std)::collections::(btree_map|hash_map)::(Iter|IterMut|Keys|Values|ValuesMut|Range|Drain|Entry)<'_, K, V(?:, A)?>"
                             r"|(?:alloc|std)::vec::(Drain)<'_, T(?:, A)?>|(RangeMut)<'_, K, V>")
# The iterator of a set operation, which borrows both sets for one lifetime.
SET_OPERATION = re.compile(r"(?:alloc|std)::collections::(btree_set|hash_set)::(Union|Intersection|Difference|SymmetricDifference)<'a, T(?:, \w+)*>")
# try_reserve's result: in native code the Rust Result itself, its error a native TryReserveError.
TRY_RESERVE_RESULT = "core::result::Result<(), alloc::collections::TryReserveError>"


# extract_if's result, an iterator that holds the closure: Rust module -> the generic parameters
# between the element and the closure ({V} a map's value, {R} the range's type).
# Results that hold a map value itself, which the native form copies out of the map.
VALUE_READ = ("Option<&V>", "Option<(&K, &V)>")
EXTRACT_RESULT = re.compile(r"(?:alloc|std)::(vec|collections::(?:linked_list|hash_set|hash_map|btree_set|btree_map))::ExtractIf<'_, .*>")
EXTRACT_MIDDLE = {"vec": "", "collections::linked_list": "", "collections::hash_set": "",
                  "collections::hash_map": ", V", "collections::btree_set": ", {R}", "collections::btree_map": ", V, {R}"}
CLOSURE_BOUND = re.compile(r"(FnMut|FnOnce|Fn)\((.*)\)(?: -> (.+))?")
# A closure parameter of Rust's closure -> the Java function's parameter (`{C}` the element's carrier).
CLOSURE_INPUTS = {"&T": "{C}", "&K": "{C}", "&mut T": "&mut {C}", "&mut V": "&mut V", "char": "i32"}
CLOSURE_RESULTS = ("bool", "T", "core::cmp::Ordering")


def closure_shape(member, kind):
    """(trait, Rust parameters, result, more generic bounds) of a closure parameter whose every
    parameter and result has a native form, or None. Lifetimes are dropped: Rust infers them."""
    if kind.kind == "impl":
        bounds = kind.arguments
    elif kind.kind == "generic":
        bounds = member.signature.generics.get(kind.name, [])
    else:
        return None
    found = next((CLOSURE_BOUND.fullmatch(bound) for bound in bounds if CLOSURE_BOUND.fullmatch(bound)), None)
    if found is None:
        return None
    inputs = [re.sub(r"&'\w+ ", "&", part.strip()) for part in found.group(2).split(",") if part.strip()]
    result, more = found.group(3) or "()", []
    if result not in CLOSURE_RESULTS:
        # A generic result of the function's own, such as dedup_by_key's K: PartialEq.
        if result not in member.signature.generics:
            return None
        more.append(f"{result}: {' + '.join(member.signature.generics[result])}")
    if any(entry not in CLOSURE_INPUTS for entry in inputs):
        return None
    return found.group(1), inputs, result, more


def native_reason(member, not_native, parameters):
    """Why native code cannot call a collection function, or None: a reason given, or a parameter
    whose type has no native form here. A closure has one when each of its parameters and its
    result have (closure_shape)."""
    if member.name in not_native:
        return not_native[member.name]
    for _, kind in member.signature.parameters:
        if kind.text not in parameters and closure_shape(member, kind) is None:
            return f"parameter of type {kind.text}"
    return None


def closure_type(shape, element):
    """The Rust closure's own type as an impl, which a wrapper returning an iterator that holds it names."""
    trait, inputs, result, _ = shape
    given = [entry.replace("T", element).replace("K", element) for entry in inputs]
    return f"impl {trait}({', '.join(given)})" + ("" if result == "()" else f" -> {result.replace('T', element)}") + " + 'a"


def closure_argument(name, shape, element, carrier, held=False):
    """The Rust closure a wrapper passes to the std function, around the Java function `name`, and
    the bound of the Java function. Rust's closure gets &T or &mut T; Java's function gets the
    element's carrier, or a &mut of it (a Place), which goes back into the element afterwards."""
    trait, inputs, result, _ = shape
    given = [CLOSURE_INPUTS[entry].replace("{C}", carrier) for entry in inputs]
    produced = {"T": carrier}.get(result, result)
    bound = f"{trait}({', '.join(given)})" + ("" if result == "()" else f" -> {produced}")
    names, arguments, before, after = [], [], [], []
    for index, entry in enumerate(inputs):
        item = f"item{index}"
        names.append(item)
        if entry in ("&T", "&K"):
            arguments.append(f"*{item}" if carrier == element else f"*{item} as {carrier}")
        elif entry == "&mut T" and carrier != element:
            before.append(f"let mut held{index} = *{item} as {carrier};")
            arguments.append(f"&mut held{index}")
            after.append(f"*{item} = held{index} as {element};")
        elif entry == "char":
            arguments.append(f"{item} as i32")
        else:
            arguments.append(item)
    call = f"{name}({', '.join(arguments)})" + (f" as {element}" if result == "T" and carrier != element else "")
    if before:
        call = "{ " + " ".join(before) + f" let given = {call}; " + " ".join(after) + " given }"
    return f"{'move ' if held else ''}|{', '.join(names)}| {call}", bound + (" + 'a" if held else "")


PEEK_RESULT = re.compile(r"Option<(?:(?:alloc|std)::collections::binary_heap::)?PeekMut<'_, T(?:, A)?>>")


def splice_row(member, t):
    """Vec::splice. Rust's Splice replaces the range when it is dropped (vec/splice.rs 56-104). In
    native code that would run the replacement iterator's lambdas, and their faults, outside the
    call that catches them. So the wrapper takes the removed elements out and drops the Splice
    itself, as the Java class does: the result owns the removed elements and borrows nothing.
    Room for them is reserved before anything changes; a range outside the vector is left to
    Rust's own panic. Growth inside std is Vec::extend's (generate_sources.py)."""
    element, carrier = t.rust, families.CARRIER[t.carrier][0]
    cast = "" if carrier == element else f" as {element}"
    rust_name = f"__rjc_{member.java_class.lower()}_splice"
    source = (f"#[inline]\nfn {rust_name}<I: IntoIterator<Item: RjcItem<Java = {carrier}>>>(a0: &mut Vec<{element}>, "
              f"a1: (core::ops::Bound<i64>, core::ops::Bound<i64>), a2: I) -> Result<std::vec::IntoIter<{element}>, JavaFault> {{\n"
              f"    let range = (a1.0.map(|v| v as usize), a1.1.map(|v| v as usize));\n"
              f"    let mut removed: Vec<{element}> = Vec::new();\n"
              f"    __rjc_reserve(&mut removed, a0.get(range).map_or(0, |found| found.len()), true)?;\n"
              f"    __rjc_catch(move || {{\n"
              f"        let mut splice = a0.splice(range, a2.into_iter().map(|item| RjcItem::java(item){cast}));\n"
              f"        removed.extend(splice.by_ref());\n"
              f"        drop(splice);\n"
              f"        removed.into_iter()\n"
              f"    }})\n}}\n")
    return families.Row(f"dev.rjc.rust.{member.java_class}", "splice", 2, True, True, rust_name, source, "rest")


def native_row(member, t, rust_type, reserving, reserve, bodies, valued=False):
    """The native table entry of a function of an owned collection of primitives (Vec<T>,
    VecDeque<T>) and the Rust function native code calls. The collection is passed as Rust's
    receiver is, & or &mut (RustIntrinsic.shares tells the compiler which), or moved for self.

    A function that would allocate inside std, where a failed allocation aborts the process,
    first reserves by the growth rule the function uses (`reserve`: name -> (additional, exact);
    `reserving(additional, exact)` gives the Rust statement), or has a body of its own (`bodies`).
    {T} in either is the element type; {C} in a body is the type that carries an element across.

    A map (`valued`) has the primitive t as its key and the Java type parameter V as its value: the
    wrapper is generic in V, which rustc infers at the call from the native type of the Java type
    argument. Only a function that reads a value out of the map (VALUE_READ) needs V: Copy; get has a second
    form that lends a value that is not Copy (generate_traits.lent_gets).
    """
    element, short = t.rust, rust_type.rsplit("::", 1)[-1]
    collection = f"{rust_type}<{element}, V>" if valued else f"{rust_type}<{element}>"
    own = lambda text: re.sub(r"^&('\w+ )?", "", text).rsplit("::", 1)[-1].startswith(f"{short}<") or text in ("Self", "&Self")
    carrier = families.CARRIER[t.carrier][0]
    rust_name = f"__rjc_{member.java_class.lower()}_{member.name}"
    parameters, arguments, generics = [], [], ["V: Copy" if member.signature.result is not None and member.signature.result.text in VALUE_READ else "V"] if valued else []
    if member.signature.receiver:
        lent = {"&self": "&", "&mut self": "&mut ", "self": ""}[member.signature.receiver]
        parameters.append(f"a0: {lent}{collection}")
        arguments.append("a0")
    result = member.signature.result
    extracting = result is not None and EXTRACT_RESULT.fullmatch(result.text)
    if extracting:
        # The iterator borrows the collection and holds the closure for 'a.
        generics.insert(0, "'a")
        parameters[0] = parameters[0].replace("&mut", "&'a mut", 1)
    combined = result is not None and SET_OPERATION.fullmatch(result.text)
    if combined:
        generics.insert(0, "'a")
        parameters[0] = parameters[0].replace("&", "&'a ", 1)
    held, ranged = None, ""
    for _, kind in member.signature.parameters:
        name = f"a{len(parameters)}"
        value = name if carrier == element else f"{name} as {element}"
        shape = closure_shape(member, kind) if kind.kind in ("generic", "impl") else None
        if shape is not None:
            closure, bound = closure_argument(name, shape, element, carrier, bool(extracting))
            held = closure_type(shape, element)
            generics += [f"F{name}: {bound}", *shape[3]]
            parameters.append(f"{'mut ' if shape[0] == 'FnMut' else ''}{name}: F{name}")
            arguments.append(closure)
        elif kind.text == "usize":
            parameters.append(f"{name}: i64")
            arguments.append(f"{name} as usize")
        elif kind.text in ("T", "K"):
            parameters.append(f"{name}: {carrier}")
            arguments.append(value)
        elif kind.text == "V" and valued:
            parameters.append(f"{name}: V")
            arguments.append(name)
        elif kind.text == "&B":             # the key binary_search_by_key looks for, which Rust borrows
            parameters.append(f"{name}: B")
            arguments.append(f"&{name}")
        elif kind.text in ("&T", "&Q"):
            parameters.append(f"{name}: {carrier}")
            arguments.append(f"&({value})")
        elif kind.text == "&[T]":
            parameters.append(f"{name}: &[{element}]")
            arguments.append(name)
        elif kind.text == "&mut Self":
            parameters.append(f"{name}: &mut {collection}")
            arguments.append(name)
        elif kind.kind == "generic" and "RangeBounds<usize>" in " ".join(member.signature.generics.get(kind.name, [])):
            # Java's pair of Bounds of a long, which is a RangeBounds<usize> once its values are.
            parameters.append(f"{name}: (core::ops::Bound<i64>, core::ops::Bound<i64>)")
            arguments.append(f"({name}.0.map(|v| v as usize), {name}.1.map(|v| v as usize))")
        elif kind.kind == "generic" and re.search(r"RangeBounds<[KT]>", " ".join(member.signature.generics.get(kind.name, []))):
            # A range of keys (BTreeSet::range, BTreeMap::range): a pair of Bounds of the element,
            # which rustc infers is the K that the element borrows as.
            parameters.append(f"{name}: (core::ops::Bound<{carrier}>, core::ops::Bound<{carrier}>)")
            ranged = f"(core::ops::Bound<{element}>, core::ops::Bound<{element}>)"
            arguments.append(f"({name}.0.map(|v| v as {element}), {name}.1.map(|v| v as {element}))" if carrier != element else name)
        elif kind.text.startswith("&") and own(kind.text):
            # Another collection of the same type, borrowed shared.
            parameters.append(f"{name}: &{chr(39) + 'a ' if combined else ''}{collection}")
            arguments.append(name)
        else:
            raise ValueError(f"{member.identifier}: no native parameter of type {kind.text}")
    call = f"{rust_type}::<{element}{', V' if valued else ''}>::{member.name}({', '.join(arguments)})"
    key = "k" if carrier == element else f"k as {carrier}"
    widen = "" if carrier == element else f".map(|value| value as {carrier})"
    if result is None:
        kind = "()"
    elif own(result.text):
        kind = collection
    elif result.text == "T":
        kind, call = carrier, call if carrier == element else f"{call} as {carrier}"
    elif result.text == "Option<T>":
        kind, call = f"Option<{carrier}>", call + widen
    elif result.text == "Option<&T>":
        kind, call = f"Option<{carrier}>", f"{call}.copied(){widen}"
    elif result.text == "Option<&mut T>":
        # A Place of the element: Rust's &mut T, of the Java carrier (generate_iter.ITEM_TRAIT).
        kind, call = f"Option<&mut {carrier}>", call if carrier == element else f"{call}.map(|item| RjcItem::java(item))"
    elif result.text in ("(&[T], &[T])", "(&mut [T], &mut [T])"):
        kind = result.text.replace("T", element)
    elif PEEK_RESULT.fullmatch(result.text):
        kind = f"Option<std::collections::binary_heap::PeekMut<'_, {element}>>"
    elif result.text in ("Vec<T>", "Vec<T, A>"):
        kind = f"Vec<{element}>"
    elif result.text == "usize":
        kind, call = "i64", f"{call} as i64"
    elif result.text == "bool":
        kind = "bool"
    elif valued and result.text == "Option<V>":
        kind = "Option<V>"
    elif valued and result.text == "Option<&V>":
        kind, call = "Option<V>", f"{call}.copied()"
    elif valued and result.text == "Option<(K, V)>":
        kind, call = f"Option<({carrier}, V)>", f"{call}.map(|(k, v)| ({key}, v))"
    elif valued and result.text == "Option<(&K, &V)>":
        kind, call = f"Option<({carrier}, V)>", f"{call}.map(|(&k, &v)| ({key}, v))"
    elif valued and result.text == "Option<&mut V>":
        # A Place of the value: Rust's &mut V, which the map's &mut parameter lends.
        kind = "Option<&mut V>"
    elif valued and re.fullmatch(r"Option<(?:alloc|std)::collections::btree_map::OccupiedEntry<'_, K, V(?:, A)?>>", result.text):
        kind = f"Option<std::collections::btree_map::OccupiedEntry<'_, {element}, V>>"
    elif result.text in ("&[T]", "&mut [T]"):
        kind = result.text.replace("T", element)
    elif result.text == "core::result::Result<usize, usize>":
        # binary_search: where the value is, or where it would go, as Java's long.
        kind, call = "core::result::Result<i64, i64>", f"{call}.map(|found| found as i64).map_err(|place| place as i64)"
    elif extracting:
        middle = EXTRACT_MIDDLE[extracting.group(1)].replace("{R}", ranged)
        kind = f"std::{extracting.group(1)}::ExtractIf<'a, {element}{middle}, {held}>"
    elif combined:
        hasher = ", std::collections::hash_map::RandomState" if combined.group(1) == "hash_set" else ""
        kind = f"std::collections::{combined.group(1)}::{combined.group(2)}<'a, {element}{hasher}>"
    elif result.text == TRY_RESERVE_RESULT:
        kind = "Result<(), std::collections::TryReserveError>"
    elif ITERATOR_RESULT.fullmatch(result.text):
        # Rust's iterator over the collection, which borrows it: the wrapper's &mut parameter lends it.
        found = ITERATOR_RESULT.fullmatch(result.text)
        if found.group(5):
            kind = f"std::vec::{found.group(5)}<'_, {element}>"
        elif found.group(6):
            kind = f"std::collections::btree_map::RangeMut<'_, {element}, V>"
        else:
            module, name = found.group(1, 2) if found.group(1) else found.group(3, 4)
            kind = f"std::collections::{module}::{name}<'_, {element}{', V' if valued else ''}>"
    else:
        raise ValueError(f"{member.identifier}: no native result of type {result.text}")
    if member.name in bodies:
        body = bodies[member.name].replace("{T}", element).replace("{C}", carrier)
    else:
        grows = reserve.get(member.name)
        body = (f"{reserving(grows[0], str(grows[1]).lower()).replace('{T}', element)}\n    " if grows else "") \
            + f"__rjc_catch(move || {call})"
    source = (f"#[inline]\nfn {rust_name}{'<' + ', '.join(generics) + '>' if generics else ''}({', '.join(parameters)}) -> Result<{kind}, JavaFault> {{\n"
              f"    {body}\n}}\n")
    java_name = "<init>" if member.translation.constructor else member.translation.name
    return families.Row(f"dev.rjc.rust.{member.java_class}", java_name, len(member.translation.parameters),
                        bool(member.signature.receiver), True, rust_name, source,
                        # A map value that is given goes into the map.
                        member.signature.receiver == "self" or ("rest" if valued and any(kind.text == "V" for _, kind in member.signature.parameters) else False))


def class_name(integer):
    return "Vec" + integer.java_class


def shown(integer, expression):
    """Java that appends an element the way Rust's Debug prints it."""
    if families.is_float(integer):
        return f"{integer.java_class}.debug({expression})"
    if integer.signed:
        return expression
    if integer.width == 64:
        return f"Long.toUnsignedString({expression})"
    return f"({expression} & {integer.mask:#x}{'L' if integer.width == 32 else ''})" if integer.carrier != "char" else f"(int) {expression}"


class Member:
    def __init__(self, integer, name, items, rules):
        self.integer, self.name = integer, name
        self.java_class = class_name(integer)
        self.instance = f"Vec<{integer.rust}>"
        self.identifier = f"{self.instance}::{name}"
        self.item = items[f"{VEC}::{name}"]
        self.translation = rules.translate(f"{VEC}::{name}", self.item, self.instance, self.java_class)
        if self.translation.reasons:
            raise ValueError(f"{self.identifier} has no Java signature: {'; '.join(self.translation.reasons)}")
        self.signature = rust_signature.parse(self.item["signature"])

    def java(self):
        body = RULES[self.name].replace("{C}", self.integer.carrier).replace("{V}", self.java_class) \
            .replace("{S}", "Slice" + self.integer.java_class).replace("{M}", "SliceMut" + self.integer.java_class)
        notes = "".join(f"\n     * <p>{note}." for note in self.translation.notes if "Allocator" not in note)
        return (f"    /**\n     * {{@code {VEC}::{self.name}}}: {{@code {self.item['signature']}}}.{notes}\n     */\n"
                f"    @Rust(value = \"#{self.name}\", part = \"{self.instance}\")\n"
                f"    public {self.translation.java(self.java_class)} {{\n        {body}\n    }}\n")

    # -- native form --

    def native_reason(self):
        """Why native code cannot call this function, or None."""
        return native_reason(self, NOT_NATIVE, ("usize", "T", "&mut Self", "&[T]"))

    def row(self):
        """The table entry and the Rust function native code calls. Every vector is passed as &mut."""
        return native_row(self, self.integer, "Vec", lambda additional, exact: f"__rjc_reserve(a0, {additional}, {exact})?;",
                          RESERVE, NATIVE_BODIES)

    # -- test cases: (kind, name) per input, receiver first --

    def inputs(self):
        inputs = [("state", "v")] if self.signature.receiver else []
        for index, (_, kind) in enumerate(self.signature.parameters):
            name = f"a{index}"
            if kind.text == "usize":
                inputs.append(("size", name))
            elif kind.kind == "generic" and kind.name == "T":
                inputs.append(("element", name))
            elif kind.text == "&mut Self":
                inputs.append(("state", name))
            elif kind.text == "&[T]":
                inputs.append(("slice", name))
            elif kind.kind == "generic" and " ".join(self.signature.generics.get(kind.name, [])) == "FnMut(&T) -> bool":
                inputs.append(("predicate", name))
            else:
                raise ValueError(f"{self.identifier}: no test values for a parameter of type {kind.text}")
        return inputs

    def elements(self):
        if families.is_float(self.integer):
            return [1, 7, "NaN"]
        values = self.integer.values()
        return [1, 7, values[-2] if not self.integer.signed else values[-2]]

    def rust_cases(self):
        t, code, texts, setup, arguments = self.integer.rust, "", [], "", []
        literal = lambda value: families.element_literal(self.integer, value)
        for kind, name in self.inputs():
            texts.append(f"t_{name}")
            if kind == "state":
                rows = ", ".join(f'("{text}", {capacity}usize, &[{", ".join(literal(e) for e in elements)}] as &[{t}])'
                                 for text, capacity, elements in states(self.integer))
                code += f"    for &(t_{name}, c_{name}, i_{name}) in &[{rows}] {{\n"
                setup += f"            let mut {name} = make::<{t}>(c_{name}, i_{name});\n"
                if name != "v":
                    arguments.append(f"&mut {name}")
            elif kind == "size":
                code += f"    for &(t_{name}, {name}) in &[{', '.join(f'(\"{size}\", {size}usize)' for size in SIZES + (HUGE if self.name == 'shrink_to' else []))}] {{\n"
                arguments.append(name)
            elif kind == "element":
                rows = ", ".join(f'("{families.element_text(self.integer, value)}", {literal(value)})' for value in self.elements())
                code += f"    for &(t_{name}, {name}) in &[{rows}] {{\n"
                arguments.append(name)
            elif kind == "slice":
                rows = ", ".join(f'("{";".join(map(str, values))}", &[{", ".join(literal(e) for e in values)}] as &[{t}])'
                                 for values in SLICES)
                code += f"    for &(t_{name}, {name}) in &[{rows}] {{\n"
                arguments.append(name)
            else:
                two, zero = ("2.0", "0.0") if families.is_float(self.integer) else ("2", "0")
                rows = ", ".join(f'("{text}", (|x: &{t}| {rust.replace("TWO", two).replace("ZERO", zero)}) as fn(&{t}) -> bool)'
                                 for text, (rust, _) in PREDICATES.items())
                code += f"    for &(t_{name}, {name}) in &[{rows}] {{\n"
                arguments.append(name)
        call = f"v.{self.name}({', '.join(arguments)})" if self.signature.receiver \
            else f"Vec::<{t}>::{self.name}({', '.join(arguments)})"
        parts = []
        result = self.signature.result
        if result is not None:
            parts.append(self.rust_result(result))
        parts += [f"state(&{name})" for kind, name in self.inputs() if kind == "state"]
        code += (f"        let out = catch_unwind(AssertUnwindSafe(|| {{\n{setup}"
                 f"            let r = {call};\n            [{', '.join(parts)}].join(\"~\")\n"
                 f"        }})).unwrap_or_else(|_| String::from(\"panic\"));\n"
                 f"        println!(\"{self.identifier}\\t{{}}\\t{{}}\", [{', '.join(texts) or 'String::new().as_str()'}].join(\",\"), out);\n")
        return code + "    }\n" * len(self.inputs())

    def rust_result(self, kind):
        carrier = families.CARRIER[self.integer.carrier][0]
        if kind.kind == "generic" and kind.name == "Self":
            return "state(&r)"
        if kind.kind == "generic" and kind.name == "T":
            return families.rust_shown(self.integer, "r")
        if kind.text == "usize":
            return "(r as i64).to_string()"
        if kind.text == "bool":
            return "r.to_string()"
        if kind.text in ("&[T]", "&mut [T]"):
            return 'format!("{:?}", r)'
        if kind.text == "Option<T>":
            return f'match r {{ Some(value) => {families.rust_shown(self.integer, "value")}, None => String::from("none") }}'
        raise ValueError(f"{self.identifier}: no test format for the result type {kind.text}")

    def java_case(self):
        carrier, statements, arguments, states = self.integer.carrier, "", [], []
        for position, (kind, name) in enumerate(self.inputs()):
            text = f"a[{position}]"
            if kind == "state":
                statements += f"{self.java_class} {name} = make{self.integer.java_class}({text}); "
                states.append(name)
                if name != "v":
                    arguments.append(name)
            elif kind == "size":
                arguments.append(f"Long.parseUnsignedLong({text})")
            elif kind == "element":
                arguments.append(families.java_parse(carrier, text))
            elif kind == "slice":
                arguments.append(f"Slice{self.integer.java_class}.of(make{self.integer.java_class}(\"0:\" + {text}, "
                                 f"{text}.isEmpty() ? 0 : {text}.split(\";\").length))")
            else:
                arguments.append(f"predicate{self.integer.java_class}({text})")
        if self.translation.constructor:
            call = f"new {self.java_class}({', '.join(arguments)})"
        elif self.translation.static:
            call = f"{self.java_class}.{self.translation.name}({', '.join(arguments)})"
        else:
            call = f"v.{self.translation.name}({', '.join(arguments)})"
        parts = [f"state({name})" for name in states]
        if self.signature.result is not None:
            statements += f"var r = {call}; "
            parts.insert(0, "state(r)" if self.translation.result == self.java_class or self.translation.constructor else "show(r)")
        else:
            statements += f"{call}; "
        return f'            case "{self.identifier}" -> guard(() -> {{ {statements}return String.join("~", {", ".join(parts)}); }});\n'


def build(items):
    """element type -> members."""
    import generate_slice       # it imports this module
    rules = generate_slice.translator(items)
    groups = {}
    for integer in families.ELEMENTS:
        for name in RULES:
            if not families.usable(items, f"{VEC}::{name}"):
                raise ValueError(f"{VEC}::{name} has a rule but is not a stable function on every packaged target")
        groups[integer.rust] = [Member(integer, name, items, rules) for name in RULES]
    return groups


def owned_buffer(name, carrier, min_capacity):
    """The fields and growth of a class that owns a growable array: every Vec class, and RustString,
    which is a Vec<u8> in Rust. One definition, so their capacities follow one rule."""
    return f"""    /** Rust's smallest non-zero capacity for an element of this size. */
    private static final int MIN_CAPACITY = {min_capacity};

    private {carrier}[] data;
    private int length;

    private {name}(int capacity) {{
        data = new {carrier}[capacity];
    }}

    private static int checked(long capacity) {{
        if (capacity < 0 || capacity > Integer.MAX_VALUE - 8) throw new Panic("capacity overflow");
        return (int) capacity;
    }}

    private long required(long additional) {{
        if (additional < 0) throw new Panic("capacity overflow");
        return length + additional;
    }}

    /** Rust's amortized growth: at least double, at least the smallest non-zero capacity. */
    private void grow(long required) {{
        data = Arrays.copyOf(data, checked(Math.max(Math.max(data.length * 2L, required), MIN_CAPACITY)));
    }}
"""


def vec_class(integer, group, more=""):
    import generate_stream
    name, carrier = class_name(integer), integer.carrier
    return f"""{families.HEADER}package dev.rjc.rust;

import dev.rjc.runtime.support.Ends;
import dev.rjc.runtime.Option;
import dev.rjc.runtime.Place;
import dev.rjc.runtime.Result;
import dev.rjc.upstream.Rust;
import java.util.Arrays;
import java.util.function.BiPredicate;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * Rust's {{@code Vec<{integer.rust}>}}: a growable array of {{@code {carrier}}}. Java generics cannot hold a
 * primitive, so each element type has its own class.
 *
 * <p>A length or index is a {{@code long}} because Rust's is a {{@code usize}}; a Java array holds at most
 * {{@code Integer.MAX_VALUE - 8}} elements, and asking for more panics with "capacity overflow". Where
 * Rust panics, these methods throw {{@link Panic}}. The capacity grows by Rust's rule.
 */
@Rust(value = "{VEC}", instance = "Vec<{integer.rust}>", part = "Vec<{integer.rust}>")
public final class {name} implements IntoIterator<{integer.wrapper}, IntoIter{integer.java_class}>{", Write<VecU8>" if name == "VecU8" else ""} {{
{owned_buffer(name, carrier, 8 if integer.width == 8 else 4)}
    /** The elements as Rust's {{@code Debug}} prints them. */
    @Override public String toString() {{
        var text = new StringBuilder("[");
        for (int index = 0; index < length; index++) {{
            if (index != 0) text.append(", ");
            text.append({shown(integer, "data[index]")});
        }}
        return text.append(']').toString();
    }}

{chr(10).join(member.java() for member in group)}{generate_sources.vec_members(integer)}{generate_stream.vector_members() if name == "VecU8" else ""}{more}}}
"""


def panic_class():
    return f"""{families.HEADER}package dev.rjc.rust;

import java.io.Serial;

/** A Rust panic, raised by a generated library method that runs on the JVM. */
public final class Panic extends RuntimeException {{
    @Serial private static final long serialVersionUID = 1L;

    private final transient Object payload;         // null: the message

    public Panic(String message) {{
        super(message);
        payload = null;
    }}

    /** The panic of {{@link Panics#panicAny}}: a text is its message. */
    public Panic(Object payload) {{
        super(payload instanceof String ? (String) payload : null);
        this.payload = payload;
    }}

    /** What was given to {{@link Panics#panicAny}}; for another panic its message. */
    public Object payload() {{
        return payload == null ? getMessage() : payload;
    }}
}}
"""


def debug_values(element):
    """Bit patterns whose Debug text the float classes must print as Rust does."""
    import struct
    pack = (lambda value: struct.unpack("<I", struct.pack("<f", value))[0]) if element.width == 32 \
        else (lambda value: struct.unpack("<Q", struct.pack("<d", value))[0])
    limit = 3.4e38 if element.width == 32 else 1.7e308
    return sorted(set(element.values()) | {pack(value) for value in DEBUG_VALUES if value <= limit}
                  | {pack(-value) for value in DEBUG_VALUES[:4]})


def debug_case(element):
    if not families.is_float(element):
        return ""
    bits = "(int) Long.parseLong(a[0])" if element.width == 32 else "Long.parseUnsignedLong(a[0])"
    return f'            case "Vec<{element.rust}>::debug" -> {element.java_class}.debug({element.from_bits}({bits}));\n'


def debug_cases(element):
    """The Rust side: the Debug text of each bit pattern."""
    return "".join(f'    println!("Vec<{element.rust}>::debug\\t{bits}\\t{{:?}}", {element.rust}::from_bits({bits}));\n'
                   for bits in debug_values(element))


def test_class(groups, strings):
    dispatch = "".join(f'                    case "Vec<{rust}>" -> call{families.ELEMENT[rust].java_class}(fields[0], arguments);\n'
                       for rust in groups)
    dispatch += '                    case "String" -> callString(fields[0], arguments);\n'
    string_cases = "".join(member.java_case() for member in strings)
    methods = ""
    for rust, group in groups.items():
        integer = families.ELEMENT[rust]
        vec, suffix, boxed = class_name(integer), integer.java_class, integer.wrapper
        java_predicates = "".join(f'            case "{text}" -> x -> {java};\n' for text, (_, java) in PREDICATES.items())
        methods += f"""
    private static {vec} make{suffix}(String state) {{
        String[] parts = state.split(":", -1);
        {vec} vector = {vec}.withCapacity(Long.parseLong(parts[0]));
        for ({integer.carrier} element : make{suffix}(state, parts[1].isEmpty() ? 0 : parts[1].split(";").length)) vector.push(element);
        return vector;
    }}

    private static {integer.carrier}[] make{suffix}(String state, int count) {{
        String[] texts = state.substring(state.indexOf(':') + 1).split(";");
        var elements = new {integer.carrier}[count];
        for (int index = 0; index < count; index++) elements[index] = {families.java_parse(integer.carrier, "texts[index]")};
        return elements;
    }}

    private static Predicate<{boxed}> predicate{suffix}(String name) {{
        return switch (name) {{
{java_predicates}            default -> throw new AssertionError(name);
        }};
    }}

    private static String state({vec} vector) {{
        return vector.capacity() + "~" + vector;
    }}

    private static String call{suffix}(String function, String[] a) {{
        return switch (function) {{
{debug_case(integer)}{''.join(member.java_case() for member in group)}            default -> throw new AssertionError("no generated function for " + function);
        }};
    }}
"""
    return f"""{families.HEADER}package dev.rjc.rust;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.rjc.runtime.Option;
import dev.rjc.runtime.Result;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.TreeSet;
import java.util.function.Predicate;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;

/**
 * Runs every generated Vec function from several starting states and compares the result, the
 * resulting elements and the capacity with the real Rust Vec. A case that panics in Rust must
 * throw Panic here. The expected values in rust-vec.tsv were printed by a program compiled with rustc.
 */
class RustVecTest {{
    static final int FUNCTIONS = {sum(len(group) + families.is_float(families.ELEMENT[rust]) for rust, group in groups.items()) + len(strings)};

    @Test void everyGeneratedVecFunctionAgreesWithRust() throws Exception {{
        var seen = new TreeSet<String>();
        int cases = 0;
        try (var reader = new BufferedReader(new InputStreamReader(
                RustVecTest.class.getResourceAsStream("rust-vec.tsv"), StandardCharsets.UTF_8))) {{
            for (String line = reader.readLine(); line != null; line = reader.readLine()) {{
                String[] fields = line.split("\\t", -1);
                String[] arguments = fields[1].isEmpty() ? new String[0] : fields[1].split(",", -1);
                String owner = fields[0].substring(0, fields[0].lastIndexOf("::"));
                String actual = switch (owner) {{
{dispatch}                    default -> throw new AssertionError("no generated type for " + owner);
                }};
                assertEquals(fields[2], actual, line);
                seen.add(fields[0]);
                cases++;
            }}
        }}
        assertEquals(FUNCTIONS, seen.size(), "every generated function needs cases");
        assertTrue(cases > FUNCTIONS);
    }}

    private static String guard(Supplier<String> body) {{
        try {{
            return body.get();
        }} catch (Panic panic) {{
            return "panic";
        }}
    }}

    private static String show(Object value) {{
        if (value instanceof Character character) return String.valueOf((int) character);
        if (value instanceof Float number) return F32.debug(number);
        if (value instanceof Double number) return F64.debug(number);
        if (value instanceof Option.Some<?> some) return show(some.value());
        if (value instanceof Option.None<?> none) return "none";
        if (value instanceof Result.Ok<?, ?> ok) return "ok " + show(ok.value());
        if (value instanceof Result.Err<?, ?> err) return "err " + show(err.error());
        if (value instanceof TryReserveError error) return error.debug() + "|" + error;
        return String.valueOf(value);
    }}
{methods}{STRING_TEST_METHODS}{generate_utf.JAVA_HELPERS}
    private static String callString(String function, String[] a) {{
        return switch (function) {{
{string_cases}            default -> throw new AssertionError("no generated function for " + function);
        }};
    }}
}}
"""


def rust_program(groups, strings):
    return ("""#![allow(unused_parens, unused_mut, unused_variables, overflowing_literals, clippy::all)]
use std::ops::Bound;
use std::panic::{catch_unwind, AssertUnwindSafe};

fn make<T: Clone>(capacity: usize, items: &[T]) -> Vec<T> {
    let mut vector = Vec::with_capacity(capacity);
    vector.extend_from_slice(items);
    vector
}

fn state<T: std::fmt::Debug>(vector: &Vec<T>) -> String {
    format!("{}~{:?}", vector.capacity(), vector)
}

""" + STRING_RUST_HELPERS + generate_utf.RUST_HELPERS + """
fn main() {
    std::panic::set_hook(Box::new(|_| {}));
""" + "".join(member.rust_cases() for group in groups.values() for member in group)
            + "".join(member.rust_cases() for member in strings)
            + "".join(debug_cases(element) for element in families.FLOATS) + "}\n")


# ---- alloc::string::String ------------------------------------------------------------------------
# Rust's String is a Vec<u8> that holds UTF-8. On the JVM it is RustString: the same byte buffer and
# growth rule as VecU8, so capacities agree with Rust. Java's own String is java.lang.String, which the
# signature translator keeps for a borrowed &str and for a String a function returns by value; a class
# named String would shadow it in every file that imports it.
STRING = "alloc::string::String"
STRING_CLASS = "RustString"
# Shared by the bodies: a byte index is a char boundary when it starts a UTF-8 sequence or is the length.
NOT_BOUNDARY = 'throw new Panic("assertion failed: self.is_char_boundary(idx)")'
STRING_RULES = {
    "new": "this(0);",
    "with_capacity": "return new RustString(checked(capacity));",
    # The bytes of a String are a Vec<u8>: these are the Vec rules.
    **{name: RULES[name] for name in ("len", "capacity", "is_empty", "clear", "reserve", "reserve_exact", "shrink_to_fit", "shrink_to")},
    "push": "if (ch >= 0 && ch < 0x80) { reserve(1); data[length++] = (byte) ch; } else append(length, utf8(ch));",
    "push_str": "append(string, 0, string.length());",
    "insert": f"if (!boundary(idx)) {NOT_BOUNDARY};\n        append((int) idx, utf8(ch));",
    "insert_str": f"if (!boundary(idx)) {NOT_BOUNDARY};\n        append((int) idx, utf8(string));",
    "pop": """if (length == 0) return Option.none();
        int start = length - 1;
        while ((data[start] & 0xC0) == 0x80) start--;
        int ch = codePoint(start);
        length = start;
        return Option.some(ch);""",
    "remove": """if (!boundary(idx)) throw new Panic("byte index is not a char boundary");
        if (idx == length) throw new Panic("cannot remove a char from the end of a string");
        int at = (int) idx, width = width(at), ch = codePoint(at);
        System.arraycopy(data, at + width, data, at, length - at - width);
        length -= width;
        return ch;""",
    "truncate": f"""if (Long.compareUnsigned(newLen, length) <= 0) {{
            if (!boundary(newLen)) {NOT_BOUNDARY};
            length = (int) newLen;
        }}""",
    "split_off": f"""if (!boundary(at)) {NOT_BOUNDARY};
        RustString tail = new RustString(length - (int) at);
        tail.length = tail.data.length;
        System.arraycopy(data, (int) at, tail.data, 0, tail.length);
        length = (int) at;
        return tail;""",
    # The drop guard in Rust's String::retain sets len to the kept prefix even on unwind.
    "retain": """int kept = 0;
        try {
            for (int at = 0; at < length; ) {
                int width = width(at);
                if (f.test(codePoint(at))) {
                    System.arraycopy(data, at, data, kept, width);
                    kept += width;
                }
                at += width;
            }
        } finally {
            length = kept;
        }""",
    # The bytes of a String are a Vec<u8>, so its reservation is Vec<u8>'s (string.rs 1304, 1345).
    "try_reserve": "TRY_RESERVE_AMORTIZED",
    "try_reserve_exact": "TRY_RESERVE_EXACT",
    # slice::range first, then both ends must be char boundaries (string.rs 1147-1157).
    "extend_from_within": f"""long[] span = Bound.sliceRange(src._0(), src._1(), length);
        if (!boundary(span[0]) || !boundary(span[1])) {NOT_BOUNDARY};
        int from = (int) span[0], count = (int) (span[1] - span[0]);
        reserve(count);
        System.arraycopy(data, from, data, length, count);
        length += count;""",
    # Rust splices the bytes in (string.rs 2075-2092). Vec's Splice drop grows only when the bytes do
    # not fit the gap: with no tail it extends from the range start, otherwise it reserves the rest of
    # the bytes from the old length (vec/splice.rs); both are Vec::reserve's rule.
    "replace_range": """long[] span = Bound.sliceRange(range._0(), range._1(), length);
        if (!boundary(span[0])) throw new Panic("start of range should be a character boundary");
        if (!boundary(span[1])) throw new Panic("end of range should be a character boundary");
        byte[] bytes = utf8(replaceWith);
        int from = (int) span[0], to = (int) span[1], tail = length - to, gap = to - from;
        if (tail == 0) {
            length = from;
            reserve(bytes.length);
        } else if (bytes.length > gap) {
            reserve(bytes.length - gap);
        }
        System.arraycopy(data, to, data, from + bytes.length, tail);
        System.arraycopy(bytes, 0, data, from, bytes.length);
        length = from + bytes.length + tail;""",
    # slice::range, then both ends must be char boundaries (string.rs 1985-1987). Rust removes the range
    # when the Drain is dropped (string.rs 3540-3555); here the chars leave at once, as Vec's drain does,
    # and nothing can read the String while Rust's Drain lives.
    "drain": """long[] span = Bound.sliceRange(range._0(), range._1(), length);
        if (!boundary(span[0])) throw new Panic("assertion failed: self.is_char_boundary(start)");
        if (!boundary(span[1])) throw new Panic("assertion failed: self.is_char_boundary(end)");
        int from = (int) span[0], to = (int) span[1];
        String text = new String(data, from, to - from, StandardCharsets.UTF_8);
        System.arraycopy(data, to, data, from, length - to);
        length -= to - from;
        return new StringDrain(text);""",
    "as_str": "return new String(data, 0, length, StandardCharsets.UTF_8);",
    "as_bytes": "return new SliceU8(data, 0, length);",
    # Rust moves the String into the Vec; here the String is left empty, as VecU8.intoIter leaves a vector.
    "into_bytes": """VecU8 bytes = VecU8.withCapacity(data.length);
        for (int index = 0; index < length; index++) bytes.push(data[index]);
        data = new byte[0];
        length = 0;
        return bytes;""",
}
STRING_NOTES = {"into_bytes": "Rust moves the String into the Vec; here the String is left empty"}
import generate_utf                 # noqa: E402  (it needs only generate_families)
STRING_RULES.update(generate_utf.STRING_RULES)
# Native forms. Each char is checked inside the catch: an int that is no char panics, as on the JVM.
# Rust function -> (additional bytes, exact, condition under which Rust reserves at all).
STRING_RESERVE = {
    "push": ("c1.len_utf8()", False, ""), "push_str": ("a1.len()", False, ""),
    "insert": ("c2.len_utf8()", False, "a0.is_char_boundary(a1 as usize)"),
    "insert_str": ("a2.len()", False, "a0.is_char_boundary(a1 as usize)"),
    "reserve": ("a1 as usize", False, ""), "reserve_exact": ("a1 as usize", True, ""),
}
STRING_NATIVE_BODIES = {
    # The str borrows the String for as long as native code holds it; as_str cannot panic.
    "as_str": "Ok(a0.as_str())",
    "with_capacity": "let mut string = String::new();\n    __rjc_reserve_string(&mut string, a0 as usize, true)?;\n    Ok(string)",
    # Vec::split_off allocates the tail inside std; here it is reserved first, with the same exact capacity.
    # slice::range, then both ends must be char boundaries (string.rs 1147-1157); then Vec<u8>'s
    # extend_from_within reserves the range's length. Reserved here only where Rust gets that far.
    "extend_from_within": ("let range = (a1.0.map(|v| v as usize), a1.1.map(|v| v as usize));\n"
                           "    if let Some((start, end)) = __rjc_range(range, a0.len()) {\n"
                           "        if a0.is_char_boundary(start) && a0.is_char_boundary(end) { __rjc_reserve_string(a0, end - start, false)?; }\n"
                           "    }\n    __rjc_catch(move || a0.extend_from_within(range))"),
    # slice::range and the two boundary asserts (string.rs 2080-2089), then Vec::splice with the bytes.
    # Splice's drop grows once (vec/splice.rs): with no tail, extend's reserve of the bytes' exact
    # size_hint (str::Bytes is TrustedLen, core/src/str/iter.rs 404) at the length cut to the range
    # start; otherwise move_tail's reserve of the bytes beyond the gap at the old length. Both are
    # Vec::reserve's amortized rule, so the same reservation made first leaves Rust nothing to grow:
    # at the old length, the first asks (start + bytes) - length more, the second bytes - gap.
    "replace_range": ("let range = (a1.0.map(|v| v as usize), a1.1.map(|v| v as usize));\n"
                      "    if let Some((start, end)) = __rjc_range(range, a0.len()) {\n"
                      "        if a0.is_char_boundary(start) && a0.is_char_boundary(end) {\n"
                      "            let (length, count) = (a0.len(), a2.len());\n"
                      "            let additional = if end == length { start.saturating_add(count).saturating_sub(length) } else { count.saturating_sub(end - start) };\n"
                      "            __rjc_reserve_string(a0, additional, false)?;\n"
                      "        }\n"
                      "    }\n    __rjc_catch(move || a0.replace_range(range, a2))"),
    "split_off": ("if !a0.is_char_boundary(a1 as usize) {\n        return __rjc_catch(move || a0.split_off(a1 as usize));\n    }\n"
                  "    let mut tail = String::new();\n    __rjc_reserve_string(&mut tail, a0.len() - a1 as usize, true)?;\n"
                  "    __rjc_catch(move || { tail.push_str(&a0[a1 as usize..]); a0.truncate(a1 as usize); tail })"),
}
STRING_NOT_NATIVE = dict(generate_utf.NOT_NATIVE)
STRING_NATIVE_BODIES.update(generate_utf.NATIVE_BODIES)
STRING_NATIVE_BODIES.update(generate_shrink.STRING_BODIES)
STRING_RANGE = "Rust takes any RangeBounds<usize>; here the pair of Bounds, which is one"
STRING_ADAPTED = {"try_reserve": "a capacity a Java array cannot have is refused as AllocError, where Rust's allocator may give it; the Java heap's OutOfMemoryError is AllocError",
                  "try_reserve_exact": "a capacity a Java array cannot have is refused as AllocError, where Rust's allocator may give it; the Java heap's OutOfMemoryError is AllocError",
                  "extend_from_within": STRING_RANGE, "replace_range": STRING_RANGE,
                  "drain": STRING_RANGE + "; the chars leave the String at once, as they have when Rust drops the Drain",
                  **generate_utf.ADAPTED}

# Test inputs. A string state is written capacity:text; the texts hold one, two and four byte chars.
STRING_STATES = [("0:", 0, ""), ("1:a", 1, "a"), ("6:héllo", 6, "héllo"), ("12:a\U0001F600b", 12, "a\U0001F600b")]
STRING_CHARS = [0x61, 0xE9, 0x1F600]
STRING_TEXTS = ["", "x", "é\U0001F600"]
STRING_PREDICATES = {
    "ascii": ("c.is_ascii()", "return c < 128;"),
    "nota": ("c != 'a'", "return c != 97;"),
    "none": ("false", "return false;"),
    "failEmoji": ("{ assert_ne!(c, '\\u{1f600}'); c != 'a' }",
                  'if (c == 0x1F600) throw new Panic("predicate failed"); return c != 97;'),
    "failB": ("{ assert_ne!(c, 'b'); c != 'a' }",
              'if (c == 98) throw new Panic("predicate failed"); return c != 97;'),
}


OWNED_STRING = ("an owned Rust String is a RustString; java.lang.String stands for a borrowed str and for the "
                "String other functions return")


class StringMember:
    def __init__(self, name, items, rules):
        self.name = name
        self.java_class = STRING_CLASS
        self.identifier = f"String::{name}"
        self.item = items[f"{STRING}::{name}"]
        self.translation = rules.translate(f"{STRING}::{name}", self.item, "String", STRING_CLASS,
                                           fixed={"R": "(core::ops::Bound<usize>, core::ops::Bound<usize>)"})
        if self.translation.reasons:
            raise ValueError(f"{self.identifier} has no Java signature: {'; '.join(self.translation.reasons)}")
        self.signature = rust_signature.parse(self.item["signature"])

    def java(self):
        notes = "".join(f"\n     * <p>{note}." for note in self.translation.notes) \
            + (f"\n     * <p>{STRING_NOTES[self.name]}." if self.name in STRING_NOTES else "")
        return (f"    /**\n     * {{@code {STRING}::{self.name}}}: {{@code {self.item['signature']}}}.{notes}\n     */\n"
                + (f"    @Rust(value = \"#{self.name}\", adapted = \"{OWNED_STRING}\")\n" if self.translation.result == STRING_CLASS
                   else f"    @Rust(value = \"#{self.name}\", adapted = \"{STRING_ADAPTED[self.name]}\")\n" if self.name in STRING_ADAPTED
                   else f"    @Rust(\"#{self.name}\")\n")
                + f"    public {self.translation.java(STRING_CLASS)} {{\n        {string_body(self.name)}\n    }}\n")

    # -- native form --

    def native_reason(self):
        return STRING_NOT_NATIVE.get(self.name)

    def row(self):
        """The table entry and Rust wrapper for an owned String operation."""
        rust_name = f"__rjc_rust_string_{self.name}"
        if self.name == "from_utf8_lossy":
            return families.Row(f"dev.rjc.rust.{STRING_CLASS}", self.translation.name, 1, False, True, rust_name,
                                generate_utf.NATIVE_LOSSY, False)
        parameters, arguments, chars, generics = [], [], [], []
        consumes = self.signature.receiver == "self"
        if self.signature.receiver:
            parameters.append("a0: String" if consumes else f"a0: {'&' if self.signature.receiver == '&self' else '&mut '}String")
            arguments.append("a0")
        for _, kind in self.signature.parameters:
            name = f"a{len(parameters)}"
            shape = closure_shape(self, kind)
            if shape is not None:
                closure, bound = closure_argument(name, shape, "char", "i32")
                generics += [f"F{name}: {bound}", *shape[3]]
                parameters.append(f"{'mut ' if shape[0] == 'FnMut' else ''}{name}: F{name}")
                arguments.append(closure)
            elif kind.text == "usize":
                parameters.append(f"{name}: i64")
                arguments.append(f"{name} as usize")
            elif kind.text == "char":
                parameters.append(f"{name}: i32")
                arguments.append(f"c{name[1:]}")
                chars.append(f"let c{name[1:]} = __rjc_catch(|| char::from_u32({name} as u32)"
                             f'.expect("the int is not a Unicode scalar value"))?;\n    ')
            elif kind.text == "&str":
                parameters.append(f"{name}: &str")
                arguments.append(name)
            elif kind.text == "&[u16]":
                parameters.append(f"{name}: &[u16]")
                arguments.append(name)
            elif kind.text == "Vec<u8>":            # moved into the function, as Rust moves it
                parameters.append(f"{name}: Vec<u8>")
                arguments.append(name)
            elif kind.kind == "generic" and "RangeBounds<usize>" in " ".join(self.signature.generics.get(kind.name, [])):
                # Java's pair of Bounds of a long, which is a RangeBounds<usize> once its values are.
                parameters.append(f"{name}: (core::ops::Bound<i64>, core::ops::Bound<i64>)")
                arguments.append(f"({name}.0.map(|v| v as usize), {name}.1.map(|v| v as usize))")
            else:
                raise ValueError(f"{self.identifier}: no native parameter of type {kind.text}")
        result = self.signature.result
        call = f"String::{self.name}({', '.join(arguments)})"
        if result is None:
            kind = "()"
        elif result.text == "String":
            kind = "String"
        elif result.text == "char":
            kind, call = "i32", f"{call} as i32"
        elif result.text == "Option<char>":
            kind, call = "Option<i32>", f"{call}.map(|ch| ch as i32)"
        elif result.text == "usize":
            kind, call = "i64", f"{call} as i64"
        elif result.text == "bool":
            kind = "bool"
        elif result.text in ("&[u8]", "&str", "Vec<u8>"):
            kind = result.text
        elif result.text == TRY_RESERVE_RESULT:
            kind = "Result<(), std::collections::TryReserveError>"
        elif result.text == STRING_DRAIN_RESULT:
            kind = "std::string::Drain<'_>"
        elif result.text in generate_utf.NATIVE_RESULTS:
            kind = generate_utf.NATIVE_RESULTS[result.text]
        else:
            raise ValueError(f"{self.identifier}: no native result of type {result.text}")
        if self.name == "into_bytes":
            source = families.wrapper(rust_name, generics, parameters, kind, call, False)
            return families.Row(f"dev.rjc.rust.{STRING_CLASS}", self.translation.name, 0, True, False,
                                rust_name, source, consumes)
        if self.name in STRING_NATIVE_BODIES:
            body = STRING_NATIVE_BODIES[self.name]
        else:
            reserve = STRING_RESERVE.get(self.name)
            reserving = ""
            if reserve:
                additional, exact, condition = reserve
                reserving = f"__rjc_reserve_string(a0, {additional}, {str(exact).lower()})?;"
                reserving = (f"if {condition} {{ {reserving} }}" if condition else reserving) + "\n    "
            body = "".join(chars) + reserving + f"__rjc_catch(move || {call})"
        type_parameters = f"<{', '.join(generics)}>" if generics else ""
        source = (f"#[inline]\nfn {rust_name}{type_parameters}({', '.join(parameters)}) -> Result<{kind}, JavaFault> {{\n"
                  f"    {body}\n}}\n")
        moves = consumes or any(kind.text == "Vec<u8>" for _, kind in self.signature.parameters)
        return families.Row(f"dev.rjc.rust.{STRING_CLASS}", self.translation.row_name, len(self.translation.parameters),
                            bool(self.signature.receiver), True, rust_name, source, moves)

    # -- test cases --

    def inputs(self):
        inputs = [("state", "s")] if self.signature.receiver else []
        for index, (_, kind) in enumerate(self.signature.parameters):
            name = f"a{index}"
            if kind.text == "usize":
                inputs.append(("size", name))
            elif kind.text == "char":
                inputs.append(("char", name))
            elif kind.text == "&str":
                inputs.append(("str", name))
            elif kind.text == "Vec<u8>":
                inputs.append(("bytes", name))
            elif kind.text == "&[u8]":
                inputs.append(("byteslice", name))
            elif kind.text == "&[u16]":
                inputs.append(("units", name))
            elif kind.kind == "generic" and " ".join(self.signature.generics.get(kind.name, [])) == "FnMut(char) -> bool":
                inputs.append(("predicate", name))
            elif kind.kind == "generic" and "RangeBounds<usize>" in " ".join(self.signature.generics.get(kind.name, [])):
                inputs.append(("bounds", name))
            else:
                raise ValueError(f"{self.identifier}: no test values for a parameter of type {kind.text}")
        return inputs

    def rust_cases(self):
        code, texts, setup, arguments = "", [], "", []
        for kind, name in self.inputs():
            texts.append(f"t_{name}")
            if kind == "state":
                states = STRING_STATES
                if self.name == "retain":
                    states = [*states, ("12:aé😀b", 12, "aé😀b")]
                rows = ", ".join(f'("{text}", {capacity}usize, "{families.rust_string(value)[1:-1]}")'
                                 for text, capacity, value in states)
                code += f"    for &(t_{name}, c_{name}, i_{name}) in &[{rows}] {{\n"
                setup += f"            let mut {name} = make_string(c_{name}, i_{name});\n"
            elif kind == "size":
                import generate_deque
                sizes = generate_deque.RESERVE_SIZES if self.name.startswith(("try_reserve", "shrink_to")) else SIZES
                code += f"    for &(t_{name}, {name}) in &[{', '.join(f'(\"{size}\", {size}usize)' for size in sizes)}] {{\n"
                arguments.append(name)
            elif kind == "bounds":
                import generate_walks
                rows = ", ".join(f'("{label}", {rust})' for label, rust in generate_walks.rust_bounds(None))
                code += f"    for &(t_{name}, {name}) in &[{rows}] as &[(&str, (std::ops::Bound<usize>, std::ops::Bound<usize>))] {{\n"
                arguments.append(name)
            elif kind == "char":
                rows = ", ".join(f"(\"{value}\", '\\u{{{value:x}}}')" for value in STRING_CHARS)
                code += f"    for &(t_{name}, {name}) in &[{rows}] {{\n"
                arguments.append(name)
            elif kind == "str":
                rows = ", ".join(f"({families.rust_string(value)}, {families.rust_string(value)})" for value in STRING_TEXTS)
                code += f"    for &(t_{name}, {name}) in &[{rows}] {{\n"
                arguments.append(name)
            elif kind in ("bytes", "byteslice", "units"):
                values = generate_utf.UNITS if kind == "units" else generate_utf.BYTES
                code += f"    for &t_{name} in &[{', '.join(families.rust_string(value) for value in values)}] {{\n"
                setup += f"            let {name} = make_{'units' if kind == 'units' else 'bytes'}(t_{name});\n"
                arguments.append(name if kind == "bytes" else f"&{name}")
            else:
                rows = ", ".join(f'("{text}", (|c: char| {rust}) as fn(char) -> bool)' for text, (rust, _) in STRING_PREDICATES.items())
                code += f"    for &(t_{name}, {name}) in &[{rows}] {{\n"
                arguments.append(name)
        call = f"s.{self.name}({', '.join(arguments)})" if self.signature.receiver else f"String::{self.name}({', '.join(arguments)})"
        parts = []
        assignment = f"let r = {call};"
        if self.name == "retain":
            assignment = f"let r = catch_unwind(AssertUnwindSafe(|| {call}));"
            parts.append('String::from(if r.is_ok() { "ok" } else { "panic" })')
        if self.signature.result is not None:
            parts.append(self.rust_result(self.signature.result))
        if self.signature.receiver and self.signature.receiver != "self":     # a moved receiver has no state
            parts.append("string_state(&s)")
        code += (f"        let out = catch_unwind(AssertUnwindSafe(|| {{\n{setup}"
                 f"            {assignment}\n            [{', '.join(parts)}].join(\"~\")\n"
                 f"        }})).unwrap_or_else(|_| String::from(\"panic\"));\n"
                 f"        println!(\"{self.identifier}\\t{{}}\\t{{}}\", [{', '.join(texts) or 'String::new().as_str()'}].join(\",\"), out);\n")
        return code + "    }\n" * len(self.inputs())

    def rust_result(self, kind):
        if generate_utf.rust_result(kind.text):
            return generate_utf.rust_result(kind.text)
        if kind.text == "String":
            return "string_state(&r)"
        if kind.text == "char":
            return "(r as u32).to_string()"
        if kind.text == "Option<char>":
            return 'match r { Some(value) => (value as u32).to_string(), None => String::from("none") }'
        if kind.text == "usize":
            return "(r as i64).to_string()"
        if kind.text == "bool":
            return "r.to_string()"
        if kind.text == "&str":
            return "r.to_string()"
        if kind.text == "&[u8]":
            return 'format!("{:?}", r)'
        if kind.text == "Vec<u8>":
            return "state(&r)"
        if kind.text == "core::result::Result<(), alloc::collections::TryReserveError>":
            return 'match r { Ok(()) => String::from("ok ()"), Err(e) => format!("err {:?}|{}", e, e) }'
        if kind.text == STRING_DRAIN_RESULT:
            # size_hint, the first char, as_str of the rest, then the rest from the back.
            return ('{ let mut r = r; let (low, high) = r.size_hint(); '
                    'let first = r.next().map(|c| (c as u32).to_string()).unwrap_or_default(); let rest = r.as_str().to_string(); '
                    'let back = r.rev().map(|c| (c as u32).to_string()).collect::<Vec<_>>().join(";"); '
                    'format!("{}/{}|{}|{}|{}", low, high.unwrap(), first, rest, back) }')
        raise ValueError(f"{self.identifier}: no test format for the result type {kind.text}")

    def java_case(self):
        statements, arguments = "", []
        for position, (kind, name) in enumerate(self.inputs()):
            text = f"a[{position}]"
            if kind == "state":
                statements += f"{STRING_CLASS} {name} = makeString({text}); "
            elif kind == "size":
                arguments.append(f"Long.parseUnsignedLong({text})")
            elif kind == "bounds":
                arguments.append(f"sizes({text})")
            elif kind == "char":
                arguments.append(f"Integer.parseInt({text})")
            elif kind == "str":
                arguments.append(text)
            elif kind == "bytes":
                arguments.append(f"makeBytes({text})")
            elif kind == "byteslice":
                arguments.append(f"makeBytes({text}).asSlice()")
            elif kind == "units":
                arguments.append(f"units({text})")
            else:
                arguments.append(f"predicateString({text})")
        if self.translation.constructor:
            call = f"new {STRING_CLASS}({', '.join(arguments)})"
        elif self.translation.static:
            call = f"{STRING_CLASS}.{self.translation.name}({', '.join(arguments)})"
        else:
            call = f"s.{self.translation.name}({', '.join(arguments)})"
        parts = ["state(s)"] if self.signature.receiver and self.signature.receiver != "self" else []
        if self.name == "retain":
            statements += f'String status = "ok"; try {{ {call}; }} catch (Panic panic) {{ status = "panic"; }} '
            parts.insert(0, "status")
        elif self.signature.result is not None:
            statements += f"var r = {call}; "
            result = self.signature.result.text
            parts.insert(0, "fromUtf8(r)" if result == generate_utf.FROM_UTF8_RESULT else "fromUtf16(r)" if result == generate_utf.FROM_UTF16_RESULT
                         else "state(r)" if self.translation.result in (STRING_CLASS, "VecU8")
                         else "drained(r)" if self.translation.result == "StringDrain" else "show(r)")
        else:
            statements += f"{call}; "
        return f'            case "{self.identifier}" -> guard(() -> {{ {statements}return String.join("~", {", ".join(parts)}); }});\n'


STRING_DRAIN = "alloc::string::Drain"
STRING_DRAIN_RESULT = "alloc::string::Drain<'_>"


def string_drain_class(items):
    """Rust's String Drain: the chars of a range, double-ended. Its size_hint is Chars', from the
    bytes left (core/src/str/iter.rs 100-106: (len.div_ceil(4), Some(len)))."""
    impls = families.impl_ids(items, STRING_DRAIN, ["core::iter::Iterator", "core::iter::DoubleEndedIterator"],
                              required=["core::iter::Iterator", "core::iter::DoubleEndedIterator"])
    impls += families.impl_ids(items, STRING_DRAIN, ["core::iter::FusedIterator"])
    return f"""{families.HEADER}package dev.rjc.rust;

import dev.rjc.runtime.Option;
import dev.rjc.upstream.Rust;
import java.nio.charset.StandardCharsets;

/**
 * Rust's {{@code {STRING_DRAIN}}}: the chars of a range taken out of a {{@link {STRING_CLASS}}},
 * double-ended. A char is an {{@code int}} code point. The String's function that returns it is
 * {{@link {STRING_CLASS}#drain}}; the String cannot change while Rust's Drain lives.
 */
{families.rust_tag([STRING_DRAIN] + impls, "the chars leave the String when the Drain is made, which Rust does when it is dropped; nothing can read the String in between")}
public final class StringDrain implements DoubleEndedIterator<Integer, StringDrain> {{
    private final int[] chars;
    private int front;
    private int back;
    /** The UTF-8 bytes of the chars not yet taken: Chars' size_hint counts them. */
    private long bytes;

    /** The drain of the given text. Not a Rust function. */
    StringDrain(String text) {{
        chars = text.codePoints().toArray();
        back = chars.length;
        bytes = text.getBytes(StandardCharsets.UTF_8).length;
    }}

    private static int width(int ch) {{
        return ch < 0x80 ? 1 : ch < 0x800 ? 2 : ch < 0x10000 ? 3 : 4;
    }}

    /**
     * {{@code core::iter::Iterator::next}} for {{@code {STRING_DRAIN}}}.
     */
    @Rust(value = "core::iter::Iterator::next", part = "string::Drain")
    @Override public Option<Integer> next() {{
        if (front == back) return Option.none();
        bytes -= width(chars[front]);
        return Option.some(chars[front++]);
    }}

    /**
     * {{@code core::iter::DoubleEndedIterator::next_back}} for {{@code {STRING_DRAIN}}}.
     */
    @Rust(value = "core::iter::DoubleEndedIterator::next_back", part = "string::Drain")
    @Override public Option<Integer> nextBack() {{
        if (front == back) return Option.none();
        bytes -= width(chars[--back]);
        return Option.some(chars[back]);
    }}

    /**
     * {{@code core::iter::Iterator::size_hint}} for {{@code {STRING_DRAIN}}}: Chars', from the bytes left.
     */
    @Rust(value = "core::iter::Iterator::size_hint", part = "string::Drain")
    @Override public Tuple2<Long, Option<Long>> sizeHint() {{
        return SizeHint.of((bytes + 3) / 4, Option.some(bytes));
    }}

    /**
     * {{@code {STRING_DRAIN}::as_str}}: the chars not yet taken.
     */
    @Rust("#as_str")
    public String asStr() {{
        return new String(chars, front, back - front);
    }}
}}
"""


def string_drain_rows():
    """next and next_back of the native Drain, whose char items RjcItem carries as Java's int."""
    import generate_iter
    rows = []
    for java_name, (parameters, moves, generics, inputs, result, body) in (("next", generate_iter.NATIVE_ITERATOR["next"]),
                                                                          ("nextBack", generate_iter.NATIVE_DOUBLE_ENDED["nextBack"])):
        name = f"__rjc_stringdrain_{java_name.lower()}"
        rows.append(families.Row("dev.rjc.rust.StringDrain", java_name, parameters, True, True, name,
                                 families.wrapper(name, generics, inputs, result, body, True), moves))
    name = "__rjc_stringdrain_asstr"
    rows.append(families.Row("dev.rjc.rust.StringDrain", "asStr", 0, True, False, name,
                             families.wrapper(name, ["'a"], ["a0: &'a std::string::Drain<'_>"], "&'a str", "a0.as_str()", False)))
    return rows


def string_members(items, rules):
    for name in STRING_RULES:
        if not families.usable(items, f"{STRING}::{name}"):
            raise ValueError(f"{STRING}::{name} has a rule but is not a stable function on every packaged target")
    return [StringMember(name, items, rules) for name in STRING_RULES]


def string_class(group):
    import generate_stream
    return f"""{families.HEADER}package dev.rjc.rust;

import dev.rjc.runtime.Option;
import dev.rjc.runtime.Result;
import dev.rjc.upstream.Rust;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.function.Predicate;

/**
 * Rust's {{@code String}}: a growable UTF-8 text, owned and mutable. Java's {{@code String}} is
 * immutable UTF-16, so this is its own class; {{@link #asStr}} gives a Java {{@code String}}.
 *
 * <p>Lengths and indexes are byte counts of the UTF-8, in a {{@code long}} as Rust's {{@code usize}}.
 * A char is an {{@code int}} code point; one that is no Unicode scalar value panics. The bytes grow by
 * the rule of {{@code Vec<u8>}}, so the capacity is Rust's. Where Rust panics, these methods throw
 * {{@link Panic}}.
 */
@Rust("{STRING}")
public final class {STRING_CLASS} {{
{owned_buffer(STRING_CLASS, "byte", 8)}{generate_stream.STRING_MEMBERS}
    /** Inserts bytes at a boundary, growing as Rust's reserve does. */
    private void append(int at, byte[] bytes) {{
        reserve(bytes.length);
        System.arraycopy(data, at, data, at + bytes.length, length - at);
        System.arraycopy(bytes, 0, data, at, bytes.length);
        length += bytes.length;
    }}

    /** Adds a range of a text that cuts no surrogate pair, without an array of its own where it is ASCII. Not a Rust function. */
    @SuppressWarnings("deprecation")    // This getBytes copies the low bytes of the chars: for ASCII all there is.
    public void append(String text, int from, int to) {{
        if (dev.rjc.runtime.bridge.NativeText.allUnits(text, from, to) < 0x80) {{
            reserve(to - from);
            text.getBytes(from, to, data, length);
            length += to - from;
        }} else {{
            append(length, utf8(text.substring(from, to)));
        }}
    }}

    /** Whether a byte index starts a UTF-8 sequence or is the length: Rust's is_char_boundary. */
    private boolean boundary(long index) {{
        return index == 0 || index == length || Long.compareUnsigned(index, length) < 0 && (data[(int) index] & 0xC0) != 0x80;
    }}

    private int width(int at) {{
        int lead = data[at] & 0xFF;
        return lead < 0x80 ? 1 : lead < 0xE0 ? 2 : lead < 0xF0 ? 3 : 4;
    }}

    private int codePoint(int at) {{
        int lead = data[at];
        if (lead >= 0) return lead;
        int next = data[at + 1] & 0x3F;
        if (lead < (byte) 0xE0) return (lead & 0x1F) << 6 | next;
        next = next << 6 | data[at + 2] & 0x3F;
        return lead < (byte) 0xF0 ? (lead & 0x0F) << 12 | next : (lead & 0x07) << 18 | next << 6 | data[at + 3] & 0x3F;
    }}

    private static byte[] utf8(int ch) {{
        if (ch < 0 || ch > 0x10FFFF || ch >= 0xD800 && ch <= 0xDFFF) throw new Panic("the int is not a Unicode scalar value");
        if (ch < 0x80) return new byte[] {{(byte) ch}};
        if (ch < 0x800) return new byte[] {{(byte) (0xC0 | ch >> 6), (byte) (0x80 | ch & 0x3F)}};
        if (ch < 0x10000) return new byte[] {{(byte) (0xE0 | ch >> 12), (byte) (0x80 | ch >> 6 & 0x3F), (byte) (0x80 | ch & 0x3F)}};
        return new byte[] {{(byte) (0xF0 | ch >> 18), (byte) (0x80 | ch >> 12 & 0x3F), (byte) (0x80 | ch >> 6 & 0x3F), (byte) (0x80 | ch & 0x3F)}};
    }}

    private static byte[] utf8(String text) {{
        return dev.rjc.runtime.bridge.NativeText.utf8(text, "string").data;
    }}

    /** The text, as Rust's {{@code Display}} prints it. */
    @Override public String toString() {{
        return asStr();
    }}

{chr(10).join(member.java() for member in group)}{generate_sources.string_members()}}}
"""


STRING_TEST_METHODS = f"""
    private static {STRING_CLASS} makeString(String state) {{
        int colon = state.indexOf(':');
        {STRING_CLASS} string = {STRING_CLASS}.withCapacity(Long.parseLong(state.substring(0, colon)));
        string.pushStr(state.substring(colon + 1));
        return string;
    }}

    private static Predicate<Integer> predicateString(String name) {{
        return switch (name) {{
{"".join(f'            case "{text}" -> c -> {{ {java} }};{chr(10)}' for text, (_, java) in STRING_PREDICATES.items())}            default -> throw new AssertionError(name);
        }};
    }}

    private static String state({STRING_CLASS} string) {{
        return string.capacity() + "~" + string.asStr();
    }}

    private static String drained(StringDrain r) {{
        Tuple2<Long, Option<Long>> hint = r.sizeHint();
        Option<Integer> first = r.next();
        String rest = r.asStr();
        StringBuilder back = new StringBuilder();
        for (Option<Integer> c = r.nextBack(); c.isSome(); c = r.nextBack()) {{
            back.append(back.length() == 0 ? "" : ";").append(c.unwrap());
        }}
        return hint._0() + "/" + hint._1().unwrap() + "|" + (first.isSome() ? String.valueOf(first.unwrap()) : "") + "|" + rest + "|" + back;
    }}

    private static Tuple2<Bound<Long>, Bound<Long>> sizes(String label) {{
        String[] ends = label.split("_");
        return new Tuple2<>(sizeBound(ends[0]), sizeBound(ends[1]));
    }}

    private static Bound<Long> sizeBound(String text) {{
        if (text.equals("U")) return Bound.unbounded();
        long value = Long.parseLong(text.substring(1));
        return text.charAt(0) == 'I' ? Bound.included(value) : Bound.excluded(value);
    }}
"""


def string_body(name):
    import generate_deque
    text = STRING_RULES[name]
    if text in ("TRY_RESERVE_AMORTIZED", "TRY_RESERVE_EXACT"):
        text = (generate_deque.try_reserve(text == "TRY_RESERVE_EXACT").replace("{Z}", "1")
                .replace("{G}", "data = Arrays.copyOf(data, (int) (long) grown.ok().unwrap());"))
    return text

STRING_RUST_HELPERS = """
fn make_string(capacity: usize, text: &str) -> String {
    let mut string = String::with_capacity(capacity);
    string.push_str(text);
    string
}

fn string_state(string: &String) -> String {
    format!("{}~{}", string.capacity(), string)
}
"""


class Generated:
    """Everything the Vec rules produce, for tools/generate_families.py."""

    def __init__(self, items):
        self.groups = build(items)
        import generate_slice       # it imports this module
        string_rules = generate_slice.translator(items)
        string_rules.instances = {**string_rules.instances, "String": STRING_CLASS, "Vec<u8>": "VecU8",
                                  "Cow<str>": "String"}     # from_utf8_lossy: either case of the Cow is the text
        string_rules.classes["core::ops::Bound"] = string_rules.classes["Bound"] = "Bound"
        string_rules.classes["alloc::collections::TryReserveError"] = "TryReserveError"
        string_rules.classes[STRING_DRAIN] = "StringDrain"
        for java, rust in generate_utf.CLASSES.items():
            string_rules.classes[rust] = string_rules.classes[java] = java
        self.strings = string_members(items, string_rules)
        import generate_vec_more
        self.more = generate_vec_more.Generated(items)
        self.files = {JAVA / f"{class_name(families.ELEMENT[rust])}.java": vec_class(families.ELEMENT[rust], group, self.more.java(families.ELEMENT[rust]))
                      for rust, group in self.groups.items()}
        self.files.update(self.more.files)
        self.files[JAVA / "Panic.java"] = panic_class()
        self.files[JAVA / f"{STRING_CLASS}.java"] = string_class(self.strings)
        self.files[JAVA / "StringDrain.java"] = string_drain_class(items)
        self.files.update(generate_utf.files(items, JAVA))
        # Java class -> the Rust type it stands for; Panic is no Rust type.
        self.rust_types = {class_name(families.ELEMENT[rust]): VEC for rust in self.groups}
        self.rust_types["Panic"] = ""
        self.rust_types[STRING_CLASS] = STRING
        self.rust_types["StringDrain"] = STRING_DRAIN
        self.rust_types.update(generate_utf.CLASSES)
        self.rust_types.update(self.more.rust_types)
        self.files[TEST] = test_class(self.groups, self.strings)
        self.count = sum(len(group) for group in self.groups.values()) + len(self.strings) + self.more.count
        self.rows = [member.row() for group in self.groups.values() for member in group if member.native_reason() is None]
        self.rows += [member.row() for member in self.strings if member.native_reason() is None]
        self.rows += string_drain_rows() + generate_utf.native_rows()
        self.rows += self.more.native_rows()
        # Java class -> (Rust type, the value a local starts with). A Vec is owned: it is never copied.
        self.types = tuple((f"dev.rjc.rust.{class_name(families.ELEMENT[rust])}", (f"Vec<{rust}>", "Vec::new()", "owned"))
                           for rust in self.groups) \
            + ((f"dev.rjc.rust.{STRING_CLASS}", ("String", "String::new()", "owned")),
               # A Drain has no Default: a local of it starts unassigned (NativeIr.RustValue.ASSIGNED).
               ("dev.rjc.rust.StringDrain", ("std::string::Drain<'_>", "<assigned before use>", "owned"))) \
            + generate_utf.NATIVE_TYPES

    def rust_program(self):
        return rust_program(self.groups, self.strings)
