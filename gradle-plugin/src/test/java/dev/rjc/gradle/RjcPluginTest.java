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
import java.util.Arrays;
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

    private static final String HOST = "\nrjc { targets = ['host'] }\n";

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
        // The JAR is for all systems unless the project says otherwise, and running it builds for this computer only.
        String packing = gradle("jar", "--dry-run").build().getOutput(), running = gradle("run", "--dry-run").build().getOutput();
        assertTrue(packing.contains(":rjcBuildTargets SKIPPED"), packing);
        assertTrue(running.contains(":rjcBuild SKIPPED") && !running.contains("rjcBuildTargets"), running);
        // Building for the others needs a download, which the gate does not do.
        Files.writeString(directory.resolve("build.gradle"), Files.readString(directory.resolve("build.gradle")) + HOST);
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

    /**
     * A project that is held at Gradle 8 and Java 17, on a computer whose newer Java Gradle does not find: it must say what to do, and
     * work once there is one. Only where such a Gradle was installed before: it is not downloaded.
     */
    @Test void aProjectOnGradle8AndJava17() throws Exception {
        String old = System.getProperty("rjc.oldGradle", "");
        org.junit.jupiter.api.Assumptions.assumeFalse(old.isEmpty(), "no Gradle 8 on this computer");
        settings("rootProject.name = 'held'\n");
        // The libraries of the compiler as files: this Gradle cannot read what the other one keeps of repositories.
        write("build.gradle", "plugins { id 'application'; id 'dev.rjc' }\ndependencies { rjcCompiler files(" + Arrays.stream(System.getProperty("rjc.compiler").split(File.pathSeparator))
                .map(file -> "'" + file.replace('\\', '/') + "'").collect(java.util.stream.Collectors.joining(", ")) + ") }\napplication { mainClass = 'held.Main' }\n" + HOST);
        write("src/main/rjc/held/Sums.java", "package held;\npublic final class Sums { public static long twice(long x) { return 2 * x; } }\n");
        write("src/main/java/held/Main.java", "package held;\npublic final class Main { public static void main(String[] a) { System.out.println(Sums.twice(21) + \" on \" + Runtime.version().feature()); } }\n");
        Path home = directory.resolve("rjc-home");
        String[] arguments = {"run", "-Drjc.home=" + home, "-Porg.gradle.java.installations.auto-detect=false", "-Porg.gradle.java.installations.auto-download=false"};
        var none = held(old, arguments).buildAndFail();
        assertTrue(none.getOutput().contains("RJC's compiler needs Java 22 or later") && none.getOutput().contains("installJava = true"), none.getOutput());

        // One that the user has installed beside the project's. JavaInstallTest has that of RJC.
        arguments = Arrays.copyOf(arguments, arguments.length + 1);
        arguments[arguments.length - 1] = "-Porg.gradle.java.installations.paths=" + System.getProperty("java.home");
        for (int time = 0; time < 2; time++) {
            var result = held(old, arguments).build();
            assertTrue(result.getOutput().contains("42 on 17"), result.getOutput());
            if (time == 1) assertEquals(TaskOutcome.UP_TO_DATE, outcome(result, ":rjcBuild"));
        }
    }

    private GradleRunner held(String gradle, String... arguments) throws IOException {
        var runner = gradle(arguments).withGradleInstallation(new File(gradle));
        var environment = new HashMap<>(runner.getEnvironment());
        environment.put("JAVA_HOME", System.getProperty("rjc.java17Home"));
        write("gradle.properties", Files.readString(directory.resolve("gradle.properties")) + "org.gradle.java.home=" + System.getProperty("rjc.java17Home").replace('\\', '/') + "\n");
        return runner.withEnvironment(environment);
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
                    println "runtime ${path.files.any { it.name.startsWith('runtime-') }}"
                    println "folders ${folders.files*.name}"
                } }
                """);
        write("src/main/rjc/tools/physics.rs", "/// The way of a fall.\npub fn fall(seconds: f64) -> f64 { 4.905 * seconds * seconds }\n");
        write("src/main/rjc/tools/broken.rs", "pub fn broken(");
        write("src/main/rjc/tools/Twice.java", "package tools;\npublic final class Twice { public static double fall(double s) { return 2 * Physics.fall(s); } }\n");
        var read = gradle("shows", "-Didea.sync.active=true").build();
        assertTrue(read.getOutput().contains("module true"), read.getOutput());
        // Without it an IDE cannot resolve NativeObject in ordinary code that uses a native object.
        assertTrue(read.getOutput().contains("runtime true"), read.getOutput());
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
        write("maths/build.gradle", "plugins { id 'java-library'; id 'dev.rjc' }\njava { toolchain { languageVersion = JavaLanguageVersion.of(22) } }\ntasks.compileJava { options.release = 17 }\n" + HOST);
        write("maths/src/main/rjc/maths/Powers.java", "package maths;\npublic final class Powers { public static long square(long x) { return x * x; } }\n");
        write("app/build.gradle", "plugins { id 'application'; id 'dev.rjc' }\ndependencies { rjcImplementation project(':maths') }\napplication { mainClass = 'app.Main' }\n" + HOST);
        write("app/src/main/rjc/app/Sums.java", "package app;\nimport maths.Powers;\npublic final class Sums {\n  public static long squares(int n) { long sum = 0; for (int i = 1; i <= n; i++) sum += Powers.square(i); return sum; }\n}\n");
        write("app/src/main/java/app/Main.java", "package app;\npublic final class Main { public static void main(String[] a) { System.out.println(Sums.squares(10) + \" \" + maths.Powers.square(9)); } }\n");
        // No native code of its own: the plugin does nothing.
        write("plain/build.gradle", "plugins { id 'java-library'; id 'dev.rjc' }\ndependencies { implementation project(':maths') }\n" + HOST);
        write("plain/src/main/java/plain/Plain.java", "package plain;\npublic final class Plain { public static long nine() { return maths.Powers.square(3); } }\n");
        var result = gradle(":app:run", ":plain:jar").build();
        assertTrue(result.getOutput().contains("385 81"), result.getOutput());
        assertEquals(TaskOutcome.NO_SOURCE, outcome(result, ":plain:rjcBuild"));
        assertEquals(TaskOutcome.SUCCESS, outcome(result, ":plain:jar"));
        assertFalse(result.getOutput().contains("restricted method"), result.getOutput());
    }

    /** src/test/rjc: native code that only the tests have, and that calls the native code of the project. */
    @Test void testsHaveNativeCodeOfTheirOwn() throws Exception {
        settings("include 'app', 'only'\n");
        // No test library is needed for that: a program with the class path of the tests stands for one.
        String build = "plugins { id 'java-library'; id 'dev.rjc' }\n" + HOST
                + "tasks.register('checks', JavaExec) { classpath = sourceSets.test.runtimeClasspath; mainClass = 'app.Checks' }\n";
        write("app/build.gradle", build + "def path = sourceSets.test.compileClasspath\ndef output = sourceSets.rjcTest.output.classesDirs\n"
                + "tasks.register('shows') { doLast { println \"module ${path.files.containsAll(output.files)}\" } }\n");
        write("app/src/main/rjc/app/Powers.java", "package app;\npublic final class Powers { public static long square(long x) { return x * x; }\n"
                + "  public static void add(int[] to, int[] from) { for (int i = 0; i < from.length; i++) to[i] += from[i]; } }\n");
        write("app/src/main/java/app/Shown.java", "package app;\npublic final class Shown { public static long four() { return Powers.square(2); } }\n");
        write("app/src/test/rjc/app/Slow.java", """
                package app;
                /** The plain way, to compare with. */
                public final class Slow {
                    public static int wrong(int upTo) {
                        int wrong = 0;
                        for (long x = -upTo; x <= upTo; x++) if (Powers.square(x) != x * x) wrong++;
                        int[] to = {1, 2}, from = {3, 4};
                        Powers.add(to, from);
                        return wrong + to[0] - 4 + to[1] - 6;
                    }
                }
                """);
        write("app/src/test/rjc/app/samples.rs", "/// Numbers to try.\npub fn sample(count: i32) -> Vec<i32> { (0..count).map(|x| x * 7919 % 101).collect() }\n");
        write("app/src/test/java/app/Checks.java", "package app;\npublic final class Checks { public static void main(String[] a) {"
                + " int[] v = Samples.sample(3); Powers.add(v, v.clone()); System.out.println(Slow.wrong(1000) + \" \" + java.util.Arrays.toString(v) + \" \" + Shown.four()); } }\n");
        // Native code of the tests alone.
        write("only/build.gradle", build);
        write("only/src/test/rjc/app/Half.java", "package app;\npublic final class Half { public static int of(int x) { return x / 2; } }\n");
        write("only/src/test/java/app/Checks.java", "package app;\npublic final class Checks { public static void main(String[] a) { System.out.println(\"half \" + Half.of(9)); } }\n");

        var result = gradle("checks", "jar").build();
        assertTrue(result.getOutput().contains("0 [0, 82, 164] 4"), result.getOutput());
        assertTrue(result.getOutput().contains("half 4"), result.getOutput());
        assertEquals(TaskOutcome.NO_SOURCE, outcome(result, ":only:rjcBuild"));
        try (var jar = new java.util.jar.JarFile(directory.resolve("app/build/libs/app.jar").toFile())) {
            var names = jar.stream().map(java.util.zip.ZipEntry::getName).toList();
            assertTrue(names.contains("app/Powers.class") && names.contains("app/Shown.class"), names::toString);
            assertTrue(names.stream().noneMatch(name -> name.contains("Slow") || name.contains("Samples") || name.contains("_test")), names::toString);
            assertEquals(1, names.stream().filter(name -> name.matches(".*\\.(dll|so|dylib)")).map(name -> name.substring(name.lastIndexOf('/') + 1)).distinct().count(), names::toString);
        }
        // Packing the project does not build them, and a change in the project's native code builds them again.
        assertFalse(gradle("jar", "--dry-run").build().getOutput().contains("rjcBuildTest"));
        assertEquals(TaskOutcome.UP_TO_DATE, outcome(gradle("checks").build(), ":app:rjcBuildTest"));
        write("app/src/main/rjc/app/Powers.java", Files.readString(directory.resolve("app/src/main/rjc/app/Powers.java")).replace("x * x;", "x * x + 1;"));
        var changed = gradle(":app:checks", ":app:shows", "-Didea.sync.active=true").build();
        assertEquals(TaskOutcome.SUCCESS, outcome(changed, ":app:rjcBuildTest"));
        assertTrue(changed.getOutput().contains("2001 [0, 82, 164] 5"), changed.getOutput());
        assertTrue(changed.getOutput().contains("module true"), changed.getOutput());
        assertTrue(Files.readString(directory.resolve("app/build/generated/sources/rjcTest/app/Samples.java")).contains("Numbers to try."));
    }
}
