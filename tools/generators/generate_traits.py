"""Clone, Default, PartialEq, PartialOrd and Ord of the generated classes, by rules over all of them at once.

1. Collections, String, Option and Result get the functions their Rust types have; Vec gets its order.
2. A class with PartialEq::eq gets ne. A class with Ord::cmp gets partial_cmp, lt, le, gt, ge, max, min and clamp, which
   Rust derives from it (core/src/cmp.rs 1.94.1). The native form is that of the class's own eq or cmp, with the other
   function in its body.

complete() runs on the generated files before their tags and the compiler's table are written, and returns the table rows.
clone_from is not written: Rust's is `*self = source.clone()`, in Java `a = b.clone()` (rust_ports.omitted_reason).
"""

import re

import generate_families as families

CLONE, DEFAULT, EQ, ORD, PARTIAL = ("core::clone::Clone", "core::default::Default", "core::cmp::PartialEq", "core::cmp::Ord", "core::cmp::PartialOrd")
COLLECTION = re.compile(r"(VecDeque|Vec|LinkedList|BinaryHeap|BTreeSet|BTreeMap|HashSet|HashMap)([IUF](?:8|16|32|64|Size))")
ORDERINGS = {"lt": "Less", "gt": "Greater", "le": "Greater", "ge": "Less"}
# max, min and clamp take both values and drop one: these count their owners, and the JVM would not see the end of it.
COUNTED = {"Rc", "Arc", "Box", "RefCell"}
UNSIZED = {"Path", "OsStr", "CStr"}             # known by reference only; Ord::max takes self by value
SAME_TYPE = "Rust compares with any type whose elements compare; here with the same type"
# How a copy is made; `copy` starts as an empty collection, or is the whole expression.
COPIES = {
    "VecDeque": "var copy = new {X}(length);\n        for (int i = 0; i < length; i++) copy.data[i] = data[(int) (((long) head + i) % data.length)];\n        copy.length = length;",
    "BinaryHeap": "settle();\n        var copy = new {X}(length);\n        System.arraycopy(data, 0, copy.data, 0, length);\n        copy.length = length;",
    "LinkedList": "var copy = new {X}();\n        iter().forEach(value -> copy.pushBack(value));",
    "BTreeSet": "var copy = new {X}();\n        copy.set.addAll(set);",
    "HashSet": "var copy = new {X}();\n        copy.set.addAll(set);\n        copy.buckets = buckets;\n        copy.growthLeft = growthLeft;",
    "BTreeMap": "var copy = new {X}<V>();\n        for (var entry : map.entrySet()) copy.map.put(entry.getKey(), (V) dev.rjc.runtime.support.Counted.copy(entry.getValue()));",
    "HashMap": "var copy = new {X}<V>();\n        for (var entry : map.entrySet()) copy.map.put(entry.getKey(), (V) dev.rjc.runtime.support.Counted.copy(entry.getValue()));\n"
               "        copy.buckets = buckets;\n        copy.growthLeft = growthLeft;",
    "String": "var copy = new RustString(length);\n        System.arraycopy(data, 0, copy.data, 0, length);\n        copy.length = length;",
}
EQUALS = {
    "HashSet": "return set.equals(other.set);",
    "HashMap": """if (map.size() != other.map.size()) return false;
        for (var entry : map.entrySet()) {
            if (!other.map.containsKey(entry.getKey()) || !dev.rjc.runtime.support.RustItems.equal(entry.getValue(), other.map.get(entry.getKey()))) return false;
        }
        return true;""",
    "String": "return dev.rjc.runtime.support.Java8.equalPrefix(data, length, other.data, other.length);",
}
IN_ORDER = {"VecDeque": "iter()", "LinkedList": "iter()", "BTreeSet": "iter()", "BTreeMap": "iter()", "Vec": "asSlice().iter()", "String": "asBytes().iter()"}


def shared(name, generics, inputs, result, body):
    return families.wrapper(name, generics, inputs, result, body, True)


# One native wrapper for every type: rustc checks that the type has the trait.
TWO = ["a0: &T", "a1: &T"]
WRAPPERS = {"clone": shared("__rjc_value_clone", ["T: Clone"], ["a0: &T"], "T", "a0.clone()")}
WRAPPERS.update({name: shared(f"__rjc_value_{name}", [f"T: {bound}"], TWO, result, f"a0.{name}(a1)") for name, bound, result in (
    ("eq", "PartialEq", "bool"), ("ne", "PartialEq", "bool"), ("partial_cmp", "PartialOrd", "Option<core::cmp::Ordering>"), ("lt", "PartialOrd", "bool"),
    ("le", "PartialOrd", "bool"), ("gt", "PartialOrd", "bool"), ("ge", "PartialOrd", "bool"), ("cmp", "Ord", "core::cmp::Ordering"))})
WRAPPERS.update({name: shared(f"__rjc_value_{name}", ["T: Ord"], ["a0: T", "a1: T"], "T", f"Ord::{name}(a0, a1)") for name in ("max", "min")})
WRAPPERS["clamp"] = shared("__rjc_value_clamp", ["T: Ord"], ["a0: T", "a1: T", "a2: T"], "T", "Ord::clamp(a0, a1, a2)")
JAVA = {"partial_cmp": "partialCmp", "default": "default_"}


class Writer:
    """Collects the members of one class and their table rows."""

    def __init__(self, java, own, part, interface, seen):
        self.java, self.own, self.part, self.interface, self.seen = java, own, part, interface, seen
        self.members, self.rows, self.values = [], [], ""

    def add(self, trait, name, declaration, body, adapted="", static=False, override=False, row=True, parameters=None, unchecked=False):
        adapted = ". ".join(part for part in (self.values, adapted) if part)
        note = f', adapted = "{adapted}"' if adapted else ""
        head = ("static " if static else "default ") if self.interface else ("public static " if static else "public ")
        self.members.append(f"""
    /**
     * {{@code {trait}::{name}}} for {{@code {self.part}}}.
     */
    @Rust(value = "{trait}::{name}", part = "{self.part}"{note})
    {'@SuppressWarnings("unchecked")' + chr(10) + '    ' if unchecked else ''}{'@Override ' if override else ''}{head}{declaration} {{
        {body}
    }}
""")
        if row:
            self.row(name, declaration)

    def row(self, name, declaration):
        count = declaration.count(" other") + 2 * declaration.count(" min, ")
        moved = name in ("max", "min", "clamp")
        self.rows.append(families.Row(f"dev.rjc.rust.{self.java}", JAVA.get(name, name), count, True, True, f"__rjc_value_{name}",
                                      "" if name in self.seen else WRAPPERS[name], moved))
        self.seen.add(name)

    def ordered(self, total, partial="Option.some(cmp(other))", moves=True, adapted="", row=True):
        """What follows from cmp or partial_cmp."""
        option, ordering = "Option<Ordering>", "Ordering"
        if partial:
            self.add(PARTIAL, "partial_cmp", f"{option} partialCmp({self.own} other)", f"return {partial};", adapted, row=row)
        for name, other in ORDERINGS.items():
            same = "==" if name in ("lt", "gt") else "!="
            body = (f"return cmp(other) {same} {ordering}.{other};" if total else
                    f"{option} order = partialCmp(other);\n        return order.isSome() && order.unwrap() {same} {ordering}.{other};")
            self.add(PARTIAL, name, f"boolean {name}({self.own} other)", body, adapted, row=row)
        if total and moves:
            self.add(ORD, "max", f"{self.own} max({self.own} other)", f"return other.cmp(this) == {ordering}.Less ? this : other;", row=row)
            self.add(ORD, "min", f"{self.own} min({self.own} other)", f"return other.cmp(this) == {ordering}.Less ? other : this;", row=row)
            self.add(ORD, "clamp", f"{self.own} clamp({self.own} min, {self.own} max)",
                     f"if (min.cmp(max) == {ordering}.Greater) throw new dev.rjc.rust.Panic(\"assertion failed: min <= max\");\n        "
                     f"return cmp(min) == {ordering}.Less ? min : cmp(max) == {ordering}.Greater ? max : this;", row=row)


def collection(java, kind, code, part, seen):
    """A collection class, or String (kind "String")."""
    generic = "<V>" if kind.endswith("Map") else ""
    own = java + generic
    w = Writer(java, own, part, False, seen)
    w.values = "the map's values are the class's type parameter V" if generic else ""
    floating = code.startswith("F")
    if kind != "Vec":
        w.add(CLONE, "clone", f"{own} clone()", COPIES[kind].replace("{X}", java) + "\n        return copy;", override=True, unchecked=bool(generic),
              adapted="" if kind in ("BTreeSet", "BTreeMap", "LinkedList") else "Rust does not say what capacity the copy has; here it is that of Rust 1.94")
        if kind != "BinaryHeap":
            size = {"VecDeque": "length == other.length && ", "LinkedList": "length == other.length && ", "BTreeSet": "set.size() == other.set.size() && ",
                    "BTreeMap": "map.size() == other.map.size() && "}
            w.add(EQ, "eq", f"boolean eq({own} other)", EQUALS.get(kind) or f"return {size[kind]}iter().eq(other.iter());", SAME_TYPE)
            w.add(EQ, "ne", f"boolean ne({own} other)", "return !eq(other);", SAME_TYPE)
        w.add(DEFAULT, "default", f"{generic + ' ' if generic else ''}{own} default_()", f"return new {java}{'<>' if generic else ''}();", static=True, row=False)
    if kind in IN_ORDER:
        items = IN_ORDER[kind]
        if not floating:
            w.add(ORD, "cmp", f"Ordering cmp({own} other)", f"return {items}.cmp(other.{items});")
        w.ordered(not floating, f"{items}.partialCmp(other.{items})", moves=not generic, adapted=SAME_TYPE)
    return w


def insert(text, writer, order):
    """The members at the end of the class, and the interfaces by which RustItems compares its values."""
    end = text.rstrip().rindex("}")
    text = text[:end].rstrip() + "\n" + "".join(writer.members) + "}\n"
    if writer.interface:
        return text
    names = [f"dev.rjc.runtime.support.RustEq<{writer.own}>"] if order is not None else []
    names += [f"dev.rjc.runtime.support.RustOrder<{writer.own}>"] if order else []
    if not names:
        return text
    found = re.search(rf"^public final class {re.escape(writer.own)}( implements [^{{]*?)? \{{$", text, re.M)
    if not found:
        raise ValueError(f"{writer.java}: no class declaration for {writer.own}")
    added = (found.group(1) + ", " if found.group(1) else " implements ") + ", ".join(names)
    return text[:found.start()] + f"public final class {writer.own}{added} {{" + text[found.end():]


SUMS = {"Option": ("T", "Option<T>"), "Result": ("T, E", "Result<T, E>")}


def sum_members(java, seen):
    """Option and Result: compared as enums, variant first, then the values (RustItems)."""
    parameters, own = SUMS[java]
    w = Writer(java, own, own, True, seen)
    w.add(EQ, "eq", f"boolean eq({own} other)", "return dev.rjc.runtime.support.RustItems.equal(this, other);", row=False)
    w.add(EQ, "ne", f"boolean ne({own} other)", "return !eq(other);", row=False)
    w.add(ORD, "cmp", f"Ordering cmp({own} other)",
          "return dev.rjc.runtime.support.RustOrder.of(dev.rjc.runtime.support.ItemOrder.JAVA.total(this, other)).unwrap();", row=False)
    w.ordered(True, "dev.rjc.runtime.support.RustOrder.of(dev.rjc.runtime.support.RustItems.partialCompare(this, other))", row=False)
    # lt and the others need PartialOrd alone: a float value compares too.
    w.members = [re.sub(r"return cmp\(other\) (==|!=) Ordering\.(\w+);",
                        r"Option<Ordering> order = partialCmp(other);\n        return order.isSome() && order.unwrap() \1 Ordering.\2;", member)
                 for member in w.members]
    if java == "Option":
        w.add(DEFAULT, "default", "<T> Option<T> default_()", "return none();", static=True, row=False)
    return w


def sum_rows(java):
    parameters, own = SUMS[java]
    names = parameters.split(", ")
    rows = []
    rust = f"core::{java.lower()}::{own}"
    reads = [f"A{i}: core::borrow::Borrow<{rust}>" for i in range(2)]
    views = [f"core::borrow::Borrow::<{rust}>::borrow(&a{i})" for i in range(2)]
    low = java.lower()

    def add(name, bound, count, result, body, moved=False, inputs=None):
        function = f"__rjc_{low}_{name}"
        generics = [f"{one}: {bound}" for one in names] + ([] if moved else reads[:count + 1])
        rows.append(families.Row(f"dev.rjc.runtime.{java}", JAVA.get(name, name), count, True, True, function,
                                 families.wrapper(function, generics, inputs or [f"a{i}: A{i}" for i in range(count + 1)], result, body, True), moved))

    add("clone", "Clone", 0, rust, f"{views[0]}.clone()")
    for name, bound, result in (("eq", "PartialEq", "bool"), ("ne", "PartialEq", "bool"), ("partial_cmp", "PartialOrd", "Option<core::cmp::Ordering>"),
                                ("lt", "PartialOrd", "bool"), ("le", "PartialOrd", "bool"), ("gt", "PartialOrd", "bool"), ("ge", "PartialOrd", "bool"),
                                ("cmp", "Ord", "core::cmp::Ordering")):
        trait = {"PartialEq": EQ, "PartialOrd": PARTIAL, "Ord": ORD}[bound]
        add(name, bound, 1, result, f"{trait}::{name}({views[0]}, {views[1]})")
    for name, count in (("max", 1), ("min", 1), ("clamp", 2)):
        arguments = [f"a{i}" for i in range(count + 1)]
        add(name, "Ord", count, rust, f"Ord::{name}({', '.join(arguments)})", True, [f"{a}: {rust}" for a in arguments])
    if java == "Option":
        rows.append(families.Row("dev.rjc.runtime.Option", "default_", 0, False, False, "__rjc_option_default",
                                 families.wrapper("__rjc_option_default", ["T"], [], "core::option::Option<T>", "None", False)))
    return rows


def sum_text(text, java):
    """clone stands in each record: Object's clone is protected, so an interface cannot give it."""
    parameters, own = SUMS[java]
    text = text[:text.rstrip().rindex("}")].rstrip() + f"""

    /**
     * {{@code {CLONE}::clone}} for {{@code {own}}}.
     */
    @Rust(value = "{CLONE}::clone", part = "{own}")
    {own} clone();
}}
"""
    for record, argument, body in {"Option": (("None", "", "return this;"), ("Some", "T value", "return Option.some((T) dev.rjc.runtime.support.Counted.copy(value));")),
                                   "Result": (("Ok", "T value", "return Result.ok((T) dev.rjc.runtime.support.Counted.copy(value));"),
                                              ("Err", "E error", "return Result.err((E) dev.rjc.runtime.support.Counted.copy(error));"))}[java]:
        head = f"record {record}<{parameters}>({argument}) implements {own} {{"
        if text.count(head) != 1:
            raise ValueError(f"{java}: no record {record}")
        text = text.replace(head, head + "\n        " + ('@SuppressWarnings("unchecked") ' if argument else "") + f"@Override public {own} clone() {{ {body} }}\n    ", 1)
    return text


MEMBER = r'@Rust\((value = "{item}"[^)]*)\)\n    (?:@Override )?(public|default) {result} {name}\((\w+(?:<\w+(?:, \w+)*>)?) (\w+)\) \{{'


def derived(text, java, rows):
    """ne from eq, the order functions from cmp, with rows made from those functions' own rows."""
    found, out, added = text, [], []

    def native(name, like, body, moved=False, count=1, bound=None):
        row = rows.get((java, like))
        if row is None or not row.source:
            return
        generics, inputs = re.search(r"fn \w+(<.*?>)?\(([^{]*?)\) -> ", row.source).groups()
        generics = re.sub(r": (?:Ord|PartialEq)\b", f": {bound}", generics)[1:-1].split(", ") if generics else []
        kind = inputs.split(", a1: ")[0][len("a0: "):]
        if moved:
            kind = kind.lstrip("&")
            if "'_" in kind:            # the result borrows what the arguments borrow
                kind, generics = kind.replace("'_", "'a"), ["'a", *generics]
        arguments = [f"a{i}: {kind}" for i in range(count + 1)]
        function = f"{row.rust_name.rsplit('_', 1)[0]}_{name}"
        result = {"partial_cmp": "Option<core::cmp::Ordering>", "max": kind, "min": kind, "clamp": kind}.get(name, "bool")
        owned = moved and inputs.startswith("a0: &")
        added.append(families.Row(row.java_class, JAVA.get(name, name), count, True, True, function,
                                  families.wrapper(function, generics, arguments, result, body, True), True if owned else row.moves))

    interface = re.search(rf"^public (?:sealed )?interface {java}\b", text, re.M) is not None
    equal = re.search(MEMBER.format(item="core::cmp::PartialEq::eq", result="boolean", name="eq"), text)
    if equal and "PartialEq::ne\"" not in text:
        out.append((equal, "ne", EQ, f"boolean ne({equal.group(3)} other)", "return !eq(other);"))
        native("ne", "eq", "core::cmp::PartialEq::ne(&a0, &a1)", bound="PartialEq")
    total = re.search(MEMBER.format(item="core::cmp::Ord::cmp", result="Ordering", name="cmp"), text)
    if total and java != "RefCell" and "PartialOrd::lt\"" not in text and not re.search(r"\bpartialCmp\(", text):
        own = total.group(3)
        w = Writer(java, own, "", interface, set())
        generic = java in COUNTED
        w.ordered(not generic, "dev.rjc.runtime.support.RustOrder.of(dev.rjc.runtime.support.RustItems.partialCompare(this, other))" if generic else "Option.some(cmp(other))",
                  moves=java not in COUNTED | UNSIZED, row=False)
        for member in w.members:
            trait, name = re.search(r'"(core::cmp::\w+)::(\w+)"', member).groups()
            signature, body = re.search(r"\n    (?:public|default) (.*?) \{\n        (.*)\n    \}\n$", member, re.S).groups()
            out.append((total, name, trait, signature, body))
            count = 2 if name == "clamp" else 1
            moved = trait == ORD
            native(name, "cmp", f"Ord::{name}({', '.join(f'a{i}' for i in range(count + 1))})" if moved else f"core::cmp::PartialOrd::{name}(&a0, &a1)",
                   moved, count, "Ord" if moved else "PartialOrd")
    if not out:
        return text, []
    members = ""
    for like, name, trait, signature, body in out:
        tag = re.sub(r'value = "[^"]*"', f'value = "{trait}::{name}"', like.group(1))
        members += f"\n    /**\n     * {{@code {trait}::{name}}}.\n     */\n    @Rust({tag})\n    {like.group(2)} {signature} {{\n        {body}\n    }}\n"
    text = text[:text.rstrip().rindex("}")].rstrip() + "\n" + members + "}\n"
    return imported(text) if "Option<" in members else text, added


def imported(text):
    """The classes are in one package until generate_families.layout; only Option comes from another."""
    if "import dev.rjc.runtime.Option;" in text or "package dev.rjc.runtime;" in text:
        return text
    return text.replace("package dev.rjc.rust;\n", "package dev.rjc.rust;\n\nimport dev.rjc.runtime.Option;\n", 1)


# Iterators that Rust can clone and Java cannot: the set operations walk both sets with a state that the bounds read too.
NOT_CLONED = re.compile(r"(?:BTree|Hash)Set(?:Union|Intersection|Difference|SymmetricDifference)$")


def cloned_iterators(files, rows, items):
    """Clone::clone of every iterator class whose Rust type has it: Java's shallow copy, then a copy of each field that moves."""
    has = {row.java_class.rsplit(".", 1)[-1] for row in rows if row.java_name == "next" and row.receiver}
    made = []
    for path in sorted(files, key=lambda path: path.name):
        text, java = files[path], path.stem
        if path.suffix != ".java" or NOT_CLONED.search(java):
            continue
        head = re.search(r"^public final class (" + java + r")(<.*>)? implements ((?:DoubleEnded)?Iterator<.*>) \{$", text, re.M)
        tag = re.search(r'^@Rust\((?:value = )?\{?"([\w:]+)"', text, re.M)
        if not head or not tag or not any(name.startswith("impl core::clone::Clone for " + tag.group(1)) and not name[len("impl core::clone::Clone for " + tag.group(1)):][:1].isalnum()
                                          and name[len("impl core::clone::Clone for " + tag.group(1)):][:1] != ":" for name in items):
            continue
        own = re.search(r"(" + java + r"(?:<.*>)?)>$", head.group(3)).group(1)
        if re.search(r"\bclone\(\) \{", text):              # a range has its own
            files[path] = text.replace(head.group(0), head.group(0)[:-2] + f", dev.rjc.runtime.support.RustClone<{own}> {{", 1)
            continue
        owning = tag.group(1).endswith("IntoIter")
        fixes = []

        def moved(name, expression):
            nonlocal text
            text = re.sub(rf"^(    (?:private )?)final ([^=;()]+ {name}(?:;| = ))", r"\1\2", text, count=1, flags=re.M)
            fixes.append(f"copy.{name} = {expression};")

        support = "dev.rjc.runtime.support.RustClone"
        for kind, name in re.findall(r"^    (?:private )?(?:final )?([\w.<>?, ]+(?:\[\])?) (\w+)(?:;| = )", text, re.M):
            kind = kind.split("final ")[-1].replace("private ", "")
            if kind in ("I", "A", "B", "J") and name in ("iter", "orig", "a", "b", "current", "back") or kind == "AsciiEscapeDefault":
                moved(name, f"{support}.of({name})")
            elif kind.startswith("Ends<"):
                moved(name, f"{name}.copy({support + '::value' if owning else 'item -> item'})")
            elif kind in ("T", "St", "Option<T>"):
                moved(name, f"{support}.value({name})")
            elif kind.startswith("RustText."):
                moved(name, f"{name}.clone()")
            elif name == "origin":          # the copy of the ends emptied the collection that from_iter would take back
                moved(name, "null")
                fixes.append("origin = null;")
            elif kind.startswith("Place<"):
                moved(name, "Place.of(() -> copy.state, value -> copy.state = value)")
            elif kind.endswith("[]") and owning:
                moved(name, f"{name}.clone()")
        body = "".join(f"\n            {fix}" for fix in fixes)
        unchecked = '@SuppressWarnings("unchecked")\n    ' if head.group(2) else ""
        text = text[:text.rstrip().rindex("}")].rstrip() + f"""

    /**
     * {{@code {CLONE}::clone}} for {{@code {tag.group(1)}}}: both go on from the same place.
     */
    @Rust(value = "{CLONE}::clone", part = "{java}", adapted = "a lambda is shared by the two, where Rust copies the closure")
    {unchecked}@Override public {own} clone() {{
        try {{
            {own} copy = ({own}) super.clone();{body}
            return copy;
        }} catch (CloneNotSupportedException impossible) {{
            throw new AssertionError(impossible);
        }}
    }}
}}
"""
        files[path] = text.replace(head.group(0), head.group(0)[:-2] + f", {support}<{own}> {{", 1)
        if java in has:
            made.append(families.Row(f"dev.rjc.rust.{java}", "clone", 0, True, True, "__rjc_value_clone", ""))
    return made


def lent_gets(rows):
    """map.get(key) of a value that is not Copy: Rust's own Option<&V> (RustKernelEmitter.borrowedGet), where the other form copies it."""
    made = []
    for row in rows:
        if row.java_name == "get" and re.search(r"\.(?:BTreeMap|HashMap)[IU]\w+$", row.java_class):
            source = row.source.replace("V: Copy", "V").replace("Option<V>", "Option<&V>").replace(".copied()", "").replace(row.rust_name, row.rust_name + "_ref")
            if source.count("_ref") != 1 or "Option<&V>" not in source:
                raise ValueError(f"{row.java_class}: get has another form than expected")
            made.append(families.Row(row.java_class, "get<ref>", 1, True, True, row.rust_name + "_ref", source))
    if not made:
        raise ValueError("no map has a get")
    return made


def complete(files, rows, native_types, items):
    """Adds the functions to the files in place; returns their table rows."""
    seen, made = set(), []
    for path in sorted(files, key=lambda path: path.name):
        java = path.stem
        found = COLLECTION.fullmatch(java)
        if path.suffix != ".java" or not (found or java in ("RustString", "Option", "Result")):
            continue
        text = files[path]
        if java in SUMS:
            text = insert(text, sum_members(java, seen), None)
            files[path] = sum_text(text, java)
            made += sum_rows(java)
            continue
        kind, code = found.groups() if found else ("String", "")
        part = "String" if kind == "String" else re.search(r'part = "([^"]*)"', text).group(1)
        writer = collection(java, kind, code, part, seen)
        files[path] = imported(insert(text, writer, kind in IN_ORDER if kind != "BinaryHeap" else None))
        made += writer.rows
        if kind != "Vec":
            rust = native_types[java].replace("{0}", "V")
            name = f"__rjc_{java.lower()}_default"
            made.append(families.Row(f"dev.rjc.rust.{java}", "default_", 0, False, False, name,
                                     families.wrapper(name, ["V"] if kind.endswith("Map") else [], [], rust, "Default::default()", False)))
    made += lent_gets(rows)
    made += cloned_iterators(files, rows, items)
    done = {row.java_class.rsplit(".", 1)[-1] for row in made}
    own = {(row.java_class.rsplit(".", 1)[-1], row.java_name): row for row in rows if row.receiver}
    for path in sorted(files, key=lambda path: path.name):
        if path.suffix == ".java" and path.stem not in done and "src/main" in path.as_posix():
            files[path], added = derived(files[path], path.stem, own)
            made += added
    return made
