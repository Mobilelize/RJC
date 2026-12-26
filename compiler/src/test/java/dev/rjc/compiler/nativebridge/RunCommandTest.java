package dev.rjc.compiler.nativebridge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import dev.rjc.runtime.bridge.NativeTarget;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** {@code rjc run}, as a process of its own: what the program prints, its exit status, and that nothing stays behind. */
class RunCommandTest {
    @TempDir Path directory;
    private Path temporary;

    private record Ran(int status, String text) {}

    @BeforeEach
    void files() throws Exception {
        temporary = Files.createDirectory(directory.resolve("temporary"));
        write("sums.rs", "pub fn twice(x: i32) -> i32 { x * 2 }\n");
        write("Fast.java", "public final class Fast { public static int more(int x) { return Sums.twice(x) + 1; } }\n");
        write("App.java", """
                public final class App {
                    public static void main(String[] args) {
                        System.out.println(Sums.twice(4) + " " + String.join("|", args));
                        System.exit(args.length);
                    }
                }
                """);
        write("Other.java", "public final class Other { public static void main(String[] args) { System.out.println(Fast.more(4)); } }\n");
        write("solo.rs", "fn main() { let a: Vec<String> = std::env::args().skip(1).collect(); println!(\"solo {}\", a.join(\"|\")); std::process::exit(a.len() as i32); }\n");
        write("broken.rs", "pub fn half(x: i32) -> i32 { x / \"2\" }\n");
    }

    private void write(String name, String text) throws Exception { Files.writeString(directory.resolve(name), text); }

    private Ran rjc(String... arguments) throws Exception {
        var command = new ArrayList<>(List.of(Path.of(System.getProperty("java.home"), "bin", "java").toString(), "-Djava.io.tmpdir=" + temporary,
                "-Drjc.home=" + directory.resolve("home"),
                "-cp", System.getProperty("java.class.path"), "dev.rjc.compiler.Rjc", "run"));
        if (!System.getProperty("rjc.rustc", "").isEmpty()) command.addAll(List.of("--rustc", System.getProperty("rjc.rustc")));
        command.addAll(List.of(arguments));
        var process = new ProcessBuilder(command).directory(directory.toFile()).redirectErrorStream(true).start();
        process.getOutputStream().close();
        String text = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        int status = process.waitFor();
        try (var left = Files.list(temporary)) {
            assertEquals(List.of(), left.filter(path -> path.getFileName().toString().startsWith("rjc-run-")).toList(), "the run leaves no folder behind");
        }
        return new Ran(status, text.replace("\r\n", "\n"));
    }

    private static void needsRust() {
        assumeFalse(Boolean.getBoolean("rjc.skipNative"), "native execution skipped by -PrjcSkipNative=true");
    }

    @Test
    void javaBesideARustFile() throws Exception {
        needsRust();
        assertEquals(new Ran(2, "8 a|b c\n"), rjc("App.java", "sums.rs", "--", "a", "b c"));
    }

    @Test
    void aProgramThatUsesAnotherNativeJar() throws Exception {
        needsRust();
        write("Lib.java", "package lib; public final class Lib { public static int half(int x) { return x / 2; } }\n");
        write("Uses.java", "public final class Uses { public static int quarter(int x) { return lib.Lib.half(lib.Lib.half(x)); } }\n");
        write("Start.java", "public final class Start { public static void main(String[] args) { System.out.println(Uses.quarter(40) + \" \" + lib.Lib.half(8)); } }\n");
        var host = NativeTarget.detect(System.getProperty("os.name"), System.getProperty("os.arch")).orElseThrow();
        Path jar = NativeJarPackager.build(directory.resolve("Lib.java"), directory.resolve("library"), System.getProperty("rjc.rustc", ""), List.of(host), "", false,
                List.of(), List.of());
        assertEquals(new Ran(0, "10 4\n"), rjc("--native", "Uses.java", "Start.java", jar.toString()));
        var missing = rjc("--native", "Uses.java", "Start.java", "no.jar");
        assertEquals(2, missing.status());
        assertTrue(missing.text().contains("there is no file"), missing.text());
    }

    @Test
    void nativeJavaBesideARustFile() throws Exception {
        needsRust();
        assertEquals(new Ran(0, "9\n"), rjc("App.java", "Other.java", "sums.rs", "--native", "Fast.java", "--main", "Other"));
    }

    @Test
    void aRustProgramAlone() throws Exception {
        needsRust();
        assertEquals(new Ran(1, "solo x y\n"), rjc("solo.rs", "--", "x y"));
    }

    @Test
    void anErrorInTheRustFileIsShownWithItsPlace() throws Exception {
        needsRust();
        var ran = rjc("App.java", "sums.rs", "broken.rs");
        assertEquals(1, ran.status());
        assertTrue(ran.text().contains("broken.rs:1:"), ran.text());
        assertFalse(ran.text().contains("\tat "), ran.text());
    }

    private List<Path> kept() throws Exception {
        try (var all = Files.walk(directory.resolve("home"))) {
            return all.filter(path -> path.getFileName().toString().startsWith("program")).sorted().toList();
        }
    }

    /** Nothing is built when nothing changed; a changed file is built again. */
    @Test
    void anUnchangedProgramIsNotBuiltAgain() throws Exception {
        needsRust();
        assertEquals("8 \n", rjc("App.java", "sums.rs").text());
        Path jar = kept().getFirst();
        // A mark that a new build would not have: what is run is the kept file.
        try (var zip = java.nio.file.FileSystems.newFileSystem(jar)) { Files.writeString(zip.getPath("mark"), "kept"); }
        assertEquals("8 x\n", rjc("App.java", "sums.rs", "--", "x").text());
        assertEquals(List.of(jar), kept());
        rjc("App.java", "sums.rs", "--fresh");
        assertEquals(List.of(jar), kept());
        try (var zip = java.nio.file.FileSystems.newFileSystem(jar)) { assertFalse(Files.exists(zip.getPath("mark"))); }
        write("sums.rs", "pub fn twice(x: i32) -> i32 { x * 2 + 100 }\n");
        assertEquals("108 \n", rjc("App.java", "sums.rs").text());
        assertEquals(2, kept().size());
    }

    @Test
    void aChangedModuleOfAFileThatJavaCallsIsSeen() throws Exception {
        needsRust();
        write("sums.rs", "mod more; pub fn twice(x: i32) -> i32 { more::more(x) }\n");
        write("more.rs", "pub fn more(x: i32) -> i32 { x * 2 }\n");
        assertEquals("8 \n", rjc("App.java", "sums.rs").text());
        write("more.rs", "pub fn more(x: i32) -> i32 { x * 3 }\n");
        assertEquals("12 \n", rjc("App.java", "sums.rs").text());
        assertEquals("12 \n", rjc("App.java", "sums.rs").text());
        assertEquals(1, kept().size());
    }

    /** rustc says which files it read: a module of the program counts. A variable of the environment is not known before. */
    @Test
    void aChangedModuleOfAProgramIsSeen() throws Exception {
        needsRust();
        write("parts.rs", "mod word; fn main() { println!(\"{}\", word::WORD); }\n");
        write("word.rs", "pub const WORD: &str = \"one\";\n");
        assertEquals("one\n", rjc("parts.rs").text());
        assertEquals("one\n", rjc("parts.rs").text());
        write("word.rs", "pub const WORD: &str = \"two\";\n");
        assertEquals("two\n", rjc("parts.rs").text());
        assertEquals(1, kept().size());
        write("moment.rs", "fn main() { println!(\"{}\", option_env!(\"RJC_NO_SUCH\").is_none()); }\n");
        assertEquals("true\n", rjc("moment.rs").text());
        assertEquals(1, kept().size());
    }

    @Test
    void theOldestProgramsGo() throws Exception {
        Path built = Files.writeString(directory.resolve("built"), "x"), home = directory.resolve("home");
        for (int index = 0; index < KeptPrograms.MOST + 3; index++) {
            Path place = KeptPrograms.of(home, List.of(), List.of("" + index), "program").keep(built, List.of());
            Files.setLastModifiedTime(place.getParent(), java.nio.file.attribute.FileTime.fromMillis(1_000_000_000L * (index + 1)));
        }
        assertEquals(KeptPrograms.MOST, kept().size());
        assertEquals(null, KeptPrograms.of(home, List.of(), List.of("0"), "program").find());
        assertTrue(KeptPrograms.of(home, List.of(), List.of("" + (KeptPrograms.MOST + 2)), "program").find() != null);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            2 | no files                                       |
            2 | there is no file Missing.java                  | Missing.java sums.rs
            2 | no native code: name a .rs file                | App.java
            2 | readme.txt is no .java, .rs or .jar file             | readme.txt
            2 | --main needs a value                           | App.java sums.rs --main
            1 | sums.rs has no fn main to run                  | sums.rs
            1 | choose one with --main App or --main Other     | App.java Other.java sums.rs
            1 | no .java file that runs on the JVM has a public| --native Fast.java sums.rs
            """)
    void whatItCannotRunIsSaid(int status, String message, String arguments) throws Exception {
        var ran = rjc(arguments == null ? new String[0] : arguments.split(" "));
        assertEquals(status, ran.status(), ran.text());
        assertTrue(ran.text().contains(message), ran.text());
    }
}
