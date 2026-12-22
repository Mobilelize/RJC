package dev.rjc.compiler.nativebridge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import dev.rjc.runtime.bridge.NativeTarget;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Profile-guided builds: a training JAR writes profiles when it runs, and a JAR built with the merged profile gives the same
 * results; guarantees hold for both, also one on optimized code. The spark demo's measurement is benchmarks/current/pgo_sparks.py.
 */
class ProfileGuidedBuildTest {
    @TempDir Path directory;

    private static final String KERNEL = """
            package demo;
            import dev.rjc.runtime.Guarantee;
            public final class Kernel {
                @Guarantee(value = {Guarantee.Property.NO_IO, Guarantee.Property.NO_ALLOCATION}, stage = Guarantee.Stage.OPTIMIZED)
                public static long run(int n) {
                    long sum = 0;
                    for (int i = 0; i < n; i++) {
                        if (i % 7 == 0) sum += i * 3L; else sum -= 1;
                    }
                    return sum;
                }
            }
            """;

    private static final String APP = """
            package demo;
            public final class App {
                public static void main(String[] args) {
                    long total = 0;
                    for (int round = 0; round < 2000; round++) total += Kernel.run(1000 + round);
                    System.out.println(total);
                }
            }
            """;

    private Path build(String name, NativeJarPackager.Profile profile) throws Exception {
        assumeFalse(Boolean.getBoolean("rjc.skipNative"), "native execution skipped by -PrjcSkipNative=true");
        var host = NativeTarget.detect(System.getProperty("os.name"), System.getProperty("os.arch")).orElseThrow();
        Path sources = Files.createDirectories(directory.resolve("src").resolve(name));
        Path source = Files.writeString(sources.resolve("Kernel.java"), KERNEL);
        Path app = Files.writeString(sources.resolve("App.java"), APP);
        return NativeJarPackager.build(source, directory.resolve(name), System.getProperty("rjc.rustc", ""), List.of(host), "demo.App",
                false, List.of(), List.of(app), NativeJarPackager.FFM, JniBoundary.RELEASE, ScopeConfig.standard(), null, profile);
    }

    private static String run(Path jar) throws IOException, InterruptedException {
        String java = ProcessHandle.current().info().command().orElse("java");
        var process = new ProcessBuilder(java, "--enable-native-access=ALL-UNNAMED", "-jar", jar.toString()).redirectErrorStream(true).start();
        String printed = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertEquals(0, process.waitFor(), printed);
        return printed.strip();
    }

    @Test
    void aTrainingRunWritesAProfileThatTheNextBuildUses() throws Exception {
        Path profiles = Files.createDirectories(directory.resolve("profiles"));
        Path training = build("training", NativeJarPackager.Profile.of(profiles, null));
        String expected = run(build("plain", NativeJarPackager.Profile.NONE));
        assertEquals(expected, run(training));
        List<Path> written;
        try (Stream<Path> files = Files.list(profiles)) {
            written = files.filter(file -> file.toString().endsWith(".profraw")).toList();
        }
        assertTrue(!written.isEmpty(), "the training run wrote no profile");

        String rustc = System.getProperty("rjc.rustc", "");
        if (rustc.isBlank()) {
            // As the packager finds it.
            var which = new ProcessBuilder("rustup", "which", "--toolchain", "stable", "rustc").start();
            rustc = new String(which.getInputStream().readAllBytes(), StandardCharsets.UTF_8).strip();
            assumeTrue(which.waitFor() == 0 && !rustc.isBlank(), "no rustc");
        }
        var sysroot = new ProcessBuilder(rustc, "--print", "sysroot").start();
        Path tools = Path.of(new String(sysroot.getInputStream().readAllBytes(), StandardCharsets.UTF_8).strip(), "lib", "rustlib");
        Path profdata;
        try (Stream<Path> found = Files.walk(tools, 3)) {
            profdata = found.filter(file -> file.getFileName().toString().matches("llvm-profdata(\\.exe)?")).findFirst().orElse(null);
        }
        assumeTrue(profdata != null, "llvm-profdata is not installed: rustup component add llvm-tools");
        Path merged = directory.resolve("kernel.profdata");
        var command = new ArrayList<>(List.of(profdata.toString(), "merge", "-o", merged.toString()));
        written.forEach(file -> command.add(file.toString()));
        assertEquals(0, new ProcessBuilder(command).inheritIO().start().waitFor());
        assertEquals(expected, run(build("guided", NativeJarPackager.Profile.of(null, merged))));
    }

    @Test
    void refusesBothOrAMissingProfile() {
        assertThrows(IllegalArgumentException.class, () -> NativeJarPackager.Profile.of(directory, directory.resolve("a.profdata")));
        var missing = assertThrows(IllegalArgumentException.class, () -> NativeJarPackager.Profile.of(null, directory.resolve("none.profdata")));
        assertTrue(missing.getMessage().contains("llvm-profdata merge"), missing::getMessage);
    }

    @Test
    void aProfileIsKeyedByItsContents() throws Exception {
        Path profile = Files.writeString(directory.resolve("p.profdata"), "one");
        var first = NativeJarPackager.Profile.of(null, profile);
        Files.writeString(profile, "two");
        var second = NativeJarPackager.Profile.of(null, profile);
        assertEquals(first.arguments(), second.arguments());
        assertTrue(!first.key().equals(second.key()));
    }
}
