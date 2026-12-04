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

        cleanup_source = Path(temporary) / "cleanup.rjc"
        cleanup_source.write_text("owned Buffer first = allocate(4);\nowned Buffer second = allocate(4);\n"
                                  "first.writeInt(4, 1);\nsecond.close();\nfirst.close();\n", encoding="utf-8")
        cleanup_output = Path(temporary) / "cleanup"
        cleanup_compile = run(sys.executable, str(COMPILER), str(cleanup_source),
                              "--class-name", "CleanupOrder", "-d", str(cleanup_output))
        if cleanup_compile.returncode:
            print(cleanup_compile.stderr, file=sys.stderr)
            return 1
        generated = (cleanup_output / "CleanupOrder.java").read_text(encoding="utf-8")
        if "try (RjcBuffer $rjcResource0 = first; RjcBuffer $rjcResource1 = second)" not in generated:
            print("cleanup resources are not in declaration order", file=sys.stderr)
            return 1
        cleanup_run = run("java", "-cp", str(cleanup_output), "CleanupOrder")
        if cleanup_run.returncode == 0 or "IndexOutOfBoundsException" not in cleanup_run.stderr:
            print(f"exception cleanup fixture failed: {cleanup_run.stderr}", file=sys.stderr)
            return 1

        stub = Path(temporary) / "RjcBuffer.java"
        stub.write_text('package dev.rjc.runtime; public class RjcBuffer implements AutoCloseable { '
                        'static int count; final int id = ++count; public RjcBuffer(long n) {} '
                        'public void writeInt(long offset, int value) { throw new IllegalStateException("body"); } '
                        'public void close() { System.out.println("close " + id); throw new IllegalStateException("close " + id); } '
                        'public void closeIfOpen() { close(); } }', encoding="utf-8")
        stub_compile = run("javac", "-d", str(cleanup_output), str(stub))
        if stub_compile.returncode:
            print(stub_compile.stderr, file=sys.stderr)
            return 1
        failure_run = run("java", "-cp", str(cleanup_output), "CleanupOrder")
        if (failure_run.returncode == 0 or failure_run.stdout != "close 2\nclose 1\n"
                or 'IllegalStateException: body' not in failure_run.stderr
                or 'Suppressed: java.lang.IllegalStateException: close 2' not in failure_run.stderr
                or 'Suppressed: java.lang.IllegalStateException: close 1' not in failure_run.stderr):
            print(f"cleanup failure handling failed: stdout={failure_run.stdout!r} stderr={failure_run.stderr!r}", file=sys.stderr)
            return 1

        normal_source = Path(temporary) / "cleanup_normal.rjc"
        normal_source.write_text("owned Buffer first = allocate(4);\nowned Buffer second = allocate(4);\n"
                                 "second.close();\nfirst.close();\n", encoding="utf-8")
        normal_output = Path(temporary) / "cleanup_normal"
        normal_compile = run(sys.executable, str(COMPILER), str(normal_source),
                             "--class-name", "CleanupNormal", "-d", str(normal_output))
        if normal_compile.returncode:
            print(normal_compile.stderr, file=sys.stderr)
            return 1
        stub.write_text('package dev.rjc.runtime; public class RjcBuffer implements AutoCloseable { '
                        'static int count; final int id = ++count; int calls; public RjcBuffer(long n) {} '
                        'public void close() { if (++calls > 1) { System.out.println("cleanup " + id); '
                        'throw new IllegalStateException("cleanup " + id); } } }', encoding="utf-8")
        stub_compile = run("javac", "-d", str(normal_output), str(stub))
        if stub_compile.returncode:
            print(stub_compile.stderr, file=sys.stderr)
            return 1
        normal_run = run("java", "-cp", str(normal_output), "CleanupNormal")
        if (normal_run.returncode == 0 or normal_run.stdout != "cleanup 2\ncleanup 1\n"
                or 'IllegalStateException: cleanup 2' not in normal_run.stderr
                or 'Suppressed: java.lang.IllegalStateException: cleanup 1' not in normal_run.stderr):
            print(f"cleanup-only failure handling failed: stdout={normal_run.stdout!r} stderr={normal_run.stderr!r}", file=sys.stderr)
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
