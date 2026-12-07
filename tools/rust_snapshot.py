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
COLUMNS = ("id", "kind", "stability", "signature", "source")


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
    """The snapshot id for a tag, following a re-export such as std::vec::Vec. None when unknown."""
    if identifier in items:
        return identifier
    best = None
    for alias, target in aliases.items():
        if identifier == alias or identifier.startswith(alias + "::") or identifier.startswith(alias + "<"):
            if best is None or len(alias) > len(best[0]):
                best = (alias, target)
    if best:
        candidate = best[1] + identifier[len(best[0]):]
        if candidate in items:
            return candidate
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


def render(kind):
    if kind is None:
        return "()"
    if "resolved_path" in kind:
        return kind["resolved_path"]["path"] + render_args(kind["resolved_path"].get("args"))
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
        return signature(kind["function_pointer"], "")
    if "pat" in kind:
        return render(kind["pat"]["type"])
    if "infer" in kind or kind == "infer":
        return "_"
    raise ValueError(f"unknown rustdoc type: {list(kind)}")


def generics(parameters):
    names = [parameter["name"] for parameter in parameters.get("params", [])
             if not parameter["name"].startswith("impl ")]
    return f"<{', '.join(names)}>" if names else ""


def signature(function, parameters):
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
    return f"{prefix}fn{parameters}({', '.join(inputs)}){output}"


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


# ---- extraction ----------------------------------------------------------------------------

class Crate:
    def __init__(self, name, document, known):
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
        self.walk(document["root"])
        for identifier, path in self.public.items():
            entry = self.paths.get(identifier)
            if entry and entry["crate_id"] == 0:
                self.definitions["::".join(entry["path"])] = path
        for identifier, path in sorted(self.public.items(), key=lambda pair: pair[1]):
            self.emit(self.index[identifier], path)
        for item in self.index.values():
            if "primitive" in item["inner"] and str(item["id"]) not in self.public:
                self.emit(item, item["name"])

    def walk(self, root):
        queue = deque([(str(root), self.name)])
        modules = set()
        while queue:
            module, path = queue.popleft()
            if (module, path) in modules:
                continue
            modules.add((module, path))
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
        self.rows[identifier] = (identifier, kind, stability(item), " ".join(text.split()) or "-", source)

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
            self.row(path, "trait", item, " ".join(word for word, flag in (("unsafe", "is_unsafe"), ("auto", "is_auto")) if inner.get(flag)))
            self.members(inner["items"], path, "trait ")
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
                    if entry:
                        self.row(f"{path}::{entry['name']}", "variant", entry)
            self.impls(inner["impls"], path)
        else:
            self.incomplete[f"item kind {kind}"] += 1

    def fields(self, identifiers, path):
        for identifier in identifiers:
            field = self.index.get(str(identifier))
            if field and field["visibility"] == "public":
                self.row(f"{path}::{field['name']}", "field", field, render(field["inner"]["struct_field"]))

    def members(self, identifiers, path, prefix, public_only=False):
        for identifier in identifiers:
            member = self.index.get(str(identifier))
            if member is None:
                self.incomplete["member outside the index"] += 1
                continue
            if public_only and member["visibility"] != "public":
                continue
            kind, inner = next(iter(member["inner"].items()))
            name = f"{path}::{member['name']}"
            if kind == "function":
                receiver = inner["sig"]["inputs"] and inner["sig"]["inputs"][0][0] == "self"
                label = "method" if receiver else "assoc fn"
                if prefix:
                    label = f"{'provided' if inner['has_body'] else 'required'} {prefix}{label}"
                self.row(name, label, member, signature(inner, generics(inner["generics"])))
            elif kind == "assoc_const":
                self.row(name, f"{prefix}assoc const", member, render(inner["type"]))
            elif kind == "assoc_type":
                self.row(name, f"{prefix}assoc type", member, render(inner["type"]) if inner.get("type") else "")
            else:
                self.incomplete[f"member kind {kind}"] += 1

    def impls(self, identifiers, path):
        blocks = []
        for identifier in identifiers:
            block = self.index.get(str(identifier))
            if block is None:
                self.incomplete["impl outside the index"] += 1
                continue
            inner = block["inner"]["impl"]
            if inner.get("blanket_impl") or inner.get("is_synthetic"):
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
            arguments = render_args(target["resolved_path"].get("args")) if "resolved_path" in target else ""
            if inner["trait"] is None:
                shared = [identifier for identifier in inner["items"]
                          if (self.index.get(str(identifier)) or {}).get("name") in names
                          and names[self.index[str(identifier)]["name"]] > 1]
                unique = [identifier for identifier in inner["items"] if identifier not in shared]
                self.members(unique, path, "", public_only=True)
                self.members(shared, path + arguments, "", public_only=True)
            else:
                trait = inner["trait"]
                name = self.path_of(trait["id"]) or trait["path"]
                self.row(f"impl {name}{render_args(trait.get('args'))} for {path}{arguments}",
                         "negative impl" if inner.get("is_negative") else "impl", block,
                         "unsafe" if inner.get("is_unsafe") else "")


# ---- building ------------------------------------------------------------------------------

def document(rustc, work):
    """Runs rustdoc on core, alloc and std. Returns the JSON paths by crate."""
    sysroot = Path(subprocess.run([rustc, "--print", "sysroot"], check=True, capture_output=True, text=True).stdout.strip())
    manifest = sysroot / "lib" / "rustlib" / "src" / "rust" / "library" / "Cargo.toml"
    if not manifest.is_file():
        raise SystemExit("the rust-src component is required: rustup component add rust-src")
    cargo = Path(rustc).with_name("cargo" + Path(rustc).suffix)
    environment = dict(os.environ, RUSTC_BOOTSTRAP="1", RUSTC=str(rustc), RUSTDOC=str(Path(rustc).with_name("rustdoc" + Path(rustc).suffix)))
    for crate in CRATES:
        subprocess.run([str(cargo), "rustdoc", "-p", crate, "--lib", "--manifest-path", str(manifest),
                        "--target-dir", str(work), "--", "-Zunstable-options", "--output-format", "json"],
                       check=True, env=environment)
    return {crate: work / "doc" / f"{crate}.json" for crate in CRATES}


def extract(documents, toolchain):
    known, aliases, files, counts, incomplete, target = {}, {}, {}, {}, {}, None
    seen = set()
    for crate in CRATES:
        data = json.loads(Path(documents[crate]).read_text(encoding="utf-8"))
        target = target or data.get("target", {}).get("triple")
        extracted = Crate(crate, data, known)
        known.update(extracted.definitions)
        # A primitive is documented by each crate that adds methods to it; the first crate keeps the type row.
        rows = [row for identifier, row in sorted(extracted.rows.items()) if identifier not in seen]
        seen.update(row[0] for row in rows)
        files[crate] = "".join("\t".join(row) + "\n" for row in rows)
        counts[crate] = len(rows)
        incomplete[crate] = dict(sorted(extracted.incomplete.items()))
        for alias, canonical in extracted.aliases.items():
            aliases.setdefault(alias, canonical)
    header = {
        "source": "rustdoc JSON of the rust-src component (RUSTC_BOOTSTRAP=1; tooling only)",
        "license": "Item names and signatures are facts extracted from the Rust standard library (MIT OR Apache-2.0). "
                   "No documentation text or source code is copied.",
        "release": toolchain["release"], "commit": toolchain["commit"], "target": target,
        "formatVersion": sorted(FORMATS)[-1], "columns": list(COLUMNS),
        "crates": counts, "aliases": len(aliases),
        "limits": ["Items compiled out for other targets are absent.",
                   "Blanket and auto-trait implementations are not listed.",
                   "Trait implementations are one row each; their methods are the trait's rows.",
                   "Items hidden from documentation are absent."],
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
    parser.add_argument("--json", default="", help="directory with core.json, alloc.json and std.json; skips rustdoc")
    arguments = parser.parse_args()
    if arguments.command == "stats":
        header, items, aliases = load()
        print(f"Rust {header['release']} ({header['commit'][:12]}), {header['target']}: {len(items)} items, {len(aliases)} re-exports")
        for kind, count in Counter(item["kind"] for item in items.values()).most_common():
            print(f"  {count:6} {kind}")
        return
    rustc = arguments.rustc or subprocess.run(["rustup", "which", "--toolchain", "stable", "rustc"],
                                             check=True, capture_output=True, text=True).stdout.strip()
    release, commit = rust_toolchain.check(rustc)
    toolchain = {"release": release, "commit": commit}
    documents = ({crate: Path(arguments.json) / f"{crate}.json" for crate in CRATES} if arguments.json
                 else document(rustc, Path(arguments.work)))
    header, files = extract(documents, toolchain)
    stale = write(SNAPSHOT, header, files, arguments.command == "check")
    total = sum(header["crates"].values())
    if arguments.command == "check" and stale:
        raise SystemExit(f"Rust snapshot is stale for {toolchain['release']}: {', '.join(stale)}")
    print(f"Rust snapshot {toolchain['release']}: {total} items, {header['aliases']} re-exports; "
          + ("current" if not stale else f"wrote {', '.join(stale)}"))
    for crate, reasons in header["incomplete"].items():
        for reason, count in reasons.items():
            print(f"  incomplete in {crate}: {count} × {reason}", file=sys.stderr)


if __name__ == "__main__":
    main()
