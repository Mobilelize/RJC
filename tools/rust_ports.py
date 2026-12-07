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
    item: str = ""      # snapshot id, empty when the snapshot does not contain the tag
    problem: str = ""


def tokens(text):
    result = []
    for match in TOKEN.finditer(text):
        token = match.group()
        if token.startswith("//") or token.startswith("/*"):
            continue
        result.append((token, text.count("\n", 0, match.start()) + 1))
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


def scan(path, relative):
    """Returns the ports that one Java source declares."""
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
                target, keyword = declaration(stream, after)
                owner = ".".join([package] + [entry[1] for entry in stack]).strip(".")
                base = next((entry[2] for entry in reversed(stack) if entry[2]), "")
                first = ""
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
                                      "".join(values.get("revisit", [])), problem=problem))
                if keyword is not None:
                    tagged[keyword] = first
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


def declaration(stream, index):
    """Finds what an annotation applies to. Returns ((name, kind), index of the type keyword or None)."""
    last = "?"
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
            return (stream[index + 1][0], "type"), index
        if token == "(":
            return (last, "method"), None
        if token in ("{", ";", "=", ",", "}"):
            return (last, "field"), None
        if re.fullmatch(r"[A-Za-z_$][\w$]*", token):
            last = token
        index += 1
    return (last, "field"), None


def collect(root=ROOT):
    ports = []
    for source in SOURCES:
        for path in sorted((root / source).rglob("*.java")):
            ports.extend(scan(path, path.relative_to(root).as_posix()))
    return ports


def analyse(ports, items, aliases):
    """Resolves each port against the snapshot and marks ids tagged more than once."""
    seen = defaultdict(list)
    for port in ports:
        if port.problem:
            continue
        port.item = rust_snapshot.resolve(port.tag, items, aliases) or ""
        if port.item:
            seen[(port.item, port.part)].append(port)
        else:
            port.problem = "not in the snapshot"
    for (item, part), group in seen.items():
        if len(group) > 1:
            for port in group:
                port.problem = "tagged more than once" + ("" if part else "; give each a part")
    return ports


def members(container, items):
    return [identifier for identifier in items
            if identifier.startswith(container + "::") or identifier.startswith(container + "<")]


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


def document(header, ports, items):
    escape = lambda text: text.replace("|", "\\|")
    lines = ["# Rust library coverage", "",
             "Generated by `python tools/rjc_dev.py generate` from the `@Rust` annotations in the Java sources",
             "and the snapshot in `definitions/rust-snapshot`. Do not edit this file; annotate the code.", "",
             f"Snapshot: Rust {header['release']} (`{header['commit']}`), `{header['target']}`, "
             f"{len(items)} public items in core, alloc and std.",
             "An annotation records where an API comes from. It is not a test result.", "",
             "## Tagged Rust types", "",
             "| Rust type | Stable members provided | All members provided |", "|---|---|---|"]
    for container, stable_done, stable, done, total in coverage(ports, items):
        lines.append(f"| `{escape(container)}` | {stable_done} of {stable} | {done} of {total} |")
    lines += ["", "List what is missing with `python tools/rjc_dev.py ports --missing <type>`.", "",
              "## Provided items", "", "| Rust item | Java | Notes |", "|---|---|---|"]
    for port in sorted((port for port in ports if port.item), key=lambda port: (port.item, port.part, port.java)):
        notes = [f"part: {port.part}" if port.part else "", f"adapted: {port.adapted}" if port.adapted else "",
                 f"revisit: {port.revisit}" if port.revisit else "",
                 items[port.item]["stability"] if not items[port.item]["stability"].startswith("stable") else "",
                 port.problem]
        lines.append(f"| `{escape(port.item)}` | `{port.java}` | {escape('; '.join(note for note in notes if note))} |")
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


def describe(identifier, items):
    item = items[identifier]
    signature = "" if item["signature"] == "-" else f"  {item['signature']}"
    return f"{identifier}  [{item['kind']}, {item['stability']}]{signature}"


def run(arguments):
    header, items, aliases = rust_snapshot.load()
    ports = analyse(collect(), items, aliases)
    by_item = defaultdict(list)
    for port in ports:
        if port.item:
            by_item[port.item].append(port)
    if arguments.missing:
        container = rust_snapshot.resolve(arguments.missing, items, aliases)
        if container is None:
            print(f"{arguments.missing} is not in the snapshot")
            return 1
        missing = [identifier for identifier in members(container, items) if identifier not in by_item
                   and (arguments.unstable or items[identifier]["stability"].startswith("stable"))]
        print(f"{container}: {len(missing)} {'' if arguments.unstable else 'stable '}members without a Java counterpart")
        for identifier in missing:
            print("  " + describe(identifier, items))
        if arguments.impls:
            implementations = [identifier for identifier in items if identifier.startswith("impl ")
                               and (identifier.endswith(" for " + container) or f" for {container}<" in identifier)
                               and identifier not in by_item]
            print(f"{len(implementations)} trait implementations without a Java counterpart")
            for identifier in implementations:
                print("  " + describe(identifier, items))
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
    for container, stable_done, stable, done, total in coverage(ports, items):
        print(f"  {container}: {stable_done} of {stable} stable members, {done} of {total} in all")
    problems = [port for port in ports if port.problem]
    for port in problems:
        print(f"  note: {port.tag} on {port.java} ({port.file}:{port.line}): {port.problem}")
    if not generate(ROOT, True):
        print(f"  {DOCUMENT.as_posix()} is stale; run python tools/rjc_dev.py generate")
    return 0


def add_arguments(parser):
    parser.add_argument("--missing", metavar="TYPE", help="list the members of a Rust type that Java does not provide")
    parser.add_argument("--unstable", action="store_true", help="with --missing: include unstable members")
    parser.add_argument("--impls", action="store_true", help="with --missing: include trait implementations")
    parser.add_argument("--find", metavar="TEXT", help="search snapshot ids")
    parser.add_argument("--limit", type=int, default=40)
    parser.add_argument("--list", action="store_true", help="list every annotation")


if __name__ == "__main__":
    cli = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    add_arguments(cli)
    sys.exit(run(cli.parse_args()))
