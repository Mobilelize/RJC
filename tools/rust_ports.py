"""List what RJC provides of the Rust libraries, from @Rust annotations and the Rust snapshot.

The annotations in the Java sources are the only record of the correspondence. This tool reads
them, compares them with definitions/rust-snapshot, and generates docs/RUST-PORTS.md. A tag that
the snapshot does not contain is reported; it is not an error.
"""

import argparse
from collections import defaultdict
from dataclasses import dataclass
from pathlib import Path
import re
import sys

import rust_signature
import rust_snapshot

ROOT = Path(__file__).resolve().parents[1]
SOURCES = ("runtime/src/main/java", "compiler/src/main/java")
DOCUMENT = Path("docs/RUST-PORTS.md")
ANNOTATION = ("dev", ".", "rjc", ".", "upstream", ".", "Rust")
TOKEN = re.compile(r'//[^\n]*|/\*.*?\*/|"""(?:\\.|.)*?"""|"(?:\\.|[^"\\\n])*"|\'(?:\\.|[^\'\\\n])*\'|[A-Za-z_$][\w$]*|\S', re.S)
TYPE_WORDS = {"class", "interface", "enum", "record"}
CONTAINERS = {"struct", "enum", "union", "trait", "primitive"}


@dataclass
class Port:
    tag: str            # as written, with "#" already expanded
    java: str           # package.Class.member
    file: str
    line: int
    member: str         # type, method or field
    part: str = ""
    adapted: str = ""
    revisit: str = ""
    instance: str = ""  # the concrete Rust type (on a class) or path (on a member) for a generic item
    result: str = ""    # Java result type of a method; empty for a constructor
    parameters: tuple = ()
    item: str = ""      # snapshot id, empty when the snapshot does not contain the tag
    problem: str = ""
    missing: tuple = () # on a class's first tag: ("<id>: <reason>", ...) from @Rust(missing = ...), "#" expanded


def tokens(text):
    result, line, counted = [], 1, 0
    for match in TOKEN.finditer(text):
        token = match.group()
        if token.startswith("//") or token.startswith("/*"):
            continue
        line += text.count("\n", counted, match.start())
        counted = match.start()
        result.append((token, line))
    return result


def literal(token):
    body = token[3:-3] if token.startswith('"""') else token[1:-1]
    return re.sub(r"\\(.)", lambda match: {"n": "\n", "t": "\t"}.get(match.group(1), match.group(1)), body)


def closing(stream, start):
    """Index after the parenthesis group that opens at start."""
    depth = 0
    for index in range(start, len(stream)):
        if stream[index][0] == "(":
            depth += 1
        elif stream[index][0] == ")":
            depth -= 1
            if depth == 0:
                return index + 1
    raise ValueError("unbalanced parentheses")


def arguments(stream):
    """Parses the tokens between the parentheses of an annotation into {name: [strings]}."""
    parts, current, depth = [], [], 0
    for token, _ in stream:
        if token == "{":
            depth += 1
        elif token == "}":
            depth -= 1
        if token == "," and depth == 0:
            parts.append(current)
            current = []
        else:
            current.append(token)
    if current:
        parts.append(current)
    result = {}
    for part in parts:
        name = "value"
        if len(part) > 1 and part[1] == "=":
            name, part = part[0], part[2:]
        values, text, seen = [], "", False
        for token in part:
            if token.startswith('"'):
                text += literal(token)
                seen = True
            elif token in (",", "}") and seen:
                values.append(text)
                text, seen = "", False
            elif token not in ("{", "+", ",", "}"):
                raise ValueError(f"@Rust {name} must be a string literal, found {token}")
        if seen:
            values.append(text)
        result[name] = values
    return result


def scan(path, relative, others=None):
    """Returns the ports that one Java source declares.

    `others` maps the simple name of another annotation to a list; each use is appended to it as
    (values, declaration name, line), so that other tools read their annotations the same way.
    """
    stream = tokens(path.read_text(encoding="utf-8"))
    package = ""
    for index, (token, _) in enumerate(stream):
        if token == "package":
            end = next(position for position in range(index, len(stream)) if stream[position][0] == ";")
            package = "".join(token for token, _ in stream[index + 1:end])
            break
    ports, stack, depth = [], [], 0      # stack: (body depth, class name, base tag)
    pending = None                       # (name, base) of a type whose body has not opened
    tagged = {}                          # index of a type keyword -> base tag
    index = 0
    while index < len(stream):
        token, line = stream[index]
        if token == "@" and index + 1 < len(stream) and stream[index + 1][0] != "interface":
            end = index + 1
            while end + 1 < len(stream) and stream[end + 1][0] == ".":
                end += 2
            name = tuple(token for token, _ in stream[index + 1:end + 1])
            after = end + 1
            has_arguments = after < len(stream) and stream[after][0] == "("
            if has_arguments:
                after = closing(stream, after)
            if name == ("Rust",) or name == ANNOTATION:
                values = arguments(stream[end + 2:after - 1]) if has_arguments else {}
                target, keyword, shape = declaration(stream, after)
                if target[1] == "method" and shape[0] == "" and (not stack or stack[-1][1] != target[0]):
                    target, shape = (target[0], "field"), ("", ())      # an enum constant with arguments
                owner = ".".join([package] + [entry[1] for entry in stack]).strip(".")
                base = next((entry[2] for entry in reversed(stack) if entry[2]), "")
                first = ""
                expand = lambda text: first + "::" + text[1:] if text.startswith("#") else text
                for tag in values.get("value", []):
                    problem = ""
                    if tag.startswith("#"):
                        if base:
                            tag = base + "::" + tag[1:]
                        else:
                            problem = "relative tag outside a class tagged with @Rust"
                    first = first or tag
                    ports.append(Port(tag, f"{owner}.{target[0]}".strip("."), relative, line, target[1],
                                      "".join(values.get("part", [])), "".join(values.get("adapted", [])),
                                      "".join(values.get("revisit", [])), "".join(values.get("instance", [])),
                                      shape[0], shape[1], problem=problem,
                                      missing=tuple(expand(entry) for entry in values.get("missing", []))
                                      if tag == first and target[1] == "type" else ()))
                if keyword is not None:
                    tagged[keyword] = first
            elif others is not None and name[-1] in others:
                values = arguments(stream[end + 2:after - 1]) if has_arguments else {}
                others[name[-1]].append((values, declaration(stream, after)[0][0], line))
            index = after
            continue
        if token in TYPE_WORDS and index + 1 < len(stream) and re.fullmatch(r"[A-Za-z_$][\w$]*", stream[index + 1][0]) \
                and (index == 0 or stream[index - 1][0] != ".") \
                and (token != "record" or index + 2 < len(stream) and stream[index + 2][0] in "(<"):
            pending = (stream[index + 1][0], tagged.get(index, ""))
        elif token == "{":
            depth += 1
            if pending:
                stack.append((depth, pending[0], pending[1]))
                pending = None
        elif token == "}":
            depth -= 1
            while stack and stack[-1][0] > depth:
                stack.pop()
        elif token == ";" and pending:
            pending = None
        index += 1
    return ports


MODIFIERS = {"public", "protected", "private", "static", "final", "abstract", "default", "synchronized", "native",
             "strictfp", "sealed", "non", "-", "transient", "volatile"}


def declaration(stream, index):
    """Finds what an annotation applies to.

    Returns ((name, kind), index of the type keyword or None, (result type, parameter types)).
    """
    seen, depth = [], 0         # depth: inside <...>, where a comma separates type arguments
    while index < len(stream):
        token = stream[index][0]
        if token == "@":
            index += 1
            while index + 1 < len(stream) and stream[index + 1][0] == ".":
                index += 2
            index += 1
            if index < len(stream) and stream[index][0] == "(":
                index = closing(stream, index)
            continue
        if token in TYPE_WORDS and index + 1 < len(stream) and re.fullmatch(r"[A-Za-z_$][\w$]*", stream[index + 1][0]):
            return (stream[index + 1][0], "type"), index, ("", ())
        if token == "(":
            return (seen[-1] if seen else "?", "method"), None, (java_type(seen[:-1]), parameters(stream, index))
        depth += token == "<"
        depth -= token == ">"
        if token in ("{", ";", "=", "}") or token == "," and depth == 0:
            return (seen[-1] if seen else "?", "field"), None, ("", ())
        seen.append(token)
        index += 1
    return (seen[-1] if seen else "?", "field"), None, ("", ())


def java_type(words):
    """The type text of a declaration prefix: modifiers and a leading type-parameter list are dropped."""
    words = [word for word in words if word not in MODIFIERS]
    if words and words[0] == "<":
        depth = 0
        for position, word in enumerate(words):
            depth += word == "<"
            depth -= word == ">"
            if depth == 0:
                words = words[position + 1:]
                break
    return "".join(words)


def parameters(stream, start):
    end = closing(stream, start) - 1
    groups, current, depth, index = [], [], 0, start + 1
    while index < end:
        token = stream[index][0]
        if token == "@":
            index += 2
            while index < end and stream[index][0] == ".":
                index += 2
            if index < end and stream[index][0] == "(":
                index = closing(stream, index)
            continue
        depth += token == "<"
        depth -= token == ">"
        if token == "," and depth == 0:
            groups.append(current)
            current = []
        else:
            current.append(token)
        index += 1
    if current:
        groups.append(current)
    return tuple(java_type(group[:-1]) for group in groups)


def collect(root=ROOT):
    ports = []
    for source in SOURCES:
        for path in sorted((root / source).rglob("*.java")):
            ports.extend(scan(path, path.relative_to(root).as_posix()))
    return ports


def analyse(ports, items, aliases):
    """Resolves each port against the snapshot and marks ids tagged more than once."""
    seen = defaultdict(list)
    # A member of a class for one instance (RangeI16 for Range<i16>) provides the item for that
    # instance; its own instance (Shl<i8>, TryFrom<usize>) tells apart trait implementations.
    instances = {port.java: port.instance for port in ports if port.member == "type"}
    for port in ports:
        if port.problem:
            continue
        port.item = rust_snapshot.resolve(port.tag, items, aliases) or ""
        if port.item:
            owner = port.java if port.member == "type" else port.java.rsplit(".", 1)[0]
            seen[(port.item, port.part, port.instance, instances.get(owner, ""))].append(port)
        else:
            port.problem = "not in the snapshot"
    for (item, part, _, _), group in seen.items():
        if len(group) > 1:
            for port in group:
                port.problem = "tagged more than once" + ("" if part else "; give each a part")
    return ports


def member_index(items, held=[None, None]):
    """{container: the ids that start with it and `::` or `<`, in the snapshot's order}, kept for the last snapshot."""
    if held[0] is not items:
        index = {}
        for identifier in items:
            for match in re.finditer("::|<", identifier):
                index.setdefault(identifier[:match.start()], []).append(identifier)
        held[:] = items, index
    return held[1]


def members(container, items):
    return member_index(items).get(container, [])


def coverage(ports, items):
    """Rows (container, provided stable, stable, provided, total) for each tagged Rust type."""
    provided = {port.item for port in ports if port.item}
    rows = []
    for container in sorted({port.item for port in ports if port.item and items[port.item]["kind"] in CONTAINERS}):
        inside = members(container, items)
        stable = [identifier for identifier in inside if items[identifier]["stability"].startswith("stable")]
        rows.append((container, sum(identifier in provided for identifier in stable), len(stable),
                     sum(identifier in provided for identifier in inside), len(inside)))
    return rows


BUCKETS = (
    ("provided", "has a Java counterpart (@Rust)"),
    ("no packaged target", "exists on none of the targets RJC packages for"),
    ("deprecated", "deprecated in Rust"),
    ("unstable", "needs a nightly feature; not usable from the stable toolchain"),
    ("trait implementation", "one row per impl; usable from generated Rust without a Java counterpart"),
    ("unsafe", "unsafe fn; exposing it needs verified safety conditions"),
    ("target-specific", "exists on some packaged targets only"),
    ("open", "stable, safe, on every target, no Java counterpart yet"),
)


def bucket(identifier, item, provided):
    """One mechanical bucket per item, by the first fact that applies. A bucket is a fact, not a decision."""
    if identifier in provided:
        return "provided"
    if item["targets"] == "none":
        return "no packaged target"
    if "deprecated" in item["stability"]:
        return "deprecated"
    if item["stability"].startswith("unstable"):
        return "unstable"
    if item["kind"] in ("impl", "negative impl"):
        return "trait implementation"
    if rust_signature.unsafe(item):
        return "unsafe"
    if item["targets"] != "all":
        return "target-specific"
    return "open"


def accounting(ports, items):
    provided = {port.item for port in ports if port.item}
    counts = defaultdict(int)
    for identifier, item in items.items():
        counts[bucket(identifier, item, provided)] += 1
    return counts


PRIMITIVE_NAMES = r"\b(?:[iu](?:8|16|32|64|128|size)|f(?:16|32|64|128))\b"


def shape(signature):
    """A signature with the type and width removed, so that i32::wrapping_add and u64::wrapping_add agree."""
    return re.sub(r"\d+", "N", re.sub(PRIMITIVE_NAMES, "Self", signature))


def families(items, provided, prefix="", minimum=2):
    """Groups members with the same name, kind and signature shape across types: one rule can cover a group."""
    groups = defaultdict(list)
    for identifier, item in items.items():
        if identifier.startswith("impl ") or "::" not in identifier or item["kind"] not in (
                "method", "assoc fn", "assoc const"):
            continue
        owner, name = identifier.rsplit("::", 1)
        if owner.startswith(prefix):
            groups[(name.split("#")[0], item["kind"], shape(item["signature"]))].append(identifier)
    rows = [(name, kind, members, signature, sum(identifier in provided for identifier in members))
            for (name, kind, signature), members in groups.items() if len(members) >= minimum]
    return sorted(rows, key=lambda row: (-len(row[2]), row[0], row[3]))


def translator(ports, items):
    """A translator that knows the Java class tagged for each Rust type."""
    tagged, tuples, slices, instances = {}, set(), {}, {}
    for port in ports:
        # A class also lists the trait implementations it provides; they name no Java class for a type.
        if port.member != "type" or not port.item or port.item.startswith("impl "):
            continue
        java = port.java.rsplit(".", 1)[-1]
        if port.item == "slice" and re.fullmatch(r"\[\w+\]", port.instance):
            # The classes for &[T] and &mut [T] of one element type; the part names the reference.
            pair = slices.setdefault(port.instance[1:-1], ["", ""])
            pair[1 if port.part.startswith("&mut") else 0] = java
        elif port.item == "tuple":
            if re.fullmatch(r"Tuple\d+", java):
                tuples.add(int(java[5:]))
        elif items[port.item]["kind"] in CONTAINERS and not port.instance:
            # A class for one instance of a generic Rust type (Vec<i32>) is not the class of the type.
            tagged[port.item] = java
        elif "<" in port.instance:
            # The class of one instance, found where a signature names that instance by its full path.
            arguments = port.instance[port.instance.index("<"):]
            # Also by the short name, which the snapshot writes when no other type shares it.
            for name in rust_signature.class_map({port.item: java}, items):
                instances[name + arguments] = java
    complete = {element: tuple(pair) for element, pair in slices.items() if all(pair)}
    return rust_signature.Translator(rust_signature.class_map(tagged, items), tuples, complete, instances)


def translations(ports, items, prefix=""):
    """(id, translation) for every function row under a prefix."""
    rules = translator(ports, items)
    return [(identifier, rules.translate(identifier, item)) for identifier, item in items.items()
            if identifier.startswith(prefix) and rust_signature.function(item)]


def blockers(translated):
    """Rust types without a Java class, by the number of functions each one alone keeps from translating."""
    counts = defaultdict(int)
    for _, translation in translated:
        suffix = ": no Java class is tagged for this Rust type"
        missing = {reason[:-len(suffix)] for reason in translation.reasons if reason.endswith(suffix)}
        if len(translation.reasons) == len(missing) == 1:
            counts[next(iter(missing))] += 1
    return sorted(counts.items(), key=lambda entry: (-entry[1], entry[0]))


# A reason from the translator -> the missing rule it stands for. The first match wins.
REACH_RULES = (
    (r"unsafe fn", "unsafe functions: verified safety conditions"),
    (r"const generic", "const generic parameters"),
    (r"methods of the primitive type (\w+)", "methods of the primitive type {0}"),
    (r"(.+): no Java class is tagged for this Rust type", "a Java class for a Rust type"),
    (r"&mut \w+: Java has no reference to a primitive|&mut self on a primitive", "&mut to a primitive"),
    (r".*: associated type", "associated types (the implementor fixes them)"),
    (r".*: trait object", "trait objects (dyn)"),
    (r".*: opaque type", "opaque types (impl Trait)"),
    (r".*: function pointer", "function pointers"),
    (r".*: raw pointer", "raw pointers"),
    (r"the function never returns", "functions that never return"),
    (r"str by value|.*: unsized slice by value", "unsized values"),
    (r"slice of|array of", "slices and arrays of non-primitives"),
    (r".*no TupleN record", "tuples of other lengths"),
    (r"no java.util.function type", "closures of other shapes"),
    (r"receiver ", "receivers such as self: Pin<&mut Self>"),
    (r"&mut str", "&mut str"),
)
# Java types a translated signature may use that native code has no value for yet.
NOT_NATIVE = (
    (r"\b(Supplier|BooleanSupplier|Runnable|Function|Predicate|Consumer|BiFunction|BiPredicate|BiConsumer)\b", "closures"),
    (r"\bString\b", "strings"),
    (r"\[\]", "Java arrays"),
)


def reach_rule(reason):
    for pattern, rule in REACH_RULES:
        match = re.match(pattern, reason)
        if match:
            return rule.format(*match.groups())
    return "syntax without a rule: " + reason.split(":")[0][:40]


def reach(ports, items):
    """How far the signature rules reach into the stable snapshot, and what the rest waits for.

    Returns (function rows, stable rows on every target, status counts, native-ready count,
    what keeps translated signatures from native code, greedy order of missing rules as
    (rule, functions it blocks, functions it newly unlocks given the rules above it),
    the Rust types without a class by functions they alone block, how many native-ready functions
    Java provides, the owners of those it does not).

    A generic Rust function is one row here, whatever the number of instances Java has of it.
    """
    rules = translator(ports, items)
    rows = [(identifier, item) for identifier, item in items.items() if rust_signature.function(item)]
    stable = [(identifier, item) for identifier, item in rows
              if item["targets"] == "all" and item["stability"].startswith("stable")]
    status, native, waiting, blocked, types = defaultdict(int), 0, defaultdict(int), [], defaultdict(int)
    provided, done, owners = {port.item for port in ports if port.item}, 0, defaultdict(int)
    for identifier, item in stable:
        translation = rules.translate(identifier, item)
        status[translation.status] += 1
        if not translation.reasons:
            text = translation.java("Owner")
            missing = [name for pattern, name in NOT_NATIVE if re.search(pattern, text)]
            native += not missing
            if not missing and identifier in provided:
                done += 1
            elif not missing:
                owners[identifier.rsplit("::", 1)[0] if "::" in identifier else "(free function)"] += 1
            for name in missing:
                waiting[name] += 1
            continue
        blocked.append({reach_rule(reason) for reason in translation.reasons})
        suffix = ": no Java class is tagged for this Rust type"
        named = {reason[:-len(suffix)] for reason in translation.reasons if reason.endswith(suffix)}
        if len(named) == len(translation.reasons) == 1:
            types[next(iter(named))] += 1
    order, solved, remaining = [], set(), list(blocked)
    while remaining:
        candidates = {rule for needs in remaining for rule in needs}
        gain = lambda rule: sum(1 for needs in remaining if needs <= solved | {rule})
        best = max(sorted(candidates), key=lambda rule: (gain(rule), sum(1 for needs in remaining if rule in needs)))
        order.append((best, sum(1 for needs in blocked if best in needs), gain(best)))
        solved.add(best)
        remaining = [needs for needs in remaining if not needs <= solved]
    return len(rows), len(stable), status, native, sorted(waiting.items(), key=lambda entry: -entry[1]), order,         sorted(types.items(), key=lambda entry: (-entry[1], entry[0])), done,         sorted(owners.items(), key=lambda entry: (-entry[1], entry[0]))


INTEGER_NAMES = {"i8", "i16", "i32", "i64", "i128", "isize", "u8", "u16", "u32", "u64", "u128", "usize"}
COPY_VALUES = INTEGER_NAMES | {"f32", "f64", "bool", "char", "core::num::Wrapping", "core::num::Saturating", "core::num::NonZero"}
ASSIGNED = "assigns to a Copy value: in Java a = a.add(b); a mutating method would change every alias on the JVM"


def java_supertypes(root=ROOT):
    """Simple name of each Java type in the sources -> the simple names of every type it extends or implements, transitively.

    Read from the declarations' headers; a name that two packages share merges their supertypes, which only ever adds."""
    direct = defaultdict(set)
    header = re.compile(r"\b(?:class|interface|record|enum)\s+(\w+)([^{;]*)\{")
    for source in SOURCES:
        for path in sorted((root / source).rglob("*.java")):
            text = re.sub(r"//[^\n]*|/\*.*?\*/|\"(?:\\.|[^\"\\])*\"", " ", path.read_text(encoding="utf-8"), flags=re.S)
            for match in header.finditer(text):
                rest = re.sub(r"\([^)]*\)", " ", match.group(2))       # a record's components
                depth, words = 0, []
                for token in re.findall(r"[<>]|\w+", rest):
                    if token == "<":
                        depth += 1
                    elif token == ">":
                        depth -= 1
                    elif depth == 0:
                        words.append(token)
                direct[match.group(1)].update(word for word in words if word not in ("extends", "implements", "permits")
                                              and word[0].isupper())
    closed = {}
    def close(name, seen=()):
        if name in closed:
            return closed[name]
        result = set()
        for parent in direct.get(name, ()):
            if parent not in seen:
                result |= {parent} | close(parent, seen + (name,))
        closed[name] = result
        return result
    for name in list(direct):
        close(name)
    return closed


# Trait functions whose result type the caller chooses (S: Sum<Self::Item>), which Java does not infer: on a generic
# iterator class they have no Java method; the classes of numbers' iterators have their own.
CHOSEN_RESULT = {f"core::iter::Iterator::{name}": f"{name}: the result type is chosen by the type the result goes to, which Java does not infer; "
                 "the iterators of numbers have their own" for name in ("sum", "product")}


def omitted_reason(function, implementor):
    """Why a trait function has no Java method on purpose, or "" when it is only not written yet."""
    trait, name = function.rsplit("::", 1)
    if name == "clone_from":
        return "clone_from: *self = source.clone(), in Java a = b.clone(); Rust's own only saves an allocation"
    if implementor in COPY_VALUES and trait.endswith("Assign"):
        return ASSIGNED
    return ""


def trait_reach(ports, items):
    """The same measurement for trait functions, one row per implementation and function.

    `core::ops::Add::add` is one row of the snapshot, but a different Java method for every type
    that implements Add. This counts each pair of a stable implementation row and a stable
    function of its trait, with the types the implementation row fixes.

    Returns a dictionary: implementations (rows counted), skipped (implementations for a
    reference, which Java has no separate type for), pairs, status counts, native, waiting,
    provided, omitted (not provided on purpose, by reason), traits (not provided, by trait),
    implementors (not provided, by type), blocked (missing rules by pairs they block),
    unprovided (function, implementation row, Java signature).

    Java has no reference to a value: Add<&i32> for i32 is the Java method of Add<i32> for i32,
    and is provided when that one is.
    """
    rules = translator(ports, items)
    usable = lambda item: item["targets"] == "all" and item["stability"].startswith("stable")
    functions = defaultdict(list)
    for identifier, item in items.items():
        if "trait" in item["kind"] and rust_signature.function(item) and usable(item):
            functions[identifier.rsplit("::", 1)[0]].append(identifier)
    owners = {}
    for port in ports:          # the class's type tag, not the implementations listed after it
        if port.member == "type" and not port.tag.startswith("impl "):
            owners.setdefault(port.java, port)
    provided = defaultdict(set)         # (function, implementor) -> the trait arguments the methods chose
    for port in ports:
        owner = owners.get(port.java.rsplit(".", 1)[0])
        if port.member == "method" and port.item and owner and owner.item:
            provided[(port.item, owner.item)].add(tuple(rust_signature.type_arguments(port.instance)[1]) if port.instance else ())
    # A method of the trait's own Java interface (a default method, or one every class must write) is a method of
    # each class that implements the interface.
    java_of = {port.item: port.java for port in owners.values() if port.item}
    on_java = defaultdict(set)          # function -> simple names of the Java types that have a method for it
    for port in ports:
        owner = owners.get(port.java.rsplit(".", 1)[0])
        if port.member == "method" and port.item and owner:
            on_java[port.item].add(owner.java.rsplit(".", 1)[-1])
    # Functions a trait's Java interface leaves out on purpose, with the reason (@Rust(missing = ...) on its type).
    declared = {}
    for port in owners.values():
        for entry in port.missing:
            identifier, _, reason = entry.partition(": ")
            declared[identifier] = reason
    # The types Rust walks from the back: rev has the bound Self: DoubleEndedIterator.
    backward = {rust_signature.type_arguments(identifier.split(" for ", 1)[1])[0] for identifier in items
                if identifier.startswith("impl core::iter::DoubleEndedIterator for ")}
    copied = {rust_signature.type_arguments(identifier.split(" for ", 1)[1])[0] for identifier in items
              if identifier.startswith("impl core::marker::Copy for ")}
    supertypes = java_supertypes()
    result = {"implementations": 0, "skipped": 0, "pairs": 0, "status": defaultdict(int), "native": 0, "provided": 0, "inherited": 0}
    waiting, traits, implementors, blocked = defaultdict(int), defaultdict(int), defaultdict(int), defaultdict(int)
    unprovided, omitted = [], defaultdict(int)
    for identifier, item in items.items():
        if item["kind"] != "impl" or not usable(item):
            continue
        trait = re.match(r"[\w:]+", identifier[5:]).group()
        if trait not in functions:
            continue
        rest = identifier[5 + len(trait):]
        wanted = None
        if rest.startswith("<"):
            end = rust_signature.group(rest, 0)
            wanted = [part.strip() for part in rust_signature.split(rest[1:end - 1], ",") if not part.strip().startswith("'")]
            rest = rest[end:]
        target = rest[5:]
        if target.startswith("&"):
            result["skipped"] += 1
            continue
        implementor = rust_signature.type_arguments(target)[0]
        if implementor not in items:
            continue
        result["implementations"] += 1
        fixed = rust_signature.implementation(items, trait, implementor, target, wanted)
        # An instance the row names in full (Saturating<i32>) is the Java class of that instance.
        own = re.search(r"\bimpl<", item["signature"])
        instance = target if "<" in target and not own else ""
        parameters = [part.split(":")[0].strip() for part in rust_signature.split(
            item["signature"][own.end():rust_signature.group(item["signature"], own.end() - 1) - 1], ",")] if own else []
        parameters = [name for name in parameters if not name.startswith("const ")]
        for function in functions[trait]:
            result["pairs"] += 1
            translation = rules.translate(function, items[function], instance, "", implementor, fixed, parameters)
            result["status"][translation.status] += 1
            if translation.reasons:
                for rule in {reach_rule(reason) for reason in translation.reasons}:
                    blocked[rule] += 1
                continue
            text = translation.java("Owner")
            missing = [name for pattern, name in NOT_NATIVE if re.search(pattern, text)]
            for name in missing:
                waiting[name] += 1
            if missing:
                continue
            result["native"] += 1
            # Add<&Saturating<i32>> is another implementation than Add: a method provides the
            # one whose trait arguments it names, or the one without arguments.
            chosen = provided.get((function, implementor), ())
            asked = [re.sub(r"^&(?:'\w+ )?", "", argument) for argument in wanted or ()]
            if asked != list(wanted or ()) and len(asked) == 1 and (target == asked[0] or target.endswith("::" + asked[0])):
                asked = []          # Add<&Self>: the default argument, by reference
            if any(len(arguments) == len(asked) and all(a == b or b in parameters for a, b in zip(arguments, asked))
                   for arguments in chosen):
                result["provided"] += 1
            elif implementor in java_of and on_java.get(function, set()) & supertypes.get(java_of[implementor].rsplit(".", 1)[-1], set()):
                result["provided"] += 1
                result["inherited"] += 1
            elif function == "core::iter::Iterator::rev" and implementor not in backward:
                omitted["rev: Rust has it only on a DoubleEndedIterator, which this type is not"] += 1
            elif function == "core::clone::Clone::clone" and implementor in copied:
                omitted["clone of a Copy type: the Java value is its own copy"] += 1
            elif function in declared and trait in java_of:
                omitted[declared[function].split(";")[0]] += 1
            elif function in CHOSEN_RESULT:
                omitted[CHOSEN_RESULT[function]] += 1
            elif omitted_reason(function, implementor):
                omitted[omitted_reason(function, implementor)] += 1
            else:
                traits[trait] += 1
                implementors[implementor] += 1
                unprovided.append((function, identifier, text))
    result["unprovided"] = unprovided       # (function, implementation row, Java signature)
    order = lambda counts: sorted(counts.items(), key=lambda entry: (-entry[1], entry[0]))
    result.update(omitted=order(omitted), waiting=order(waiting), traits=order(traits), implementors=order(implementors), blocked=order(blocked))
    return result


def implementing_classes(items):
    """(trait, type) -> its type parameters without the allocator, for each impl of a trait for a generic type.

    A trait with arguments is named with them: core::convert::From<T>."""
    found = {}
    for identifier, item in items.items():
        header = re.fullmatch(r"impl ([\w:]+(?:<.+>)?) for ([\w:]+)<(.*)>", identifier)
        if not header:
            continue
        arguments = [argument for argument in header.group(3).split(", ")
                     if not re.search(rf"\b{re.escape(argument)}: (?:~const )?Allocator\b", item["signature"])]
        if arguments and all(re.fullmatch(r"[A-Z]\w*", argument) for argument in arguments):
            found.setdefault(header.group(1, 2), arguments)
    return found


def structure(ports, items):
    """Compares each tagged Java method with the translation of its Rust item.

    Returns rows (port, expected, actual, same, declared). `declared` means the method or its
    class states a difference with adapted or revisit, so a difference is on record.
    """
    rules = translator(ports, items)
    generic = implementing_classes(items)
    # The owner is the class's type tag, not the trait implementations listed after it.
    owners = {}
    for port in ports:
        if port.member == "type" and not port.tag.startswith("impl "):
            owners.setdefault(port.java, port)
    rows = []
    for port in ports:
        if port.member != "method" or not port.item or not rust_signature.function(items[port.item]):
            continue
        owner = owners.get(port.java.rsplit(".", 1)[0])
        # A trait function tagged inside the class of an implementing type is that type's implementation.
        trait_function = "trait" in items[port.item]["kind"]
        implementor = owner.item if owner and owner.item and trait_function and owner.item != port.item.rsplit("::", 1)[0] else ""
        # The implementation row gives the trait's parameters and associated types for this implementor.
        # The method's own instance says which instance of a generic function it is: get::<usize>.
        fixed = rust_signature.fixed_types(items, port.item, items[port.item], implementor, owner.instance if owner else "", port.instance)
        self_class, parameters = owner.java.rsplit(".", 1)[-1] if owner and owner.instance else "", ()
        if implementor and not owner.instance:
            # Self in a generic Java class: Rc<T> for `impl Clone for Rc<T, A>`.
            arguments = port.instance[port.instance.index("<"):] if "<" in (port.instance or "") else ""
            named = generic.get((port.item.rsplit("::", 1)[0] + arguments, implementor))
            self_class = f"{owner.java.rsplit('.', 1)[-1]}<{', '.join(named)}>" if named else ""
        if trait_function and owner and owner.item == port.item.rsplit("::", 1)[0]:
            # The Java interface of the trait itself: by convention its type parameter T is
            # Self::Item and S is Self (tools/generators/generate_iter.py).
            fixed, self_class, parameters = {"Self::Item": "T"}, "S", ("T",)
        expected = rules.translate(port.item, items[port.item], owner.instance if owner else "", self_class, implementor, fixed, parameters)
        actual = f"{port.result or 'new'}({', '.join(port.parameters)})"
        if expected.reasons:
            rows.append((port, "no rule: " + "; ".join(expected.reasons), actual, False,
                         bool(port.adapted or port.revisit or owner and (owner.adapted or owner.revisit))))
            continue
        wanted = [kind for _, kind in expected.parameters]
        # A Java constructor stands for any Rust function that makes the owner type.
        owner_class = owner.java.rsplit(".", 1)[-1] if owner else rules.owner_class(port.item.rsplit("::", 1)[0])
        makes_owner = expected.constructor or expected.static and expected.result == owner_class
        wanted_result = "new" if port.result == "" and makes_owner else expected.result
        same = [rust_signature.normalize(kind) for kind in wanted] == [rust_signature.normalize(kind) for kind in port.parameters] \
            and rust_signature.normalize(wanted_result) == rust_signature.normalize(port.result or "new")
        rows.append((port, f"{wanted_result}({', '.join(wanted)})", actual, same,
                     bool(port.adapted or port.revisit or owner and (owner.adapted or owner.revisit))))
    return rows


def undeclared(ports, items):
    """Tagged methods whose structure differs from the Rust item without a stated reason."""
    return [row for row in structure(ports, items) if not row[3] and not row[4]]


def document(header, ports, items):
    escape = lambda text: text.replace("|", "\\|")
    lines = ["# Rust library coverage", "",
             "Generated by `python tools/rjc_dev.py generate` from the `@Rust` annotations in the Java sources",
             "and the snapshot in `definitions/rust-snapshot`. Do not edit this file; annotate the code.", "",
             f"Snapshot: Rust {header['release']} (`{header['commit']}`), {len(items)} public items in core, alloc and std,",
             f"documented for {len(header['targets'])} targets: " + ", ".join(f"`{triple}`" for triple in header["targets"]) + ".",
             "An annotation records where an API comes from. It is not a test result.", "",
             "## Every snapshot item, by the first fact that applies", "",
             "| Items | Bucket | Meaning |", "|---|---|---|"]
    counts = accounting(ports, items)
    lines += [f"| {counts[name]} | {name} | {meaning} |" for name, meaning in BUCKETS]
    lines += ["", "The buckets are mechanical facts from the snapshot. Deciding how an open item is provided",
              "(direct reuse, generated mapping, adapter, not applicable) is recorded on the Java declaration.", "",
             ]
    lines += ["## Tagged Rust types", "",
              "| Rust type | Stable members provided | All members provided |", "|---|---|---|"]
    for container, stable_done, stable, done, total in coverage(ports, items):
        lines.append(f"| `{escape(container)}` | {stable_done} of {stable} | {done} of {total} |")
    lines += ["", "List what is missing with `python tools/rjc_dev.py ports --missing <type>`.", "",
              "## Provided items", "", "| Rust item | Java | Notes |", "|---|---|---|"]
    for port in sorted((port for port in ports if port.item), key=lambda port: (port.item, port.part, port.java)):
        notes = [f"part: {port.part}" if port.part else "", f"adapted: {port.adapted}" if port.adapted else "",
                 f"revisit: {port.revisit}" if port.revisit else "",
                 items[port.item]["stability"] if not items[port.item]["stability"].startswith("stable") else "",
                 f"targets: {items[port.item]['targets']}" if items[port.item]["targets"] != "all" else "",
                 port.problem]
        lines.append(f"| `{escape(port.item)}` | `{port.java}` | {escape('; '.join(note for note in notes if note))} |")
    rows = structure(ports, items)
    lines += ["", "## Structure of tagged methods", "",
              "Each tagged Java method is compared with the rule-based translation of its Rust signature:",
              "parameter types and result type. A difference must be stated with `adapted` or `revisit` on",
              "the method or its class; an unstated difference fails the gate.", "",
              "| Rust item | Java | Translated | Declared | Verdict |", "|---|---|---|---|---|"]
    for port, expected, actual, same, declared in sorted(rows, key=lambda row: (row[0].item, row[0].java)):
        verdict = "same" if same else "differs, stated" if declared else "DIFFERS, NOT STATED"
        lines.append(f"| `{escape(port.item)}` | `{port.java}` | `{escape(expected)}` | `{escape(actual)}` | {verdict} |")
    translated = translations(ports, items)
    counts = defaultdict(int)
    for _, translation in translated:
        counts[translation.status] += 1
    lines += ["", "## Signature translation", "",
              f"Of {len(translated)} function rows, the rules in `tools/rust_signature.py` translate "
              f"{counts['exact']} exactly and {counts['partial']} with notes; {counts['none']} have no translation yet.",
              "A translation is structure only: name, receiver, parameter and result types.", "",
              "Rust types without a Java class, by the functions that only that type keeps from translating:", "",
              "| Rust type | Functions |", "|---|---|"]
    lines += [f"| `{escape(name)}` | {count} |" for name, count in blockers(translated)[:20]]
    unknown = [port for port in ports if not port.item]
    lines += ["", "## Tags the snapshot does not contain", ""]
    if unknown:
        lines += ["These are reported, not rejected: the item may be compiled out for the snapshot target, hidden,",
                  "or misspelled.", "", "| Tag | Java | Reason |", "|---|---|---|"]
        lines += [f"| `{escape(port.tag)}` | `{port.java}` | {port.problem} |"
                  for port in sorted(unknown, key=lambda port: (port.tag, port.java))]
    else:
        lines.append("None.")
    return "\n".join(lines) + "\n"


def generate(root, check):
    """Writes docs/RUST-PORTS.md, or with check returns whether it is current."""
    header, items, aliases = rust_snapshot.load(root / "definitions" / "rust-snapshot")
    expected = document(header, analyse(collect(root), items, aliases), items)
    path = root / DOCUMENT
    current = path.is_file() and path.read_text(encoding="utf-8") == expected
    if not check and not current:
        path.write_text(expected, encoding="utf-8", newline="\n")
        return True
    return current


def structure_failures(root):
    """For the gate: the tagged methods whose structure differs from Rust without a stated reason."""
    _, items, aliases = rust_snapshot.load(root / "definitions" / "rust-snapshot")
    ports = analyse(collect(root), items, aliases)
    return [f"{port.java} declares {actual}, {port.item} translates to {expected}"
            for port, expected, actual, _, _ in undeclared(ports, items)]


def outside_rules(item, reasons):
    """Why RJC does not provide a Rust function at all, from its signature, or "" when it only waits.

    These follow from the strict native rules (docs/NATIVE-STRICT-REQUIREMENTS.md): no unchecked
    memory access, no storage that Java code frees by hand or that is never freed, and unsafe
    functions only with verified safety conditions.
    """
    signature = item["signature"]
    if "deprecated" in item["stability"]:
        return "deprecated in Rust: Java follows the replacement"
    if rust_signature.unsafe(item):
        return "unsafe fn: its safety conditions are the caller's, and Java code cannot prove them"
    if any("raw pointer" in reason for reason in reasons) or re.search(r"\*(mut|const) ", signature):
        return "raw pointer: native code has no unchecked memory access"
    # A method of [MaybeUninit<T>] names its element type only as Self; the source file tells.
    if "MaybeUninit" in signature or item.get("source", "").startswith("core/src/mem/maybe_uninit.rs"):
        return "uninitialized memory: no Java value may read it"
    # Vec::leak, String::leak, Box::leak: the snapshot drops the lifetimes of impl headers, so
    # `fn(self) -> &'a mut V` of Entry::or_default (a borrow of the map) looks the same; the name decides.
    if item.get("id", "").endswith("::leak") and re.search(r"-> &'\w+ mut ", signature):
        return "leaks its storage: the memory is never freed"
    return ""


DECLARED = "declared on the class: "


def declared_missing(ports):
    """id -> reason, from @Rust(missing = ...) on the classes."""
    found = {}
    for port in ports:
        for entry in port.missing:
            identifier, _, reason = entry.partition(": ")
            found[identifier] = reason
    return found


def classify_missing(identifiers, items, rules, declared=None):
    """(outside, waiting): identifier -> reason. outside: RJC does not provide it; waiting: the missing rules
    or the reason a class declares with @Rust(missing = ...)."""
    outside, waiting = {}, {}
    for identifier in identifiers:
        if declared and identifier in declared:
            waiting[identifier] = DECLARED + declared[identifier]
            continue
        item = items[identifier]
        reasons = rules.translate(identifier, item).reasons if rust_signature.function(item) else []
        reason = outside_rules(item, reasons)
        if reason:
            outside[identifier] = reason
        else:
            waiting[identifier] = ", ".join(sorted({reach_rule(reason) for reason in reasons})) or "a Java member (the signature translates)"
    return outside, waiting


def describe(identifier, items):
    item = items[identifier]
    signature = "" if item["signature"] == "-" else f"  {item['signature']}"
    targets = "" if item["targets"] == "all" else f", targets: {item['targets']}"
    return f"{identifier}  [{item['kind']}, {item['stability']}{targets}]{signature}"


def run(arguments):
    header, items, aliases = rust_snapshot.load()
    ports = analyse(collect(), items, aliases)
    by_item = defaultdict(list)
    for port in ports:
        if port.item:
            by_item[port.item].append(port)
    if arguments.missing == "all":
        # Every Rust type with a Java class and stable members without one: the gaps, by reason.
        rules = translator(ports, items)
        declared = declared_missing(ports)
        stale = sorted(identifier for identifier in declared if identifier in by_item or identifier not in items)
        waits, outsides, kinds = defaultdict(int), defaultdict(int), []
        for container, stable_done, stable, _, _ in coverage(ports, items):
            if stable_done == stable:
                continue
            missing = [identifier for identifier in members(container, items) if identifier not in by_item
                       and items[identifier]["stability"].startswith("stable")]
            outside, waiting = classify_missing(missing, items, rules, declared)
            ready = [identifier for identifier, reason in waiting.items() if reason.startswith("a Java member")]
            kinds.append((container, len(ready), len(waiting) - len(ready), len(outside)))
            for reason in waiting.values():
                for part in [DECLARED.rstrip(": ")] if reason.startswith(DECLARED) else reason.split(", "):
                    waits[part] += 1
            for reason in outside.values():
                outsides[reason.split(":")[0]] += 1
        kinds.sort(key=lambda row: (-row[1], -row[2], row[0]))
        print(f"{len(kinds)} Rust types with a Java class have stable members without one. "
              "ready: the signature translates, only the Java member is missing; waits: a translator rule is missing; "
              "outside: not provided (strict native rules, deprecated).")
        for container, ready, waiting, outside in kinds:
            print(f"  {container}: {ready} ready, {waiting} wait, {outside} outside")
        print("Waiting members by the rule they need: " + ", ".join(f"{name} ({count})" for name, count in
                                                                   sorted(waits.items(), key=lambda pair: -pair[1])))
        print("Outside, by reason: " + ", ".join(f"{name} ({count})" for name, count in sorted(outsides.items(), key=lambda pair: -pair[1])))
        if stale:
            print("Stale @Rust(missing = ...) entries (provided, or not in the snapshot): " + ", ".join(stale))
            return 1
        return 0
    if arguments.missing:
        container = rust_snapshot.resolve(arguments.missing, items, aliases)
        if container is None:
            print(f"{arguments.missing} is not in the snapshot")
            return 1
        missing = [identifier for identifier in members(container, items) if identifier not in by_item
                   and (arguments.unstable or items[identifier]["stability"].startswith("stable"))]
        print(f"{container}: {len(missing)} {'' if arguments.unstable else 'stable '}members without a Java counterpart")
        outside, waiting = classify_missing(missing, items, translator(ports, items), declared_missing(ports))
        if waiting:
            print(f"{len(waiting)} wait for:")
            for identifier, reason in waiting.items():
                print("  " + describe(identifier, items) + f"\n      waits for: {reason}")
        if outside:
            print(f"{len(outside)} are not provided (outside the strict native rules, or deprecated):")
            for identifier, reason in outside.items():
                print("  " + describe(identifier, items) + f"\n      {reason}")
        if arguments.impls:
            implementations = [identifier for identifier in items if identifier.startswith("impl ")
                               and (identifier.endswith(" for " + container) or f" for {container}<" in identifier)
                               and identifier not in by_item]
            print(f"{len(implementations)} trait implementations without a Java counterpart")
            for identifier in implementations:
                print("  " + describe(identifier, items))
        return 0
    if arguments.reach:
        total, stable, status, native, waiting, order, types, done, owners = reach(ports, items)
        translated = status["exact"] + status["partial"]
        print(f"{total} function rows; {stable} stable on every packaged target.")
        print(f"Java signature: {translated} ({status['exact']} exact, {status['partial']} with notes); none: {status['none']}.")
        print(f"Of the {translated}, {native} use only types native code has a value for; the others wait for: "
              + ", ".join(f"{name} ({count})" for name, count in waiting) + ".")
        print(f"Of those {native}, {done} are provided in Java; {native - done} are not. Their owners: "
              + ", ".join(f"{name} ({count})" for name, count in owners[:arguments.limit or 25]) + ".")
        print("Missing rules, in the order that unlocks most (blocks = functions that need the rule; "
              "unlocks = functions translated once this rule and those above exist):")
        for rule, blocks, unlocks in order[:arguments.limit or 25]:
            print(f"  {unlocks:6} unlocks  {blocks:6} blocks  {rule}")
        print("Rust types without a Java class, by the functions each alone blocks: "
              + ", ".join(f"{name} ({count})" for name, count in types[:arguments.limit or 25]))
        found, limit = trait_reach(ports, items), arguments.limit or 25
        listed = lambda entries: ", ".join(f"{name} ({count})" for name, count in entries[:limit])
        translated = found["status"]["exact"] + found["status"]["partial"]
        print()
        print("Trait functions, counted above once per trait, here once per implementation:")
        print(f"{found['implementations']} stable implementations of traits with functions "
              f"({found['skipped']} more are for a reference); {found['pairs']} pairs of implementation and function.")
        print(f"Java signature: {translated} ({found['status']['exact']} exact, {found['status']['partial']} with notes); "
              f"none: {found['status']['none']}.")
        print(f"Of the {translated}, {found['native']} use only types native code has a value for; the others wait for: "
              f"{listed(found['waiting'])}.")
        left_out = sum(count for _, count in found["omitted"])
        print(f"Of those {found['native']}, {found['provided']} are provided in Java ({found['inherited']} by a method of the trait's interface), "
              f"{left_out} have no Java method on purpose "
              f"and {found['native'] - found['provided'] - left_out} are not written yet.")
        for reason, count in found["omitted"]:
            print(f"  On purpose, {count}: {reason}.")
        print(f"  Their traits: {listed(found['traits'])}.")
        print(f"  Their implementors: {listed(found['implementors'])}.")
        print(f"Missing rules, by the pairs each blocks: {listed(found['blocked'])}.")
        return 0
    if arguments.translate is not None:
        translated = translations(ports, items, rust_snapshot.resolve(arguments.translate, items, aliases) or arguments.translate)
        counts = defaultdict(int)
        for identifier, translation in translated:
            counts[translation.status] += 1
            if arguments.status and translation.status != arguments.status:
                continue
            owner = identifier.rsplit("::", 1)[0].rsplit("::", 1)[-1]
            text = translation.java(owner) or "no translation"
            print(f"{identifier}\n    {items[identifier]['signature']}\n    -> {text}")
            for line in translation.reasons + translation.notes:
                print(f"       {'!' if line in translation.reasons else '~'} {line}")
        print(f"{len(translated)} functions: {counts['exact']} exact, {counts['partial']} with notes, {counts['none']} without a translation")
        return 0
    if arguments.structure:
        rows = structure(ports, items)
        for port, expected, actual, same, declared in rows:
            verdict = "same" if same else "differs, stated" if declared else "DIFFERS, NOT STATED"
            print(f"{verdict:20} {port.item} -> {port.java}\n{'':20} translated {expected}\n{'':20} declared   {actual}")
        print(f"{len(rows)} tagged methods: {sum(row[3] for row in rows)} same, "
              f"{sum(not row[3] and row[4] for row in rows)} differ with a stated reason, "
              f"{sum(not row[3] and not row[4] for row in rows)} differ without one")
        return 1 if any(not row[3] and not row[4] for row in rows) else 0
    if arguments.families is not None:
        rows = families(items, set(by_item), arguments.families, arguments.minimum)
        for name, kind, group, shapes, done in rows[:arguments.limit]:
            owners = sorted({identifier.rsplit("::", 1)[0] for identifier in group})
            shown = ", ".join(owners[:8]) + (f", … {len(owners) - 8} more" if len(owners) > 8 else "")
            print(f"{name}  [{kind}]  {shapes}")
            print(f"    {len(group)} members, {done} provided: {shown}")
        covered = sum(len(row[2]) for row in rows)
        print(f"{len(rows)} families cover {covered} members" + (f"; first {arguments.limit} shown" if len(rows) > arguments.limit else ""))
        return 0
    if arguments.find:
        found = [identifier for identifier in items if arguments.find in identifier]
        for identifier in found[:arguments.limit]:
            owners = ", ".join(port.java for port in by_item.get(identifier, [])) or "not provided"
            print(f"{describe(identifier, items)}\n    {items[identifier]['source']}  ->  {owners}")
        print(f"{len(found)} matches" + (f", first {arguments.limit} shown" if len(found) > arguments.limit else ""))
        return 0
    if arguments.list:
        for port in sorted(ports, key=lambda port: (port.item or port.tag, port.java)):
            notes = "".join(f"  [{label}: {text}]" for label, text in
                            (("part", port.part), ("adapted", port.adapted), ("revisit", port.revisit), ("note", port.problem)) if text)
            print(f"{port.item or port.tag}  ->  {port.java}  ({port.file}:{port.line}){notes}")
        return 0
    provided = len(by_item)
    print(f"Rust {header['release']} snapshot: {len(items)} items. Provided in Java: {provided} "
          f"({sum(1 for port in ports if port.adapted)} adapted, {sum(1 for port in ports if port.revisit)} to revisit).")
    counts = accounting(ports, items)
    for name, meaning in BUCKETS:
        print(f"  {counts[name]:6}  {name}: {meaning}")
    for container, stable_done, stable, done, total in coverage(ports, items):
        print(f"  {container}: {stable_done} of {stable} stable members, {done} of {total} in all")
    translated = translations(ports, items)
    status = defaultdict(int)
    for _, translation in translated:
        status[translation.status] += 1
    print(f"  signatures: {status['exact']} translate exactly, {status['partial']} with notes, {status['none']} not yet")
    print("  most blocking Rust types without a Java class: "
          + ", ".join(f"{name} ({count})" for name, count in blockers(translated)[:6]))
    for port, expected, actual, _, _ in undeclared(ports, items):
        print(f"  STRUCTURE: {port.java} declares {actual} but {port.item} translates to {expected}; "
              "fix it or state the difference with adapted or revisit")
    problems = [port for port in ports if port.problem]
    for port in problems:
        print(f"  note: {port.tag} on {port.java} ({port.file}:{port.line}): {port.problem}")
    if not generate(ROOT, True):
        print(f"  {DOCUMENT.as_posix()} is stale; run python tools/rjc_dev.py generate")
    return 0


def add_arguments(parser):
    parser.add_argument("--missing", metavar="TYPE", help="list the members of a Rust type that Java does not provide, "
                        "with reasons; `all`: every type with a Java class, counted by reason")
    parser.add_argument("--unstable", action="store_true", help="with --missing: include unstable members")
    parser.add_argument("--impls", action="store_true", help="with --missing: include trait implementations")
    parser.add_argument("--families", metavar="PREFIX", nargs="?", const="",
                        help="group members that share a name across types, optionally under an id prefix")
    parser.add_argument("--minimum", type=int, default=2, help="with --families: smallest group to show")
    parser.add_argument("--reach", action="store_true", help="measure how far the signature rules reach and which missing rules unlock most")
    parser.add_argument("--translate", metavar="PREFIX", help="show the Java signature the rules give each function under an id prefix")
    parser.add_argument("--status", choices=("exact", "partial", "none"), help="with --translate: only this outcome")
    parser.add_argument("--structure", action="store_true", help="compare tagged Java methods with the translated Rust signatures")
    parser.add_argument("--find", metavar="TEXT", help="search snapshot ids")
    parser.add_argument("--limit", type=int, default=40)
    parser.add_argument("--list", action="store_true", help="list every annotation")


if __name__ == "__main__":
    cli = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    add_arguments(cli)
    sys.exit(run(cli.parse_args()))
