"""Read the RJC native IR registry and synchronize its generated safety table."""

import argparse
from collections import Counter
import json
from pathlib import Path
import re


ROOT = Path(__file__).resolve().parents[1]
REGISTRY = Path("tools/native-ir.json")
DOCUMENT = Path("docs/NATIVE-SAFETY.md")
BEGIN = "<!-- rjc-dev: native-ir begin -->"
END = "<!-- rjc-dev: native-ir end -->"
KINDS = {"expression", "initialization"}
STATUSES = {"verified", "implemented-unverified", "planned", "blocked", "unsupported", "reused", "not-applicable"}


def source(root, relative):
    path = (root / relative).resolve()
    if root not in path.parents or not path.is_file():
        raise ValueError(f"missing or out-of-tree file: {relative}")
    return path


def operation_id(row):
    return f"ir.{row['kind']}.{row['symbol']}"


def load_registry(root):
    data = json.loads(source(root, REGISTRY).read_text(encoding="utf-8"))
    source(root, data["implementation"])
    evidence = data["evidence"]
    for name, check in evidence.items():
        path = source(root, check["file"])
        test = re.escape(check["test"])
        text = path.read_text(encoding="utf-8")
        if not re.search(rf"\b(?:void|fn)\s+{test}\s*\(", text):
            raise ValueError(f"stale evidence {name}: {check['file']}::{check['test']}")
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
    if not identifiers:
        raise ValueError("empty native IR scope")
    return data


def generated_document(document, operations):
    if document.count(BEGIN) != 1 or document.count(END) != 1 or document.index(BEGIN) >= document.index(END):
        raise ValueError(f"expected one ordered native IR marker pair in {DOCUMENT}")
    rows = ["| Category | Operation | Checked invariant |", "|---|---|---|"]
    rows.extend(f"| IR {row['kind']} | {row['symbol']} | {row['invariant']} |" for row in operations)
    header = document[:document.index(BEGIN) + len(BEGIN)]
    tail = document[document.index(END):]
    return header + "\n\n" + "\n".join(rows) + "\n\n" + tail


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--json", action="store_true", help="emit structured results")
    commands = parser.add_subparsers(dest="command", required=True)
    commands.add_parser("status")
    commands.add_parser("coverage")
    inspect = commands.add_parser("inspect")
    inspect.add_argument("id", help="stable operation ID, for example ir.expression.IntBinary")
    generate = commands.add_parser("generate")
    generate.add_argument("--check", action="store_true", help="check the output without writing")
    args = parser.parse_args()

    try:
        data = load_registry(ROOT)
        operations = data["operations"]
        counts = Counter(row["status"] for row in operations)
        if args.command == "inspect":
            row = next((item for item in operations if operation_id(item) == args.id), None)
            if row is None:
                raise ValueError(f"unknown operation: {args.id}")
            result = dict(row, id=args.id, implementation=data["implementation"],
                          evidence=[data["evidence"][key] for key in row["checks"]])
            lines = [f"{args.id} ({row['status']})", row["invariant"], data["implementation"]]
            lines.extend(f"{check['file']}::{check['test']}" for check in result["evidence"])
        else:
            path = source(ROOT, DOCUMENT)
            original = path.read_text(encoding="utf-8")
            expected = generated_document(original, operations)
            if args.command == "generate" and not args.check and original != expected:
                with path.open("w", encoding="utf-8", newline="\n") as output:
                    output.write(expected)
                original = expected
            if (args.command == "coverage" or args.command == "generate") and original != expected:
                raise ValueError(f"stale generated table in {DOCUMENT}; run python tools/rjc_dev.py generate")
            result = {"scope": data["scope"], "classified": len(operations), "statuses": dict(counts),
                      "generated_current": original == expected}
            lines = [f"{data['scope']}: {len(operations)} classified, {counts['verified']} tagged verified",
                     f"Generated table: {'current' if result['generated_current'] else 'stale'}",
                     "Run the Gradle checks for sealed-type coverage and test results."]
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
