"""Build and read the snapshot of public Rust library items.

`build` documents core, alloc and std from the installed rust-src component with rustdoc's JSON
output and writes one sorted line per public item to definitions/rust-snapshot. The JSON output
is an unstable rustdoc feature, so the build sets RUSTC_BOOTSTRAP=1 for this one tool; nothing
in the compile path of RJC uses it. The snapshot is the reviewed, committed result.
"""

import argparse
from collections import Counter, deque
import json
import os
from pathlib import Path
import re
import subprocess
import sys

import rust_toolchain

ROOT = Path(__file__).resolve().parents[1]
SNAPSHOT = ROOT / "definitions" / "rust-snapshot"
CRATES = ("core", "alloc", "std")
FORMATS = {57}
COLUMNS = ("id", "kind", "stability", "targets", "signature", "source")
TARGET_SOURCE = ROOT / "runtime/src/main/java/dev/rjc/runtime/bridge/NativeTarget.java"


def targets():
    """The target triples RJC packages for, from the runtime's own list."""
    found = re.findall(r'^\s+[A-Z0-9_]+\("([a-z0-9_\-]+)", "', TARGET_SOURCE.read_text(encoding="utf-8"), re.M)
    if not found:
        raise ValueError("no native targets found in NativeTarget.java")
    return found


# The library compiles its platform modules for every target when it is documented (cfg(doc)), so
# rustdoc reports them everywhere. Their real availability follows from the module name.
PLATFORM_MODULES = (
    ("std::os::windows", lambda triple: "-windows-" in triple),
    ("std::os::unix", lambda triple: "-linux-" in triple or "-darwin" in triple),
    ("std::os::fd", lambda triple: "-linux-" in triple or "-darwin" in triple),
    ("std::os::linux", lambda triple: "-linux-" in triple),
    ("std::os::darwin", lambda triple: "-darwin" in triple),
    ("std::os::macos", lambda triple: "-darwin" in triple),
    ("std::os::raw", lambda triple: True),
    ("std::os::", lambda triple: False),
    ("core::arch::x86_64", lambda triple: triple.startswith("x86_64-")),
    # The x86_64 module re-exports every item of the x86 module; the snapshot id keeps the x86 name
    # and aliases.tsv maps core::arch::x86_64 to it.
    ("core::arch::x86::", lambda triple: triple.startswith("x86_64-")),
    ("core::arch::aarch64", lambda triple: triple.startswith("aarch64-")),
    ("core::arch::", lambda triple: False),
)


def platform_targets(identifier, triples):
    """The targets a platform module's item exists on, or None when the id is not in such a module."""
    subject = identifier.rsplit(" for ", 1)[-1] if identifier.startswith("impl ") else identifier
    for prefix, applies in PLATFORM_MODULES:
        if subject.startswith(prefix) and subject not in ("std::os", "core::arch"):
            if prefix in ("std::os::", "core::arch::") and "::" not in subject[len(prefix):]:
                return None     # the module row of an unlisted platform, or a function directly in the parent
            return [triple for triple in triples if applies(triple)]
    return None


def available(item, target=None):
    """Whether the item exists on a target, or on every target when none is given."""
    return item["targets"] == "all" or (target is not None and target in item["targets"].split(","))


# ---- reading -------------------------------------------------------------------------------

def load(directory=SNAPSHOT):
    """Returns (header, items by id, aliases). Items are dictionaries with the snapshot columns and "crate"."""
    header = json.loads((directory / "snapshot.json").read_text(encoding="utf-8"))
    items = {}
    for crate in header["crates"]:
        for line in (directory / f"{crate}.tsv").read_text(encoding="utf-8").splitlines():
            fields = line.split("\t")
            if len(fields) != len(COLUMNS):
                raise ValueError(f"malformed snapshot line in {crate}.tsv: {line[:80]}")
            item = dict(zip(COLUMNS, fields), crate=crate)
            if item["id"] in items:
                raise ValueError(f"duplicate snapshot id: {item['id']}")
            items[item["id"]] = item
    aliases = {}
    for line in (directory / "aliases.tsv").read_text(encoding="utf-8").splitlines():
        alias, target = line.split("\t")
        aliases[alias] = target
    return header, items, aliases


def resolve(identifier, items, aliases):
    """The snapshot id for a tag, following re-exports such as std::vec::Vec. None when unknown."""
    for _ in range(4):      # a re-export may name another re-export
        if identifier in items:
            return identifier
        best = None
        for alias, target in aliases.items():
            if identifier == alias or identifier.startswith(alias + "::") or identifier.startswith(alias + "<"):
                if best is None or len(alias) > len(best[0]):
                    best = (alias, target)
        if best is None:
            return None
        identifier = best[1] + identifier[len(best[0]):]
    return None


# ---- rendering rustdoc types ---------------------------------------------------------------

def render_args(args):
    if not args:
        return ""
    if "angle_bracketed" in args:
        parts = []
        for arg in args["angle_bracketed"]["args"]:
            if arg == "infer":
                parts.append("_")
            elif "type" in arg:
                parts.append(render(arg["type"]))
            elif "lifetime" in arg:
                parts.append(arg["lifetime"])
            elif "const" in arg:
                parts.append(arg["const"].get("value") or arg["const"]["expr"])
        for constraint in args["angle_bracketed"]["constraints"]:
            binding = constraint["binding"]
            value = render_term(binding["equality"]) if "equality" in binding else "?"
            parts.append(f"{constraint['name']} = {value}")
        return f"<{', '.join(parts)}>" if parts else ""
    if "parenthesized" in args:
        inner = args["parenthesized"]
        output = f" -> {render(inner['output'])}" if inner.get("output") else ""
        return f"({', '.join(render(value) for value in inner['inputs'])}){output}"
    return ""


def render_term(term):
    if "type" in term:
        return render(term["type"])
    constant = term.get("constant", {})
    return constant.get("value") or constant.get("expr", "?")


def render_bound(bound):
    if "trait_bound" in bound:
        trait = bound["trait_bound"]["trait"]
        modifier = {"maybe": "?", "maybe_const": "~const "}.get(bound["trait_bound"].get("modifier"), "")
        return modifier + trait["path"] + render_args(trait.get("args"))
    if "outlives" in bound:
        return bound["outlives"]
    return "use<..>"


# Type names that more than one definition shares, such as Ordering (core::cmp, core::sync::atomic).
# A signature writes these with their full path, so a reader never has to guess which one is meant.
AMBIGUOUS = set()
CURRENT = None      # the crate whose items are being rendered
NAMED_TYPES = ("struct", "enum", "union", "trait", "type_alias", "typedef")


def type_names(document):
    """name -> definition paths of the named types a rustdoc document mentions."""
    names = {}
    for entry in document["paths"].values():
        if entry["kind"] in NAMED_TYPES:
            names.setdefault(entry["path"][-1], set()).add("::".join(entry["path"]))
    return names


def render_path(resolved):
    written = resolved["path"]
    if written.rsplit("::", 1)[-1] in AMBIGUOUS and CURRENT is not None:
        return CURRENT.path_of(resolved["id"]) or written
    return written


def render(kind):
    if kind is None:
        return "()"
    if "resolved_path" in kind:
        return render_path(kind["resolved_path"]) + render_args(kind["resolved_path"].get("args"))
    if "generic" in kind:
        return kind["generic"]
    if "primitive" in kind:
        return kind["primitive"]
    if "tuple" in kind:
        return f"({', '.join(render(value) for value in kind['tuple'])})"
    if "slice" in kind:
        return f"[{render(kind['slice'])}]"
    if "array" in kind:
        return f"[{render(kind['array']['type'])}; {kind['array']['len']}]"
    if "borrowed_ref" in kind:
        reference = kind["borrowed_ref"]
        lifetime = f"{reference['lifetime']} " if reference.get("lifetime") else ""
        return f"&{lifetime}{'mut ' if reference['is_mutable'] else ''}{render(reference['type'])}"
    if "raw_pointer" in kind:
        pointer = kind["raw_pointer"]
        return f"*{'mut' if pointer['is_mutable'] else 'const'} {render(pointer['type'])}"
    if "qualified_path" in kind:
        path = kind["qualified_path"]
        owner = render(path["self_type"])
        if path.get("trait") and path["trait"]["path"]:
            owner = f"<{owner} as {path['trait']['path']}{render_args(path['trait'].get('args'))}>"
        return f"{owner}::{path['name']}{render_args(path.get('args'))}"
    if "impl_trait" in kind:
        return "impl " + " + ".join(render_bound(bound) for bound in kind["impl_trait"])
    if "dyn_trait" in kind:
        traits = [trait["trait"]["path"] + render_args(trait["trait"].get("args")) for trait in kind["dyn_trait"]["traits"]]
        if kind["dyn_trait"].get("lifetime"):
            traits.append(kind["dyn_trait"]["lifetime"])
        return "dyn " + " + ".join(traits)
    if "function_pointer" in kind:
        return signature(kind["function_pointer"])
    if "pat" in kind:
        return render(kind["pat"]["type"])
    if "infer" in kind or kind == "infer":
        return "_"
    raise ValueError(f"unknown rustdoc type: {list(kind)}")


def generics(parameters):
    """Type and const parameters with their trait bounds; returns (parameters, remaining where clauses).

    Bounds from a where clause are merged into the parameter they constrain. Lifetimes are omitted.
    """
    names, bounds, extra = [], {}, []
    for parameter in parameters.get("params", []):
        name, kind = parameter["name"], parameter["kind"]
        if "lifetime" in kind or name.startswith("impl "):
            continue
        if "const" in kind:
            names.append(f"const {name}: {render(kind['const']['type'])}")
            continue
        names.append(name)
        bounds[name] = [render_bound(bound) for bound in kind["type"]["bounds"] if "outlives" not in bound]
    for predicate in parameters.get("where_predicates", []):
        bound = predicate.get("bound_predicate")
        if not bound:
            continue
        found = [render_bound(entry) for entry in bound["bounds"] if "outlives" not in entry]
        subject = render(bound["type"])
        if not found:
            continue
        if subject in bounds:
            bounds[subject] += found
        else:
            extra.append(f"{subject}: {' + '.join(found)}")
    rendered = [name if not bounds.get(name) else f"{name}: {' + '.join(bounds[name])}" for name in names]
    return rendered, extra


def trait_parameters(parameters):
    """`<Rhs = Self>`: the type parameters of a trait with their defaults, or "" when it has none."""
    names = []
    for parameter in parameters.get("params", []):
        kind = parameter["kind"]
        if "type" in kind and not parameter["name"].startswith("impl "):
            default = kind["type"].get("default")
            names.append(parameter["name"] + (f" = {render(default)}" if default else ""))
    return f"<{', '.join(names)}>" if names else ""


def signature(function, own=((), ()), outer=((), ())):
    """`[impl<…> ][const ][unsafe ]fn[<…>](…)[ -> …][ where …]`; impl<…> holds the enclosing impl's or trait's parameters."""
    header = function.get("header", {})
    prefix = "".join(word + " " for word, flag in (("const", "is_const"), ("async", "is_async"), ("unsafe", "is_unsafe"))
                     if header.get(flag))
    sig = function["sig"]
    inputs = []
    for name, kind in sig["inputs"]:
        text = render(kind)
        if name == "self":
            inputs.append({"Self": "self", "&Self": "&self", "&mut Self": "&mut self"}.get(text, f"self: {text}"))
        else:
            inputs.append(f"{name}: {text}")
    output = f" -> {render(sig['output'])}" if sig.get("output") else ""
    enclosing = f"impl<{', '.join(outer[0])}> " if outer[0] else ""
    parameters = f"<{', '.join(own[0])}>" if own[0] else ""
    clauses = list(outer[1]) + list(own[1])
    where = f" where {', '.join(clauses)}" if clauses else ""
    return f"{enclosing}{prefix}fn{parameters}({', '.join(inputs)}){output}{where}"


def hidden(item):
    """Whether the item carries #[doc(hidden)], or #![doc(hidden)] for a module."""
    return any(isinstance(attribute, dict) and attribute.get("other") == "#[doc(hidden)]" for attribute in item.get("attrs", []))


def stability(item):
    words = []
    for attribute in item.get("attrs", []):
        text = attribute.get("other", "") if isinstance(attribute, dict) else ""
        if "attr = Stability" not in text:
            continue
        stable = re.search(r"level: Stable \{since: (?:Version\(RustcVersion \{ major: (\d+), minor: (\d+), patch: (\d+)|(\w+))", text)
        if stable:
            words.append("stable " + (".".join(stable.group(1, 2, 3)) if stable.group(1) else stable.group(4).lower()))
        else:
            feature = re.search(r'feature: "?([A-Za-z0-9_]+)', text)
            words.append(f"unstable {feature.group(1) if feature else '?'}")
    if item.get("deprecation"):
        words.append("deprecated")
    return ", ".join(words) or "-"


# ---- impls that rustdoc JSON leaves out ----------------------------------------------------

# rustdoc's JSON output (Rust 1.94.1, format 57) has no item of alloc's `impl<T> [T]` and
# `impl [u8]` blocks: neither alloc.json nor std.json lists slice::sort or slice::to_vec, while
# std.json does list alloc's `impl str`. Their rows are read from the pinned source instead: the
# public methods of these blocks, with the stability attribute and the signature as written. A row
# rustdoc lists is never replaced, so a rustdoc that documents them makes these rows unused.
SOURCE_IMPLS = (("alloc", "alloc/src/slice.rs", "impl<T> [T] {", "impl<T> "),
                ("alloc", "alloc/src/slice.rs", "impl [u8] {", ""))


def source_signature(lines, outer):
    """`pub fn name<…>(…) -> … where …` as rustdoc renders a method: no name, no `mut` patterns."""
    text = " ".join(" ".join(line.split()) for line in lines)
    text = re.sub(r"\s*\{$", "", text)
    text = re.sub(r"^pub\s+", "", text)
    text = re.sub(r"\bfn\s+\w+", "fn", text, count=1)
    text = re.sub(r"(?<![&\w])mut (\w+):", r"\1:", text)
    text = re.sub(r"\( ", "(", re.sub(r" \)", ")", text))
    text = re.sub(r",\s*$", "", text).rstrip(",").strip()
    return outer + text


def source_rows(library):
    """The rows of SOURCE_IMPLS: crate -> id -> row. library is the rust-src `library` directory."""
    rows = {}
    for crate, relative, opening, outer in SOURCE_IMPLS:
        lines = (library / relative).read_text(encoding="utf-8").splitlines()
        if lines.count(opening) != 1:
            raise SystemExit(f"{relative}: expected one line `{opening}`; the source reader needs a review")
        attributes, index = [], lines.index(opening) + 1
        while lines[index] != "}":
            line = lines[index]
            stripped = line.strip()
            if line.startswith("    #[") and not line.startswith("     "):
                attributes.append(stripped)
            elif re.match(r"^    pub (const )?(unsafe )?fn ", line):
                start = index
                signature = [stripped]
                while not (signature[-1].endswith("{") or signature[-1] == "{"):
                    index += 1
                    signature.append(lines[index].strip())
                name = re.search(r"fn (\w+)", stripped).group(1)
                if not any(attribute.startswith("#[doc(hidden)") for attribute in attributes):
                    stable = next((re.search(r'since = "([^"]+)"', a) for a in attributes if a.startswith("#[stable(")), None)
                    unstable = next((re.search(r'feature = "([^"]+)"', a) for a in attributes if a.startswith("#[unstable(")), None)
                    level = f"stable {stable.group(1)}" if stable else f"unstable {unstable.group(1)}" if unstable else "-"
                    if any(attribute.startswith("#[deprecated") for attribute in attributes):
                        level += ", deprecated"
                    identifier = "slice::" + name
                    rows.setdefault(crate, {})[identifier] = [identifier, "method", level, "", source_signature(signature, outer),
                                                              f"{relative}:{start + 1}"]
                attributes = []
            elif not line.startswith("     ") and stripped and not stripped.startswith("//"):
                attributes = [] if not stripped.startswith("#[") else attributes
            index += 1
    return rows


# ---- extraction ----------------------------------------------------------------------------

class Crate:
    def __init__(self, name, document, known, hidden_document=None):
        if document["format_version"] not in FORMATS:
            raise ValueError(f"rustdoc JSON format {document['format_version']} is not supported; known: {sorted(FORMATS)}")
        self.name = name
        self.index = document["index"]
        self.paths = document["paths"]
        self.known = known          # definition path -> public id, from crates extracted earlier
        self.public = {}            # item id -> public path
        self.rows = {}
        self.aliases = {}
        self.definitions = {}
        self.incomplete = Counter()
        self.dropped = []           # (public path, definition path, use) of re-exports whose target rustdoc left out
        self.strict = False         # emitting from the hidden-items document: only publicly named traits
        global CURRENT
        CURRENT = self
        self.walk(document["root"])
        for identifier, path in self.public.items():
            entry = self.paths.get(identifier)
            if entry and entry["crate_id"] == 0:
                self.definitions["::".join(entry["path"])] = path
        self.rescue(hidden_document)
        for identifier, path in sorted(self.public.items(), key=lambda pair: pair[1]):
            self.emit(self.index[identifier], path)
        for item in self.index.values():
            if "primitive" in item["inner"] and str(item["id"]) not in self.public:
                self.emit(item, item["name"])

    def walk(self, root):
        queue = deque([(str(root), self.name)])
        modules, first = set(), {}
        while queue:
            module, path = queue.popleft()
            if (module, path) in modules:
                continue
            modules.add((module, path))
            if first.setdefault(module, path) != path:
                # The same module is public under a second path; its items keep the first.
                self.aliases.setdefault(path, first[module])
            for child in self.index[module]["inner"]["module"]["items"]:
                item = self.index.get(str(child))
                if item is None:
                    self.incomplete["module item outside the index"] += 1
                    continue
                if item["visibility"] != "public":
                    continue
                name, target = item["name"], item
                if "use" in item["inner"]:
                    use = item["inner"]["use"]
                    name = use["name"]
                    if use["id"] is None:
                        self.incomplete["re-export without a target"] += 1
                        continue
                    target = self.index.get(str(use["id"]))
                    if target is None:
                        definition = None if use["is_glob"] else self.definition(module, use)
                        if definition is not None:
                            self.dropped.append((f"{path}::{name}", definition, use))
                        else:
                            self.external(use, f"{path}::{name}" if not use["is_glob"] else path)
                        continue
                    if use["is_glob"]:
                        if "module" in target["inner"]:
                            queue.append((str(target["id"]), path))
                        else:
                            self.incomplete["glob re-export of a non-module"] += 1
                        continue
                full = f"{path}::{name}"
                if "module" in target["inner"]:
                    queue.append((str(target["id"]), full))
                    self.public.setdefault(str(target["id"]), full)
                elif "primitive" in target["inner"]:
                    self.public.setdefault(str(target["id"]), target["name"])
                else:
                    self.public.setdefault(str(target["id"]), full)

    def definition(self, module, use):
        """The definition path of the target of a re-export when the target is this crate's, else None."""
        entry = self.paths.get(str(use["id"]))
        if entry is not None:
            return "::".join(entry["path"]) if entry["crate_id"] == 0 else None
        source, base = use["source"], self.paths.get(module)
        if base is None or source.startswith(("super::", "::")) or "::" not in source:
            return None
        if source.startswith("crate::"):
            return f"{self.name}::{source[len('crate::'):]}"
        return "::".join(base["path"]) + "::" + source.removeprefix("self::")

    def rescue(self, hidden_document):
        """Emits the targets of visible re-exports that rustdoc left out because they are defined in a
        hidden module (core::num::ParseFloatError, defined in the hidden core::num::dec2flt). They are
        read from a second rustdoc run with --document-hidden-items. A target that is itself hidden, a
        module, or absent there stays out and is counted."""
        if not self.dropped:
            return
        if hidden_document is None:
            for alias, _, use in self.dropped:
                self.external(use, alias)
            return
        hidden_paths = hidden_document["paths"]
        # A derive macro shares its trait's path (core::clone::Clone): ids are kept per definition path,
        # and a re-exported target is looked up among those that are no macro.
        local = {identifier: "::".join(entry["path"]) for identifier, entry in hidden_paths.items() if entry["crate_id"] == 0}
        by_definition = {definition: identifier for identifier, definition in local.items()
                         if hidden_paths[identifier]["kind"] not in ("macro", "proc_macro", "proc_attribute", "proc_derive")}
        saved = self.index, self.paths, self.public
        self.index, self.paths, self.strict = hidden_document["index"], hidden_paths, True
        self.public = {identifier: self.definitions[definition] for identifier, definition in local.items()
                       if definition in self.definitions}
        try:
            for alias, definition, _ in self.dropped:
                identifier = by_definition.get(definition)
                item = self.index.get(identifier) if identifier else None
                if item is None:
                    self.incomplete["re-export of an item rustdoc does not document"] += 1
                elif hidden(item):
                    self.incomplete["re-export of a hidden item"] += 1
                elif "module" in item["inner"]:
                    self.incomplete["re-export of a module defined in a hidden module"] += 1
                else:
                    self.public[identifier] = alias
                    self.emit(item, alias)
                    self.definitions[definition] = alias
        finally:
            self.index, self.paths, self.public = saved
            self.strict = False

    def named(self, trait):
        """In strict mode, whether a trait is publicly named: this crate's by a public path, another's by an extracted crate."""
        text = str(trait["id"])
        entry = self.paths.get(text)
        if entry is None:
            return False
        if entry["crate_id"] == 0:
            return text in self.public
        return "::".join(entry["path"]) in self.known

    def external(self, use, alias):
        entry = self.paths.get(str(use["id"]))
        if entry is None:
            self.incomplete["re-export of an unknown external item"] += 1
            return
        definition = "::".join(entry["path"])
        target = self.known.get(definition)
        if target is None:
            self.incomplete["re-export of an item no extracted crate declares publicly"] += 1
            return
        if use["is_glob"]:
            self.incomplete["glob re-export of an external module"] += 1
        self.aliases.setdefault(alias, target)

    def path_of(self, identifier):
        """Public id of a referenced item, or its definition path when it is not public here."""
        text = str(identifier)
        if text in self.public:
            return self.public[text]
        entry = self.paths.get(text)
        if entry is None:
            return None
        definition = "::".join(entry["path"])
        if entry["kind"] == "primitive":
            return entry["path"][-1]
        return self.known.get(definition, definition)

    def row(self, identifier, kind, item, text=""):
        span = item.get("span")
        source = f"{span['filename'].replace(chr(92), '/')}:{span['begin'][0]}" if span else "-"
        base, number = identifier, 1
        while identifier in self.rows:
            number += 1
            identifier = f"{base}#{number}"
        self.rows[identifier] = [identifier, kind, stability(item), "", " ".join(text.split()) or "-", source]

    def emit(self, item, path):
        kind, inner = next(iter(item["inner"].items()))
        if kind == "module":
            self.row(path, "module", item)
        elif kind == "function":
            self.row(path, "fn", item, signature(inner, generics(inner["generics"])))
        elif kind in ("constant", "static"):
            self.row(path, "const" if kind == "constant" else "static", item, render(inner["type"]))
        elif kind == "type_alias":
            self.row(path, "type", item, render(inner["type"]))
        elif kind in ("macro", "proc_macro", "trait_alias"):
            self.row(path, kind, item)
        elif kind == "trait":
            # `[unsafe ][auto ][<Rhs = Self>][: core::ops::Index<Idx> + ...]`: a function of the trait
            # names these parameters and the associated types of the supertraits.
            supertraits = []
            for bound in inner.get("bounds", []):
                trait = bound.get("trait_bound", {}).get("trait")
                if trait and bound["trait_bound"].get("modifier") != "maybe":
                    supertraits.append((self.path_of(trait["id"]) or trait["path"]) + render_args(trait.get("args")))
            self.row(path, "trait", item, " ".join(
                [word for word, flag in (("unsafe", "is_unsafe"), ("auto", "is_auto")) if inner.get(flag)]
                + [text for text in [trait_parameters(inner["generics"])] if text]
                + ([": " + " + ".join(supertraits)] if supertraits else [])))
            self.members(inner["items"], path, "trait ", outer=generics(inner["generics"]))
        elif kind in ("struct", "union", "enum", "primitive"):
            self.row(path, kind, item)
            if kind == "struct":
                shape = inner["kind"]
                fields = shape["plain"]["fields"] if isinstance(shape, dict) and "plain" in shape else []
                self.fields(fields, path)
            elif kind == "union":
                self.fields(inner["fields"], path)
            elif kind == "enum":
                for variant in inner["variants"]:
                    entry = self.index.get(str(variant))
                    if entry and not hidden(entry):
                        self.row(f"{path}::{entry['name']}", "variant", entry,
                                 self.variant(inner["variants"].index(variant), entry["inner"]["variant"]))
            self.impls(inner["impls"], path, item["id"])
        else:
            self.incomplete[f"item kind {kind}"] += 1

    def variant(self, position, variant):
        """`#<declaration position>`, the field types of a tuple variant, and an explicit discriminant."""
        text, shape = f"#{position}", variant["kind"]
        if isinstance(shape, dict) and "tuple" in shape:
            fields = [self.index.get(str(field)) if field is not None else None for field in shape["tuple"]]
            text += "(" + ", ".join(render(field["inner"]["struct_field"]) if field else "_" for field in fields) + ")"
        elif isinstance(shape, dict) and "struct" in shape:
            text += " {..}"
        if variant.get("discriminant"):
            text += f" = {variant['discriminant']['value']}"
        return text

    def fields(self, identifiers, path):
        for identifier in identifiers:
            field = self.index.get(str(identifier))
            if field and field["visibility"] == "public" and not hidden(field):
                self.row(f"{path}::{field['name']}", "field", field, render(field["inner"]["struct_field"]))

    def members(self, identifiers, path, prefix, public_only=False, outer=((), ())):
        for identifier in identifiers:
            member = self.index.get(str(identifier))
            if member is None:
                self.incomplete["member outside the index"] += 1
                continue
            if public_only and member["visibility"] != "public" or hidden(member):
                continue
            kind, inner = next(iter(member["inner"].items()))
            name = f"{path}::{member['name']}"
            if kind == "function":
                receiver = inner["sig"]["inputs"] and inner["sig"]["inputs"][0][0] == "self"
                label = "method" if receiver else "assoc fn"
                if prefix:
                    label = f"{'provided' if inner['has_body'] else 'required'} {prefix}{label}"
                self.row(name, label, member, signature(inner, generics(inner["generics"]), outer))
            elif kind == "assoc_const":
                self.row(name, f"{prefix}assoc const", member, render(inner["type"]))
            elif kind == "assoc_type":
                self.row(name, f"{prefix}assoc type", member, render(inner["type"]) if inner.get("type") else "")
            else:
                self.incomplete[f"member kind {kind}"] += 1

    def impls(self, identifiers, path, listed=None):
        blocks = []
        for identifier in identifiers:
            block = self.index.get(str(identifier))
            if block is None:
                self.incomplete["impl outside the index"] += 1
                continue
            inner = block["inner"]["impl"]
            if inner.get("blanket_impl") or inner.get("is_synthetic") or hidden(block) \
                    or self.strict and inner["trait"] is not None and not self.named(inner["trait"]):
                continue
            blocks.append((block.get("span") and (block["span"]["filename"], block["span"]["begin"]) or ("", [0, 0]), block, inner))
        blocks.sort(key=lambda entry: entry[0])
        # Rust allows one method name in several inherent impl blocks when their self types differ.
        names = Counter()
        for _, _, inner in blocks:
            if inner["trait"] is None:
                for identifier in inner["items"]:
                    member = self.index.get(str(identifier))
                    if member and member["visibility"] == "public":
                        names[member["name"]] += 1
        for _, block, inner in blocks:
            target = inner["for"]
            # An implementation for `&T` or `&mut T` is listed with T; the reference is part of its name.
            reference = ""
            while "borrowed_ref" in target:
                reference += "&mut " if target["borrowed_ref"].get("is_mutable") else "&"
                target = target["borrowed_ref"]["type"]
            arguments = render_args(target["resolved_path"].get("args")) if "resolved_path" in target else ""
            if inner["trait"] is None:
                shared = [identifier for identifier in inner["items"]
                          if (self.index.get(str(identifier)) or {}).get("name") in names
                          and names[self.index[str(identifier)]["name"]] > 1]
                unique = [identifier for identifier in inner["items"] if identifier not in shared]
                outer = generics(inner["generics"])
                self.members(unique, path, "", public_only=True, outer=outer)
                self.members(shared, path + arguments, "", public_only=True, outer=outer)
            else:
                # rustdoc also lists, with a type, the implementations that only name it as an
                # argument: `impl From<i32> for i64` with i32. That row belongs to i64.
                foreign = target["primitive"] != path if "primitive" in target                     else "resolved_path" in target and listed is not None and target["resolved_path"]["id"] != listed
                if foreign:
                    continue
                trait = inner["trait"]
                name = self.path_of(trait["id"]) or trait["path"]
                # `[unsafe ][impl<T> ][type Item = &'a T; ...]`: what the trait's functions need to
                # be read for this implementor.
                own = generics(inner["generics"])[0]
                types = []
                for identifier in inner["items"]:
                    member = self.index.get(str(identifier))
                    assoc = member["inner"].get("assoc_type") if member else None
                    if assoc and assoc.get("type"):
                        types.append(f"type {member['name']} = {render(assoc['type'])}")
                parts = (["unsafe"] if inner.get("is_unsafe") else []) + ([f"impl<{', '.join(own)}>"] if own else [])
                self.row(f"impl {name}{render_args(trait.get('args'))} for {reference}{path}{arguments}",
                         "negative impl" if inner.get("is_negative") else "impl", block,
                         " ".join(parts + (["; ".join(types)] if types else [])))


# ---- building ------------------------------------------------------------------------------

def document(rustc, work, triples, hidden_items=False):
    """Runs rustdoc on core, alloc and std for each target. Returns the JSON paths by target and crate."""
    sysroot = Path(subprocess.run([rustc, "--print", "sysroot"], check=True, capture_output=True, text=True).stdout.strip())
    manifest = sysroot / "lib" / "rustlib" / "src" / "rust" / "library" / "Cargo.toml"
    if not manifest.is_file():
        raise SystemExit("the rust-src component is required: rustup component add rust-src")
    cargo = Path(rustc).with_name("cargo" + Path(rustc).suffix)
    environment = dict(os.environ, RUSTC_BOOTSTRAP="1", RUSTC=str(rustc), RUSTDOC=str(Path(rustc).with_name("rustdoc" + Path(rustc).suffix)))
    for triple in triples:
        for crate in CRATES:
            # Documenting needs no linker and no installed standard library for the target.
            subprocess.run([str(cargo), "rustdoc", "-p", crate, "--lib", "--target", triple, "--manifest-path", str(manifest),
                            "--target-dir", str(work), "--", "-Zunstable-options", "--output-format", "json"]
                           + (["--document-hidden-items"] if hidden_items else []),
                           check=True, env=environment)
    return {triple: {crate: work / triple / "doc" / f"{crate}.json" for crate in CRATES} for triple in triples}


def extract(documents, toolchain, hidden_documents=None, library=None):
    """Merges the items of every target. An item records the targets it exists on."""
    triples = list(documents)
    merged = {crate: {} for crate in CRATES}     # crate -> id -> row
    present = {}                                 # id -> targets
    aliases, incomplete = {}, {}
    names = {}
    for triple in triples:
        for crate in CRATES:
            for name, paths in type_names(json.loads(Path(documents[triple][crate]).read_text(encoding="utf-8"))).items():
                names.setdefault(name, set()).update(paths)
    AMBIGUOUS.clear()
    AMBIGUOUS.update(name for name, paths in names.items() if len(paths) > 1)
    for triple in triples:
        known, reasons = {}, Counter()
        for crate in CRATES:
            hidden_path = Path(hidden_documents[triple][crate]) if hidden_documents else None
            extracted = Crate(crate, json.loads(Path(documents[triple][crate]).read_text(encoding="utf-8")), known,
                              json.loads(hidden_path.read_text(encoding="utf-8")) if hidden_path and hidden_path.is_file() else None)
            known.update(extracted.definitions)
            reasons.update(extracted.incomplete)
            for identifier, row in extracted.rows.items():
                if identifier not in present:
                    # A primitive is documented by each crate that adds methods to it; the first crate keeps the row.
                    merged[crate][identifier] = row
                    present[identifier] = []
                elif identifier in merged[crate] and merged[crate][identifier][4] != row[4]:
                    reasons["signature differs between targets; the first target's is kept"] += 1
                if triple not in present[identifier]:
                    present[identifier].append(triple)
            for alias, canonical in extracted.aliases.items():
                aliases.setdefault(alias, canonical)
        incomplete[triple] = dict(sorted(reasons.items()))
    from_source = 0
    for crate, rows in (source_rows(library) if library else {}).items():
        for identifier, row in rows.items():
            if identifier in present:
                continue
            merged[crate][identifier] = row
            present[identifier] = list(triples)
            from_source += 1
    files, counts = {}, {}
    for crate in CRATES:
        for identifier, row in merged[crate].items():
            found = present[identifier]
            platform = platform_targets(identifier, triples)
            if platform is not None:
                found = present[identifier] = [triple for triple in found if triple in platform]
            row[3] = "all" if len(found) == len(triples) else ",".join(found) or "none"
        files[crate] = "".join("\t".join(row) + "\n" for _, row in sorted(merged[crate].items()))
        counts[crate] = len(merged[crate])
    header = {
        "source": "rustdoc JSON of the rust-src component (RUSTC_BOOTSTRAP=1; tooling only)",
        "license": "Item names and signatures are facts extracted from the Rust standard library (MIT OR Apache-2.0). "
                   "No documentation text or source code is copied.",
        "release": toolchain["release"], "commit": toolchain["commit"], "targets": triples,
        "formatVersion": sorted(FORMATS)[-1], "columns": list(COLUMNS),
        "crates": counts, "aliases": len(aliases), "fromSource": from_source,
        "targetSpecific": sum(len(found) != len(triples) for found in present.values()),
        "limits": ["Only the listed targets were documented.",
                   "Blanket and auto-trait implementations are not listed.",
                   "Trait implementations are one row each; their methods are the trait's rows. The row gives "
                   "the implementation's type parameters and associated types.",
                   "Items hidden from documentation are absent, except the target of a visible re-export defined in a "
                   "hidden module, read from a second rustdoc run with --document-hidden-items.",
                   "The source location is the first listed target's.",
                   "rustdoc JSON has no item of alloc's `impl<T> [T]` and `impl [u8]`; their public methods are read "
                   "from the pinned source (fromSource rows): the stability attribute and the signature as written, "
                   "on every target.",
                   "Items of std::os::<platform> and core::arch::<architecture> get their targets from the module name, "
                   "because rustdoc documents those modules on every target. \"none\" means no packaged target has the item."],
        "incomplete": incomplete,
    }
    files["aliases"] = "".join(f"{alias}\t{canonical}\n" for alias, canonical in sorted(aliases.items()))
    return header, files


def write(directory, header, files, check):
    expected = {"snapshot.json": json.dumps(header, indent=2) + "\n"}
    expected.update({f"{name}.tsv": text for name, text in files.items()})
    stale = [name for name, text in expected.items()
             if not (directory / name).is_file() or (directory / name).read_text(encoding="utf-8") != text]
    if check:
        return stale
    directory.mkdir(parents=True, exist_ok=True)
    for name, text in expected.items():
        (directory / name).write_text(text, encoding="utf-8", newline="\n")
    return stale


def main():
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("command", choices=("build", "check", "stats"))
    parser.add_argument("--rustc", default="")
    parser.add_argument("--work", default=str(ROOT / "build" / "rjc" / "rustdoc"))
    parser.add_argument("--json", default="", help="rustdoc output directory with <target>/doc/<crate>.json; skips rustdoc")
    arguments = parser.parse_args()
    if arguments.command == "stats":
        header, items, aliases = load()
        print(f"Rust {header['release']} ({header['commit'][:12]}), {len(header['targets'])} targets: {len(items)} items, "
              f"{header['targetSpecific']} target-specific, {len(aliases)} re-exports")
        for kind, count in Counter(item["kind"] for item in items.values()).most_common():
            print(f"  {count:6} {kind}")
        return
    rustc = arguments.rustc or subprocess.run(["rustup", "which", "--toolchain", "stable", "rustc"],
                                             check=True, capture_output=True, text=True).stdout.strip()
    release, commit = rust_toolchain.check(rustc)
    toolchain = {"release": release, "commit": commit}
    triples = targets()
    documents = ({triple: {crate: Path(arguments.json) / triple / "doc" / f"{crate}.json" for crate in CRATES}
                  for triple in triples} if arguments.json else document(rustc, Path(arguments.work), triples))
    # rustdoc JSON leaves out an item of a hidden module even when a visible module re-exports it.
    hidden_work = Path(arguments.json or arguments.work).with_name(Path(arguments.json or arguments.work).name + "-hidden")
    hidden_documents = ({triple: {crate: hidden_work / triple / "doc" / f"{crate}.json" for crate in CRATES}
                         for triple in triples} if arguments.json else document(rustc, hidden_work, triples, hidden_items=True))
    sysroot = Path(subprocess.run([rustc, "--print", "sysroot"], check=True, capture_output=True, text=True).stdout.strip())
    library = sysroot / "lib" / "rustlib" / "src" / "rust" / "library"
    if not library.is_dir():
        raise SystemExit("the rust-src component is required: rustup component add rust-src")
    header, files = extract(documents, toolchain, hidden_documents, library)
    stale = write(SNAPSHOT, header, files, arguments.command == "check")
    total = sum(header["crates"].values())
    if arguments.command == "check" and stale:
        raise SystemExit(f"Rust snapshot is stale for {toolchain['release']}: {', '.join(stale)}")
    print(f"Rust snapshot {toolchain['release']}: {total} items, {header['aliases']} re-exports; "
          + ("current" if not stale else f"wrote {', '.join(stale)}"))
    for reason, count in sorted(header["incomplete"][triples[0]].items()):
        print(f"  incomplete on {triples[0]}: {count} x {reason}", file=sys.stderr)


if __name__ == "__main__":
    main()
