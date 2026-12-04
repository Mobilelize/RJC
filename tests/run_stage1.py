from __future__ import annotations

import subprocess
import sys
import tempfile
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
COMPILER = ROOT / "compiler" / "rjc.py"


def run(*command: str) -> subprocess.CompletedProcess[str]:
    return subprocess.run(command, text=True, capture_output=True, check=False)


def main() -> int:
    with tempfile.TemporaryDirectory(prefix="rjc-stage1-") as temporary:
        output = Path(temporary) / "classes"
        compiled = run(sys.executable, str(COMPILER), str(ROOT / "examples" / "stage1_buffer.rjc"),
                       "--class-name", "Stage1Buffer", "-d", str(output))
        if compiled.returncode:
            print(compiled.stderr, file=sys.stderr)
            return 1
        executed = run("java", "-cp", str(output), "Stage1Buffer")
        if executed.returncode or executed.stdout != "123\n":
            print(f"unexpected execution: stdout={executed.stdout!r} stderr={executed.stderr!r}",
                  file=sys.stderr)
            return 1

        moved_output = Path(temporary) / "moved"
        moved_compile = run(sys.executable, str(COMPILER),
                            str(ROOT / "examples" / "stage1_move.rjc"),
                            "--class-name", "Stage1Move", "-d", str(moved_output))
        if moved_compile.returncode:
            print(moved_compile.stderr, file=sys.stderr)
            return 1
        moved_run = run("java", "-cp", str(moved_output), "Stage1Move")
        if moved_run.returncode or moved_run.stdout != "29\n":
            print(f"move execution failed: {moved_run.stderr}", file=sys.stderr)
            return 1

        probe = run("javac", "-cp", str(output), "-d", str(output),
                    str(ROOT / "tests" / "RuntimeBehaviorProbe.java"))
        if probe.returncode:
            print(probe.stderr, file=sys.stderr)
            return 1
        runtime = run("java", "-cp", str(output), "RuntimeBehaviorProbe", "Stage1Buffer")
        if runtime.returncode or runtime.stdout != "123\n":
            print(f"runtime probe failed: stdout={runtime.stdout!r} stderr={runtime.stderr!r}",
                  file=sys.stderr)
            return 1

        expected = {
            "use_after_release.rjc": "use of released buffer",
            "double_release.rjc": "already released",
            "use_after_move.rjc": "use of moved buffer",
            "conflicting_borrows.rjc": "mutable borrow conflicts",
            "write_through_readonly.rjc": "cannot write through immutable borrow",
            "owner_access_while_borrowed.rjc": "cannot access owner while a borrow is live",
        }
        for fixture, diagnostic in expected.items():
            result = run(sys.executable, str(COMPILER),
                         str(ROOT / "tests" / "negative" / fixture),
                         "-d", str(Path(temporary) / "negative"))
            if result.returncode == 0 or diagnostic not in result.stderr:
                print(f"negative fixture {fixture} failed: {result.stderr}", file=sys.stderr)
                return 1
    print("Stage 1 positive and negative cases passed")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
