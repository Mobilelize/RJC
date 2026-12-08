"""Derive effect facts about Rust library functions from the pinned Rust source.

The first fact is "cannot panic", for the integer functions that `int_macros.rs` and
`uint_macros.rs` define for every integer type. Native code may only call a function with this
fact, because a panic cannot cross the C boundary.

The check is deliberately narrow and fails closed. A function is proved only when its body

  - contains no arithmetic operator that can overflow or divide, no indexing, no macro call and
    none of the panicking calls, and
  - calls only functions that are proved the same way, or intrinsics on the list below.

Anything the scan does not recognise leaves the function unproved, with the reason recorded.
The result is written to definitions/rust-effects/integers.tsv so that generators and the gate do
not need the Rust source.
"""

import argparse
from pathlib import Path
import re
import subprocess

import rust_toolchain

ROOT = Path(__file__).resolve().parents[1]
FACTS = ROOT / "definitions" / "rust-effects" / "integers.tsv"
SOURCES = {"signed": "library/core/src/num/int_macros.rs", "unsigned": "library/core/src/num/uint_macros.rs"}

# Compiler intrinsics that return a value for every input. `unchecked_*` have a precondition the
# caller must establish; the scan accepts them because the surrounding std code does so, and
# breaking the precondition is undefined behaviour in std itself, not a panic.
INTRINSICS = {
    "wrapping_add", "wrapping_sub", "wrapping_mul", "saturating_add", "saturating_sub",
    "add_with_overflow", "sub_with_overflow", "mul_with_overflow", "three_way_compare",
    "ctpop", "ctlz", "cttz", "bswap", "bitreverse", "rotate_left", "rotate_right",
    "unchecked_add", "unchecked_sub", "unchecked_mul", "unchecked_div", "unchecked_rem",
    "unchecked_shl", "unchecked_shr", "unlikely", "likely", "cold_path",
}
CONSTRUCTORS = {"Some", "Ok", "Err"}
FUNCTION = re.compile(r"\bfn\s+(\w+)\s*(?:<[^>(]*>)?\s*\(")


def functions(text):
    """name -> body text of every function in a macro source file, comments removed."""
    text = re.sub(r"//[^\n]*", "", text)
    found = {}
    for match in FUNCTION.finditer(text):
        start = text.find("{", match.end())
        semicolon = text.find(";", match.end())
        if start < 0 or 0 <= semicolon < start:
            continue
        depth, index = 0, start
        while index < len(text):
            depth += text[index] == "{"
            depth -= text[index] == "}"
            if depth == 0:
                break
            index += 1
        found.setdefault(match.group(1), " ".join(text[start:index + 1].split()))
    return found


def own_reason(body):
    """Why this body alone is not proved, or None."""
    text = re.sub(r'"[^"]*"', '""', body)
    for word in ("panic", "assert", "unreachable", "unwrap", "expect", "todo", "unimplemented"):
        if re.search(rf"\b{word}", text):
            return f"mentions {word}"
    macro = re.search(r"\b(\w+)!\s*[(\[{]", text)
    if macro:
        return f"macro {macro.group(1)}!"
    if "[" in text:
        return "indexing or array syntax"
    # `Self::BITS - 1` is a constant; `->`, `=>` and comparisons are not arithmetic.
    text = text.replace("Self::BITS - 1", "MASK")
    text = re.sub(r"->|=>|==|!=|<=|>=|&&|\|\|", " ", text)
    operator = re.search(r"<<|>>|[-+*/%]", text)
    if operator:
        return f"operator {operator.group()} may overflow, divide or shift out of range"
    if "?" in text:
        return "? operator"
    return None


def callees(body):
    """(kind, name) of every call in a body: intrinsic, method or plain."""
    calls = []
    for match in re.finditer(r"(intrinsics::|\.|::)?\b(\w+)\s*(?:::<[^>]*>)?\(", body):
        prefix, name = match.group(1), match.group(2)
        if name in ("if", "match", "while", "for", "loop", "return", "let", "as", "unsafe", "else"):
            continue
        calls.append(("intrinsic" if prefix == "intrinsics::" else "method" if prefix else "plain", name))
    return calls


class Scan:
    def __init__(self, sources):
        self.tables = {kind: functions(text) for kind, text in sources.items()}
        self.verdicts = {}

    def reason(self, kind, name, active=()):
        """None when the function is proved not to panic, else the reason."""
        key = (kind, name)
        if key in self.verdicts:
            return self.verdicts[key]
        if key in active:
            return None                     # a cycle adds no new call
        body = self.tables[kind][name]
        reason = own_reason(body)
        for call_kind, callee in ([] if reason else callees(body)):
            if call_kind == "intrinsic":
                reason = None if callee in INTRINSICS else f"intrinsic {callee} is not on the list"
            elif call_kind == "plain" and callee in CONSTRUCTORS:
                continue
            elif callee.startswith("unchecked_"):
                # An `unsafe fn unchecked_*` method: its body only asserts the precondition that the
                # calling std code has just established. Same reasoning as for the intrinsics above.
                continue
            else:
                # A method call may be on the signed or the unsigned type, so every definition must be proved.
                definitions = [other for other in self.tables if callee in self.tables[other]]
                if not definitions:
                    reason = f"calls {callee}, which is not in the scanned sources"
                for other in definitions:
                    inner = self.reason(other, callee, active + (key,))
                    if inner:
                        reason = f"calls {callee}: {inner}"
                        break
            if reason:
                break
        self.verdicts[key] = reason
        return reason

    def rows(self):
        return [(kind, name, self.reason(kind, name)) for kind in sorted(self.tables) for name in sorted(self.tables[kind])]


def render(rows, release):
    lines = [f"# Generated by tools/rust_effects.py from Rust {release}. Do not edit.",
             "# family\tfunction\tpanics\treason the scan could not prove otherwise"]
    lines += [f"{kind}\t{name}\t{'no' if reason is None else 'unproved'}\t{reason or ''}" for kind, name, reason in rows]
    return "\n".join(lines) + "\n"


def load(path=FACTS):
    """(family, function) -> True when proved not to panic."""
    facts = {}
    for line in path.read_text(encoding="utf-8").splitlines():
        if line and not line.startswith("#"):
            kind, name, verdict = line.split("\t")[:3]
            facts[(kind, name)] = verdict == "no"
    return facts


def scan(rustc):
    release, _ = rust_toolchain.check(rustc)
    sysroot = subprocess.run([rustc, "--print", "sysroot"], capture_output=True, text=True, check=True).stdout.strip()
    root = Path(sysroot) / "lib/rustlib/src/rust"
    sources = {}
    for kind, relative in SOURCES.items():
        if not (root / relative).is_file():
            raise ValueError(f"{root / relative} is missing; install it with: rustup component add rust-src")
        sources[kind] = (root / relative).read_text(encoding="utf-8")
    return render(Scan(sources).rows(), release)


def main():
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--rustc", default="rustc")
    parser.add_argument("--check", action="store_true", help="fail when the recorded facts differ from the source")
    parser.add_argument("--why", metavar="FUNCTION", help="print the recorded verdicts for one function name")
    args = parser.parse_args()
    try:
        if args.why:
            for line in FACTS.read_text(encoding="utf-8").splitlines():
                if line.split("\t")[1:2] == [args.why]:
                    print(line)
            return
        text = scan(args.rustc)
        if args.check:
            if not FACTS.is_file() or FACTS.read_text(encoding="utf-8") != text:
                raise ValueError(f"stale {FACTS.relative_to(ROOT).as_posix()}; run python tools/rust_effects.py")
        else:
            FACTS.parent.mkdir(parents=True, exist_ok=True)
            FACTS.write_text(text, encoding="utf-8", newline="\n")
        proved = text.count("\tno\t")
        print(f"Rust integer effects: {proved} functions proved not to panic, {text.count(chr(9) + 'unproved' + chr(9))} unproved")
    except (OSError, ValueError, subprocess.CalledProcessError) as failure:
        parser.exit(1, f"rust_effects: {failure}\n")


if __name__ == "__main__":
    main()
