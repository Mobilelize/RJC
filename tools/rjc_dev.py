"""Inspect RJC compiler evidence and synchronize the generated safety tables."""

import argparse
from collections import Counter
from hashlib import sha256
import json
from pathlib import Path
import re

import map as work_map
import rust_inventory
import rust_ports


ROOT = Path(__file__).resolve().parents[1]
IR_SOURCES = Path("compiler/src/main/java/dev/rjc/compiler/nativebridge")
IR_SCOPE = "Native IR expressions, places, initialization and scalar control flow"
TEST_ROOTS = ("compiler/src/test/java", "runtime/src/test/java")
INTEROP = Path("tools/interop-contracts.json")
RESEARCH = Path("tools/research-topics.json")
ROADMAP = Path("definitions/roadmap.json")
DOCUMENT = Path("docs/NATIVE-SAFETY.md")
BEGIN = "<!-- rjc-dev: native-ir begin -->"
END = "<!-- rjc-dev: native-ir end -->"
INTEROP_BEGIN = "<!-- rjc-dev: interop begin -->"
INTEROP_END = "<!-- rjc-dev: interop end -->"
EFFECTS = ("mutation", "retention", "allocation", "exceptions", "ownership", "aliasing", "thread")
KINDS = {"expression", "initialization", "projection", "statement"}
STATUSES = {"verified", "implemented-unverified", "planned", "blocked", "unsupported", "reused", "not-applicable"}


def load_phases(root):
    phases = {}
    for row in json.loads(source(root, ROADMAP).read_text(encoding="utf-8"))["phases"]:
        identifier = row["id"]
        if identifier in phases or not re.fullmatch(r"[a-z]+", identifier):
            raise ValueError(f"invalid or duplicate roadmap phase: {identifier}")
        if row["status"] not in {"pending", "partial", "in-progress", "complete", "blocked"}:
            raise ValueError(f"unclassified roadmap phase: {identifier}")
        if not all(row[field].strip() for field in ("name", "scope", "checkpoint")):
            raise ValueError(f"incomplete roadmap phase: {identifier}")
        source(root, row["evidence"])
        phases[identifier] = row
    if not phases:
        raise ValueError("empty implementation roadmap")
    return phases


def source(root, relative):
    path = (root / relative).resolve()
    if root not in path.parents or not path.is_file():
        raise ValueError(f"missing or out-of-tree file: {relative}")
    return path


def research_topic(root, cache, inventory, topic, include_source):
    data = inventory["topics"][topic]
    excerpts = []
    for reference in data["upstream"]:
        repository = inventory["repositories"][reference["repository"]]
        start, end = reference["lines"]
        if start < 1 or end < start or end - start >= 60:
            raise ValueError(f"invalid or too wide source span: {reference['symbol']}")
        if not re.fullmatch(r"[0-9a-f]{40}", repository["revision"]) or not re.fullmatch(r"[0-9a-f]{64}", reference["sha256"]):
            raise ValueError(f"invalid source fingerprint: {reference['symbol']}")
        excerpt = dict(reference, revision=repository["revision"])
        if include_source:
            relative = Path(repository["directory"]) / reference["file"]
            try:
                text = source(cache, relative).read_text(encoding="utf-8")
            except ValueError as failure:
                raise ValueError(f"missing pinned source {relative}; see docs/UPSTREAM-SOURCES.md") from failure
            if sha256(text.encode("utf-8")).hexdigest() != reference["sha256"]:
                raise ValueError(f"stale pinned source {relative}; expected file from {repository['revision']}")
            lines = text.split("\n")
            if end > len(lines):
                raise ValueError(f"source span past end of file: {relative}")
            excerpt["source"] = "\n".join(lines[start - 1:end])
        excerpts.append(excerpt)
    for reference in data["implementation"] + data["tests"]:
        source(root, reference["file"])
    return dict(data, id=topic, upstream=excerpts)


def print_research(result, structured):
    if structured:
        print(json.dumps(result, sort_keys=True, indent=2))
        return
    print(result["summary"])
    for reference in result["upstream"]:
        start, end = reference["lines"]
        print(f"\n{reference['repository']} {reference['revision']} "
              f"{reference['file']}:{start}-{end} ({reference['symbol']})")
        if "source" in reference:
            for number, line in enumerate(reference["source"].split("\n"), start):
                print(f"{number:5} {line}")
    for group in ("implementation", "tests"):
        print(f"\n{group.capitalize()}")
        for reference in result[group]:
            print(f"  {reference['file']}::{reference['symbol']}")


def operation_id(row):
    return f"ir.{row['kind']}.{row['symbol']}"


def verify_evidence(root, evidence):
    for name, check in evidence.items():
        path = source(root, check["file"])
        test = re.escape(check["test"])
        text = path.read_text(encoding="utf-8")
        if not re.search(rf"\b(?:void|fn)\s+{test}\s*\(", text):
            raise ValueError(f"stale evidence {name}: {check['file']}::{check['test']}")


def evidence_reference(root, check):
    """Resolves "TestClass#method" or "path/to/file#function" to a file and a test name."""
    if check.count("#") != 1:
        raise ValueError(f"evidence must be Class#method or path#function: {check}")
    owner, test = check.split("#")
    if "/" in owner or "." in owner:
        return {"file": owner, "test": test}
    found = sorted(path.relative_to(root).as_posix() for tests in TEST_ROOTS if (root / tests).is_dir()
                   for path in (root / tests).rglob(owner + ".java"))
    if len(found) != 1:
        raise ValueError(f"stale evidence {check}: {len(found)} test classes named {owner}")
    return {"file": found[0], "test": test}


def registry_from_annotations(root):
    """Reads the @IrOperation annotations on the IR declarations. They are the registry."""
    operations, evidence, implementation = [], {}, None
    directory = root / IR_SOURCES
    for path in sorted(directory.rglob("*.java")) if directory.is_dir() else []:
        found = {"IrOperation": []}
        rust_ports.scan(path, path.relative_to(root).as_posix(), found)
        for values, symbol, _ in found["IrOperation"]:
            implementation = implementation or path.relative_to(root).as_posix()
            checks = values.get("checks", [])
            for check in checks:
                evidence.setdefault(check, evidence_reference(root, check))
            operations.append({"kind": "".join(values.get("kind", [])), "symbol": symbol,
                               "file": path.relative_to(root).as_posix(),
                               "status": "".join(values.get("status", ["verified"])),
                               "invariant": "".join(values.get("invariant", [])), "checks": checks})
    if implementation is None:
        raise ValueError("empty native IR scope")
    order = {kind: position for position, kind in enumerate(("expression", "projection", "statement", "initialization"))}
    operations.sort(key=lambda row: order.get(row["kind"], len(order)))
    return {"scope": IR_SCOPE, "implementation": implementation, "evidence": evidence, "operations": operations}


def load_registry(root):
    data = registry_from_annotations(root)
    source(root, data["implementation"])
    evidence = data["evidence"]
    verify_evidence(root, evidence)
    identifiers = set()
    for row in data["operations"]:
        identifier = operation_id(row)
        if identifier in identifiers:
            raise ValueError(f"duplicate operation: {identifier}")
        identifiers.add(identifier)
        if row["kind"] not in KINDS or not re.fullmatch(r"[A-Za-z][A-Za-z0-9]*", row["symbol"]):
            raise ValueError(f"invalid operation: {identifier}")
        if row["status"] not in STATUSES:
            raise ValueError(f"unclassified operation: {identifier}")
        if not row["invariant"].strip() or any(char in row["invariant"] for char in "|\r\n"):
            raise ValueError(f"missing or invalid invariant: {identifier}")
        checks = row["checks"]
        if (row["status"] == "verified" and not checks) or any(check not in evidence for check in checks):
            raise ValueError(f"missing or unknown evidence: {identifier}")
    return data


def load_contracts(root):
    data = json.loads(source(root, INTEROP).read_text(encoding="utf-8"))
    implementation = source(root, data["implementation"]).read_text(encoding="utf-8")
    verify_evidence(root, data["evidence"])
    contracts = {}
    for row in data["contracts"]:
        identifier = row["id"]
        if identifier in contracts:
            raise ValueError(f"duplicate contract: {identifier}")
        for field in EFFECTS:
            value = row[field]
            if not value.strip() or any(char in value for char in "|\r\n"):
                raise ValueError(f"invalid {field} effect: {identifier}")
        if not row["checks"] or any(check not in data["evidence"] for check in row["checks"]):
            raise ValueError(f"missing or unknown evidence: {identifier}")
        contracts[identifier] = dict(row, implementation=data["implementation"],
                                     evidence=[data["evidence"][key] for key in row["checks"]])
    implemented = re.findall(r'"(rjc\.[a-z0-9.-]+\.v[0-9]+)"', implementation)
    if not implemented or len(implemented) != len(contracts) or set(implemented) != contracts.keys():
        raise ValueError("interop contract IDs differ from the compiler's contract catalog")
    return contracts


def replace_generated_section(document, begin, end, rows):
    if document.count(begin) != 1 or document.count(end) != 1 or document.index(begin) >= document.index(end):
        raise ValueError(f"expected one ordered marker pair {begin} in {DOCUMENT}")
    header = document[:document.index(begin) + len(begin)]
    tail = document[document.index(end):]
    return header + "\n\n" + "\n".join(rows) + "\n\n" + tail


def generated_document(document, operations):
    rows = ["| Category | Operation | Checked invariant |", "|---|---|---|"]
    rows.extend(f"| IR {row['kind']} | {row['symbol']} | {row['invariant']} |" for row in operations)
    return replace_generated_section(document, BEGIN, END, rows)


def generated_contracts(document, contracts):
    rows = ["| Runtime contract | " + " | ".join(field.capitalize() for field in EFFECTS) + " |",
            "|---|" + "---|" * len(EFFECTS)]
    for identifier, contract in contracts.items():
        rows.append(f"| `{identifier}` | " + " | ".join(contract[field] for field in EFFECTS) + " |")
    return replace_generated_section(document, INTEROP_BEGIN, INTEROP_END, rows)


def run_quick(args):
    """Regenerates (unchanged Rust programs come from build/rjc-rustc-cache) and runs the given
    runtime test classes. The full check is still ./gradlew rjcVerifyLocal, once per batch."""
    import subprocess
    import sys
    generated = subprocess.run([sys.executable, str(ROOT / "tools/generate_families.py"), "--rustc", args.rustc], cwd=ROOT)
    if generated.returncode or not args.tests:
        return generated.returncode
    gradle = str(ROOT / ("gradlew.bat" if sys.platform == "win32" else "gradlew"))
    selected = [part for test in args.tests for part in ("--tests", test if "." in test else f"dev.rjc.rust.{test}")]
    return subprocess.run([gradle, ":runtime:test", "-q", *selected], cwd=ROOT).returncode


def run_remarks(args):
    """The optimization report of native examples: Gradle's rjcRemarks packages each for the host and prints what LLVM's
    loop vectorizer did with each Java loop (OptimizationRemarks). The reports stay in compiler/build/rjc-remarks."""
    import subprocess
    import sys
    gradle = str(ROOT / ("gradlew.bat" if sys.platform == "win32" else "gradlew"))
    command = [gradle, ":compiler:rjcRemarks", "-q", "--console=plain", "-PrjcExamples=" + ",".join(args.examples)]
    if args.rustc:
        command.append("-PrjcRustc=" + args.rustc)
    return subprocess.run(command, cwd=ROOT).returncode


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--json", action="store_true", help="emit structured results")
    commands = parser.add_subparsers(dest="command", required=True)
    commands.add_parser("status")
    commands.add_parser("coverage")
    inspect = commands.add_parser("inspect")
    inspect.add_argument("id", help="operation ID or research topic, for example exception-edges")
    inspect.add_argument("--source", action="store_true", help="show fingerprint-checked upstream source for a topic")
    inspect.add_argument("--upstream-cache", type=Path, default=ROOT / "research/upstream",
                         help="directory containing the pinned source trees")
    generate = commands.add_parser("generate")
    generate.add_argument("--check", action="store_true", help="check the output without writing")
    rust_ports.add_arguments(commands.add_parser(
        "ports", help="what RJC provides of the Rust libraries, from @Rust annotations and the snapshot"))
    rust_inventory.add_arguments(commands.add_parser(
        "inventory", help="one row per Rust function (status, shape, Java and native blockers, source leads) "
                          "and the port plan grouped by the rule each group waits for"))
    work_map.add_arguments(commands.add_parser(
        "map", help="writes docs/map/: what is done, open and blocked, grouped, with hand notes from definitions/map-notes.tsv"))
    quick = commands.add_parser(
        "quick", help="the inner loop of a port: regenerate the families (cached rustc) and run only the named test classes")
    quick.add_argument("tests", nargs="*", help="runtime test classes, for example RustOptionTest; none runs only the generator")
    quick.add_argument("--rustc", default="rustc", help="the rustc that computes the expected values")
    remarks = commands.add_parser(
        "remarks", help="the optimization report of native examples: LLVM's loop vectorizer remarks mapped to Java loops")
    remarks.add_argument("examples", nargs="+", help="example names, for example Sparks Simulation")
    remarks.add_argument("--rustc", default="", help="the rustc to build with (default: the stable toolchain)")
    args = parser.parse_args()
    if args.command == "remarks":
        return run_remarks(args)
    if args.command == "ports":
        return rust_ports.run(args)
    if args.command == "inventory":
        return rust_inventory.run(args)
    if args.command == "map":
        return work_map.run(args)
    if args.command == "quick":
        return run_quick(args)

    try:
        if args.command in ("inspect", "coverage"):
            inventory = json.loads(source(ROOT, RESEARCH).read_text(encoding="utf-8"))
        phases = load_phases(ROOT)
        if args.command == "coverage":
            for topic in inventory["topics"]:
                research_topic(ROOT, ROOT / "research/upstream", inventory, topic, False)
        if args.command == "inspect":
            if args.id in inventory["topics"]:
                print_research(research_topic(ROOT, args.upstream_cache.resolve(), inventory, args.id, args.source), args.json)
                return 0
            if args.source:
                raise ValueError(f"no pinned source topic: {args.id}")
            if args.id.startswith("phase.") and args.id[6:] in phases:
                row = phases[args.id[6:]]
                print(json.dumps(row, sort_keys=True, indent=2) if args.json else "\n".join(
                    [f"{row['name']} ({row['status']})", row["scope"], row["checkpoint"], row["evidence"]]))
                return 0
        data = load_registry(ROOT)
        contracts = load_contracts(ROOT)
        operations = data["operations"]
        counts = Counter(row["status"] for row in operations)
        if args.command == "inspect":
            if args.id in contracts:
                result = contracts[args.id]
                lines = [result["id"], *(f"{field}: {result[field]}" for field in EFFECTS)]
                lines.extend(f"{check['file']}::{check['test']}" for check in result["evidence"])
                print(json.dumps(result, sort_keys=True, indent=2) if args.json else "\n".join(lines))
                return 0
            row = next((item for item in operations if operation_id(item) == args.id), None)
            if row is None:
                raise ValueError(f"unknown operation: {args.id}")
            result = dict(row, id=args.id, implementation=row["file"],
                          evidence=[data["evidence"][key] for key in row["checks"]],
                          verification={"implementation_file": "present", "test_references": "checked",
                                        "latest_test_result": "not checked", "revision_match": "not checked"})
            lines = [f"{args.id} ({row['status']})", row["invariant"], row["file"]]
            lines.extend(f"{check['file']}::{check['test']}" for check in result["evidence"])
            lines.append("Referenced tests were found in source. Execution and revision freshness are separate checks.")
        else:
            path = source(ROOT, DOCUMENT)
            original = path.read_text(encoding="utf-8")
            expected = generated_contracts(generated_document(original, operations), contracts)
            if args.command == "generate" and not args.check and original != expected:
                with path.open("w", encoding="utf-8", newline="\n") as output:
                    output.write(expected)
                original = expected
            if (args.command == "coverage" or args.command == "generate") and original != expected:
                raise ValueError(f"stale generated table in {DOCUMENT}; run python tools/rjc_dev.py generate")
            if args.command in ("coverage", "generate") and not rust_ports.generate(
                    ROOT, args.command == "coverage" or args.check):
                raise ValueError(f"stale {rust_ports.DOCUMENT.as_posix()}; run python tools/rjc_dev.py generate")
            if args.command == "generate" and not work_map.generate(args.check):
                raise ValueError("stale docs/map; run python tools/rjc_dev.py generate")
            if args.command == "coverage":
                failures = rust_ports.structure_failures(ROOT)
                if failures:
                    raise ValueError("tagged Java methods differ from their Rust items without adapted or revisit: "
                                     + "; ".join(failures))
            result = {"scope": data["scope"], "classified": len(operations), "statuses": dict(counts),
                      "interop_contracts": len(contracts),
                      "phases": list(phases.values()),
                      "generated_current": original == expected}
            lines = [f"{data['scope']}: {len(operations)} classified, {counts['verified']} tagged verified",
                     f"Runtime ownership contracts: {len(contracts)} documented",
                     f"Generated table: {'current' if result['generated_current'] else 'stale'}",
                     "Run the Gradle checks for sealed-type coverage and test results."]
            if args.command == "status":
                lines.extend(f"phase.{row['id']} ({row['status']}) — {row['checkpoint']}" for row in phases.values())
        print(json.dumps(result, sort_keys=True, indent=2) if args.json else "\n".join(lines))
        return 0
    except (OSError, KeyError, TypeError, ValueError) as failure:
        if args.json:
            print(json.dumps({"error": str(failure)}, sort_keys=True))
        else:
            parser.exit(1, f"rjc-dev: {failure}\n")
        return 1


if __name__ == "__main__":
    raise SystemExit(main())
