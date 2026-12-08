package dev.rjc.compiler;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class ResultScalarReplacementTest {
    @TempDir Path dir;

    @Test void scalarizesDirectAndPatternPayloadsWithoutChangingIntegerExecution() throws Exception {
        Path source = write("Local", """
                import dev.rjc.rust.core.result.Result;
                public class Local {
                    static int direct(int x) {
                        return ((Result.Ok<Integer, String>) Result.<Integer, String>ok(x)).value() + 1;
                    }
                    static int pattern(int x) {
                        if (Result.<Integer, String>ok(x) instanceof Result.Ok<Integer, String> ok) {
                            return 20 / ok.value();
                        }
                        return -1;
                    }
                    public static void main(String[] args) {
                        for (int x : new int[]{1, -1, Integer.MIN_VALUE, Integer.MAX_VALUE}) {
                            System.out.println(direct(x) + " " + pattern(x));
                        }
                        try { pattern(0); } catch (ArithmeticException e) {
                            System.out.println(e.getClass().getSimpleName() + ":" + e.getStackTrace()[0].getLineNumber());
                        }
                    }
                }
                """);
        Path off = dir.resolve("off");
        Path on = dir.resolve("on");
        assertEquals(0, compile(source, off, "off", runtime()).status());
        var optimized = compile(source, on, "scalar-replace-int-results", runtime());
        assertEquals(0, optimized.status(), optimized.errors());
        assertTrue(optimized.report().contains("Scalar-replaced Result.Ok allocations: 2"), optimized.report());
        String bytecode = process("javap", "-p", "-c", "-cp", on.toString(), "Local");
        assertFalse(bytecode.contains("Integer.valueOf"), bytecode);
        assertFalse(bytecode.contains("Result.ok"), bytecode);
        assertFalse(bytecode.contains("instanceof"), bytecode);
        assertEquals(process("java", "-Xverify:all", "-cp", off + File.pathSeparator + runtime(), "Local"),
                process("java", "-Xverify:all", "-cp", on + File.pathSeparator + runtime(), "Local"));
    }

    @Test void retainsEscapingAndFallibleResultsAndMethodsWithHandlers() throws Exception {
        Path source = write("Untouched", """
                import dev.rjc.rust.core.result.Result;
                class Untouched {
                    static Result<Integer, String> escape(int value) { return Result.ok(value); }
                    static int failure(int value) {
                        if (Result.<Integer, String>err("failure") instanceof Result.Ok<Integer, String> ok)
                            return ok.value();
                        return value;
                    }
                    static int caught(int value) {
                        try {
                            return ((Result.Ok<Integer, String>) Result.<Integer, String>ok(value)).value();
                        } catch (OutOfMemoryError error) {
                            return -1;
                        }
                    }
                }
                """);
        Path off = dir.resolve("retained-off");
        Path on = dir.resolve("retained-on");
        assertEquals(0, compile(source, off, "off", runtime()).status());
        var optimized = compile(source, on, "scalar-replace-int-results", runtime());
        assertEquals(0, optimized.status(), optimized.errors());
        assertTrue(optimized.report().contains("Scalar-replaced Result.Ok allocations: 0"), optimized.report());
        assertArrayEquals(Files.readAllBytes(off.resolve("Untouched.class")), Files.readAllBytes(on.resolve("Untouched.class")));
    }

    @Test void rejectsClasspathReplacementBeforePublishing() throws Exception {
        Path source = write("Result", """
                package dev.rjc.rust.core.result;
                public interface Result<T, E> {
                    static <T, E> Result<T, E> ok(T value) { throw new AssertionError("replacement"); }
                    record Ok<T, E>(T value) implements Result<T, E> {}
                }
                """);
        Path replacement = dir.resolve("replacement");
        assertEquals(0, compile(source, replacement, "off", runtime()).status());
        Path caller = write("Caller", "class Caller { static int calculate(int value) { return value; } }");
        Path output = dir.resolve("shadowed");
        var optimized = compile(caller, output, "scalar-replace-int-results", replacement + File.pathSeparator + runtime());
        assertEquals(1, optimized.status(), optimized.errors());
        assertTrue(optimized.errors().contains("matching RJC runtime"), optimized.errors());
        assertFalse(Files.exists(output));
    }

    private Path write(String name, String source) throws Exception {
        return Files.writeString(dir.resolve(name + ".java"), source);
    }

    private static String runtime() throws Exception {
        return Path.of(dev.rjc.rust.core.result.Result.class.getProtectionDomain().getCodeSource().getLocation().toURI()).toString();
    }

    private static Result compile(Path source, Path output, String optimization, String classpath) {
        var report = new ByteArrayOutputStream();
        var errors = new ByteArrayOutputStream();
        int status = Rjc.run(new String[]{"compile", source.toString(), "--target", "21", "--optimization",
                optimization, "--classpath", classpath, "--out", output.toString()},
                new PrintStream(report), new PrintStream(errors));
        return new Result(status, report.toString(), errors.toString());
    }

    private static String process(String... args) throws Exception {
        var process = new ProcessBuilder(args).redirectErrorStream(true).start();
        String output = new String(process.getInputStream().readAllBytes());
        assertEquals(0, process.waitFor(), output);
        return output;
    }

    private record Result(int status, String report, String errors) {}
}
