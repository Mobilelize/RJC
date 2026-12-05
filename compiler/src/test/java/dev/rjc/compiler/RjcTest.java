package dev.rjc.compiler;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class RjcTest {
    @TempDir Path dir;

    private Path runtime() throws Exception {
        return Path.of(dev.rjc.runtime.RjcOwnedBuffer.class.getProtectionDomain().getCodeSource().getLocation().toURI());
    }
    private Path source(String name, String text) throws Exception {
        Path file = dir.resolve(name + ".java"); Files.writeString(file, text); return file;
    }
    private Result invoke(String command, Path source, Path output) throws Exception {
        var out = new ByteArrayOutputStream(); var err = new ByteArrayOutputStream();
        String[] args = output == null
                ? new String[]{command, source.toString(), "--policy", "strict", "--classpath", runtime().toString()}
                : new String[]{command, source.toString(), "--policy", "strict", "--classpath", runtime().toString(), "--out", output.toString()};
        return new Result(Rjc.run(args, new PrintStream(out), new PrintStream(err)), out.toString(), err.toString());
    }

    @Test void strictJavaCompilesAndRunsOnTheJvm() throws Exception {
        Path source = source("Main", "import dev.rjc.runtime.*; public final class Main { public static void main(String[] args) { try (RjcOwnedBuffer b = new RjcOwnedBuffer(4)) { b.writeInt(0, 42); try (RjcOwnedBuffer.View v = b.borrow(false)) { int result = v.readInt(0); RjcConsole.printInt(result); } } } }");
        Path output = dir.resolve("classes");
        Result compile = invoke("compile", source, output);
        assertEquals(0, compile.status, compile.err);
        Process process = new ProcessBuilder("java", "-cp", output + java.io.File.pathSeparator + runtime(), "Main").redirectErrorStream(true).start();
        String text = new String(process.getInputStream().readAllBytes());
        assertEquals(0, process.waitFor(), text);
        assertEquals("42" + System.lineSeparator(), text);
    }

    @Test void invalidOwnershipAndUnknownEffectsPublishNoClasses() throws Exception {
        String[] cases = {
                "try (RjcOwnedBuffer b = new RjcOwnedBuffer(4)) { try (RjcOwnedBuffer m = b.move()) { b.readInt(0); } }",
                "try (RjcOwnedBuffer b = new RjcOwnedBuffer(4)) { try (RjcOwnedBuffer.View v = b.borrow(false)) { b.writeInt(0, 7); } }",
                "try (RjcOwnedBuffer b = new RjcOwnedBuffer(4)) { b.close(); b.readInt(0); }",
                "try (RjcOwnedBuffer b = new RjcOwnedBuffer(4)) { RjcConsole.printInt(System.identityHashCode(b)); }",
                "try (RjcOwnedBuffer b = new RjcOwnedBuffer(SIZE)) { b.readInt(0); }"
        };
        for (int i = 0; i < cases.length; i++) {
            String name = "Invalid" + i;
            String field = i == 4 ? "static final int SIZE = 4; " : "";
            Path file = source(name, "import dev.rjc.runtime.*; public class " + name + " { " + field
                    + "public static void main(String[] args) { " + cases[i] + " } }");
            Path output = dir.resolve("rejected" + i);
            Result result = invoke("compile", file, output);
            assertNotEquals(0, result.status, "case " + i + " unexpectedly accepted");
            assertFalse(Files.exists(output), "case " + i + " published output: " + result.err);
        }
    }

    @Test void compatibilityModeAcceptsOrdinaryJavaFieldsAndMethods() throws Exception {
        Path file = source("Ordinary", "public class Ordinary { private static final int VALUE = 7; public static void main(String[] args) { System.out.println(VALUE); } }");
        Path output = dir.resolve("compat"); var out = new ByteArrayOutputStream(); var err = new ByteArrayOutputStream();
        int status = Rjc.run(new String[]{"compile", file.toString(), "--policy", "compatibility", "--out", output.toString()}, new PrintStream(out), new PrintStream(err));
        assertEquals(0, status, err.toString());
        assertTrue(Files.exists(output.resolve("Ordinary.class")));
    }

    @Test void compatibilityModeCompilesMultipleOrdinarySourceFiles() throws Exception {
        Path helper = source("Helper", "public class Helper { public static int value() { return 19; } }");
        Path main = source("MultiMain", "public class MultiMain { public static void main(String[] args) { System.out.println(Helper.value()); } }");
        Path output = dir.resolve("multi"); var out = new ByteArrayOutputStream(); var err = new ByteArrayOutputStream();
        int status = Rjc.run(new String[]{"compile", main.toString(), helper.toString(), "--policy", "compatibility", "--out", output.toString()}, new PrintStream(out), new PrintStream(err));
        assertEquals(0, status, err.toString());
        assertTrue(Files.exists(output.resolve("MultiMain.class")));
        assertTrue(Files.exists(output.resolve("Helper.class")));
    }

    @Test void strictSubsetAcceptsExplicitMoveIntoAnotherOwnedBinding() throws Exception {
        Path file = source("MoveMain", "import dev.rjc.runtime.*; public class MoveMain { public static void main(String[] args) { try (RjcOwnedBuffer source = new RjcOwnedBuffer(4)) { try (RjcOwnedBuffer destination = source.move()) { destination.writeInt(0, 5); RjcConsole.printInt(destination.readInt(0)); } } } }");
        Path output = dir.resolve("move-classes");
        Result compile = invoke("compile", file, output);
        assertEquals(0, compile.status, compile.err);
        Process process = new ProcessBuilder("java", "-cp", output + java.io.File.pathSeparator + runtime(), "MoveMain").redirectErrorStream(true).start();
        String text = new String(process.getInputStream().readAllBytes());
        assertEquals(0, process.waitFor(), text);
        assertEquals("5" + System.lineSeparator(), text);
    }

    @Test void strictCallConsumesAnOwnershipArgumentWithoutAnExplicitMove() throws Exception {
        Path file = source("ConsumedMain", """
                import dev.rjc.runtime.*;
                public class ConsumedMain {
                    public static void main(String[] args) {
                        try (var source = new RjcOwnedBuffer(4)) {
                            source.writeInt(0, 42);
                            int value = RjcOwnedBuffer.readIntAndClose(source, 0);
                            RjcConsole.printInt(value);
                        }
                    }
                }
                """);
        Path output = dir.resolve("consumed-classes");
        Result compile = invoke("compile", file, output);
        assertEquals(0, compile.status, compile.err);
        var process = new ProcessBuilder("java", "-Xverify:all", "-cp",
                output + java.io.File.pathSeparator + runtime(), "ConsumedMain").redirectErrorStream(true).start();
        String text = new String(process.getInputStream().readAllBytes());
        assertEquals(0, process.waitFor(), text);
        assertEquals("42" + System.lineSeparator(), text);
    }

    @Test void consumingCallRejectsReuseOnNormalAndExceptionalPathsAndWhileBorrowed() throws Exception {
        String consumer = "RjcOwnedBuffer.readIntAndClose(source, 4);";
        String[] bodies = {
                "var alias = source; " + consumer + " alias.readInt(0);",
                "try { " + consumer + " } catch (IndexOutOfBoundsException failure) { source.readInt(0); }",
                "try (var view = source.borrow(false)) { " + consumer + " }"
        };
        String[] diagnostics = {"use of possibly released", "use of possibly released", "RELEASE conflicts with loan"};
        for (int index = 0; index < bodies.length; index++) {
            Path file = source("ConsumeInvalid" + index,
                    "import dev.rjc.runtime.*; class ConsumeInvalid" + index
                            + " { public static void main(String[] args) { try (var source = new RjcOwnedBuffer(4)) { "
                            + bodies[index] + " } } }");
            Path output = dir.resolve("invalid-consume-" + index);
            Result compile = invoke("compile", file, output);
            assertEquals(1, compile.status, compile.err);
            assertTrue(compile.err.contains(diagnostics[index]), compile.err);
            assertFalse(Files.exists(output));
        }
    }

    @Test void exceptionalBodyExitStillEmitsTryWithResourcesCleanup() throws Exception {
        Path file = source("Exceptional", "import dev.rjc.runtime.*; public class Exceptional { public static void main(String[] args) { try (RjcOwnedBuffer b = new RjcOwnedBuffer(4)) { b.readInt(8); } } }");
        Path output = dir.resolve("exceptional-classes");
        Result compile = invoke("compile", file, output);
        assertEquals(0, compile.status, compile.err);
        Process process = new ProcessBuilder("java", "-cp", output + java.io.File.pathSeparator + runtime(), "Exceptional").redirectErrorStream(true).start();
        String text = new String(process.getInputStream().readAllBytes());
        assertNotEquals(0, process.waitFor());
        assertTrue(text.contains("IndexOutOfBoundsException"), text);
        Process javap = new ProcessBuilder("javap", "-c", "-classpath", output.toString(), "Exceptional").redirectErrorStream(true).start();
        String bytecode = new String(javap.getInputStream().readAllBytes());
        assertEquals(0, javap.waitFor(), bytecode);
        assertTrue(bytecode.contains("RjcOwnedBuffer.close"), bytecode);
    }

    @Test void failedCompilationLeavesExistingOutputUntouched() throws Exception {
        Path file = source("BadCompat", "public class BadCompat { this is not Java; }");
        Path output = dir.resolve("existing"); Files.createDirectories(output);
        Path marker = Files.writeString(output.resolve("previous.txt"), "preserve");
        var stdout = new ByteArrayOutputStream(); var stderr = new ByteArrayOutputStream();
        int status = Rjc.run(new String[]{"compile", file.toString(), "--policy", "compatibility", "--out", output.toString()}, new PrintStream(stdout), new PrintStream(stderr));
        assertNotEquals(0, status);
        assertEquals("preserve", Files.readString(marker));
    }

    @Test void auditSeparatesUnknownCoverageFromRejectedOwnership() throws Exception {
        Path file = source("AuditUnknown", "import dev.rjc.runtime.*; public class AuditUnknown { public static void main(String[] args) { try (RjcOwnedBuffer b = new RjcOwnedBuffer(4)) { RjcConsole.printInt(System.identityHashCode(b)); } } }");
        var stdout = new ByteArrayOutputStream(); var stderr = new ByteArrayOutputStream();
        int status = Rjc.run(new String[]{"audit", file.toString(), "--policy", "strict", "--classpath", runtime().toString()}, new PrintStream(stdout), new PrintStream(stderr));
        assertNotEquals(0, status);
        assertTrue(stdout.toString().contains("coverage: UNKNOWN"), stdout.toString());
        assertTrue(stderr.toString().contains("no verified strict-subset contract"), stderr.toString());
    }

    @Test void autoPolicyOptsAnnotatedTypeIntoStrictChecking() throws Exception {
        Path file = source("AutoMain", "import dev.rjc.runtime.*; @RjcStrict public class AutoMain { public static void main(String[] args) { try (RjcOwnedBuffer b = new RjcOwnedBuffer(4)) { b.writeInt(0, 8); RjcConsole.printInt(b.readInt(0)); } } }");
        Path output = dir.resolve("auto-classes"); var out = new ByteArrayOutputStream(); var err = new ByteArrayOutputStream();
        int status = Rjc.run(new String[]{"compile", file.toString(), "--policy", "auto", "--classpath", runtime().toString(), "--out", output.toString()}, new PrintStream(out), new PrintStream(err));
        assertEquals(0, status, err.toString());
        assertTrue(Files.exists(output.resolve("AutoMain.class")));
    }

    @Test void compatibilityAuditReportsFindingsWithoutRejectingJava() throws Exception {
        Path file = source("AuditCompat", "public class AuditCompat { public static void main(String[] args) { Object value = new Object(); System.out.println(value); } }");
        var stdout = new ByteArrayOutputStream(); var stderr = new ByteArrayOutputStream();
        int status = Rjc.run(new String[]{"audit", file.toString()}, new PrintStream(stdout), new PrintStream(stderr));
        assertEquals(0, status, stderr.toString());
        assertTrue(stdout.toString().contains("allocation unresolved"), stdout.toString());
        assertTrue(stdout.toString().contains("effect unresolved"), stdout.toString());
    }

    @Test void auditAttributesAgainstTheRequestedRelease() throws Exception {
        Path file = source("ReleaseApi", """
                public class ReleaseApi {
                    static String first(java.util.List<String> input) { return input.getFirst(); }
                }
                """);
        var messages = new ByteArrayOutputStream();
        var errors = new ByteArrayOutputStream();
        int status = Rjc.run(new String[]{"audit", file.toString(), "--target", "21"},
                new PrintStream(messages), new PrintStream(errors));
        assertEquals(0, status, errors.toString());
        errors.reset();
        status = Rjc.run(new String[]{"audit", file.toString(), "--target", "17"},
                new PrintStream(messages), new PrintStream(errors));
        assertEquals(1, status);
        assertTrue(errors.toString().contains("getFirst"), errors.toString());
    }

    @Test void autoPolicyInheritsStrictPackageAnnotationFromParentPackage() throws Exception {
        Path parent = Files.createDirectories(dir.resolve("src/com"));
        Path child = Files.createDirectories(parent.resolve("app"));
        Files.writeString(parent.resolve("package-info.java"), "@dev.rjc.runtime.RjcStrict package com;");
        Path file = child.resolve("Main.java");
        Files.writeString(file, "package com.app; import dev.rjc.runtime.*; public class Main { public static void main(String[] args) { try (RjcOwnedBuffer b = new RjcOwnedBuffer(4)) { RjcConsole.printInt(b.readInt(0)); } } }");
        Path output = dir.resolve("package-classes"); var stdout = new ByteArrayOutputStream(); var stderr = new ByteArrayOutputStream();
        int status = Rjc.run(new String[]{"compile", file.toString(), "--policy", "auto", "--classpath", runtime().toString(), "--out", output.toString()}, new PrintStream(stdout), new PrintStream(stderr));
        assertEquals(0, status, stderr.toString());
        assertTrue(Files.exists(output.resolve("com/app/Main.class")));
    }

    @Test void explicitCompatibilityCannotWeakenStrictSourcePolicy() throws Exception {
        Path file = source("PolicyConflict", "import dev.rjc.runtime.*; @RjcStrict public class PolicyConflict { public static void main(String[] args) { try (RjcOwnedBuffer b = new RjcOwnedBuffer(4)) { RjcConsole.printInt(b.readInt(0)); } } }");
        Path output = dir.resolve("policy-conflict"); var stdout = new ByteArrayOutputStream(); var stderr = new ByteArrayOutputStream();
        int status = Rjc.run(new String[]{"compile", file.toString(), "--policy", "compatibility", "--classpath", runtime().toString(), "--out", output.toString()}, new PrintStream(stdout), new PrintStream(stderr));
        assertNotEquals(0, status);
        assertTrue(stderr.toString().contains("cannot weaken"), stderr.toString());
        assertFalse(Files.exists(output));
    }

    @Test void strictMarkerSurvivesAttributionWithOtherInputFiles() throws Exception {
        Path helper = source("Peer", "final class Peer { static int value() { return 3; } }");
        Path marked = source("Marked", """
                public class Marked {
                    @dev.rjc.runtime.RjcStrict static int value() { return Peer.value(); }
                }
                """);
        Path output = dir.resolve("multi-policy-conflict");
        var errors = new ByteArrayOutputStream();
        int status = Rjc.run(new String[]{"compile", marked.toString(), helper.toString(),
                "--safety", "compatibility", "--out", output.toString()}, System.out, new PrintStream(errors));
        assertEquals(1, status);
        assertTrue(errors.toString().contains("cannot weaken") && errors.toString().contains("Marked.java:2 (method Marked.value())"),
                errors.toString());
        assertFalse(Files.exists(output));
    }

    @Test void deterministicMemoryPolicyRejectsUnresolvedArrayAllocation() throws Exception {
        Path file = source("DeterministicArray", "public class DeterministicArray { public static void main(String[] args) { int[] values = new int[4]; System.out.println(values.length); } }");
        Path output = dir.resolve("deterministic-array"); var stdout = new ByteArrayOutputStream(); var stderr = new ByteArrayOutputStream();
        int status = Rjc.run(new String[]{"compile", file.toString(), "--safety", "compatibility", "--memory", "deterministic", "--out", output.toString()}, new PrintStream(stdout), new PrintStream(stderr));
        assertNotEquals(0, status);
        assertTrue(stderr.toString().contains("deterministic memory requirement unresolved"), stderr.toString());
        assertFalse(Files.exists(output));
    }

    @Test void deterministicMemoryPolicyRejectsUnverifiedCalls() throws Exception {
        Path file = source("DeterministicCall", "public class DeterministicCall { public static void main(String[] args) { work(); } static void work() {} }");
        Path output = dir.resolve("deterministic-call"); var stdout = new ByteArrayOutputStream(); var stderr = new ByteArrayOutputStream();
        int status = Rjc.run(new String[]{"compile", file.toString(), "--memory", "deterministic", "--out", output.toString()}, new PrintStream(stdout), new PrintStream(stderr));
        assertNotEquals(0, status);
        assertTrue(stderr.toString().contains("deterministic memory requirement unresolved: effect"), stderr.toString());
        assertFalse(Files.exists(output));
    }

    @Test void deterministicMemoryIsAnIndependentAxisWithinVerifiedCoverage() throws Exception {
        Path file = source("NoAllocation", "public class NoAllocation { public static void main(String[] args) {} }");
        Path output = dir.resolve("no-allocation"); var stdout = new ByteArrayOutputStream(); var stderr = new ByteArrayOutputStream();
        int status = Rjc.run(new String[]{"compile", file.toString(), "--safety", "compatibility", "--memory", "deterministic", "--optimization", "off", "--classpath", runtime().toString(), "--out", output.toString()}, new PrintStream(stdout), new PrintStream(stderr));
        assertEquals(0, status, stderr.toString());
        assertTrue(Files.exists(output.resolve("NoAllocation.class")));
    }

    @Test void unimplementedOptimizationPresetFailsExplicitly() throws Exception {
        Path file = source("OptimizationPreset", "public class OptimizationPreset { public static void main(String[] args) {} }");
        var stdout = new ByteArrayOutputStream(); var stderr = new ByteArrayOutputStream();
        int status = Rjc.run(new String[]{"check", file.toString(), "--optimization", "aggressive"}, new PrintStream(stdout), new PrintStream(stderr));
        assertEquals(2, status);
        assertTrue(stderr.toString().contains("not implemented yet"), stderr.toString());
    }

    @Test void safetyAliasCannotBeRepeatedWithConflictingValues() throws Exception {
        Path file = source("PolicyAliases", "public class PolicyAliases { public static void main(String[] args) {} }");
        var stdout = new ByteArrayOutputStream(); var stderr = new ByteArrayOutputStream();
        int status = Rjc.run(new String[]{"check", file.toString(), "--policy", "strict", "--safety", "compatibility"}, new PrintStream(stdout), new PrintStream(stderr));
        assertEquals(2, status);
        assertTrue(stderr.toString().contains("Usage:"), stderr.toString());
    }

    private record Result(int status, String out, String err) {}
}
