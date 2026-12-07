package dev.rjc.compiler.nativebridge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import dev.rjc.runtime.NativeTarget;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Compiles each example with rustc, packages it without a JVM fallback, and compares the packaged
 * run with plain javac output. This is the local gate's evidence that generated native code runs;
 * tests that only inspect generated Rust text do not provide it.
 *
 * A missing Rust toolchain fails the test. {@code -PrjcSkipNative=true} skips it visibly.
 */
class NativeExecutionTest {
    private static final Path EXAMPLES = Path.of(System.getProperty("rjc.projectRoot"), "examples", "native-jar", "demo", "nativejar");

    record Example(String source, String main, List<String> helpers, List<String> application, boolean allocates) {
        @Override public String toString() { return source; }
    }

    static Stream<Example> examples() {
        return Stream.of(
                new Example("PrimitiveFamily.java", "demo.nativejar.PrimitiveFamilyApp", List.of(),
                        List.of("PrimitiveFamilyApp.java"), true),
                new Example("Arithmetic.java", "demo.nativejar.App", List.of("BatchMath.java", "Point.java", "TaggedPoint.java"),
                        List.of("App.java"), true),
                new Example("MixedBoundary.java", "demo.nativejar.MixedBoundaryApp", List.of(),
                        List.of("MixedBoundaryApp.java"), false));
    }

    @ParameterizedTest
    @MethodSource("examples")
    void packagedNativeRunMatchesPlainJava(Example example, @TempDir Path directory) throws Exception {
        assumeFalse(Boolean.getBoolean("rjc.skipNative"), "native execution skipped by -PrjcSkipNative=true");
        var host = NativeTarget.detect(System.getProperty("os.name"), System.getProperty("os.arch")).orElseThrow();
        Path source = EXAMPLES.resolve(example.source());
        List<Path> helpers = example.helpers().stream().map(EXAMPLES::resolve).toList();
        List<Path> application = example.application().stream().map(EXAMPLES::resolve).toList();

        Path plain = Files.createDirectory(directory.resolve("plain"));
        String runtime = Path.of(dev.rjc.runtime.Jvm.class.getProtectionDomain().getCodeSource().getLocation().toURI()).toString();
        var javac = new ArrayList<>(List.of(tool("javac"), "-cp", runtime, "-d", plain.toString(), source.toString()));
        helpers.forEach(path -> javac.add(path.toString()));
        application.forEach(path -> javac.add(path.toString()));
        run(directory, 0, javac);
        String expected = run(directory, 0, List.of(tool("java"), "-Xverify:all", "-cp", plain + java.io.File.pathSeparator + runtime, example.main()));
        assertFalse(expected.isBlank(), "the example must report its own checks");

        Path jar = NativeJarPackager.build(source, directory.resolve("packaged"), System.getProperty("rjc.rustc", ""),
                List.of(host), example.main(), false, helpers, application);
        try (var packaged = new java.util.jar.JarFile(jar.toFile())) {
            assertTrue(packaged.stream().anyMatch(entry -> entry.getName().endsWith(host.libraryName())),
                    "the JAR must contain the host native library");
        }
        // There is no JVM fallback, so a native library that fails to load fails this run.
        assertEquals(expected, run(directory, 0, List.of(tool("java"), "--enable-native-access=ALL-UNNAMED", "-Xverify:all",
                "-jar", jar.toString())));
        // Without a native memory budget an allocating kernel fails. It does not run the authored Java body.
        var starved = List.of(tool("java"), "--enable-native-access=ALL-UNNAMED", "-Drjc.native.memoryBudgetBytes=0",
                "-jar", jar.toString());
        if (example.allocates()) {
            assertTrue(run(directory, 1, starved).contains("java.lang.OutOfMemoryError: RJC native memory budget exceeded"));
        } else {
            assertEquals(expected, run(directory, 0, starved));
        }
    }

    private static String tool(String name) {
        return Path.of(System.getProperty("java.home"), "bin", name).toString();
    }

    private static String run(Path directory, int status, List<String> command) throws IOException, InterruptedException {
        Path log = Files.createTempFile(directory, "process-", ".txt");
        var process = new ProcessBuilder(command).redirectErrorStream(true).redirectOutput(log.toFile()).start();
        if (!process.waitFor(5, TimeUnit.MINUTES)) {
            process.destroyForcibly();
            throw new AssertionError("timed out: " + command);
        }
        String output = Files.readString(log, StandardCharsets.UTF_8);
        assertEquals(status, process.exitValue(), () -> command + "\n" + output);
        return output;
    }
}
