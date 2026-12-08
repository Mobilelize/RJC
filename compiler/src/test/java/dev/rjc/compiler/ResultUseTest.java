package dev.rjc.compiler;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class ResultUseTest {
    @TempDir Path dir;

    @Test void rejectsDirectAndAdaptedDiscardsWithoutPublishing() throws Exception {
        Path source = source("Discard", """
                import dev.rjc.runtime.RjcMustUse;
                class Discard {
                    @RjcMustUse static int result() { return 1; }
                    static void use(int key) {
                        result();
                        for (int i = 0; i < 1; result(), i++) {}
                        switch (key) { default -> result(); }
                        Runnable lambda = () -> result();
                        Runnable block = () -> { result(); };
                        Runnable reference = Discard::result;
                        Object intersection = (Runnable & java.io.Serializable) Discard::result;
                    }
                }
                """);
        Path output = Files.createDirectory(dir.resolve("discarded"));
        Result rejected = compile(source, output, "require", runtimeClasspath());
        assertEquals(1, rejected.status(), rejected.errors());
        assertEquals(7, rejected.errors().lines().filter(line -> line.contains("discarded @RjcMustUse")).count(),
                rejected.errors());
        try (var entries = Files.list(output)) {
            assertEquals(0, entries.count());
        }
        Result compatible = compile(source, output, "off", runtimeClasspath());
        assertEquals(0, compatible.status(), compatible.errors());
        assertTrue(Files.exists(output.resolve("Discard.class")));
    }

    @Test void acceptsConsumedCallsAndLeavesExceptionsToJava() throws Exception {
        Path source = source("Consumed", """
                import dev.rjc.runtime.RjcMustUse;
                import java.util.function.IntSupplier;
                public class Consumed {
                    @RjcMustUse static int result(int value) { return value; }
                    @RjcMustUse static boolean enabled() { return true; }
                    static int result() { return 0; }
                    static int forward() { return result(7); }
                    public static void main(String[] args) {
                        result();
                        IntSupplier lambda = () -> result(3);
                        java.util.function.IntUnaryOperator reference = Consumed::result;
                        int value = switch (args.length) { default -> result(10); };
                        switch ((Object) args) {
                            case String[] names when enabled() -> {}
                            default -> throw new AssertionError();
                        }
                        try {
                            System.out.println(value + reference.applyAsInt(22) + lambda.getAsInt() + forward());
                            throw new IllegalStateException("ordinary exception");
                        } catch (IllegalStateException e) {
                            System.out.println(e.getMessage());
                        }
                    }
                }
                """);
        Path output = dir.resolve("consumed");
        Result result = compile(source, output, "require", runtimeClasspath());
        assertEquals(0, result.status(), result.errors());
        Process process = new ProcessBuilder("java", "-Xverify:all", "-cp", output.toString(), "Consumed")
                .redirectErrorStream(true).start();
        String text = new String(process.getInputStream().readAllBytes());
        assertEquals(0, process.waitFor(), text);
        assertEquals(List.of("42", "ordinary exception"), text.lines().toList());
    }

    @Test void readsContractsFromCompiledDependencies() throws Exception {
        Path library = source("Library", """
                import dev.rjc.runtime.RjcMustUse;
                public class Library {
                    @RjcMustUse public static String resolve() { return "resolved"; }
                }
                """);
        Path libraryOutput = dir.resolve("library");
        Result compiled = compile(library, libraryOutput, "off", runtimeClasspath());
        assertEquals(0, compiled.status(), compiled.errors());
        Files.delete(library);
        Path caller = source("Caller", "class Caller { void discard() { Library.resolve(); } }");
        var errors = new ByteArrayOutputStream();
        int status = Rjc.run(new String[]{"check", caller.toString(), "--result-use", "require",
                "--classpath", runtimeClasspath() + File.pathSeparator + libraryOutput}, System.out, new PrintStream(errors));
        assertEquals(1, status);
        assertTrue(errors.toString().contains("discarded @RjcMustUse result from Library.resolve()"), errors.toString());
    }

    @Test void rejectsContractsOnVoidMethods() throws Exception {
        Path source = source("Invalid", """
                class Invalid { @dev.rjc.runtime.RjcMustUse static void nothing() {} }
                """);
        var result = compile(source, dir.resolve("invalid"), "require", runtimeClasspath());
        assertEquals(1, result.status(), result.errors());
        assertTrue(result.errors().contains("requires a value-returning method"), result.errors());
    }

    @Test void recognizesTheStandardOutcomeTypesFromTheRuntime() throws Exception {
        Path source = source("IgnoredOutcome", """
                import dev.rjc.runtime.*;
                import dev.rjc.rust.core.option.Option;
                import dev.rjc.rust.core.result.Result;
                class IgnoredOutcome {
                    void discard() {
                        Result.ok(1);
                        Option.some(1).map(x -> x * 2);
                    }
                }
                """);
        Result rejected = compile(source, dir.resolve("ignored-outcome"), "require", runtimeClasspath());
        assertEquals(1, rejected.status(), rejected.errors());
        assertTrue(rejected.errors().contains("discarded @RjcMustUse result of type dev.rjc.rust.core.result.Result"), rejected.errors());
        assertTrue(rejected.errors().contains("discarded @RjcMustUse result of type dev.rjc.rust.core.option.Option"), rejected.errors());
    }

    @Test void auditReportsKnownOutcomeFactoriesAndRetainsCallUncertainty() throws Exception {
        Path source = source("OutcomeAudit", """
                import dev.rjc.runtime.*;
                import dev.rjc.rust.core.option.Option;
                import dev.rjc.rust.core.result.Result;
                class OutcomeAudit {
                    static String ok(int value) { return Integer.toString(value); }
                    void create() {
                        Result.ok(1000);
                        Result.err("failure");
                        Option.some(1001);
                        Option.none();
                        ok(1);
                    }
                }
                """);
        var output = new ByteArrayOutputStream();
        var errors = new ByteArrayOutputStream();
        int status = Rjc.run(new String[]{"audit", source.toString(), "--classpath", runtimeClasspath()},
                new PrintStream(output), new PrintStream(errors));
        assertEquals(0, status, errors.toString());
        String report = output.toString();
        for (String variant : List.of("Result.Ok", "Result.Err", "Option.Some", "Option.None")) {
            assertTrue(report.contains("RJC outcome " + variant + " uses a managed record"), report);
        }
        assertTrue(report.contains("boxing allocation unknown"), report);
        assertTrue(report.contains("unknown call effects"), report);
        assertEquals(4, report.lines().filter(line -> line.contains("RJC outcome")).count(), report);
    }

    @Test void checksMarkedTypesUsingTheAttributedResultOfAnInvocation() throws Exception {
        Path source = source("Outcomes", """
                import dev.rjc.runtime.RjcMustUse;
                class Outcomes {
                    @RjcMustUse record Outcome(int value) {}
                    static Outcome produce() { return new Outcome(1); }
                    static <T> T identity(T value) { return value; }
                    static void discard() {
                        produce();
                        identity(new Outcome(2));
                        new Outcome(3);
                        Runnable constructor = () -> new Outcome(4);
                        java.util.function.IntConsumer reference = Outcome::new;
                        Runnable method = Outcomes::produce;
                        java.util.function.Supplier<Outcome> accepted = Outcomes::produce;
                    }
                }
                """);
        var result = compile(source, dir.resolve("outcomes"), "require", runtimeClasspath());
        assertEquals(1, result.status(), result.errors());
        assertEquals(6, result.errors().lines().filter(line -> line.contains(
                "discarded @RjcMustUse result of type Outcomes.Outcome")).count(), result.errors());
    }

    private Path source(String name, String text) throws Exception {
        return Files.writeString(dir.resolve(name + ".java"), text);
    }

    private static String runtimeClasspath() throws Exception {
        return Path.of(dev.rjc.runtime.RjcMustUse.class.getProtectionDomain().getCodeSource().getLocation().toURI()).toString();
    }

    private static Result compile(Path source, Path output, String policy, String classpath) {
        var errors = new ByteArrayOutputStream();
        var messages = new ByteArrayOutputStream();
        String[] args = {"compile", source.toString(), "--result-use", policy, "--classpath", classpath,
                "--target", "21", "--out", output.toString()};
        return new Result(Rjc.run(args, new PrintStream(messages), new PrintStream(errors)), errors.toString());
    }

    private record Result(int status, String errors) {}
}
