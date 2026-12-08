"""Parse snapshot signatures and translate them to Java-facing signatures by rule.

The translator never guesses. A signature is translated when every part has a rule; otherwise the
result lists the reasons. A translation states structure only: name, receiver, parameter types and
result type. It says nothing about allocation, panics or ownership effects.
"""

from dataclasses import dataclass, field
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
}
UNSUPPORTED_PRIMITIVES = {"i128": "no 128-bit integer carrier", "u128": "no 128-bit integer carrier",
                          "f16": "no 16-bit float carrier", "f128": "no 128-bit float carrier"}
OTHER_PRIMITIVES = {"slice", "array", "tuple", "pointer", "reference", "fn", "unit", "never"}
JAVA_KEYWORDS = {"abstract", "assert", "boolean", "break", "byte", "case", "catch", "char", "class", "const", "continue",
                 "default", "do", "double", "else", "enum", "extends", "final", "finally", "float", "for", "goto", "if",
                 "implements", "import", "instanceof", "int", "interface", "long", "native", "new", "package", "private",
                 "protected", "public", "return", "short", "static", "strictfp", "super", "switch", "synchronized",
                 "this", "throw", "throws", "transient", "try", "void", "volatile", "while", "true", "false", "null",
                 "var", "record", "yield", "sealed", "permits"}


# ---- parsing -------------------------------------------------------------------------------

def split(text, separator):
    """Splits at a separator that is outside every bracket. `->` is not a closing bracket."""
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
    return [part.strip() for part in parts if part.strip()]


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
    names = set(generics) | set(outer)
    result = parse_type(rest[4:], names) if rest.startswith(" -> ") else None
    if result is not None and result.kind == "tuple" and not result.arguments:
        result = None
    receiver, parameters = "", []
    for position, entry in enumerate(inputs):
        if position == 0 and (entry in ("self", "&self", "&mut self") or entry.startswith("self:")):
            receiver = entry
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
    """

    def __init__(self, classes=None, tuples=(), slices=None, instances=None):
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
                return self.java(self.bindings[kind.name], out, generics, boxed)
            bounds = generics.get(kind.name, [])
            closure = next((found for found in (self.closure(bound, out, generics) for bound in bounds) if found), None)
            if closure:
                self.consumed.add(kind.name)
                return closure
            for bound in bounds:
                if not re.match(r"(?:~const |\?)?(Sized|Copy|Clone|Send|Sync|Destruct|Unpin)\b", bound) \
                        and not re.match(r"(?:~const )?(Allocator)\b", bound):
                    note = f"bound {kind.name}: {bound} is not expressed in Java"
                    if note not in out.notes:
                        out.notes.append(note)
            return kind.name
        if kind.kind == "ref":
            inner = kind.arguments[0]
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
                return "String"
            if kind.name in self.bindings:      # an associated type the caller fixed, such as I::Output
                return self.java(self.bindings[kind.name], out, generics, boxed)
            if kind.arguments and self.instances:
                concrete = ", ".join(self.bound(argument).text for argument in kind.arguments)
                java = self.instances.get(f"{kind.name}<{concrete}>")
                if java:
                    return java
            java = self.lookup(kind.name)
            if java is None:
                out.reasons.append(f"{kind.name}: no Java class is tagged for this Rust type")
                return "?"
            if not kind.arguments:
                return java
            return f"{java}<{', '.join(self.java(argument, out, generics, boxed=True) for argument in kind.arguments)}>"
        if kind.kind == "tuple" and len(kind.arguments) in self.tuples:
            note = "a tuple is carried as a TupleN record with boxed components"
            if note not in out.notes:
                out.notes.append(note)
            inner = ", ".join(self.java(argument, out, generics, boxed=True) for argument in kind.arguments)
            return f"Tuple{len(kind.arguments)}<{inner}>"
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

    def translate(self, identifier, item, instance="", self_class="", self_type="", fixed=None):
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
        self.bindings = {}
        if self.instance:
            concrete = parse_type(self.instance)
            self.bindings = dict(zip(signature.outer, concrete.arguments))
        for parameter, text in self.fixed.items():
            fixed_type = parse_type(text, generics)
            self.bindings[parameter] = self.bindings.get(fixed_type.name, fixed_type) if fixed_type.kind == "generic" else fixed_type
        self.consumed = set()
        primitive_owner = owner in PRIMITIVES
        if owner in OTHER_PRIMITIVES and not (owner == "slice" and self.self_class):
            out.reasons.append(f"methods of the primitive type {owner} have no rule yet")
        # A str is only ever used behind a reference, so its receiver is a String.
        self.self_type = (parse_type("&str") if owner == "str" else Type("primitive", name=owner)) if primitive_owner             else Type("path", name=owner)
        self.self_java = self.self_class or self.owner_class(owner)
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
        if signature.result is not None:
            out.result = self.java(signature.result, out, generics)
        returns_self = signature.result is not None and signature.result.kind == "generic" and signature.result.name == "Self"
        if method and name == "new" and out.static and returns_self and not primitive_owner:
            out.constructor, out.static = True, False
        out.name = java_name(name)
        out.type_parameters = [parameter for parameter in signature.generics if parameter not in self.consumed]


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
