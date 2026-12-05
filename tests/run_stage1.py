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
        executed = run("java", "-Xverify:all", "-cp", str(output), "Stage1Buffer")
        if executed.returncode or executed.stdout != "123\n":
            print(f"unexpected execution: stdout={executed.stdout!r} stderr={executed.stderr!r}",
                  file=sys.stderr)
            return 1

        inspected = run("javap", "-verbose", "-classpath", str(output), "Stage1Buffer")
        if inspected.returncode or "major version:" not in inspected.stdout or "public static void main" not in inspected.stdout:
            print(f"class-file inspection failed: {inspected.stderr}", file=sys.stderr)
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

        names_source = Path(temporary) / "names.rjc"
        names_source.write_text("owned Buffer args = allocate(4);\nargs.writeInt(0, 41);\n"
                                "owned Buffer System = move(args);\n"
                                "borrowed readonly BufferView class = System.borrow();\n"
                                "print(class.readInt(0));\nclass.close();\nSystem.close();\n", encoding="utf-8")
        names_output = Path(temporary) / "names"
        names_compile = run(sys.executable, str(COMPILER), str(names_source),
                            "--class-name", "Names", "-d", str(names_output))
        if names_compile.returncode:
            print(f"source identifier compilation failed: {names_compile.stderr}", file=sys.stderr)
            return 1
        names_run = run("java", "-cp", str(names_output), "Names")
        if names_run.returncode or names_run.stdout != "41\n":
            print(f"source identifier execution failed: {names_run.stderr}", file=sys.stderr)
            return 1

        numeric_source = Path(temporary) / "numbers.rjc"
        numeric_source.write_text("owned Buffer n = allocate(0008);\nn.writeInt(0004, 00010);\n"
                                  "print(n.readInt(0004));\nn.writeInt(0, -2147483648);\n"
                                  "print(n.readInt(0));\nn.close();\n", encoding="utf-8")
        numeric_output = Path(temporary) / "numbers"
        numeric_compile = run(sys.executable, str(COMPILER), str(numeric_source),
                              "--class-name", "Numbers", "-d", str(numeric_output))
        if numeric_compile.returncode:
            print(f"numeric compilation failed: {numeric_compile.stderr}", file=sys.stderr)
            return 1
        numeric_run = run("java", "-cp", str(numeric_output), "Numbers")
        if numeric_run.returncode or numeric_run.stdout != "10\n-2147483648\n":
            print(f"numeric execution failed: stdout={numeric_run.stdout!r} stderr={numeric_run.stderr!r}", file=sys.stderr)
            return 1

        for statement, diagnostic in (("owned Buffer n = allocate(9223372036854775808);", "buffer size"),
                ("n.writeInt(9223372036854775808, 1);", "byte offset"),
                ("print(n.readInt(-9223372036854775809));", "byte offset"),
                ("n.writeInt(0, 2147483648);", "integer value"),
                ("n.writeInt(0, -2147483649);", "integer value"),
                ("n.writeInt(0, " + "9" * 5000 + ");", "integer value")):
            invalid_source = Path(temporary) / "invalid_number.rjc"
            prefix = "" if statement.startswith("owned") else "owned Buffer n = allocate(4);\n"
            invalid_source.write_text(prefix + statement + "\n", encoding="utf-8")
            invalid = run(sys.executable, str(COMPILER), str(invalid_source), "-d", str(Path(temporary) / "invalid_number"))
            if invalid.returncode == 0 or diagnostic not in invalid.stderr or "outside signed" not in invalid.stderr:
                print(f"invalid number was not diagnosed: {invalid.stderr}", file=sys.stderr)
                return 1

        for class_name in ("System", "RjcBuffer", "String", "Throwable"):
            named_output = Path(temporary) / ("class_" + class_name)
            named_compile = run(sys.executable, str(COMPILER), str(names_source),
                                "--class-name", class_name, "-d", str(named_output))
            if named_compile.returncode:
                print(f"class name {class_name} failed: {named_compile.stderr}", file=sys.stderr)
                return 1
            named_run = run("java", "-cp", str(named_output), class_name)
            if named_run.returncode or named_run.stdout != "41\n":
                print(f"class {class_name} execution failed: {named_run.stderr}", file=sys.stderr)
                return 1

        for class_name in ("class", "var", "_", "java", "dev"):
            invalid = run(sys.executable, str(COMPILER), str(names_source),
                          "--class-name", class_name, "-d", str(Path(temporary) / "invalid"))
            if invalid.returncode == 0 or "class name" not in invalid.stderr:
                print(f"invalid class name {class_name} accepted: {invalid.stderr}", file=sys.stderr)
                return 1

        for body, expected_line, diagnostic in (
                ("// comment\nowned Buffer n = allocate(4);\n", 2, "not explicitly released"),
                ("owned Buffer n = allocate(4);\nborrowed readonly BufferView v = n.borrow();\n", 2, "borrowed view 'v' is not released"),
                ("// comment\nunknown();\n", 2, "unsupported statement")):
            invalid_source = Path(temporary) / "invalid_diagnostic.rjc"
            invalid_source.write_text(body, encoding="utf-8")
            invalid = run(sys.executable, str(COMPILER), str(invalid_source), "-d", str(Path(temporary) / "invalid_diagnostic"))
            if invalid.returncode == 0 or f":{expected_line}: error:" not in invalid.stderr or diagnostic not in invalid.stderr:
                print(f"source diagnostic failed: {invalid.stderr}", file=sys.stderr)
                return 1

        invalid_encoding = Path(temporary) / "invalid_encoding.rjc"
        invalid_encoding.write_bytes(b"\xff")
        invalid = run(sys.executable, str(COMPILER), str(invalid_encoding), "-d", str(Path(temporary) / "invalid_encoding"))
        if invalid.returncode == 0 or "source is not valid UTF-8" not in invalid.stderr or "Traceback" in invalid.stderr:
            print(f"invalid encoding diagnostic failed: {invalid.stderr}", file=sys.stderr)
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
        if "try (dev.rjc.runtime.RjcBuffer $rjcResource0 = $rjcOwner0; dev.rjc.runtime.RjcBuffer $rjcResource1 = $rjcOwner1)" not in generated:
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

        borrowed_source = Path(temporary) / "cleanup_borrow.rjc"
        borrowed_source.write_text("owned Buffer owner = allocate(4);\n"
                                   "borrowed readonly BufferView view = owner.borrow();\n"
                                   "print(view.readInt(4));\nview.close();\nowner.close();\n", encoding="utf-8")
        borrowed_output = Path(temporary) / "cleanup_borrow"
        borrowed_compile = run(sys.executable, str(COMPILER), str(borrowed_source),
                               "--class-name", "CleanupBorrow", "-d", str(borrowed_output))
        if borrowed_compile.returncode:
            print(borrowed_compile.stderr, file=sys.stderr)
            return 1
        real_borrowed_run = run("java", "-cp", str(borrowed_output), "CleanupBorrow")
        if (real_borrowed_run.returncode == 0 or "IndexOutOfBoundsException" not in real_borrowed_run.stderr
                or "Suppressed:" in real_borrowed_run.stderr):
            print(f"real borrowed cleanup failed: stdout={real_borrowed_run.stdout!r} stderr={real_borrowed_run.stderr!r}", file=sys.stderr)
            return 1
        stub.write_text('package dev.rjc.runtime; public class RjcBuffer implements AutoCloseable { '
                        'public RjcBuffer(long n) {} public View borrow(boolean mutable) { return new View(); } '
                        'public void close() { System.out.println("owner close"); } '
                        'public static class View implements AutoCloseable { '
                        'public int readInt(long offset) { throw new IndexOutOfBoundsException("body"); } '
                        'public void close() { System.out.println("view close"); } } }', encoding="utf-8")
        stub_compile = run("javac", "-d", str(borrowed_output), str(stub))
        if stub_compile.returncode:
            print(stub_compile.stderr, file=sys.stderr)
            return 1
        borrowed_run = run("java", "-cp", str(borrowed_output), "CleanupBorrow")
        if (borrowed_run.returncode == 0 or borrowed_run.stdout != "view close\nowner close\n"
                or "IndexOutOfBoundsException: body" not in borrowed_run.stderr):
            print(f"borrow cleanup failed: stdout={borrowed_run.stdout!r} stderr={borrowed_run.stderr!r}", file=sys.stderr)
            return 1

        probe = run("javac", "-cp", str(output), "-d", str(output),
                    str(ROOT / "tests" / "RuntimeBehaviorProbe.java"))
        if probe.returncode:
            print(probe.stderr, file=sys.stderr)
            return 1
        runtime = run("java", "-Xverify:all", "-cp", str(output), "RuntimeBehaviorProbe", "Stage1Buffer")
        if runtime.returncode or runtime.stdout != "123\n123\n":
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
            "mutable_with_readonly_borrow.rjc": "borrow declaration and borrow method disagree",
            "readonly_with_mutable_borrow.rjc": "borrow declaration and borrow method disagree",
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
