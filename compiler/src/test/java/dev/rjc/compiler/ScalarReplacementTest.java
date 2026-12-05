package dev.rjc.compiler;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class ScalarReplacementTest {
    @TempDir Path dir;

    @Test void provesScalarizesAndRunsArrayCodeWithVerificationEnabled() throws Exception {
        Path source = Files.writeString(dir.resolve("Calculator.java"), """
                public class Calculator {
                    public static int calculate(int value) {
                        int[] data = new int[4];
                        data[0] = value;
                        data[1] = value * 2;
                        return data[0] + data[1];
                    }
                    static int overwrite(int value) {
                        int[] data = new int[16];
                        int prior = data[12];
                        data[12] = value;
                        data[12] = data[12] + 3;
                        return prior + data[12] + data[15];
                    }
                    static int divide(int value) {
                        int[] data = new int[1];
                        data[0] = 20 / value;
                        return data[0];
                    }
                    public static void main(String[] args) throws Exception {
                        var method = Calculator.class.getMethod("calculate", int.class);
                        for (int value : new int[]{0, -3, 7, Integer.MIN_VALUE, Integer.MAX_VALUE}) {
                            System.out.println(method.invoke(null, value) + " " + overwrite(value));
                        }
                        try { divide(0); } catch (ArithmeticException e) {
                            System.out.println(e.getClass().getSimpleName() + " " + e.getStackTrace()[0].getLineNumber());
                        }
                        System.out.println(java.util.stream.IntStream.range(0, 1000).parallel()
                                .map(Calculator::calculate).sum());
                    }
                }
                """);
        Path baseline = dir.resolve("baseline");
        Path optimized = dir.resolve("optimized");
        compile(source, baseline, "off");
        String report = compile(source, optimized, "scalar-replace-int-arrays");
        assertTrue(report.contains("Calculator.calculate(I)I line 3: eliminated int[4]"), report);
        assertTrue(report.contains("Scalar-replaced int[] allocations: 3"), report);
        String before = disassembly(baseline, "Calculator").split("public static void main", 2)[0];
        String after = disassembly(optimized, "Calculator").split("public static void main", 2)[0];
        assertTrue(before.contains("newarray") && before.contains("iaload") && before.contains("iastore"), before);
        assertFalse(after.contains("newarray") || after.contains("iaload") || after.contains("iastore"), after);
        assertTrue(disassembly(optimized, "Calculator").contains("major version: 61"));
        String expected = process("java", "-Xverify:all", "-cp", baseline.toString(), "Calculator");
        assertTrue(expected.contains("ArithmeticException 17"), expected);
        assertEquals(expected, process("java", "-Xverify:all", "-cp", optimized.toString(), "Calculator"));
        try (var loader = new URLClassLoader(new URL[]{optimized.toUri().toURL()}, ClassLoader.getPlatformClassLoader())) {
            Class<?> calculator = Class.forName("Calculator", true, loader);
            assertSame(loader, calculator.getClassLoader());
            assertEquals(63, calculator.getMethod("calculate", int.class).invoke(null, 21));
        }
    }

    @Test void retainsArraysForUnprovenIndexAliasEscapeAndControlFlow() throws Exception {
        Path source = Files.writeString(dir.resolve("Retained.java"), """
                public class Retained {
                    static int[] escaped;
                    static int escape(int value) { int[] a = new int[4]; escaped = a; return value; }
                    static int alias(int value) { int[] a = new int[4]; int[] b = a; b[0] = value; return a[0]; }
                    static int index(int value) { int[] a = new int[4]; return a[value]; }
                    static int bounds(int value) { int[] a = new int[4]; a[4] = value; return a[0]; }
                    static int branch(int value) { int[] a = new int[4]; if (value == 0) a[0] = 2; return a[0]; }
                    static int identity(int value) { int[] a = new int[4]; return System.identityHashCode(a); }
                    static int handler(int value) {
                        try { int[] a = new int[4]; return a[0]; }
                        catch (OutOfMemoryError e) { return value; }
                    }
                }
                """);
        Path baseline = dir.resolve("retained-baseline");
        Path optimized = dir.resolve("retained-optimized");
        compile(source, baseline, "off");
        String report = compile(source, optimized, "scalar-replace-int-arrays");
        assertTrue(report.contains("Scalar-replaced int[] allocations: 0"), report);
        assertArrayEquals(Files.readAllBytes(baseline.resolve("Retained.class")),
                Files.readAllBytes(optimized.resolve("Retained.class")));
    }

    private static String compile(Path source, Path output, String optimization) {
        var messages = new ByteArrayOutputStream();
        var errors = new ByteArrayOutputStream();
        int status = Rjc.run(new String[]{"compile", source.toString(), "--target", "17", "--optimization",
                optimization, "--out", output.toString()}, new PrintStream(messages), new PrintStream(errors));
        assertEquals(0, status, errors.toString());
        return messages.toString();
    }

    private static String disassembly(Path output, String name) throws Exception {
        return process("javap", "-v", "-p", "-classpath", output.toString(), name);
    }

    private static String process(String... command) throws Exception {
        Process process = new ProcessBuilder(command).redirectErrorStream(true).start();
        String output = new String(process.getInputStream().readAllBytes());
        assertEquals(0, process.waitFor(), output);
        return output;
    }
}
