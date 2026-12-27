package dev.rjc.gradle;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import org.gradle.testkit.runner.BuildResult;
import org.gradle.testkit.runner.GradleRunner;
import org.gradle.testkit.runner.TaskOutcome;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Builds projects outside of this one, which get the plugin and the compiler from a Maven repository in a folder. */
class RjcPluginTest {
    private static final String RECEIPT = """
            Total: 24.75
            Line[price=250, count=3, total=750]
            1238 2375
            true false 2
            4 1""";

    @TempDir Path directory;

    private Path write(String name, String text) throws IOException {
        Path file = directory.resolve(name);
        Files.createDirectories(file.getParent());
        return Files.writeString(file, text);
    }

    private GradleRunner gradle(String... arguments) throws IOException {
        write("gradle.properties", "org.gradle.jvmargs=-Xmx384m -Dfile.encoding=UTF-8\norg.gradle.configuration-cache=true\n");
        var all = new ArrayList<>(List.of(arguments));
        all.addAll(List.of("--offline", "--stacktrace"));
        var environment = new HashMap<>(System.getenv());
        environment.put("GRADLE_RO_DEP_CACHE", System.getProperty("rjc.dependencyCache"));
        return GradleRunner.create().withProjectDir(directory.toFile()).withArguments(all).withEnvironment(environment)
                .withGradleInstallation(new File(System.getProperty("rjc.gradle")));
    }

    private void settings(String rest) throws IOException {
        String repositories = "repositories { maven { url = uri('" + Path.of(System.getProperty("rjc.repository")).toUri() + "') }; mavenCentral() }";
        write("settings.gradle", "pluginManagement { " + repositories + "\n plugins { id 'dev.rjc' version '" + System.getProperty("rjc.version") + "' } }\n"
                + "dependencyResolutionManagement { " + repositories + " }\n" + rest);
    }

    private static TaskOutcome outcome(BuildResult result, String task) { return result.task(task).getOutcome(); }

    private static String run(String... command) throws Exception {
        var process = new ProcessBuilder(command).redirectErrorStream(true).start();
        String text = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8).replace("\r", "").strip();
        assertEquals(0, process.waitFor(), text);
        return text;
    }

    @Test void theExampleRunsFromGradleAndFromItsJar() throws Exception {
        Path example = Path.of(System.getProperty("rjc.example"));
        for (String folder : List.of("src", "build.gradle")) {
            try (var files = Files.walk(example.resolve(folder))) {
                for (Path file : files.filter(Files::isRegularFile).toList()) write(example.relativize(file).toString(), Files.readString(file));
            }
        }
        settings("rootProject.name = 'shop'\n");
        var first = gradle("run", "installDist", "-q").build();
        assertEquals(RECEIPT, first.getOutput().replace("\r", "").strip());

        // The JAR alone, as another project would use it.
        String java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        Path installed = directory.resolve("build/install/shop/lib");
        try (var jars = Files.list(installed)) {
            assertEquals(List.of("shop.jar"), jars.map(jar -> jar.getFileName().toString()).toList());
        }
        assertEquals(RECEIPT, run(java, "--enable-native-access=ALL-UNNAMED", "-cp", installed.resolve("shop.jar").toString(), "demo.shop.Shop"));

        var second = gradle("jar").build();
        assertEquals(TaskOutcome.UP_TO_DATE, outcome(second, ":rjcBuild"));
        assertEquals(TaskOutcome.UP_TO_DATE, outcome(second, ":jar"));
        assertTrue(second.getOutput().contains("Configuration cache entry reused") || second.getOutput().contains("Configuration cache entry stored"), second.getOutput());

        // A module of a Rust file is an input, though Java never sees it. A mistake has the place in the user's file.
        write("src/main/rjc/demo/shop/digits.rs", "pub fn of(code: &str) -> impl Iterator<Item = u32> + '_ { code.chars().filter_map(|c| c.to_digit(10)).map(|d| 9 - d) }\n");
        write("src/main/rjc/demo/shop/Prices.java", Files.readString(directory.resolve("src/main/rjc/demo/shop/Prices.java")).replace("(long) price * count", "new Object().hashCode()"));
        var failed = gradle("run").buildAndFail();
        assertEquals(TaskOutcome.FAILED, outcome(failed, ":rjcBuild"));
        assertTrue(failed.getOutput().contains("Prices.java:16: "), failed.getOutput());
    }

    /** What an IDE reads: the native sources as Java, with those of the Rust files, before anything is built. */
    @Test void anIdeSeesTheNativeCodeAsSources() throws Exception {
        settings("rootProject.name = 'ide'\n");
        write("build.gradle", """
                plugins { id 'java-library'; id 'dev.rjc'; id 'eclipse' }
                java { withSourcesJar() }
                def path = sourceSets.main.compileClasspath
                def output = sourceSets.rjc.output.classesDirs
                def folders = sourceSets.rjc.java.sourceDirectories
                tasks.register('shows') { doLast {
                    println "module ${path.files.containsAll(output.files)}"
                    println "folders ${folders.files*.name}"
                } }
                """);
        write("src/main/rjc/tools/physics.rs", "/// The way of a fall.\npub fn fall(seconds: f64) -> f64 { 4.905 * seconds * seconds }\n");
        write("src/main/rjc/tools/broken.rs", "pub fn broken(");
        write("src/main/rjc/tools/Twice.java", "package tools;\npublic final class Twice { public static double fall(double s) { return 2 * Physics.fall(s); } }\n");
        var read = gradle("shows", "-Didea.sync.active=true").build();
        assertTrue(read.getOutput().contains("module true"), read.getOutput());
        assertTrue(read.getOutput().contains("folders [rjc, rjc]"), read.getOutput());
        assertTrue(read.getOutput().contains("broken.rs"), read.getOutput());
        assertEquals(TaskOutcome.SUCCESS, outcome(read, ":rjcSources"));
        assertEquals(null, read.task(":rjcBuild"));
        String physics = Files.readString(directory.resolve("build/generated/sources/rjc/tools/Physics.java"));
        assertTrue(physics.contains("    /** The way of a fall. */\n    public static double fall(double seconds) {"), physics);

        Files.delete(directory.resolve("src/main/rjc/tools/broken.rs"));
        var compiled = gradle("compileRjcJava", "sourcesJar", "eclipseClasspath", "shows").build();
        assertTrue(compiled.getOutput().contains("module false"), compiled.getOutput());
        assertTrue(Files.readString(directory.resolve(".classpath")).contains("src/main/rjc"));
        try (var jar = new java.util.jar.JarFile(directory.resolve("build/libs/ide-sources.jar").toFile())) {
            for (String name : List.of("tools/Physics.java", "tools/physics.rs", "tools/Twice.java")) assertTrue(jar.getEntry(name) != null, name);
        }
    }

    @Test void aProjectUsesTheNativeCodeOfAnother() throws Exception {
        settings("include 'maths', 'app', 'plain'\n");
        write("maths/build.gradle", "plugins { id 'java-library'; id 'dev.rjc' }\njava { toolchain { languageVersion = JavaLanguageVersion.of(22) } }\ntasks.compileJava { options.release = 17 }\n");
        write("maths/src/main/rjc/maths/Powers.java", "package maths;\npublic final class Powers { public static long square(long x) { return x * x; } }\n");
        write("app/build.gradle", "plugins { id 'application'; id 'dev.rjc' }\ndependencies { rjcImplementation project(':maths') }\napplication { mainClass = 'app.Main' }\n");
        write("app/src/main/rjc/app/Sums.java", "package app;\nimport maths.Powers;\npublic final class Sums {\n  public static long squares(int n) { long sum = 0; for (int i = 1; i <= n; i++) sum += Powers.square(i); return sum; }\n}\n");
        write("app/src/main/java/app/Main.java", "package app;\npublic final class Main { public static void main(String[] a) { System.out.println(Sums.squares(10) + \" \" + maths.Powers.square(9)); } }\n");
        // No native code of its own: the plugin does nothing.
        write("plain/build.gradle", "plugins { id 'java-library'; id 'dev.rjc' }\ndependencies { implementation project(':maths') }\n");
        write("plain/src/main/java/plain/Plain.java", "package plain;\npublic final class Plain { public static long nine() { return maths.Powers.square(3); } }\n");
        var result = gradle(":app:run", ":plain:jar").build();
        assertTrue(result.getOutput().contains("385 81"), result.getOutput());
        assertEquals(TaskOutcome.NO_SOURCE, outcome(result, ":plain:rjcBuild"));
        assertEquals(TaskOutcome.SUCCESS, outcome(result, ":plain:jar"));
        assertFalse(result.getOutput().contains("restricted method"), result.getOutput());
    }
}
