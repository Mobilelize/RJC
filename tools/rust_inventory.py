"""One inventory row per Rust library function, for planning ports by family.

Each row joins what the existing tools know about a function of the pinned snapshot:

  - its status (provided in Java, open, unstable, ...), from rust_ports.bucket;
  - its signature shape: receiver, parameter and result types, generic bounds;
  - whether the signature rules translate it to Java, and if not the missing rule;
  - whether its Java form uses only types native code has a value for, and whether the native
    table (rust-intrinsics.tsv) already has a row for its Java method;
  - facts about its owner type from the snapshot's impl rows (Default, Copy, Clone);
  - leads from a scan of its body in the pinned rust-src: lines that allocate, may panic, use
    unsafe, loop, or only delegate to one other function.

The source leads are a heuristic scan of one body, not a proof: a callee may allocate or panic
where the body shows nothing, and a hit may be dead in practice. They say where to read, with
line numbers; a port still needs its rustc comparison.

Output: build/rust-inventory/inventory.tsv (one row per function, opens in a spreadsheet) and a
summary of families, the port plan grouped by the rule each group needs.
"""

import argparse
from collections import Counter, defaultdict
import csv
from pathlib import Path
import re
import subprocess

import port_patterns
import rust_ports
import rust_signature
import rust_snapshot

ROOT = Path(__file__).resolve().parents[1]
OUTPUT = ROOT / "build" / "rust-inventory" / "inventory.tsv"
EXCLUSIONS = ROOT / "definitions/native-exclusions.tsv"
NATIVE_TABLE = ROOT / "compiler/src/main/resources/dev/rjc/compiler/nativebridge/rust-intrinsics.tsv"
FUNCTION_KINDS = {"fn", "method", "assoc fn", "required trait method", "provided trait method",
                  "required trait assoc fn", "provided trait assoc fn"}

# Source leads: pattern -> label. Each hit is reported with its line in the rust-src file.
# A macro name ends in `!`, after which \b cannot match: macros are listed outside the \b group.
ALLOCATES = re.compile(
    r"\b(?:reserve(?:_exact)?|try_reserve(?:_exact)?|with_capacity|grow\w*|realloc|alloc(?:ate)?(?:_zeroed)?"
    r"|Box::new|Vec::new|String::new|to_vec|to_owned|to_string|collect|push(?:_str|_back|_front)?|insert(?:_str)?"
    r"|extend(?:_from_slice|_from_within)?|RawVec|clone|splice|resize(?:_with)?|repeat|join|concat|split_off|append)\b"
    r"|\b(?:format|vec)!")
PANICS = re.compile(
    r"\b(?:expect|unwrap|slice_(?:start|end)_index_len_fail|slice_index_order_fail|handle_error|capacity_overflow"
    r"|panic_\w+|slice::range)\b"
    r"|\b(?:panic|assert|assert_eq|assert_ne|unreachable|unimplemented|todo)!"
    r"|\[[^\]\[]*\.\.[^\]\[]*\]")
# Calls a body makes: .name( and Path::name( (turbofish allowed); keywords are no calls.
CALL = re.compile(r"(?:\.|\b(\w+)::)(\w+)\s*(?:::<[^>]*>)?\s*\(")
NOT_CALLS = {"if", "while", "for", "match", "return", "Some", "Ok", "Err", "None", "Box", "new"}
UNSAFE = re.compile(r"\bunsafe\s*\{")
LOOPS = re.compile(r"\b(?:for\s+[\w(),\s]+\s+in\b|while\b|loop\s*\{)")
CLOSURE_BOUND = re.compile(r"\b(?:FnOnce|FnMut|Fn)\s*\(")


def sysroot_library(rustc):
    sysroot = subprocess.run([rustc, "--print", "sysroot"], capture_output=True, text=True, check=True).stdout.strip()
    library = Path(sysroot) / "lib/rustlib/src/rust/library"
    if not library.is_dir():
        raise ValueError(f"{library} is missing; install it with: rustup component add rust-src")
    return library


def strip_line(line):
    """A source line without its comment and the contents of its string and char literals."""
    line = re.sub(r'"(?:[^"\\]|\\.)*"', '""', line)
    line = re.sub(r"'(?:[^'\\]|\\.)'", "' '", line)
    return line.split("//", 1)[0]


def body(lines, start, keyword=r"\bfn\b"):
    """(first line, last line, text lines) of the function body declared at or after a 1-based line.

    None when the declaration has no body (a required trait method) or is not found nearby.
    """
    index = start - 1
    while index < len(lines) and index < start + 40 and not re.search(keyword, strip_line(lines[index])):
        index += 1
    if index >= len(lines) or index >= start + 40:
        return None
    depth, opened, first, nested = 0, False, None, 0
    for position in range(index, min(len(lines), index + 4000)):
        text = strip_line(lines[position])
        for column, char in enumerate(text):
            if not opened:
                # A signature ends at `;` (no body) or at its `{`; an array type [u8; 4] has a `;` too.
                nested += (char in "([") - (char in ")]")
                if char == ";" and nested == 0:
                    return None
                if char == "{" and nested == 0:
                    # The body's first line starts at its brace: the signature is no part of it.
                    opened, first, depth, start_column = True, position + 1, 1, column
                continue
            depth += char == "{"
            depth -= char == "}"
            if depth == 0:
                text = lines[first - 1:position + 1]
                return first, position + 1, [strip_line(text[0])[start_column:]] + text[1:]
    return None


def leads(lines, first):
    """Source leads of a body: {label: [line numbers]} and a delegate when the body is one call."""
    found = defaultdict(list)
    code = [strip_line(line) for line in lines]
    for offset, text in enumerate(code):
        number = first + offset
        if ALLOCATES.search(text):
            found["allocates"].append(number)
        if PANICS.search(text):
            found["panics"].append(number)
        if UNSAFE.search(text):
            found["unsafe"].append(number)
        if LOOPS.search(text):
            found["loops"].append(number)
    statements = " ".join(" ".join(code).split())
    inner = statements[1:-1].strip() if statements.startswith("{") and statements.endswith("}") else statements
    delegate = ""
    match = re.fullmatch(r"(?:#\[[^\]]*\]\s*)*([\w:<>.&*]+?)\s*\((.*)\)\s*;?", inner)
    if match and inner.count(";") <= 1 and "{" not in inner:
        delegate = match.group(1)
    calls = []
    for match in CALL.finditer(statements):
        call = (match.group(1) or "", match.group(2))
        if call[1] not in NOT_CALLS and call not in calls:
            calls.append(call)
    return found, delegate, calls


MACRO_CALL = re.compile(r"^\s*(?:\w+::)*(\w+)!\s*[{(\[]")
MACRO_DEFINITION = re.compile(r"^\s*(?:#\[[^\]]*\]\s*)*(?:pub(?:\([^)]*\))?\s+)?macro_rules!\s+(\w+)")


class Sources:
    """The pinned rust-src files, read once, with their macro_rules! definitions indexed.

    The snapshot gives the line where an item is defined; for a function a macro generates
    (int_impl!, atomic_int!) that is the macro's call. Its body is then inside a macro
    definition: the called macro's, another macro of the same file, or one of the same folder.
    """

    def __init__(self, library):
        self.library, self.files, self.macros = library, {}, None

    def lines(self, path):
        if path not in self.files:
            source = self.library / path
            self.files[path] = source.read_text(encoding="utf-8").splitlines() if source.is_file() else None
        return self.files[path]

    def definitions(self):
        """macro name -> [(path, first line, last line)] over every .rs file of the library."""
        if self.macros is None:
            self.macros = defaultdict(list)
            for source in sorted(self.library.rglob("*.rs")):
                path = source.relative_to(self.library).as_posix()
                if "/tests/" in path or "/benches/" in path or path.split("/")[0] not in ("core", "alloc", "std"):
                    continue
                text = source.read_text(encoding="utf-8", errors="replace")
                if "macro_rules!" not in text:
                    continue
                lines = self.files.setdefault(path, text.splitlines())
                for index, line in enumerate(lines):
                    match = MACRO_DEFINITION.match(line)
                    if match:
                        found = body(lines, index + 1, keyword=r"macro_rules!")
                        if found:
                            self.macros[match.group(1)].append((path, found[0], found[1]))
        return self.macros

    def locate(self, path, line, name):
        """(path, first line, last line, text) of the function's body, or None."""
        lines = self.lines(path)
        if not lines or line > len(lines):
            return None
        call = MACRO_CALL.match(strip_line(lines[line - 1]))
        if not call:
            found = body(lines, line)
            return (path,) + found if found else None
        folder = path.rsplit("/", 1)[0]
        candidates = sorted(((at, first, last) for macro, places in self.definitions().items() for at, first, last in places),
                            key=lambda place: (0 if any(place == entry for entry in self.definitions().get(call.group(1), ())) else
                                               1 if place[0] == path else 2 if place[0].startswith(folder + "/") else 3))
        pattern = re.compile(r"\bfn\s+" + re.escape(name) + r"\b")
        for at, first, last in candidates[:400]:
            source = self.lines(at)
            for index in range(first - 1, last):
                if pattern.search(strip_line(source[index])):
                    found = body(source, index + 1)
                    return (at,) + found if found else None
        return None

    def intrinsic(self, path, line):
        lines = self.lines(path)
        return bool(lines) and any("rustc_intrinsic" in lines[index] for index in range(max(0, line - 4), min(len(lines), line)))


class Callees:
    """Leads of the functions a body calls, followed two calls deep.

    A call resolves when the snapshot has a function of that name in the caller's own type
    (self.name(, Self::name() or in the type the path names (Vec::name(, ptr::name(, by its
    last segment when only one type has it). Other calls stay listed in the calls column, unresolved.
    """

    def __init__(self, items, sources, provided):
        self.items, self.sources, self.cache = items, sources, {}
        self.by_short = defaultdict(set)
        for identifier, item in items.items():
            if item["kind"] in FUNCTION_KINDS and "::" in identifier and not identifier.startswith("impl "):
                owner = owner_of(identifier)
                self.by_short[owner.rsplit("::", 1)[-1]].add(owner)

    def resolve(self, owner, path, name):
        if path in ("", "self", "Self"):
            candidates = [owner]
        else:
            candidates = sorted(self.by_short.get(path, ()))
            if len(candidates) != 1:
                return None
        identifier = f"{candidates[0]}::{name}"
        return identifier if identifier in self.items else None

    def direct(self, identifier):
        """(labels with hits, calls) of a function's own body, cached."""
        if identifier not in self.cache:
            self.cache[identifier] = (set(), [])
            path, _, line = self.items[identifier]["source"].rpartition(":")
            found = self.sources.locate(path, int(line), identifier.rsplit("::", 1)[-1]) if line.isdigit() else None
            if found:
                hits, _, calls = leads(found[3], found[1])
                self.cache[identifier] = (set(hits), calls)
        return self.cache[identifier]

    def effects(self, identifier, calls, depth=2):
        """label -> names of the resolved callees (to `depth` calls) whose own body has that lead."""
        found, seen = defaultdict(list), {identifier}
        frontier = [(owner_of(identifier), call) for call in calls]
        for _ in range(depth):
            following = []
            for owner, (path, name) in frontier:
                callee = self.resolve(owner, path, name)
                if callee is None or callee in seen:
                    continue
                seen.add(callee)
                labels, more = self.direct(callee)
                for label in ("allocates", "panics"):
                    if label in labels:
                        found[label].append(callee.rsplit("::", 2)[-2] + "::" + name if "::" in callee else name)
                following.extend((owner_of(callee), call) for call in more)
            frontier = following
        return found


def owner_of(identifier):
    return identifier.rsplit("::", 1)[0] if "::" in identifier else ""


def owner_traits(items):
    """Rust type id -> the derivable traits its impl rows show (Default, Copy, Clone, ...)."""
    wanted = {"core::default::Default": "Default", "core::marker::Copy": "Copy", "core::clone::Clone": "Clone",
              "core::cmp::PartialEq": "PartialEq", "core::cmp::Ord": "Ord", "core::hash::Hash": "Hash",
              "core::fmt::Debug": "Debug", "core::iter::Iterator": "Iterator"}
    traits = defaultdict(set)
    for identifier, item in items.items():
        if item["kind"] != "impl" or not identifier.startswith("impl "):
            continue
        match = re.match(r"impl ([\w:]+)(?:<.*?>)? for ([\w:]+)", identifier)
        if match and match.group(1) in wanted:
            traits[match.group(2)].add(wanted[match.group(1)])
    return traits


def native_key(java):
    """(Java class, table name) of a ported member; a constructor (Class.Class) is the table's <init>."""
    owner, member = java.rsplit(".", 1)
    return (owner, "<init>") if owner.rsplit(".", 1)[-1] == member else (owner, member)


def native_methods():
    """(Java class, Java method) pairs the native table has a row for."""
    if not NATIVE_TABLE.is_file():
        return set()
    pairs = set()
    for line in NATIVE_TABLE.read_text(encoding="utf-8").splitlines():
        fields = line.split("\t")
        if len(fields) > 2:
            pairs.add((fields[0], fields[1]))
    return pairs


def native_exclusions():
    """(Rust id -> reasons, [(id prefix, reason)]) from the generators' table (generate_families.py)."""
    reasons, prefixes = defaultdict(set), []
    if EXCLUSIONS.is_file():
        for line in EXCLUSIONS.read_text(encoding="utf-8").splitlines():
            if line.startswith("#") or not line.strip():
                continue
            identifier, java_class, _, reason = line.split("\t", 3)
            if java_class == "*":
                prefixes.append((identifier, reason))
            else:
                reasons[identifier].add(reason)
    return reasons, prefixes


def bound_names(signature):
    """The traits named by the function's own generic bounds and where clauses."""
    names = set()
    for bounds in list(signature.generics.values()) + [entry.partition(":")[2].split(" + ") for entry in signature.where]:
        for bound in bounds:
            bound = bound.strip()
            if CLOSURE_BOUND.match(bound):
                names.add("closure")
            elif bound and not bound.startswith("'") and bound != "?Sized":
                names.add(re.split(r"[<(]", bound)[0].rsplit("::", 1)[-1])
    return names


def plan_family(row):
    """The group a function is planned in: the one rule or step it waits for."""
    if row["status"] == "provided":
        if row["native_row"] == "yes":
            return "done: native"
        if row["native_reason"]:
            # The generator's own reason, its type names cut so that one reason is one group.
            reason = re.sub(r"(of type) .*", r"\1 ...", row["native_reason"].split(" | ")[0])
            return "done: Java; JVM-only: " + reason[:90]
        return ("done: Java; native needs " + row["native_missing"] if row["native_missing"]
                else "done: Java; native row not generated, no reason recorded")
    if row["status"] != "open":
        return "out of scope: " + row["status"]
    if row["java"] == "none":
        missing = re.match(r"([^;]+?): no Java class is tagged for this Rust type", row["java_reason"])
        return ("java class: " + missing.group(1)) if missing else "java rule: " + row["java_rule"]
    if row["bounds"]:
        return "port, generic bound: " + row["bounds"]
    if row["native_missing"]:
        return "port Java; native needs " + row["native_missing"]
    return f"port: {row['owner_short'] or '(free function)'}"


def inventory(rustc, scan_source=True):
    header, items, aliases = rust_snapshot.load()
    ports = rust_ports.analyse(rust_ports.collect(), items, aliases)
    provided = defaultdict(list)
    for port in ports:
        if port.item:
            provided[port.item].append(port)
    rules = rust_ports.translator(ports, items)
    natives = native_methods()
    excluded, excluded_prefixes = native_exclusions()
    traits = owner_traits(items)
    family_sizes = Counter()
    for identifier, item in items.items():
        if item["kind"] in FUNCTION_KINDS and "::" in identifier:
            family_sizes[(identifier.rsplit("::", 1)[1].split("#")[0], rust_ports.shape(item["signature"]))] += 1
    library = sysroot_library(rustc) if scan_source else None
    sources = Sources(library) if library is not None else None
    callees = Callees(items, sources, provided) if sources is not None else None
    rows = []
    for identifier, item in items.items():
        if item["kind"] not in FUNCTION_KINDS or not rust_signature.function(item):
            continue
        status = rust_ports.bucket(identifier, item, provided)
        try:
            signature = rust_signature.parse(item["signature"])
        except ValueError:
            signature = None
        translation = rules.translate(identifier, item)
        java_text = translation.java("Owner") if not translation.reasons else ""
        missing = sorted({name for pattern, name in rust_ports.NOT_NATIVE if re.search(pattern, java_text)})
        owner = owner_of(identifier)
        name = identifier.rsplit("::", 1)[-1]
        row = {
            "id": identifier, "status": status, "kind": item["kind"], "crate": item.get("crate", ""),
            "owner": owner, "owner_short": owner.rsplit("::", 1)[-1], "name": name,
            "stability": item["stability"], "source": item["source"],
            "receiver": signature.receiver if signature else "?",
            "parameters": "; ".join(f"{p}: {kind.text}" for p, kind in signature.parameters) if signature else "?",
            "result": (signature.result.text if signature and signature.result else "()") if signature else "?",
            "bounds": ", ".join(sorted(bound_names(signature))) if signature else "",
            "family_size": str(family_sizes[(name.split("#")[0], rust_ports.shape(item["signature"]))]),
            "java": translation.status,
            "java_rule": rust_ports.reach_rule(translation.reasons[0]) if translation.reasons else "",
            "java_reason": "; ".join(translation.reasons)[:200],
            "java_signature": java_text,
            "native_missing": ", ".join(missing),
            "native_row": "yes" if any(native_key(port.java) in natives for port in provided.get(identifier, ())) else "no",
            "java_counterpart": ", ".join(port.java for port in provided.get(identifier, ())),
            "owner_traits": ", ".join(sorted(traits.get(owner, ()))),
            "native_reason": " | ".join(sorted(excluded.get(identifier, ()))
                                        or [reason for prefix, reason in excluded_prefixes
                                            if identifier == prefix or prefix.endswith("::") and identifier.startswith(prefix)]),
            "allocates": "", "panics": "", "unsafe": "", "loops": "", "delegates_to": "", "body_lines": "",
            "body_at": "", "calls": "", "callee_allocates": "", "callee_panics": "",
        }
        if library is not None and status in ("open", "provided"):
            path, _, line = item["source"].rpartition(":")
            found = sources.locate(path, int(line), name.split("#")[0]) if path and line.isdigit() else None
            if found:
                at, first, last, text = found
                hits, delegate, calls = leads(text, first)
                row["calls"] = ", ".join((f"{path}::" if path else "") + called for path, called in calls[:20])
                for label, names in callees.effects(identifier, calls).items():
                    row["callee_" + label] = ", ".join(names[:10])
                for label in ("allocates", "panics", "unsafe", "loops"):
                    row[label] = " ".join(str(number) for number in hits.get(label, ())[:12])
                row["delegates_to"] = delegate
                row["body_lines"] = str(last - first + 1)
                row["body_at"] = f"{at}:{first}"
            elif sources.intrinsic(path, int(line)) if path and line.isdigit() else False:
                row["body_at"] = "compiler intrinsic (no body)"
        row["plan"] = plan_family(row)
        row["patterns"] = " ".join(port_patterns.tag(row))
        rows.append(row)
    return header, rows


COLUMNS = ("id", "status", "plan", "patterns", "kind", "crate", "owner", "name", "receiver", "parameters", "result", "bounds",
           "family_size", "java", "java_rule", "java_signature", "native_missing", "native_row", "native_reason", "java_counterpart",
           "owner_traits", "allocates", "panics", "unsafe", "loops", "callee_allocates", "callee_panics", "calls", "delegates_to", "body_lines", "body_at", "source",
           "stability", "java_reason")


def write(rows, path=OUTPUT):
    path.parent.mkdir(parents=True, exist_ok=True)
    with path.open("w", encoding="utf-8", newline="") as stream:
        out = csv.writer(stream, delimiter="\t", lineterminator="\n")
        out.writerow(COLUMNS)
        for row in sorted(rows, key=lambda row: (row["plan"], row["owner"], row["name"])):
            out.writerow([row[column].replace("\t", " ").replace("\n", " ") for column in COLUMNS])


def summary(header, rows, limit, prefix=""):
    rows = [row for row in rows if row["id"].startswith(prefix)]
    print(f"Rust {header['release']} snapshot: {len(rows)} functions" + (f" under {prefix}" if prefix else "") + ".")
    statuses = Counter(row["status"] for row in rows)
    print("  " + ", ".join(f"{status} {count}" for status, count in statuses.most_common()))
    plans = defaultdict(list)
    for row in rows:
        if row["status"] in ("open", "provided"):
            plans[row["plan"]].append(row)
    print("Port plan, groups by the rule or step they wait for (open functions; leads from the source scan):")
    ordered = sorted(((plan, members) for plan, members in plans.items() if not plan.startswith("done")),
                     key=lambda entry: -len(entry[1]))
    for plan, members in ordered[:limit]:
        scanned = [row for row in members if row["body_lines"]]
        plain = sum(1 for row in scanned if not any(row[label] for label in
                                                    ("allocates", "panics", "unsafe", "callee_allocates", "callee_panics")))
        delegating = sum(1 for row in members if row["delegates_to"])
        print(f"  {len(members):5}  {plan}   [{len(scanned)} bodies scanned: {plain} with no alloc/panic/unsafe lead "
              f"in them or their callees; {delegating} one-call delegates]")
    pending = [row for row in rows if row["status"] == "open" or row["plan"].startswith("done: Java")]
    counts = Counter(identifier for row in pending for identifier in row["patterns"].split())
    print("Patterns of the open functions and of those still without a native row (docs/PORT-PATTERNS.md):")
    print("  " + ", ".join(f"{pattern.id} {pattern.name} {counts[pattern.id]}" for pattern in port_patterns.PATTERNS))
    done = Counter(plan for plan in plans if plan.startswith("done"))
    print("Provided:")
    for plan in sorted(done, key=lambda plan: -len(plans[plan])):
        print(f"  {len(plans[plan]):5}  {plan[6:]}")


def run(arguments):
    header, rows = inventory(arguments.rustc, not arguments.no_source)
    write(rows, Path(arguments.output))
    summary(header, rows, arguments.limit, arguments.prefix or "")
    print(f"Wrote {len(rows)} rows to {Path(arguments.output).as_posix()}")
    return 0


def add_arguments(parser):
    parser.add_argument("--rustc", default="rustc", help="the rustc whose rust-src the source leads come from")
    parser.add_argument("--output", default=str(OUTPUT), help="the TSV to write")
    parser.add_argument("--prefix", help="summarize only ids under this prefix (the TSV keeps every row)")
    parser.add_argument("--limit", type=int, default=30, help="plan groups to show")
    parser.add_argument("--no-source", action="store_true", help="skip the rust-src scan")


def main():
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    add_arguments(parser)
    return run(parser.parse_args())


if __name__ == "__main__":
    raise SystemExit(main())
