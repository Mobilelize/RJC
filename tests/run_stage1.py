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

        reinit_output = Path(temporary) / "reinitialize"
        reinit_ir = Path(temporary) / "reinitialize.ir"
        reinit_compile = run(sys.executable, str(COMPILER), str(ROOT / "examples" / "stage2_reinitialize.rjc"),
                             "--class-name", "Reinitialize", "-d", str(reinit_output), "--ownership-ir", str(reinit_ir))
        if reinit_compile.returncode:
            print(f"reinitialization compilation failed: {reinit_compile.stderr}", file=sys.stderr)
            return 1
        reinit_run = run("java", "-Xverify:all", "-cp", str(reinit_output), "Reinitialize")
        if reinit_run.returncode or reinit_run.stdout != "29\n13\n" or "initialize\t4\tfirst" not in reinit_ir.read_text():
            print(f"reinitialization execution failed: {reinit_run.stderr}", file=sys.stderr)
            return 1
        invalid_reinit = Path(temporary) / "invalid_reinitialize.rjc"
        invalid_reinit.write_text("owned Buffer x = allocate(4);\nx = allocate(4);\nx.close();\n", encoding="utf-8")
        rejected = run(sys.executable, str(COMPILER), str(invalid_reinit), "-d", str(reinit_output))
        if rejected.returncode == 0 or "cannot overwrite live owned buffer" not in rejected.stderr:
            print(f"live overwrite was not rejected: {rejected.stderr}", file=sys.stderr)
            return 1
        invalid_reinit.write_text("owned Buffer x = allocate(4);\nborrowed readonly BufferView v = x.borrow();\n"
                                  "x = allocate(4);\nv.close();\nx.close();\n", encoding="utf-8")
        rejected = run(sys.executable, str(COMPILER), str(invalid_reinit), "-d", str(reinit_output))
        if rejected.returncode == 0 or "cannot overwrite live owned buffer" not in rejected.stderr:
            print(f"borrowed overwrite was not rejected: {rejected.stderr}", file=sys.stderr)
            return 1
        released_source = Path(temporary) / "released_reinitialize.rjc"
        released_source.write_text("owned Buffer x = allocate(4);\nx.close();\nx = allocate(4);\n"
                                   "x.writeInt(0, 7);\nprint(x.readInt(0));\nx.close();\n", encoding="utf-8")
        released_compile = run(sys.executable, str(COMPILER), str(released_source), "--class-name", "ReleasedReinitialize", "-d", str(reinit_output))
        released_run = run("java", "-Xverify:all", "-cp", str(reinit_output), "ReleasedReinitialize") if released_compile.returncode == 0 else released_compile
        if released_compile.returncode or released_run.returncode or released_run.stdout != "7\n":
            print(f"reinitialization after release failed: {released_run.stderr}", file=sys.stderr)
            return 1

        move_into_compile = run(sys.executable, str(COMPILER), str(ROOT / "examples" / "stage2_move_into.rjc"),
                                "--class-name", "MoveInto", "-d", str(reinit_output))
        move_into_run = run("java", "-Xverify:all", "-cp", str(reinit_output), "MoveInto") if move_into_compile.returncode == 0 else move_into_compile
        if move_into_compile.returncode or move_into_run.returncode or move_into_run.stdout != "17\n31\n":
            print(f"move into existing place failed: {move_into_run.stderr}", file=sys.stderr)
            return 1
        invalid_reinit.write_text("owned Buffer x = allocate(4);\nowned Buffer y = allocate(4);\nx = move(y);\n", encoding="utf-8")
        rejected = run(sys.executable, str(COMPILER), str(invalid_reinit), "-d", str(reinit_output))
        if rejected.returncode == 0 or "cannot overwrite live owned buffer" not in rejected.stderr:
            print(f"move over live owner was not rejected: {rejected.stderr}", file=sys.stderr)
            return 1
        invalid_reinit.write_text("owned Buffer x = allocate(4);\nx.close();\nowned Buffer y = allocate(4);\n"
                                  "borrowed readonly BufferView v = y.borrow();\nx = move(y);\n", encoding="utf-8")
        rejected = run(sys.executable, str(COMPILER), str(invalid_reinit), "-d", str(reinit_output))
        if rejected.returncode == 0 or "cannot move a buffer with live borrows" not in rejected.stderr:
            print(f"moving borrowed owner was not rejected: {rejected.stderr}", file=sys.stderr)
            return 1

        reborrow_output = Path(temporary) / "reborrow"
        reborrow_compile = run(sys.executable, str(COMPILER), str(ROOT / "examples" / "stage2_reborrow.rjc"),
                               "--class-name", "Reborrow", "-d", str(reborrow_output))
        if reborrow_compile.returncode:
            print(f"reborrow compilation failed: {reborrow_compile.stderr}", file=sys.stderr)
            return 1
        reborrow_run = run("java", "-Xverify:all", "-cp", str(reborrow_output), "Reborrow")
        if reborrow_run.returncode or reborrow_run.stdout != "0\n9\n":
            print(f"reborrow execution failed: {reborrow_run.stderr}", file=sys.stderr)
            return 1

        inferred_nested = Path(temporary) / "inferred_nested.rjc"
        inferred_nested.write_text("owned Buffer x = allocate(4);\nborrowed mutable BufferView p = x.borrow_mut();\n"
                                   "borrowed readonly BufferView c = p.borrow();\nprint(c.readInt(0));\n"
                                   "p.writeInt(0, 9);\nprint(p.readInt(0));\nx.close();\n", encoding="utf-8")
        nested_output = Path(temporary) / "inferred_nested"
        nested_compile = run(sys.executable, str(COMPILER), str(inferred_nested), "--infer-view-lifetimes",
                             "--class-name", "NestedInferred", "-d", str(nested_output))
        if nested_compile.returncode:
            print(f"nested inference failed: {nested_compile.stderr}", file=sys.stderr)
            return 1
        nested_run = run("java", "-cp", str(nested_output), "NestedInferred")
        if nested_run.returncode or nested_run.stdout != "0\n9\n":
            print(f"nested inference execution failed: {nested_run.stderr}", file=sys.stderr)
            return 1

        nested_explicit = Path(temporary) / "nested_explicit.rjc"
        nested_explicit.write_text("owned Buffer x = allocate(4);\nborrowed mutable BufferView p = x.borrow_mut();\n"
                                   "borrowed readonly BufferView c = p.borrow();\nprint(c.readInt(0));\n"
                                   "c.close();\nx.writeInt(0, 6);\nprint(x.readInt(0));\nx.close();\n", encoding="utf-8")
        nested_explicit_compile = run(sys.executable, str(COMPILER), str(nested_explicit), "--infer-view-lifetimes",
                                      "--class-name", "NestedExplicit", "-d", str(nested_output))
        if nested_explicit_compile.returncode:
            print(f"nested explicit child lifetime failed: {nested_explicit_compile.stderr}", file=sys.stderr)
            return 1
        nested_explicit_run = run("java", "-cp", str(nested_output), "NestedExplicit")
        if nested_explicit_run.returncode or nested_explicit_run.stdout != "0\n6\n":
            print(f"nested explicit child execution failed: {nested_explicit_run.stderr}", file=sys.stderr)
            return 1

        nested_negative = (
            ("borrowed readonly BufferView p = x.borrow();\nborrowed mutable BufferView c = p.borrow_mut();\n", "cannot mutably reborrow an immutable view"),
            ("borrowed mutable BufferView p = x.borrow_mut();\nborrowed readonly BufferView c = p.borrow();\np.close();\n", "cannot release a view with live reborrows"),
            ("borrowed mutable BufferView p = x.borrow_mut();\nborrowed readonly BufferView c = p.borrow();\np.writeInt(0, 1);\n", "cannot access view while a reborrow is live"),
        )
        for body, diagnostic in nested_negative:
            invalid_source = Path(temporary) / "invalid_reborrow.rjc"
            invalid_source.write_text("owned Buffer x = allocate(4);\n" + body, encoding="utf-8")
            invalid = run(sys.executable, str(COMPILER), str(invalid_source), "-d", str(nested_output))
            if invalid.returncode == 0 or diagnostic not in invalid.stderr:
                print(f"invalid reborrow was not rejected: {invalid.stderr}", file=sys.stderr)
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

        inferred_source = ROOT / "examples" / "stage2_last_use.rjc"
        inferred_output = Path(temporary) / "inferred"
        without_inference = run(sys.executable, str(COMPILER), str(inferred_source), "-d", str(inferred_output))
        if without_inference.returncode == 0 or "cannot access owner while a borrow is live" not in without_inference.stderr:
            print(f"explicit lifetime mode unexpectedly accepted fixture: {without_inference.stderr}", file=sys.stderr)
            return 1
        inferred_ir = Path(temporary) / "inferred.ir"
        with_inference = run(sys.executable, str(COMPILER), str(inferred_source), "--class-name", "Inferred",
                             "--infer-view-lifetimes", "--ownership-ir", str(inferred_ir), "-d", str(inferred_output))
        if with_inference.returncode:
            print(f"inferred lifetime compilation failed: {with_inference.stderr}", file=sys.stderr)
            return 1
        inferred_run = run("java", "-Xverify:all", "-cp", str(inferred_output), "Inferred")
        if inferred_run.returncode or inferred_run.stdout != "0\n9\n" or "end-inferred\t3\tview" not in inferred_ir.read_text(encoding="utf-8"):
            print(f"inferred lifetime execution failed: stdout={inferred_run.stdout!r} stderr={inferred_run.stderr!r}", file=sys.stderr)
            return 1

        unused_source = Path(temporary) / "unused_view.rjc"
        unused_source.write_text("owned Buffer x = allocate(4);\nborrowed readonly BufferView v = x.borrow();\n"
                                 "borrowed mutable BufferView w = x.borrow_mut();\nw.writeInt(0, 7);\n"
                                 "print(x.readInt(0));\nx.close();\n", encoding="utf-8")
        unused_output = Path(temporary) / "unused_view"
        unused_compile = run(sys.executable, str(COMPILER), str(unused_source), "--class-name", "UnusedView",
                             "--infer-view-lifetimes", "-d", str(unused_output))
        if unused_compile.returncode:
            print(f"unused view inference failed: {unused_compile.stderr}", file=sys.stderr)
            return 1
        unused_run = run("java", "-cp", str(unused_output), "UnusedView")
        if unused_run.returncode or unused_run.stdout != "7\n":
            print(f"unused view execution failed: {unused_run.stderr}", file=sys.stderr)
            return 1

        explicit_source = Path(temporary) / "explicit_view.rjc"
        explicit_source.write_text("owned Buffer x = allocate(4);\nborrowed readonly BufferView v = x.borrow();\n"
                                   "x.writeInt(0, 1);\nv.close();\nx.close();\n", encoding="utf-8")
        explicit_compile = run(sys.executable, str(COMPILER), str(explicit_source), "--infer-view-lifetimes", "-d", str(inferred_output))
        if explicit_compile.returncode == 0 or "cannot access owner while a borrow is live" not in explicit_compile.stderr:
            print(f"explicit close was ignored: {explicit_compile.stderr}", file=sys.stderr)
            return 1

        exception_source = Path(temporary) / "inferred_exception.rjc"
        exception_source.write_text("owned Buffer x = allocate(4);\nborrowed mutable BufferView v = x.borrow_mut();\n"
                                    "v.writeInt(4, 1);\nx.close();\n", encoding="utf-8")
        exception_output = Path(temporary) / "inferred_exception"
        exception_compile = run(sys.executable, str(COMPILER), str(exception_source), "--class-name", "InferredException",
                                "--infer-view-lifetimes", "-d", str(exception_output))
        if exception_compile.returncode:
            print(f"inferred exception fixture did not compile: {exception_compile.stderr}", file=sys.stderr)
            return 1
        exception_run = run("java", "-cp", str(exception_output), "InferredException")
        if exception_run.returncode == 0 or "IndexOutOfBoundsException" not in exception_run.stderr or "Suppressed:" in exception_run.stderr:
            print(f"inferred exception cleanup failed: {exception_run.stderr}", file=sys.stderr)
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

        reinit_failure_source = Path(temporary) / "reinitialize_failure.rjc"
        reinit_failure_source.write_text("owned Buffer first = allocate(4);\nowned Buffer next = move(first);\n"
                                         "first = allocate(4);\nfirst.writeInt(4, 1);\n"
                                         "first.close();\nnext.close();\n", encoding="utf-8")
        reinit_failure_output = Path(temporary) / "reinitialize_failure"
        reinit_failure_compile = run(sys.executable, str(COMPILER), str(reinit_failure_source),
                                     "--class-name", "ReinitializeFailure", "-d", str(reinit_failure_output))
        if reinit_failure_compile.returncode:
            print(reinit_failure_compile.stderr, file=sys.stderr)
            return 1
        stub.write_text('package dev.rjc.runtime; public class RjcBuffer implements AutoCloseable { '
                        'static int count; final int id = ++count; public RjcBuffer(long n) {} '
                        'public void writeInt(long offset, int value) { throw new IllegalStateException("body"); } '
                        'public void close() { System.out.println("close " + id); } }', encoding="utf-8")
        stub_compile = run("javac", "-d", str(reinit_failure_output), str(stub))
        if stub_compile.returncode:
            print(stub_compile.stderr, file=sys.stderr)
            return 1
        failure_run = run("java", "-Xverify:all", "-cp", str(reinit_failure_output), "ReinitializeFailure")
        if failure_run.returncode == 0 or failure_run.stdout != "close 2\nclose 1\n" or "IllegalStateException: body" not in failure_run.stderr:
            print(f"reinitialization cleanup failed: stdout={failure_run.stdout!r} stderr={failure_run.stderr!r}", file=sys.stderr)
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
