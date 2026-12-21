"""Parse snapshot signatures and translate them to Java-facing signatures by rule.

The translator never guesses. A signature is translated when every part has a rule; otherwise the
result lists the reasons. A translation states structure only: name, receiver, parameter types and
result type. It says nothing about allocation, panics or ownership effects.
"""

from dataclasses import dataclass, field
import functools
import re

PRIMITIVES = {"i8", "i16", "i32", "i64", "i128", "isize", "u8", "u16", "u32", "u64", "u128", "usize",
              "f16", "f32", "f64", "f128", "bool", "char", "str"}
# Rust primitive -> (Java type, boxed type, note). Unsigned integers keep their bits in the signed Java type.
JAVA_PRIMITIVES = {
    "i8": ("byte", "Byte", ""), "i16": ("short", "Short", ""), "i32": ("int", "Integer", ""),
    "i64": ("long", "Long", ""), "f32": ("float", "Float", ""), "f64": ("double", "Double", ""),
    "bool": ("boolean", "Boolean", ""), "u16": ("char", "Character", ""),
    "u8": ("byte", "Byte", "u8 is carried in byte: same bits, unsigned meaning"),
    "u32": ("int", "Integer", "u32 is carried in int: same bits, unsigned meaning"),
    "u64": ("long", "Long", "u64 is carried in long: same bits, unsigned meaning"),
    "isize": ("long", "Long", "isize is 64 bits on every packaged target"),
    "usize": ("long", "Long", "usize is carried in long: 64 bits on every packaged target, unsigned meaning"),
    "char": ("int", "Integer", "a Rust char is a Unicode scalar value, carried as an int code point"),
    # Java has no 128-bit primitive: the value is an object of two longs.
    "u128": ("U128", "U128", "u128 is an object of two longs: Java has no 128-bit primitive"),
    "i128": ("I128", "I128", "i128 is an object of two longs: Java has no 128-bit primitive"),
}
UNSUPPORTED_PRIMITIVES = {"f16": "no 16-bit float carrier", "f128": "no 128-bit float carrier"}
OTHER_PRIMITIVES = {"slice", "array", "tuple", "pointer", "reference", "fn", "unit", "never"}
# Names of a Result with one argument: the error that holds the same value.
RESULT_ALIASES = {"LockResult": "std::sync::PoisonError", "std::sync::TryLockResult": "std::sync::TryLockError"}
JAVA_KEYWORDS = {"abstract", "assert", "boolean", "break", "byte", "case", "catch", "char", "class", "const", "continue",
                 "default", "do", "double", "else", "enum", "extends", "final", "finally", "float", "for", "goto", "if",
                 "implements", "import", "instanceof", "int", "interface", "long", "native", "new", "package", "private",
                 "protected", "public", "return", "short", "static", "strictfp", "super", "switch", "synchronized",
                 "this", "throw", "throws", "transient", "try", "void", "volatile", "while", "true", "false", "null",
                 "var", "record", "yield", "sealed", "permits"}


# ---- parsing -------------------------------------------------------------------------------

def split(text, separator):
    """Splits at a separator that is outside every bracket. `->` is not a closing bracket."""
    return list(_split(text, separator))


@functools.lru_cache(maxsize=None)
def _split(text, separator):
    parts, depth, start, index = [], 0, 0, 0
    while index < len(text):
        character = text[index]
        if text.startswith("->", index):
            index += 2
            continue
        if character in "<([":
            depth += 1
        elif character in ">)]":
            depth -= 1
        elif depth == 0 and text.startswith(separator, index):
            parts.append(text[start:index])
            index += len(separator)
            start = index
            continue
        index += 1
    parts.append(text[start:])
    return tuple(part.strip() for part in parts if part.strip())


def group(text, start):
    """Index after the bracket group that opens at start."""
    depth, index = 0, start
    while index < len(text):
        if text.startswith("->", index):
            index += 2
            continue
        if text[index] in "<([":
            depth += 1
        elif text[index] in ">)]":
            depth -= 1
            if depth == 0:
                return index + 1
        index += 1
    raise ValueError(f"unbalanced brackets in {text!r}")


@dataclass
class Type:
    kind: str                 # primitive, path, generic, ref, pointer, tuple, slice, array, impl, dyn, fn, assoc, never, infer
    name: str = ""
    arguments: list = field(default_factory=list)
    mutable: bool = False
    text: str = ""


def parse_type(text, generic_names=()):
    text = text.strip()
    if text.startswith("&"):
        rest = text[1:].lstrip()
        if rest.startswith("'"):
            rest = rest.split(" ", 1)[1] if " " in rest else ""
        mutable = rest.startswith("mut ")
        return Type("ref", arguments=[parse_type(rest[4:] if mutable else rest, generic_names)], mutable=mutable, text=text)
    if text.startswith("*const ") or text.startswith("*mut "):
        return Type("pointer", mutable=text.startswith("*mut "), text=text)
    if text == "!":
        return Type("never", text=text)
    if text == "_":
        return Type("infer", text=text)
    if text.startswith("(") and group(text, 0) == len(text):
        return Type("tuple", arguments=[parse_type(part, generic_names) for part in split(text[1:-1], ",")], text=text)
    if text.startswith("[") and group(text, 0) == len(text):
        parts = split(text[1:-1], ";")
        if len(parts) == 2:
            return Type("array", name=parts[1], arguments=[parse_type(parts[0], generic_names)], text=text)
        return Type("slice", arguments=[parse_type(parts[0], generic_names)], text=text)
    if text.startswith("impl "):
        return Type("impl", arguments=split(text[5:], " + "), text=text)
    if text.startswith("dyn "):
        return Type("dyn", arguments=split(text[4:], " + "), text=text)
    if re.match(r"(?:const |unsafe |async )*fn\b", text) or text.startswith("extern "):
        return Type("fn", text=text)
    if text.startswith("<"):
        return Type("assoc", text=text)
    head = re.match(r"[A-Za-z_][\w:]*", text)
    if not head:
        raise ValueError(f"unknown type syntax: {text!r}")
    name, rest = head.group(), text[head.end():]
    arguments = []
    if rest.startswith("<"):
        end = group(rest, 0)
        arguments = [parse_type(part, generic_names) for part in split(rest[1:end - 1], ",")
                     if not part.startswith("'") and " = " not in part]
        rest = rest[end:]
    if rest.startswith("::") or (("::" in name) and name.split("::")[0] in set(generic_names) | {"Self"}):
        return Type("assoc", text=text)
    if rest:
        raise ValueError(f"unknown type syntax: {text!r}")
    if name in PRIMITIVES:
        return Type("primitive", name=name, text=text)
    if name == "Self" or name in generic_names:
        return Type("generic", name=name, text=text)
    return Type("path", name=name, arguments=arguments, text=text)


@dataclass
class Signature:
    receiver: str             # "", "self", "&self", "&mut self" or "self: <type>"
    parameters: list          # (name, Type)
    result: Type              # None for unit
    generics: dict            # the function's own parameters: name -> bounds
    outer: dict               # the enclosing impl's or trait's parameters: name -> bounds
    constants: list           # const generic parameters
    flags: set
    where: list


def parse_generics(text):
    names, constants = {}, []
    for part in split(text, ","):
        if part.startswith("const "):
            constants.append(part[6:].split(":")[0].strip())
            continue
        name, _, bounds = part.partition(":")
        names[name.strip()] = split(bounds, " + ")
    return names, constants


def parse(text):
    """Parses a function signature of the snapshot. Raises ValueError for anything else."""
    rest, outer, constants = text, {}, []
    if rest.startswith("impl<"):
        end = group(rest, 4)
        outer, constants = parse_generics(rest[5:end - 1])
        rest = rest[end:].lstrip()
    flags = set()
    while True:
        word = next((word for word in ("const", "async", "unsafe") if rest.startswith(word + " ")), None)
        if word is None:
            break
        flags.add(word)
        rest = rest[len(word) + 1:]
    if not rest.startswith("fn"):
        raise ValueError(f"not a function signature: {text}")
    rest, generics = rest[2:], {}
    if rest.startswith("<"):
        end = group(rest, 0)
        generics, more = parse_generics(rest[1:end - 1])
        constants += more
        rest = rest[end:]
    end = group(rest, 0)
    inputs, rest = split(rest[1:end - 1], ","), rest[end:]
    where = []
    position = rest.find(" where ")
    if position >= 0:
        where = split(rest[position + 7:], ",")
        rest = rest[:position]
        # A bound on the function's own type parameter means the same written after the parameter
        # (fn<K, F>(..) where F: FnMut(&T) -> K is fn<K, F: FnMut(&T) -> K>); the other clauses stay.
        kept = []
        for clause in where:
            name, _, bounds = clause.partition(":")
            if name.strip() in generics and bounds and not bounds.startswith(":"):
                generics[name.strip()] = generics[name.strip()] + split(bounds, " + ")
            else:
                kept.append(clause)
        where = kept
    names = set(generics) | set(outer)
    result = parse_type(rest[4:], names) if rest.startswith(" -> ") else None
    if result is not None and result.kind == "tuple" and not result.arguments:
        result = None
    receiver, parameters = "", []
    for position, entry in enumerate(inputs):
        if position == 0 and (entry in ("self", "&self", "&mut self") or entry.startswith("self:")):
            # self: &'a Self is &self with a named lifetime, which Java does not express.
            receiver = re.sub(r"^self: &(?:'\w+ )?(mut )?Self$", lambda match: "&mut self" if match.group(1) else "&self", entry)
            continue
        name, _, kind = entry.partition(":")
        parameters.append((name.strip(), parse_type(kind, names)))
    return Signature(receiver, parameters, result, generics, outer, constants, flags, where)


# ---- translation ---------------------------------------------------------------------------

@dataclass
class Translation:
    name: str = ""
    static: bool = False
    constructor: bool = False
    type_parameters: list = field(default_factory=list)
    parameters: list = field(default_factory=list)      # (name, Java type)
    result: str = "void"
    notes: list = field(default_factory=list)           # information the Java signature does not carry
    reasons: list = field(default_factory=list)         # why there is no translation

    @property
    def status(self):
        return "none" if self.reasons else "partial" if self.notes else "exact"

    @property
    def row_name(self):
        """The name in the table of native functions, where a constructor is <init>."""
        return "<init>" if self.constructor else self.name

    def java(self, owner=""):
        if self.reasons:
            return ""
        generics = f"<{', '.join(self.type_parameters)}> " if self.type_parameters else ""
        parameters = ", ".join(f"{kind} {name}" for name, kind in self.parameters)
        if self.constructor:
            return f"{generics}{owner}({parameters})"
        return f"{'static ' if self.static else ''}{generics}{self.result} {self.name}({parameters})"


def java_name(name):
    words = name.strip("_").split("_")
    result = words[0] + "".join(word[:1].upper() + word[1:] for word in words[1:])
    return result + "_" if result in JAVA_KEYWORDS else result


FUNCTIONAL = {  # (parameter count, returns a value, returns bool) -> java.util.function type
    (0, True, False): "Supplier<{r}>", (0, True, True): "BooleanSupplier", (0, False, False): "Runnable",
    (1, True, False): "Function<{a0}, {r}>", (1, True, True): "Predicate<{a0}>", (1, False, False): "Consumer<{a0}>",
    (2, True, False): "BiFunction<{a0}, {a1}, {r}>", (2, True, True): "BiPredicate<{a0}, {a1}>",
    (2, False, False): "BiConsumer<{a0}, {a1}>",
}


NAMED_TYPES = ("struct", "enum", "union", "trait", "type")


def class_map(tagged, items):
    """Rust type -> Java class, for the translator.

    `tagged` maps a snapshot id to a Java class name. Every type is found by its full id. It is
    also found by its short name, unless another Rust type shares that name: the snapshot writes
    such types with their full path, so a short name is never ambiguous.
    """
    names = {}
    for identifier, item in items.items():
        if item["kind"] in NAMED_TYPES:
            names.setdefault(identifier.rsplit("::", 1)[-1], set()).add(identifier)
    classes = dict(tagged)
    for identifier, java in tagged.items():
        short = identifier.rsplit("::", 1)[-1]
        if len(names.get(short, ())) <= 1:
            classes[short] = java
    return classes


class Translator:
    """Rules from Rust types to Java types.

    `classes` maps a Rust type, by full id or unambiguous short name, to the Java class tagged for
    it; build it with class_map. `tuples` holds the tuple lengths that have a TupleN record.
    `slices` maps an element type to the classes generated for its shared and mutable slice.
    `instances` maps one instance of a generic Rust type, written like `core::slice::Iter<i32>`,
    to the Java class generated for that instance.

    `places`, off by default, makes `&mut T` of a primitive or a type parameter a
    `dev.rjc.runtime.Place<T>`, which reads and writes the referenced value. The collection
    generators turn it on; elsewhere `&mut` of a primitive has no rule.
    """
    COW_NOTE = "a Cow is the owned value: borrowed or owned, Java code sees the same value (pattern P12)"
    PLACE_NOTE = "a &mut to a value is a Place, which reads and writes it: Java has no reference to it"

    def __init__(self, classes=None, tuples=(), slices=None, instances=None, places=False):
        self.places = places
        self.instances = instances or {}
        self.classes = classes or {}
        self.tuples = set(tuples)
        # element type -> (class of &[T], class of &mut [T]), for the elements that have slice classes
        self.slices = slices or {}

    def lookup(self, name):
        name = re.sub(r"<.*", "", name)
        return self.classes.get(name) or self.classes.get(name.rsplit("::", 1)[-1])

    def owner_class(self, owner):
        return self.lookup(owner) or re.sub(r"<.*", "", owner).rsplit("::", 1)[-1]

    def closure(self, bound, out, generics):
        """`FnOnce(T) -> U` and its relatives as a java.util.function type, or None."""
        match = re.match(r"(?:~const |\?)?(FnOnce|FnMut|Fn)\b", bound)
        if not match:
            return None
        rest = bound[match.end():]
        if not rest.startswith("("):
            return None
        end = group(rest, 0)
        inputs = [self.java(parse_type(part, generics), out, generics, boxed=True) for part in split(rest[1:end - 1], ",")]
        result_text = rest[end:].strip()
        result = parse_type(result_text[3:], generics) if result_text.startswith("->") else None
        returns_bool = result is not None and result.kind == "primitive" and result.name == "bool"
        shape = FUNCTIONAL.get((len(inputs), result is not None, returns_bool))
        if shape is None:
            out.reasons.append(f"no java.util.function type for a closure with {len(inputs)} parameters")
            return None
        values = {f"a{position}": value for position, value in enumerate(inputs)}
        values["r"] = self.java(result, out, generics, boxed=True) if result is not None and not returns_bool else ""
        return shape.format(**values)

    def java(self, kind, out, generics, boxed=False, owner=None):
        """The Java type for a Rust type. Adds a reason to `out` when no rule applies."""
        if kind.kind != "generic" and kind.text in self.bindings:    # an associated type the caller fixed, such as I::Output
            return self.java(self.bindings[kind.text], out, generics, boxed)
        if kind.kind == "primitive":
            if kind.name == "str":
                out.reasons.append("str by value is unsized")
                return "?"
            if kind.name in UNSUPPORTED_PRIMITIVES:
                out.reasons.append(f"{kind.name}: {UNSUPPORTED_PRIMITIVES[kind.name]}")
                return "?"
            java, box, note = JAVA_PRIMITIVES[kind.name]
            if note and note not in out.notes:
                out.notes.append(note)
            return box if boxed else java
        if kind.kind == "generic":
            if kind.name == "Self":
                if self.self_type.kind in ("primitive", "ref"):
                    return self.java(self.self_type, out, generics, boxed)
                return self.self_java
            if kind.name in self.bindings:
                self.consumed.add(kind.name)
                # A fixed type may name a parameter of its implementation that has the trait's
                # own parameter name: From<T> for Option<T>. It is read once, not through itself.
                bound = self.bindings.pop(kind.name)
                try:
                    return self.java(bound, out, generics, boxed)
                finally:
                    self.bindings[kind.name] = bound
            bounds = generics.get(kind.name, [])
            closure = next((found for found in (self.closure(bound, out, generics) for bound in bounds) if found), None)
            if closure:
                self.consumed.add(kind.name)
                return closure
            # I: IntoIterator<Item = X> is the Java IntoIterator<X, I>, with I an Iterator<X, I>: the
            # interfaces of tools/generators/generate_iter.py, where the iterator's class is a type parameter.
            for bound in bounds:
                into = re.fullmatch(r"IntoIterator<Item = (.+)>", bound)
                if into and self.lookup("core::iter::IntoIterator"):
                    item = self.java(parse_type(into.group(1), generics), out, generics, boxed=True)
                    self.iterated[kind.name] = item
                    return f"IntoIterator<{item}, {kind.name}>"
            for bound in bounds:
                if not re.match(r"(?:~const |\?)?(Sized|Copy|Clone|Send|Sync|Destruct|Unpin)\b", bound) \
                        and not re.match(r"(?:~const )?(Allocator)\b", bound):
                    note = f"bound {kind.name}: {bound} is not expressed in Java"
                    if note not in out.notes:
                        out.notes.append(note)
            return kind.name
        if kind.kind == "ref":
            inner = kind.arguments[0]
            mutable_value = (self.bound(inner).kind in ("primitive", "generic") and inner.name != "Self"
                             and not (inner.kind == "primitive" and inner.name == "str"))
            if self.places and kind.mutable and mutable_value:
                if self.PLACE_NOTE not in out.notes:
                    out.notes.append(self.PLACE_NOTE)
                return f"Place<{self.java(inner, out, generics, boxed=True)}>"
            if inner.kind == "primitive" and inner.name == "str":
                if kind.mutable:
                    out.reasons.append("&mut str has no Java counterpart")
                return "String"
            if inner.kind == "slice":
                element = self.bound(inner.arguments[0])
                if element.text in self.slices:
                    return self.slices[element.text][1 if kind.mutable else 0]
                if element.kind == "primitive":
                    if kind.mutable:
                        out.notes.append("&mut [T]: the callee may write the array")
                    return self.java(element, out, generics) + "[]"
                out.reasons.append(f"slice of {element.text}: only slices of primitives have a rule")
                return "?"
            if inner.kind == "primitive":
                if kind.mutable:
                    out.reasons.append(f"&mut {inner.name}: Java has no reference to a primitive")
                    return "?"
                return self.java(inner, out, generics, boxed)
            if kind.mutable:
                out.notes.append(f"&mut {inner.text}: mutable borrow, same reference in Java")
            return self.java(inner, out, generics, boxed)
        if kind.kind == "array":
            element = self.bound(kind.arguments[0])
            if element.kind != "primitive":
                out.reasons.append(f"array of {element.text}: only arrays of primitives have a rule")
                return "?"
            out.notes.append(f"[{element.text}; {kind.name}]: fixed length {kind.name} is not in the Java type")
            return self.java(element, out, generics) + "[]"
        if kind.kind == "path":
            if kind.name == "String" and not kind.arguments:
                # A Java String, unless the caller has a class for the owned Rust String (its own methods).
                return (self.instances or {}).get("String", "String")
            if kind.name in self.bindings:      # an associated type the caller fixed, such as I::Output
                return self.java(self.bindings[kind.name], out, generics, boxed)
            if kind.arguments and self.instances:
                concrete = ", ".join(self.bound(argument).text for argument in kind.arguments)
                java = self.instances.get(f"{kind.name}<{concrete}>")
                if java:
                    return java
            error = self.lookup(RESULT_ALIASES[kind.name]) if kind.name in RESULT_ALIASES else None
            if error and len(kind.arguments) == 1:
                value = self.java(kind.arguments[0], out, generics, boxed=True)
                return f"{self.lookup('core::result::Result')}<{value}, {error}<{value}>>"
            error = self.lookup("std::io::Error") if kind.name == "std::io::Result" else None
            if error and len(kind.arguments) == 1:
                value = self.java(kind.arguments[0], out, generics, boxed=True)
                return f"{self.lookup('core::result::Result')}<{value}, {error}>"
            if kind.name == "core::fmt::Result" and self.lookup("core::fmt::Error"):
                return f"{self.lookup('core::result::Result')}<{self.java(parse_type('()', generics), out, generics, boxed=True)}, {self.lookup('core::fmt::Error')}>"
            if kind.name.rsplit("::", 1)[-1] == "Cow" and len(kind.arguments) == 1:
                # Pattern P12: borrowed or owned, a Cow is the text or path it holds; Java has the owned form.
                borrowed = self.bound(kind.arguments[0])
                owned = {"str": "String", "Path": "std::path::PathBuf", "OsStr": "std::ffi::OsString", "CStr": "alloc::ffi::CString"}.get(borrowed.name)
                java = (self.instances or {}).get("String", "String") if owned == "String" else self.lookup(owned) if owned else None
                if java:
                    if self.COW_NOTE not in out.notes:
                        out.notes.append(self.COW_NOTE)
                    return java
                out.reasons.append(f"{kind.text}: a Cow of {borrowed.text} has no rule")
                return "?"
            java = self.lookup(kind.name)
            if java is None:
                out.reasons.append(f"{kind.name}: no Java class is tagged for this Rust type")
                return "?"
            # An allocator parameter (A: Allocator) has no Java counterpart: Java has one global allocator.
            arguments = [argument for argument in kind.arguments if not (argument.kind == "generic" and any(
                re.match(r"(?:~const )?Allocator\b", bound) for bound in generics.get(argument.name, [])))]
            if not arguments:
                return java
            return f"{java}<{', '.join(self.java(argument, out, generics, boxed=True) for argument in arguments)}>"
        if kind.kind == "tuple" and len(kind.arguments) in self.tuples:
            note = ("a tuple is carried as a TupleN record with boxed components" if kind.arguments
                    else "the unit type () is carried as the Tuple0 record")
            if note not in out.notes:
                out.notes.append(note)
            inner = ", ".join(self.java(argument, out, generics, boxed=True) for argument in kind.arguments)
            return f"Tuple{len(kind.arguments)}<{inner}>" if kind.arguments else "Tuple0"
        if kind.kind == "impl":
            closure = next((found for found in (self.closure(bound, out, generics) for bound in kind.arguments) if found), None)
            if closure:
                return closure
        out.reasons.append({
            "tuple": f"{kind.text}: no TupleN record of this length", "pointer": f"{kind.text}: raw pointer",
            "never": "the function never returns", "slice": f"{kind.text}: unsized slice by value",
            "assoc": f"{kind.text}: associated type", "dyn": f"{kind.text}: trait object",
            "impl": f"{kind.text}: opaque type", "fn": f"{kind.text}: function pointer",
        }.get(kind.kind, f"{kind.text}: no rule"))
        return "?"

    def bound(self, kind):
        """The concrete type an impl parameter stands for in this instance, or the type itself."""
        return self.bindings.get(kind.name, kind) if kind.kind == "generic" else kind

    def translate(self, identifier, item, instance="", self_class="", self_type="", fixed=None, parameters=()):
        """Translates one snapshot function row. Syntax without a rule is a reason, never a guess.

        `instance` is the concrete Rust type a Java class stands for, such as "Vec<i32>"; its
        arguments replace the enclosing impl's type parameters in order. `self_class` is the Java
        class of that instance, when one Rust type has a Java class per instance. `self_type` is
        the implementing type of a trait function: `core::cmp::Ord::cmp` for `i32`. `fixed` gives
        the type of a method's own parameter or associated type, where a Java method stands for one
        instance of a generic function: `{"I": "usize", "I::Output": "T"}` for `slice::get`.
        """
        out = Translation()
        self.fixed = fixed or {}
        self.parameters = tuple(parameters)
        self.instance, self.self_class, self.implementor = instance, self_class, self_type
        try:
            self.fill(out, identifier, item, parse(item["signature"]))
        except ValueError as failure:
            out.reasons.append(str(failure))
        return out

    def fill(self, out, identifier, item, signature):
        owner, name = identifier.rsplit("::", 1) if "::" in identifier else ("", identifier)
        name = name.split("#")[0]
        owner = self.implementor or owner
        if "unsafe" in signature.flags:
            out.reasons.append("unsafe fn: needs verified safety conditions before it is exposed")
        if signature.constants:
            out.reasons.append(f"const generic parameter {', '.join(signature.constants)}")
        generics = dict(signature.outer)
        generics.update(signature.generics)
        # Type parameters of the implementation a fixed type may name: the T of Iterator for IntoIter<T>.
        for parameter in self.parameters:
            generics.setdefault(parameter, [])
        self.bindings = {}
        if self.instance:
            concrete = parse_type(self.instance)
            self.bindings = dict(zip(signature.outer, concrete.arguments))
        for parameter, text in self.fixed.items():
            fixed_type = parse_type(text, generics)
            self.bindings[parameter] = self.bindings.get(fixed_type.name, fixed_type) if fixed_type.kind == "generic" else fixed_type
        self.consumed = set()
        self.iterated = {}      # a parameter bounded by IntoIterator -> its Java item type
        primitive_owner = owner in PRIMITIVES
        if owner in OTHER_PRIMITIVES and not (owner == "slice" and self.self_class):
            out.reasons.append(f"methods of the primitive type {owner} have no rule yet")
        # A str is only ever used behind a reference, so its receiver is a String.
        self.self_type = (parse_type("&str") if owner == "str" else Type("primitive", name=owner)) if primitive_owner             else Type("path", name=owner)
        self.self_java = self.self_class or self.owner_class(owner)
        if not self.self_class and not self.instance and signature.outer and "trait" not in item["kind"]:
            # Self in a generic type is the type with its parameters, without the allocator: Option<T>, Rc<T>.
            named = [parameter for parameter, bounds in signature.outer.items() if not any(re.match(r"(?:~const )?Allocator\b", bound) for bound in bounds)]
            self.self_java += f"<{', '.join(named)}>" if named else ""
        method = item["kind"].endswith("method") or item["kind"].endswith("assoc fn")
        if signature.receiver.startswith("self:"):
            out.reasons.append(f"receiver {signature.receiver}")
        if method and signature.receiver and primitive_owner:
            # Java cannot add a method to a primitive: the receiver becomes the first parameter.
            out.static = True
            out.parameters.append(("self", self.java(self.self_type, out, generics)))
            if signature.receiver == "&mut self" or owner == "str" and signature.receiver == "self":
                out.reasons.append("&mut self on a primitive: Java has no reference to a primitive")
        elif not signature.receiver:
            out.static = True
        elif signature.receiver == "self" and not primitive_owner:
            out.notes.append("self by value: the call consumes the receiver")
        for parameter, kind in signature.parameters:
            out.parameters.append((java_name(parameter) if parameter != "_" else "value", self.java(kind, out, generics)))
        returns_self = signature.result is not None and signature.result.kind == "generic" and signature.result.name == "Self"
        # Also a `new` whose result is written as the type itself.
        owner = identifier.rsplit("::", 1)[0]
        returns_owner = signature.result is not None and signature.result.kind == "path" and signature.result.name in (owner, owner.rsplit("::", 1)[-1])
        if method and name == "new" and out.static and (returns_self or returns_owner) and not primitive_owner:
            out.constructor, out.static = True, False
            out.result = self.self_java                 # what `new` makes is the class itself, also one of an element type
        elif signature.result is not None:
            out.result = self.java(signature.result, out, generics)
        # A `new` that may fail is no constructor: Java's always gives a value.
        kind = signature.result
        fallible = out.static and not primitive_owner and kind is not None and re.match(
            rf"(?:core::(?:option|result)::)?(?:Option|Result)<(?:Self|{re.escape(owner)}|{re.escape(owner.rsplit('::', 1)[-1])})\b", kind.text)
        out.name = "tryNew" if method and name == "new" and fallible else java_name(name)
        # A parameter bounded by Ord or PartialOrd compares as a Java Comparable.
        out.type_parameters = [parameter + (f" extends Iterator<{self.iterated[parameter]}, {parameter}>" if parameter in self.iterated
                                            else f" extends Comparable<? super {parameter}>" if any(
            re.match(r"(?:~const )?(Partial)?Ord\b", bound) for bound in signature.generics[parameter]) else "")
                               for parameter in signature.generics if parameter not in self.consumed]


# ---- trait implementations ---------------------------------------------------------------------

_INDEXES = {}


def _index(items):
    """(implementation rows by trait, ids of traits and types by last name), built once per snapshot."""
    found = _INDEXES.get(id(items))
    if found is None:
        rows, names = {}, {}
        for identifier, item in items.items():
            if item["kind"] == "impl":
                rows.setdefault(re.match(r"[\w:]+", identifier[5:]).group(), []).append((identifier, item))
            elif item["kind"] in ("trait", "struct", "enum", "union", "primitive"):
                names.setdefault((item["kind"] == "trait", identifier.rsplit("::", 1)[-1]), []).append(identifier)
        found = _INDEXES[id(items)] = (rows, names)
    return found


def named(items, name, trait):
    """The snapshot id of a trait or type written with its path or, when only one has it, by its last name."""
    if name in items:
        return name
    found = _index(items)[1].get((trait, name.rsplit("::", 1)[-1]), [])
    return found[0] if len(found) == 1 else None


def type_arguments(text):
    """(path, arguments without lifetimes) of `core::slice::Iter<'a, T>`; a slice `[i32]` is ("slice", ["i32"])."""
    text = text.strip()
    if text.startswith("["):
        return "slice", [text[1:-1].strip()]
    head = re.match(r"[\w:]+", text)
    if not head:
        return text, []
    rest = text[head.end():]
    arguments = [part.strip() for part in split(rest[1:-1], ",")] if rest.startswith("<") else []
    return head.group(), [argument for argument in arguments if not argument.startswith("'")]


def _unify(pattern, wanted, parameters, bound):
    """Binds the implementation's parameters in `pattern` so that it is `wanted`; False when it cannot be."""
    if pattern in parameters:
        return bound.setdefault(pattern, wanted) == wanted
    if pattern.startswith("[") and wanted.startswith("["):
        return _unify(pattern[1:-1].strip(), wanted[1:-1].strip(), parameters, bound)
    return pattern == wanted


def implementation(items, trait, implementor, instance="", wanted=None):
    """The types a trait's functions use for one implementor, from the snapshot's implementation row.

    Returns {name: Rust type}: the trait's parameters (`Rhs`) and its associated types as the
    functions write them (`Self::Output`), with those of the supertraits. `implementor` is the
    snapshot id of the type and `instance` the concrete type a Java class stands for, such as
    `Saturating<i32>` or `[i32]`. `wanted` gives the trait's arguments when the caller chooses
    them: `["usize"]` for `Index<usize>`. A parameter the implementation leaves open, such as the
    `I` of `Index<I> for [T]`, is not in the result. Returns None when the snapshot lists no
    implementation.
    """
    concrete = type_arguments(instance)[1] if instance else []
    best = None
    for identifier, item in _index(items)[0].get(trait, []):
        rest = identifier[5 + len(trait):]
        trait_arguments = []
        if rest.startswith("<"):
            end = group(rest, 0)
            trait_arguments = [part.strip() for part in split(rest[1:end - 1], ",") if not part.strip().startswith("'")]
            rest = rest[end:]
        path, arguments = type_arguments(rest[5:])
        if path != implementor:
            continue
        signature = "" if item["signature"] == "-" else item["signature"]
        own = re.search(r"\bimpl<", signature)
        parameters = []
        if own:
            end = group(signature, own.end() - 1)
            parameters = [part.split(":")[0].strip() for part in split(signature[own.end():end - 1], ",")]
            signature = signature[end:]
        bound, exact = {}, True
        if implementor == "slice" and concrete and parameters:
            bound[parameters[0]] = concrete[0]          # impl<T, ...> ... for [T]
        matches = True
        for argument, value in zip(arguments, concrete):
            if argument in parameters:
                bound[argument], exact = value, False
            elif argument != value:
                matches = False
        if wanted:
            matches = matches and len(wanted) == len(trait_arguments) \
                and all(_unify(pattern, value, parameters, bound) for pattern, value in zip(trait_arguments, wanted))
        if not matches:
            continue
        substitute = lambda text, bound=bound: re.sub(r"\b(" + "|".join(map(re.escape, bound)) + r")\b",
                                                      lambda match: bound[match.group(1)], text) if bound else text
        types = {}
        for part in split(signature.replace("unsafe", "", 1), ";"):
            match = re.fullmatch(r"type (\w+) = (.+)", part.strip())
            if match:
                types[f"Self::{match.group(1)}"] = substitute(match.group(2))
        candidate = (bool(wanted) or not trait_arguments, exact, [substitute(argument) for argument in trait_arguments],
                     parameters, types)
        if best is None or candidate[:2] > best[:2]:
            best = candidate
    if best is None:
        return None
    _, _, trait_arguments, parameters, types = best
    result = {name: project(items, kind) for name, kind in types.items()}
    declared = items.get(trait, {}).get("signature", "")
    declared, _, supertraits = declared.partition(": ")
    names = re.search(r"<(.*)>$", declared.strip())
    for position, declaration in enumerate(split(names.group(1), ",") if names else []):
        name, _, default = (part.strip() for part in declaration.partition("="))
        if position < len(trait_arguments):
            if trait_arguments[position] not in parameters:
                result[name] = trait_arguments[position]
        elif default:
            result[name] = default
    # A function may name an associated type of a supertrait: Self::Item in DoubleEndedIterator.
    for supertrait in split(supertraits, "+") if supertraits else []:
        path, arguments = type_arguments(supertrait)
        if path == trait or items.get(path, {}).get("kind") != "trait":
            continue
        chosen = [result.get(argument) for argument in arguments]
        inherited = implementation(items, path, implementor, instance, chosen if chosen and all(chosen) else None)
        for name, kind in (inherited or {}).items():
            if name.startswith("Self::"):
                result.setdefault(name, kind)
    return result


def project(items, text):
    """Replaces each `<A as Trait<..>>::Name` by the type the implementation of Trait for A gives.

    A projection the snapshot cannot resolve stays as it is written.
    """
    position = 0
    while True:
        start = text.find("<", position)
        if start < 0:
            return text
        position = start + 1
        if start and (text[start - 1].isalnum() or text[start - 1] in "_:"):
            continue                                    # the arguments of a path
        end = group(text, start)
        inner, name = text[start + 1:end - 1], re.match(r"::(\w+)", text[end:])
        # The " as " outside every bracket: the subject may itself be a projection.
        cut = next((at.start() for at in re.finditer(" as ", inner)
                    if inner[:at.start()].replace("->", "").count("<") == inner[:at.start()].replace("->", "").count(">")), -1)
        if cut < 0 or not name:
            continue
        subject, trait = inner[:cut], inner[cut + 4:]
        subject = project(items, subject.strip())
        path, arguments = type_arguments(trait)
        trait_id = named(items, path, True)
        implementor = "slice" if subject.startswith("[") else named(items, type_arguments(subject)[0], False)
        if not trait_id or not implementor:
            continue
        found = implementation(items, trait_id, implementor, subject, arguments or None)
        kind = (found or {}).get(f"Self::{name.group(1)}")
        if kind is None or kind == text[start:end + name.end()]:
            continue
        text = text[:start] + kind + text[end + name.end():]
        position = start


def fixed_types(items, identifier, item, implementor="", instance="", chosen=""):
    """What one Java method fixes of a generic Rust function, and the types that follow from it.

    `chosen` is the method's own instance: `::<usize>` gives the function's type parameters in
    order (`<[i32]>::get::<usize>`), `Index<usize>` the arguments of the trait. For a trait
    function, `implementor` is the snapshot id of the implementing type. Returns the dictionary
    Translator.translate takes as `fixed`, or None when nothing is fixed.
    """
    if implementor:
        return implementation(items, identifier.rsplit("::", 1)[0], implementor, instance,
                              type_arguments(chosen)[1] if chosen else None)
    if not chosen.startswith("::<"):
        return None
    signature = parse(item["signature"])
    fixed = dict(zip(signature.generics, (value.strip() for value in split(chosen[3:-1], ","))))
    outer = dict(zip(signature.outer, type_arguments(instance)[1])) if instance else {}
    for name, bounds in signature.generics.items():
        if name not in fixed:
            continue
        # I::Output is the Output of the trait that bounds I, as the chosen type implements it.
        for associated in sorted(set(re.findall(rf"\b{name}::(\w+)", item["signature"]))):
            for bound in bounds:
                bound = re.sub(r"^(?:~const |\?)", "", bound)
                if instance:
                    bound = re.sub(r"\bSelf\b", instance, bound)
                for parameter, value in outer.items():
                    bound = re.sub(rf"\b{parameter}\b", value, bound)
                projection = f"<{fixed[name]} as {bound}>::{associated}"
                kind = project(items, projection)
                if kind != projection:
                    fixed[f"{name}::{associated}"] = kind
                    break
    return fixed


def function(item):
    return item["kind"] in ("fn", "method", "assoc fn") or item["kind"].endswith("trait method") \
        or item["kind"].endswith("trait assoc fn")


def unsafe(item):
    """Whether a function row is an unsafe fn."""
    if not function(item):
        return False
    try:
        return "unsafe" in parse(item["signature"]).flags
    except ValueError:
        return False


def normalize(java_type):
    """A Java type for comparison: no whitespace, no wildcards, no package names."""
    text = re.sub(r"\?\s*(?:super|extends)\s*", "", java_type)
    return re.sub(r"(?:[a-z_]\w*\.)+", "", re.sub(r"\s+", "", text))
