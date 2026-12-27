"""Prints the test counts and failures of a gate run as annotations of a GitHub workflow, which can be read without its log.

GitHub keeps 10 annotations of a kind for each step, so several failures share one.
"""
import glob
import re
import sys
import xml.etree.ElementTree as ElementTree
from pathlib import Path

LINES, CHARACTERS, ANNOTATIONS = 200, 18000, 9


def escaped(text):
    return text.replace("%", "%25").replace("\r", "").replace("\n", "%0A")


def collect(root):
    """The totals (tests, failed, names of the skipped), and a text for each failure."""
    totals, failures = [0, 0, []], []
    for path in sorted(glob.glob(str(Path(root) / "*/build/test-results/test/*.xml"))):
        for case in ElementTree.parse(path).getroot().iter("testcase"):
            totals[0] += 1
            if case.find("skipped") is not None:
                totals[2].append(f"{case.get('classname').split('.')[-1]} {case.get('name')}")
            for problem in case.findall("failure") + case.findall("error"):
                totals[1] += 1
                text = problem.text or problem.get("message") or ""
                kept = [line for line in text.splitlines() if not re.match(r"\s+at (org\.junit|java\.base|jdk\.)", line)]
                failures.append(f"{case.get('classname').split('.')[-1]} {case.get('name')}\n" + "\n".join(kept[:LINES])[:CHARACTERS])
    return totals, failures


def annotations(totals, failures, log):
    lines = [f"::notice title=Tests::{totals[0]} tests, {totals[1]} failed, {len(totals[2])} skipped" + "".join("%0Askipped: " + escaped(name) for name in totals[2])]
    # A build that fails before or beside the tests says so only in its log.
    wrong = [index for index, line in enumerate(log) if line.startswith("* What went wrong:")]
    if wrong:
        lines.append("::error title=Build::" + escaped("\n".join(log[wrong[0]:wrong[0] + 60])[:6000]))
    # Tests outside JUnit, and scripts.
    other = [line for line in log if re.search(r"AssertionFailedError|Traceback|^\w*Error|^error|: Rust .*, Java |program (failed|waits)|no expected values|panicked", line)]
    if other:
        lines.append("::error title=Log::" + escaped("\n".join(line[:300] for line in other[:60])))
    room = ANNOTATIONS - 2
    size = -(-len(failures) // room) if failures else 1
    for start in range(0, len(failures), size):
        lines.append(f"::error title=Failures {start + 1} to {min(start + size, len(failures))} of {len(failures)}::"
                     + escaped("\n\n".join(failures[start:start + size])[:20000]))
    return lines


if __name__ == "__main__":
    lines = [line for name in sys.argv[1:] if Path(name).exists() for line in Path(name).read_text(encoding="utf-8", errors="replace").splitlines()]
    print("\n".join(annotations(*collect("."), lines)))
