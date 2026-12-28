package dev.rjc.compiler.nativebridge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The fixed Rust of the compiler (RustSources): formatted as rustfmt formats it, and tested by Rust's own tests. */
class RustSourcesTest {
    private static final Path SOURCES = Path.of(System.getProperty("rjc.projectRoot"), "compiler", "src", "main", "resources",
            "dev", "rjc", "compiler", "nativebridge", "rust");

    @TempDir Path directory;

    @Test void theFilesAreAsRustfmtWritesThem() throws Exception {
        List<String> command = new ArrayList<>(List.of(tool("rustfmt"), "--check", "--config-path", SOURCES.resolve("rustfmt.toml").toString()));
        try (Stream<Path> files = Files.list(SOURCES)) {
            files.filter(file -> file.toString().endsWith(".rs")).sorted().forEach(file -> command.add(file.toString()));
        }
        var run = run(command);
        assertEquals(0, run.status, "run rustfmt in " + SOURCES + ":\n" + run.output);
    }

    /** The helpers, the statuses and the result as the compiler writes them, then helpers_test.rs, under rustc --test. */
    @Test void theHelpersPassTheirRustTests() throws Exception {
        rustTests("helpers", "#![allow(dead_code, non_camel_case_types)]\n" + RustRegionSource.FAULTS + RustRegionSource.TEXT + RustRegionSource.VIEW
                + RustRegionSource.ARRAYS + RustRegionSource.CLEAR_UPPER + RustRegionSource.SEARCH + RustSources.text("format_count"));
    }

    /** prelude.rs names two positions of the list of exceptions. */
    @Test void theKindsInRustAreThoseOfThrown() {
        assertTrue(RustRegionSource.FAULTS.contains("const RJC_KIND_PANIC: u8 = " + dev.rjc.runtime.bridge.Thrown.PANIC.ordinal() + ";"));
        assertTrue(RustRegionSource.FAULTS.contains("const RJC_KIND_ERR: u8 = " + dev.rjc.runtime.bridge.Thrown.ERR.ordinal() + ";"));
    }

    /** The allocator, which is also that of the test program; checked as a debug build. */
    @Test void theAllocatorPassesItsRustTests() throws Exception {
        rustTests("small_blocks", RustSources.text("small_blocks"));
    }

    /** From the version whose std was read, and on Windows only. */
    @Test void theAllocatorIsUsedWhereItWasChecked() {
        var windows = dev.rjc.runtime.bridge.NativeTarget.WINDOWS_X64;
        assertTrue(SmallBlocks.usedFor(windows, new RustToolchain.Version("1.94.1", "")));
        assertTrue(SmallBlocks.usedFor(windows, new RustToolchain.Version("1.100.0", "")));
        assertTrue(!SmallBlocks.usedFor(windows, new RustToolchain.Version("1.94.0", "")));
        assertTrue(!SmallBlocks.usedFor(dev.rjc.runtime.bridge.NativeTarget.LINUX_X64, new RustToolchain.Version("1.94.1", "")));
    }

    private void rustTests(String name, String code) throws Exception {
        String tests;
        try (var in = RustSourcesTest.class.getResourceAsStream("rust/" + name + "_test.rs")) {
            tests = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        Path file = Files.writeString(directory.resolve(name + ".rs"), code + tests);
        Path binary = directory.resolve(name + (System.getProperty("os.name").startsWith("Windows") ? ".exe" : ""));
        var compiled = run(List.of(tool("rustc"), "--edition", "2021", "--test", "-D", "warnings", "-o", binary.toString(), file.toString()));
        assertEquals(0, compiled.status, compiled.output);
        var tested = run(List.of(binary.toString(), "--test-threads=1"));
        assertEquals(0, tested.status, tested.output);
        assertTrue(tested.output.contains("test result: ok"), tested.output);
    }

    /** Clippy finds nothing in the fixed Rust, the JNI parts included. Skipped where the toolchain has no clippy. */
    @Test void clippyFindsNothing() throws Exception {
        String clippy = tool("clippy-driver");
        org.junit.jupiter.api.Assumptions.assumeTrue(Files.exists(Path.of(clippy)), "no clippy-driver beside rustc");
        String source = "#![allow(dead_code)]\n" + RustRegionSource.FAULTS + RustRegionSource.TEXT + RustRegionSource.VIEW + RustRegionSource.ARRAYS
                + RustRegionSource.CLEAR_UPPER + RustRegionSource.SEARCH + RustSources.text("format_count") + RustRegionSource.TRY + RustSources.text("text_join") + RustSources.text("jni_env") + RustSources.faultText("") + RustSources.thrownClasses() + RustSources.text("jni_result")
                + RustSources.text("jni_pin") + RustSources.text("stack") + RustSources.text("java_call") + RustSources.text("small_blocks");
        Path file = Files.writeString(directory.resolve("fixed.rs"), source);
        var linted = run(List.of(clippy, "--edition", "2021", "--crate-type", "lib", "--emit=metadata", "-D", "warnings",
                "-o", directory.resolve("fixed.rmeta").toString(), file.toString()));
        assertEquals(0, linted.status, linted.output);
    }

    /** Every status of NativeSignature has a constant, and the Rust uses no other. */
    @Test void theStatusesHaveOneDefinition() throws Exception {
        String statuses = RustSources.statuses();
        for (var field : dev.rjc.runtime.bridge.NativeSignature.class.getFields()) {
            if (field.getName().startsWith("STATUS_")) assertTrue(statuses.contains("const RJC_" + field.getName() + ": i64 = " + field.getLong(null) + ";"));
        }
        try (Stream<Path> files = Files.list(SOURCES)) {
            for (Path file : files.filter(file -> file.toString().endsWith(".rs")).toList()) {
                var used = java.util.regex.Pattern.compile("RJC_STATUS_\\w+").matcher(Files.readString(file));
                while (used.find()) assertTrue(statuses.contains("const " + used.group() + ":"), file + " uses " + used.group());
            }
        }
    }

    private record Run(int status, String output) {}

    private static Run run(List<String> command) throws IOException, InterruptedException {
        var process = new ProcessBuilder(command).redirectErrorStream(true).start();
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        return new Run(process.waitFor(), output);
    }

    /** rustc of the build (rjc.rustc), else that of the stable toolchain; rustfmt beside it. */
    private static String tool(String name) throws IOException, InterruptedException {
        String rustc = System.getProperty("rjc.rustc", "");
        if (rustc.isBlank()) rustc = run(List.of("rustup", "which", "--toolchain", "stable", "rustc")).output.strip();
        if (name.equals("rustc")) return rustc;
        Path beside = Path.of(rustc).resolveSibling(name + (rustc.endsWith(".exe") ? ".exe" : ""));
        return Files.exists(beside) ? beside.toString() : name;
    }
}
