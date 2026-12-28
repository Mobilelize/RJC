package dev.rjc.compiler.nativebridge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;

/** {@code rjc build}: folders in which every class is native and JVM code calls each. The Gradle plugin has tests of its own. */
@Execution(ExecutionMode.CONCURRENT)
class BuildCommandTest {
    @TempDir Path directory;

    private Path write(String name, String text) throws Exception {
        Path file = directory.resolve(name);
        Files.createDirectories(file.getParent());
        return Files.writeString(file, text);
    }

    private String build(int status, String... arguments) {
        var said = new ByteArrayOutputStream();
        var all = new ArrayList<>(List.of(arguments));
        String rustc = System.getProperty("rjc.rustc", "");
        if (!rustc.isBlank()) all.addAll(List.of("--rustc", rustc));
        int result = BuildCommand.run(all, new PrintStream(said, true, StandardCharsets.UTF_8), new PrintStream(said, true, StandardCharsets.UTF_8));
        String text = said.toString(StandardCharsets.UTF_8);
        assertEquals(status, result, text);
        return text;
    }

    private static String run(String... command) throws Exception {
        var process = new ProcessBuilder(command).redirectErrorStream(true).start();
        String text = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8).replace("\r", "").strip();
        assertEquals(0, process.waitFor(), text);
        return text;
    }

    @Test void everyClassOfAFolderIsCalledOnEveryJava() throws Exception {
        Path example = Path.of(System.getProperty("rjc.projectRoot"), "examples", "gradle-app", "src", "main");
        Path jar = directory.resolve("shop.jar"), classes = directory.resolve("classes");
        build(0, "--java-release", "8", "--out", jar.toString(), example.resolve("rjc").toString());
        String home = Path.of(System.getProperty("java.home"), "bin").toString() + File.separator, path = jar + File.pathSeparator + classes;
        run(home + "javac", "-Xlint:-options", "--release", "8", "-cp", jar.toString(), "-d", classes.toString(), example.resolve("java/demo/shop/Shop.java").toString());
        // Completion shows the names of parameters from the class files.
        assertTrue(run(home + "javap", "-v", "-cp", jar.toString(), "demo.shop.Barcode").contains("MethodParameters:\n      Name                           Flags\n      code"));
        String expected = "Total: 24.75\nLine[price=250, count=3, total=750]\n1238 2375\ntrue false 2\n4 1";
        assertEquals(expected, run(home + "java", "--enable-native-access=ALL-UNNAMED", "-Xverify:all", "-cp", path, "demo.shop.Shop"));
        for (int version : List.of(8, 11, 17, 21)) {
            String java = System.getProperty("rjc.java" + version, "");
            if (!java.equals("skip")) assertEquals(expected, run(java, "-Xverify:all", "-cp", path, "demo.shop.Shop"), "Java " + version);
        }
    }

    /** Two int in, one out: the form that is its own export where the source stands alone. */
    @Test void aMethodOfTwoIntsIsBuiltFromAFolder() throws Exception {
        write("native/Two.java", "package app; public final class Two { public static int add(int a, int b) { return a + b; }"
                + " public static int sum(int[] v, int[] w) { int s = 0; for (int x : v) s = add(s, x); return s + total(w); }"
                + " public static int total(int[] v) { int s = 0; for (int i = 0; i < v.length; i++) s += v[i]; return s; } }\n");
        Path jar = directory.resolve("two.jar"), classes = directory.resolve("two-classes");
        build(0, "--java-release", "8", "--out", jar.toString(), directory.resolve("native").toString());
        Path main = write("TwoApp.java", "public final class TwoApp { public static void main(String[] a) { int[] v = {1, 2, 3};"
                + " System.out.println(app.Two.add(2, 3) + \" \" + app.Two.sum(v, v) + \" \" + app.Two.total(v));"
                + " try { app.Two.total(null); } catch (NullPointerException e) { System.out.println(e.getMessage()); } } }\n");
        String home = Path.of(System.getProperty("java.home"), "bin").toString() + File.separator, path = jar + File.pathSeparator + classes;
        run(home + "javac", "-cp", jar.toString(), "-d", classes.toString(), main.toString());
        assertEquals("5 12 6\nv", run(home + "java", "--enable-native-access=ALL-UNNAMED", "-cp", path, "TwoApp"));
    }

    /** The Gradle task packageNativeJar runs this. Here nothing of Rust can be found. */
    private String packaged(String rustc) throws Exception {
        Path source = write("Twice.java", "public final class Twice { public static int of(int x) { return 2 * x; } }\n");
        var builder = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java").toString(), "-Drjc.home=" + directory.resolve("empty-home"),
                "-cp", System.getProperty("java.class.path"), "dev.rjc.compiler.nativebridge.NativeJarPackager",
                source.toString(), directory.resolve("out").toString(), rustc, "none", "host", "", "false").redirectErrorStream(true);
        builder.environment().keySet().removeIf(name -> name.equalsIgnoreCase("PATH"));
        builder.environment().put("PATH", directory.toString());
        var process = builder.start();
        process.getOutputStream().close();
        String text = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertEquals(1, process.waitFor(), text);
        return text;
    }

    @Test void theOlderCommandLooksForRustAsTheOthersDo() throws Exception {
        String missing = packaged("");
        assertTrue(missing.contains("rjc install-rust") && missing.contains("https://rustup.rs"), missing);
        // A named compiler is that one or none.
        String named = packaged(directory.resolve("no-such-rustc").toString());
        assertTrue(named.contains("no-such-rustc") && !named.contains("install-rust"), named);
    }

    @Test void aMissingLinkerSaysForWhatAndWhatToDo() {
        String said = "error: linker `link.exe` not found\n";
        String windows = NativeJarPackager.linkerHelp(said, List.of("--target", "x86_64-pc-windows-msvc"));
        assertTrue(windows.contains("no linker for x86_64-pc-windows-msvc") && windows.contains("rjc install-rust") && windows.contains("RJC_LINKER_X86_64_PC_WINDOWS_MSVC"), windows);
        String own = NativeJarPackager.linkerHelp(said, List.of("--target", "aarch64-unknown-linux-gnu", "-C", "linker=link.exe"));
        assertTrue(own.contains("named in RJC_LINKER_AARCH64_UNKNOWN_LINUX_GNU: correct it"), own);
        assertTrue(NativeJarPackager.linkerHelp(said, List.of("--target", "aarch64-apple-darwin")).contains("xcode-select --install"));
        assertEquals("", NativeJarPackager.linkerHelp("error: something else", List.of("--target", "x86_64-pc-windows-msvc")));
    }

    /** The comments of fields and of an enum's values, each at its own member, and Java that javac takes. */
    @Test void theCommentsOfFieldsAreShownToo() throws Exception {
        write("in/tools/places.rs", """
                /// A place.

                // Not for Java.
                #[derive(Clone, Copy)]
                #[cfg_attr(
                    any(),
                    allow(unused)
                )]
                pub struct Spot {
                    /// Blocks to the east,
                    /// or to the *west* when < 0.
                    #[allow(dead_code)]
                    pub x: i32,
                    pub plain: i32,
                    //// No documentation.
                    pub commented: i32, // nor this
                    /** Up. */

                    pub height: f64,
                }
                /// Two on one line.
                pub struct Pair { pub left: i32, pub right: i32 }
                pub struct Length(
                    /// In blocks.
                    pub f64,
                );
                pub enum Side {
                    /// Where the sun rises.
                    EastSide,
                    West,
                    /// - cold
                    North,
                }
                /// What to do.
                pub enum Order {
                    /// Goes there.
                    Go {
                        /// The place.
                        to: i32,
                        fast: bool,
                    },
                    Wait(i32),
                    /// Nothing more.
                    Stop,
                }
                pub fn far(spot: Spot, pair: Pair, length: Length) -> f64 { (spot.x + pair.left) as f64 + length.0 }
                pub fn turn(side: Side, order: Order) -> i32 { side as i32 + matches!(order, Order::Stop) as i32 }
                """);
        var said = new ByteArrayOutputStream();
        Path out = directory.resolve("out"), classes = directory.resolve("classes");
        assertEquals(0, BuildCommand.sources(List.of("--out", out.toString(), directory.resolve("in").toString()), new PrintStream(said, true, StandardCharsets.UTF_8)), said.toString(StandardCharsets.UTF_8));
        String spot = Files.readString(out.resolve("tools/Spot.java")), side = Files.readString(out.resolve("tools/Side.java")), order = Files.readString(out.resolve("tools/Order.java"));
        assertTrue(spot.contains("""
                /**
                 * A place.
                 *
                 * @param x Blocks to the east,
                 *     or to the *west* when &lt; 0.
                 * @param height Up.
                 */
                public record Spot(int x, int plain, int commented, double height)"""), spot);
        String pair = Files.readString(out.resolve("tools/Pair.java")), length = Files.readString(out.resolve("tools/Length.java"));
        assertTrue(pair.contains("/** Two on one line. */\npublic record Pair("), pair);
        assertTrue(length.contains(" * @param value In blocks.\n"), length);
        assertTrue(side.contains("""
                public enum Side {
                    /** Where the sun rises. */
                    EAST_SIDE,
                    WEST,
                    /**
                     * <ul>
                     * <li>cold
                     * </ul>
                     */
                    NORTH
                }"""), side);
        assertTrue(order.contains("""
                /** What to do. */
                public sealed interface Order {
                    /**
                     * Goes there.
                     *
                     * @param to The place.
                     */
                    record Go(int to, boolean fast) implements Order {}
                    record Wait(int value) implements Order {}
                    /** Nothing more. */
                    record Stop() implements Order {}
                """), order);
        String home = Path.of(System.getProperty("java.home"), "bin").toString() + File.separator;
        var javac = new ArrayList<>(List.of(home + "javac", "-proc:none", "-Xdoclint:syntax,html,reference", "-cp", System.getProperty("java.class.path"), "-d", classes.toString()));
        try (var files = Files.walk(out)) {
            files.filter(file -> file.toString().endsWith(".java")).map(Path::toString).forEach(javac::add);
        }
        run(javac.toArray(String[]::new));
    }

    /** Who passes a native JAR on needs the notices of the code in it. */
    @Test void aNativeJarHasTheLicensesOfRjcAndOfRust() throws Exception {
        write("in/Twice.java", "public final class Twice { public static int of(int x) { return 2 * x; } }\n");
        Path jar = directory.resolve("twice.jar");
        build(0, "--out", jar.toString(), directory.resolve("in").toString());
        String own, rust;
        try (var file = new java.util.jar.JarFile(jar.toFile())) {
            own = new String(file.getInputStream(file.getEntry("META-INF/licenses/RJC.txt")).readAllBytes(), StandardCharsets.UTF_8);
            rust = new String(file.getInputStream(file.getEntry("META-INF/licenses/Rust-std.txt")).readAllBytes(), StandardCharsets.UTF_8);
        }
        // The text of the repository, whatever the length of its lines.
        String license = Files.readString(Path.of(System.getProperty("rjc.projectRoot"), "LICENSE-MIT")).replaceAll("\\s+", " ").replace("MIT License ", "").strip();
        assertTrue(own.replaceAll("\\s+", " ").contains(license), own);
        assertTrue(rust.replaceAll("\\s+", " ").contains(license.substring(license.indexOf("Permission is"))), rust);

        // Every part of Rust's std is named, so that a part that a newer Rust adds is not forgotten.
        String rustc = System.getProperty("rjc.rustc", "");
        if (rustc.isEmpty()) rustc = RunCommand.rustc("");
        var parts = new java.util.TreeSet<String>();
        try (var files = Files.list(Path.of(run(rustc, "--print", "target-libdir")))) {
            for (Path file : files.toList()) {
                var name = java.util.regex.Pattern.compile("lib(\\w+)-[0-9a-f]+\\.rlib").matcher(file.getFileName().toString());
                if (name.matches()) parts.add(name.group(1));
            }
        }
        assertTrue(parts.contains("std"), parts.toString());
        // Rust's own, under its license, and what only its test programs and compiler plugins use.
        parts.removeAll(List.of("alloc", "core", "std", "std_detect", "panic_abort", "panic_unwind", "unwind", "sysroot", "windows_targets", "windows_link", "rustc_std_workspace_alloc",
                "rustc_std_workspace_core", "rustc_std_workspace_std", "test", "getopts", "proc_macro", "rustc_literal_escaper", "profiler_builtins"));
        parts.removeIf(part -> rust.contains("\n" + part + " "));
        assertEquals(java.util.Set.of(), parts);
    }

    @Test void nativeCodeCallsEachClassOfAnotherJar() throws Exception {
        write("one/a/First.java", "package a;\npublic final class First { public static int twice(int x) { return 2 * x; } public static String name(int x) { return \"n\" + x; } }\n");
        write("one/b/Second.java", "package b;\npublic final class Second { public static long third(long x) { return x / 3; } public static String name(int x) { return \"m\" + x; } }\n");
        write("two/c/Both.java", "package c;\nimport a.First;\nimport b.Second;\npublic final class Both { public static String run(int x) { return First.twice(x) + First.name(x) + Second.third(x) + Second.name(x); } }\n");
        Path one = directory.resolve("one.jar"), two = directory.resolve("two.jar"), classes = directory.resolve("classes");
        build(0, "--out", one.toString(), directory.resolve("one").toString());
        build(0, "--out", two.toString(), "--jar", one.toString(), directory.resolve("two").toString());
        Path main = write("Main.java", "public class Main { public static void main(String[] a) { System.out.println(c.Both.run(9)); } }\n");
        String home = Path.of(System.getProperty("java.home"), "bin").toString() + File.separator, path = one + File.pathSeparator + two + File.pathSeparator + classes;
        run(home + "javac", "--release", "21", "-cp", path, "-d", classes.toString(), main.toString());
        assertEquals("18n93m9", run(home + "java", "--enable-native-access=ALL-UNNAMED", "-cp", path, "Main"));
        assertEquals("18n93m9", run(System.getProperty("rjc.java21"), "-cp", path, "Main"));
    }

    /** The comments of a Rust file, as an IDE shows them, and what must not end or break a Java comment. */
    @Test void rustFilesBecomeDocumentedJavaSources() throws Exception {
        write("in/tools/fall.rs", """
                //! ```cargo
                //! [dependencies]
                //! ```
                //! How things fall.

                /// Adds & checks `a < b`, not */ or \\u12.
                ///
                /// # Panics
                /// - {never} @all
                ///
                /// ```
                /// # hidden
                /// let x = add_all(1, 2);
                /// ```
                #[inline]
                pub fn add_all(first: i32, second_one: i32) -> i32 { first + second_one }
                /** A block
                 * of text. */
                pub fn far(spot: Spot) -> i32 { spot.x }
                // No documentation.
                pub fn none() -> i32 { 0 }
                /// A place.
                #[derive(Clone, Copy)]
                pub struct Spot { pub x: i32 }
                """);
        write("in/tools/broken.rs", "pub fn broken(");
        var said = new ByteArrayOutputStream();
        Path out = directory.resolve("out"), classes = directory.resolve("classes");
        assertEquals(0, BuildCommand.sources(List.of("--out", out.toString(), directory.resolve("in").toString()), new PrintStream(said, true, StandardCharsets.UTF_8)));
        assertTrue(said.toString(StandardCharsets.UTF_8).contains("broken.rs"));
        String java = Files.readString(out.resolve("tools/Fall.java"));
        assertTrue(java.contains("/** How things fall. */\npublic final class Fall {"), java);
        assertTrue(java.contains("""
                    /**
                     * Adds &amp; checks <code>a &lt; b</code>, not *&#47; or &#92;u12.
                     * <p><b>Panics</b>
                     * <ul>
                     * <li>&#123;never} &#64;all
                     * </ul>
                     * <pre>
                     * let x = add_all(1, 2);
                     * </pre>
                     */
                    public static int addAll(int first, int secondOne) {
                """), java);
        assertTrue(java.contains("     * A block\n     * of text.\n     */\n    public static int far(Spot spot)"), java);
        assertTrue(java.contains("    }\n\n    public static int none()"), java);
        assertTrue(Files.readString(out.resolve("tools/Spot.java")).contains("/** A place. */\npublic record Spot(int x)"));
        String home = Path.of(System.getProperty("java.home"), "bin").toString() + File.separator;
        run(home + "javac", "-proc:none", "-cp", System.getProperty("java.class.path"), "-d", classes.toString(), out.resolve("tools/Fall.java").toString(), out.resolve("tools/Spot.java").toString());
    }

    @Test void refusesWhatOneBuildCannotHold() throws Exception {
        String jar = directory.resolve("x.jar").toString();
        write("same/a/Tool.java", "package a;\npublic final class Tool { public static int f(int x) { return x; } }\n");
        write("same/b/Tool.java", "package b;\npublic final class Tool { public static int f(int x) { return x; } }\n");
        assertTrue(build(1, "--out", jar, directory.resolve("same").toString()).contains("two native classes have the name Tool"));
        write("apart/a/One.java", "package a;\nimport dev.rjc.runtime.NativeObject;\npublic final class One implements NativeObject { private int x; public One(int y) { x = y; } public int x() { return x; } }\n");
        write("apart/b/two.rs", "pub fn two() -> i32 { 2 }\n");
        assertTrue(build(1, "--out", jar, directory.resolve("apart").toString()).contains("in one package, not in a and b"));
        write("over/a/Over.java", "package a;\npublic final class Over { public static int f(int x) { return x; } public static long f(long x) { return x; } }\n");
        assertTrue(build(1, "--out", jar, directory.resolve("over").toString()).contains("overloaded kernel names"));
        assertTrue(build(2, "--out", jar, "--java-release", "9", directory.toString()).contains("--java-release is 8, 11, 17, 21 or 22, not 9"));
        assertTrue(build(2, directory.toString()).contains("--out names the JAR"));
        assertTrue(build(2, "--out", jar, "--target", "sparc", directory.toString()).contains("unknown target sparc"));
    }
}
