package dev.rjc.compiler.nativebridge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import dev.rjc.runtime.bridge.NativeImports;
import dev.rjc.runtime.bridge.NativeTarget;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.UnaryOperator;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.jar.JarOutputStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Native code of one JAR calls native code of another, which was built apart, without Java between them ({@link NativeApi}). */
class OtherJarTest {
    private static final Path PAIR = Path.of(System.getProperty("user.dir")).resolveSibling("examples").resolve("native-jar/demo/nativejar/pair");
    private static final String APP = "demo.nativejar.pair.game.PairApp";
    @TempDir Path directory;

    @Test
    void nativeCodeCallsNativeCodeOfAnotherJar() throws Exception {
        assumeFalse(Boolean.getBoolean("rjc.skipNative"), "native execution skipped by -PrjcSkipNative=true");
        String java = Path.of(System.getProperty("java.home"), "bin", "java").toString(), java21 = System.getProperty("rjc.java21");
        Path physics = PAIR.resolve("physics/Physics.java"), motion = PAIR.resolve("game/Motion.java"), app = PAIR.resolve("game/PairApp.java");
        Path plain = Files.createDirectory(directory.resolve("plain"));
        compile(plain, physics, motion, app);
        Path other = build(physics, "other", "", List.of(), List.of());
        Path jar = build(motion, "own", APP, List.of(app), List.of(other));
        try (var file = new JarFile(jar.toFile())) {
            assertTrue(file.stream().noneMatch(entry -> entry.getName().contains("Physics")), "the JAR holds nothing of the other one");
        }
        // What the other library does is not known here, and it can be another version when the program runs.
        for (var property : dev.rjc.runtime.Guarantee.Property.values()) {
            Path asking = Files.createDirectory(directory.resolve("asking-" + property)).resolve("Asking.java");
            Files.writeString(asking, """
                    public final class Asking {
                        @dev.rjc.runtime.Guarantee(dev.rjc.runtime.Guarantee.Property.%s)
                        public static double ask(double speed) { return demo.nativejar.pair.physics.Physics.fall(speed, 1); }
                    }
                    """.formatted(property));
            var failure = assertThrows(IllegalArgumentException.class, () -> build(asking, "asked-" + property, "", List.of(), List.of(other)), property::toString);
            assertTrue(failure.getMessage().contains("Asking.ask") && failure.getMessage().contains(property.toString()), failure::getMessage);
        }
        // The other JAR as another version of it would be: one method has another fingerprint.
        Path changed = rewritten(other, "changed.jar", line -> line.startsWith("limited\t") ? line.substring(0, line.length() - 16) + "0".repeat(16) : line);
        Path unlisted = rewritten(other, "unlisted.jar", line -> line.startsWith("limited\t") ? null : line);

        var checks = new ArrayList<Callable<Void>>();
        String expected = run(0, java, "-cp", plain + File.pathSeparator + runtime(), APP);
        for (String jvm : Stream.of(java, java21, System.getProperty("rjc.java8", "skip")).filter(path -> !path.equals("skip")).toList()) {
            checks.add(() -> same(expected, run(0, jvm, "-Xverify:all", "-cp", path(jar, other), APP)));
            checks.add(() -> same(expected, run(0, jvm, "-Drjc.native.cpuLevel=baseline", "-cp", path(jar, other), APP)));
            checks.add(() -> same("ended", run(0, jvm, "-cp", path(jar, other), APP, "busy")));
            checks.add(() -> contains(run(1, jvm, "-cp", jar.toString(), APP),
                    "Motion.jar calls native code of demo.nativejar.pair.physics.Physics, and no native JAR with that class is on the class path"));
            for (Path wrong : List.of(changed, unlisted)) {
                checks.add(() -> contains(run(1, jvm, "-cp", path(jar, wrong), APP),
                        "Motion.jar was built for another version of demo.nativejar.pair.physics.Physics.limited than the one in " + wrong.getFileName()));
            }
        }
        checks.add(() -> same(expected, run(0, java21, "-Xcheck:jni", "-cp", path(jar, other), APP)));
        // Each JAR in a class loader of its own, as mods and plugins are.
        Path loaders = Files.createDirectory(directory.resolve("loaders"));
        Path source = Files.writeString(directory.resolve("Loaders.java"), """
                import java.net.URL;
                import java.net.URLClassLoader;
                public final class Loaders {
                    public static void main(String[] args) throws Exception {
                        URLClassLoader other = new URLClassLoader(new URL[] {new java.io.File(args[1]).toURI().toURL()}, null);
                        URLClassLoader own = new URLClassLoader(new URL[] {new java.io.File(args[0]).toURI().toURL()}, other);
                        own.loadClass("%s").getMethod("main", String[].class).invoke(null, (Object) new String[0]);
                    }
                }
                """.formatted(APP));
        compile(loaders, source);
        for (String jvm : List.of(java, java21)) {
            checks.add(() -> same(expected, run(0, jvm, "-cp", loaders.toString(), "Loaders", jar.toString(), other.toString())));
        }
        try (var threads = Executors.newFixedThreadPool(4)) {
            var started = new ArrayList<Future<Void>>();
            for (var check : checks) started.add(threads.submit(check));
            for (var check : started) check.get();
        }
    }

    @Test
    void refusesWhatNativeCodeCannotCall() throws Exception {
        // The class files and the list are all that a build reads of the other JAR.
        Path classes = Files.createDirectory(directory.resolve("classes"));
        compile(classes, Files.writeString(directory.resolve("Other.java"), """
                package other;
                import dev.rjc.rust.primitive.slice.*;
                public final class Other {
                    public static int fine(int value) { return value; }
                    public static int javaCaller(int value) { return value; }
                    public static int onJvm(int value) { return value; }
                    public static int stale(long value) { return 1; }
                    public static void write(SliceMutI32 to, SliceI32 from) {}
                }
                """));
        Path list = Files.createDirectories(classes.resolve(NativeImports.LIST)).resolve("other.Other");
        Files.writeString(list, Stream.of(new NativeApi.Entry("fine", "rjc_fine", "plain", List.of("i32"), "i32", null),
                NativeApi.Entry.refused("javaCaller", "it may call Java"),
                new NativeApi.Entry("stale", "rjc_stale", "plain", List.of("i32"), "i32", null),
                new NativeApi.Entry("write", "rjc_write", "checked", List.of("&mut [i32]", "&[i32]"), "()", null))
                .map(entry -> entry.line("other.Other")).collect(java.util.stream.Collectors.joining("\n", "", "\n")));
        Path jar = directory.resolve("other.jar");
        try (var out = new JarOutputStream(Files.newOutputStream(jar)); var files = Files.walk(classes)) {
            for (Path file : files.filter(Files::isRegularFile).toList()) {
                out.putNextEntry(new JarEntry(classes.relativize(file).toString().replace('\\', '/')));
                Files.copy(file, out);
            }
        }
        var made = translate(jar, "static int f(int a) { return other.Other.fine(a) + other.Other.fine(2); }");
        assertEquals(1, made.api().imports().size());
        assertTrue(made.rust().contains("fn __rjc_import_0(a0: i32) -> i32"), made.rust());
        refused(jar, "static int f(int a) { return other.Other.javaCaller(a); }", "native code of this JAR cannot call other.Other.javaCaller directly: it may call Java");
        refused(jar, "static int f(int a) { return other.Other.onJvm(a); }", "other.Other.onJvm is no native method of its JAR");
        refused(jar, "static int f(int a) { return other.Other.stale(a); }", "disagree about stale: rebuild that JAR");
        refused(jar, "static int f(dev.rjc.rust.primitive.slice.SliceMutI32 a) { other.Other.write(a, a); return 1; }", "");
    }

    private RustKernelEmitter.Translation translate(Path jar, String method) throws Exception {
        Path source = Files.writeString(directory.resolve("Own.java"), "public final class Own { " + method.replaceFirst("static", "public static") + " }");
        return RustKernelEmitter.translate(source, true, List.of(), List.of(), java.util.Map.of(), List.of(jar));
    }

    private void refused(Path jar, String method, String reason) {
        var failure = assertThrows(IllegalArgumentException.class, () -> translate(jar, method));
        assertTrue(failure.getMessage().contains(reason), failure::getMessage);
    }

    private Path build(Path source, String name, String main, List<Path> application, List<Path> jars) throws Exception {
        var host = NativeTarget.detect(System.getProperty("os.name"), System.getProperty("os.arch")).orElseThrow();
        return NativeJarPackager.build(source, directory.resolve(name), System.getProperty("rjc.rustc", ""), List.of(host), main, false, List.of(), application,
                NativeJarPackager.BOTH, 8, ScopeConfig.standard(), null, NativeJarPackager.Profile.NONE, jars);
    }

    /** A copy of a native JAR whose list of methods went through the change; null leaves a line out. */
    private Path rewritten(Path jar, String name, UnaryOperator<String> change) throws Exception {
        Path made = directory.resolve(name);
        try (var from = new JarFile(jar.toFile()); var to = new JarOutputStream(Files.newOutputStream(made), from.getManifest())) {
            for (var entry : from.stream().filter(one -> !one.isDirectory() && !one.getName().equals(JarFile.MANIFEST_NAME)).toList()) {
                byte[] bytes = from.getInputStream(entry).readAllBytes();
                if (entry.getName().startsWith(NativeImports.LIST)) {
                    bytes = new String(bytes, StandardCharsets.UTF_8).lines().map(change).filter(java.util.Objects::nonNull)
                            .collect(java.util.stream.Collectors.joining("\n", "", "\n")).getBytes(StandardCharsets.UTF_8);
                }
                to.putNextEntry(new JarEntry(entry.getName()));
                to.write(bytes);
            }
        }
        return made;
    }

    private static Void same(String expected, String found) {
        assertEquals(lines(expected), lines(found));
        return null;
    }

    /** Without the JVM's warnings about native access, which stand before what the program prints. */
    private static List<String> lines(String text) {
        return text.lines().filter(line -> !line.startsWith("WARNING:") && !line.isBlank()).toList();
    }

    private static Void contains(String text, String part) {
        assertTrue(text.contains(part), text);
        assertFalse(text.contains("speed "), "nothing ran before the check");
        return null;
    }

    private static String path(Path... jars) {
        return String.join(File.pathSeparator, Stream.of(jars).map(Path::toString).toList());
    }

    private static String runtime() throws Exception {
        return Path.of(dev.rjc.runtime.Jvm.class.getProtectionDomain().getCodeSource().getLocation().toURI()).toString();
    }

    private static void compile(Path classes, Path... sources) throws Exception {
        var command = new ArrayList<>(List.of("--release", "8", "-nowarn", "-cp", runtime(), "-d", classes.toString()));
        for (Path source : sources) command.add(source.toString());
        var output = new java.io.ByteArrayOutputStream();
        assertEquals(0, javax.tools.ToolProvider.getSystemJavaCompiler().run(null, output, output, command.toArray(String[]::new)), output::toString);
    }

    private String run(int status, String... command) throws Exception {
        Path log = Files.createTempFile(directory, "process-", ".txt");
        var process = new ProcessBuilder(command).redirectErrorStream(true).redirectOutput(log.toFile()).start();
        if (!process.waitFor(2, java.util.concurrent.TimeUnit.MINUTES)) {
            process.destroyForcibly();
            throw new AssertionError("timed out: " + String.join(" ", command));
        }
        String text = Files.readString(log, StandardCharsets.UTF_8);
        assertEquals(status, process.exitValue(), () -> String.join(" ", command) + "\n" + text);
        return text;
    }
}
