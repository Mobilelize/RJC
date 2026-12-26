package dev.rjc.compiler.nativebridge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import dev.rjc.runtime.bridge.NativeTarget;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** A Rust file that Java calls: which functions are read and which are refused, and the example, run on both boundaries. */
class RustFileTest {
    private static final Path EXAMPLE = Path.of(System.getProperty("rjc.projectRoot"), "examples", "rust-file", "demo", "rustfile");

    @TempDir Path directory;

    private RustFile read(String rust) throws Exception {
        return RustFile.read(Files.writeString(directory.resolve("some_file.rs"), rust), List.of());
    }

    @Test
    void onlyPublicFunctionsOfTheFileAreRead() throws Exception {
        var file = read("""
                #![allow(unused)]
                /* pub fn a() {} /* nested */ pub fn b() {} */
                // pub fn c() {}
                const TEXT: &str = "} pub fn d() {} \\" {";
                const RAW: &str = r#"pub fn e() {} "}" {"#;
                const BRACE: char = '{';
                const QUOTE: char = '\\'';
                const WIDE: char = '\u00e9';
                static BYTES: &[u8] = b"{\\"";
                pub(crate) fn f<'a>(x: &'a str) -> &'a str { x }
                fn g() {}
                pub struct S { pub h: i32 }
                impl S { pub fn i(&self) -> u32 { 0 } }
                mod inner { pub fn j(x: u32) {} }
                #[inline]
                pub const fn two_words(mut first_one: i32, _: i64, class: bool) -> i32 { first_one }
                pub fn last(#[allow(unused)] values: &mut [ i16 ], ) where {}
                """);
        assertEquals("SomeFile", file.className);
        assertEquals("twoWords(firstOne,arg1,arg2) last(values)", file.functions.stream().map(function -> function.javaName()
                + function.parameters().stream().map(parameter -> parameter.name()).collect(Collectors.joining(",", "(", ")")))
                .collect(Collectors.joining(" ")));
        assertEquals(16, file.functions.get(0).line());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '~', value = {
            "pub fn f(x: u32) {} | a parameter of f has the type u32",
            "pub fn f(x: &'static str) {} | has the type &'staticstr",
            "pub fn f(x: &[u8]) {} | has the type &[u8]",
            "pub fn f() -> Option<Vec<i32>> { None } | f returns Option<Vec<i32>>",
            "pub fn f() -> Result<u8, String> { Ok(1) } | f returns u8",
            "pub fn f() -> (i32, i32) { (1, 2) } | f returns (i32,i32)",
            "pub fn f(x: impl Fn(i32) -> i32) {} | has the type",
            "pub fn f<T>(x: T) {} | f is generic",
            "pub unsafe fn f() {} | Java cannot promise",
            "pub async fn f() {} | pub async fn f",
            "pub extern \"C\" fn f() {} | pub extern fn f",
            "pub fn new() {} | new is taken in Java",
            "pub fn to_string() {} | toString is taken in Java",
            "pub fn a_b() {} pub fn aB() {} | two functions would have the Java name aB",
            "mod other; pub fn f() {} | names another file",
            "pub fn f() { include!(\"x.rs\") } | reads another file",
            "fn f() {} | no pub fn",
            "pub fn f() { | a bracket is not closed",
            "} pub fn f() {} | a bracket is closed that was not opened"})
    void whatJavaCannotCallIsRefusedWithAReason(String rust, String reason) {
        var refused = assertThrows(UnsupportedJava.class, () -> read(rust));
        assertTrue(refused.getMessage().contains(reason) && refused.getMessage().contains("some_file.rs"), refused.getMessage());
    }

    @Test
    void theClassIsInThePackageOfTheJavaFilesBesideIt() throws Exception {
        Path rust = Files.writeString(directory.resolve("near.rs"), "pub fn f() {}");
        Path app = Files.writeString(directory.resolve("App.java"), "/** x */\npackage some.where;\nclass App {}");
        Path far = Files.writeString(Files.createDirectory(directory.resolve("far")).resolve("Far.java"), "package far;\nclass Far {}");
        assertEquals("some.where", RustFile.read(rust, List.of(app, far)).packageName);
        Path other = Files.writeString(directory.resolve("Other.java"), "class Other {}");
        assertThrows(UnsupportedJava.class, () -> RustFile.read(rust, List.of(app, other)));
    }

    /** rustc reads the user's file itself, so its message names the place there. */
    @Test
    void anErrorInTheFileNamesItsLine() throws Exception {
        assumeFalse(Boolean.getBoolean("rjc.skipNative"), "native execution skipped by -PrjcSkipNative=true");
        Path rust = Files.writeString(directory.resolve("wrong.rs"), "pub fn f() -> i32 {\n    \"text\"\n}\n");
        var failed = assertThrows(IllegalStateException.class, () -> build(rust, "", List.of(), NativeJarPackager.FFM));
        assertTrue(failed.getMessage().contains("wrong.rs:2:5") && failed.getMessage().contains("mismatched types"), failed.getMessage());
    }

    @ParameterizedTest
    @ValueSource(strings = {NativeJarPackager.FFM, NativeJarPackager.JNI})
    void javaCallsTheFile(String boundary) throws Exception {
        assertEquals("""
                14.0
                -0.0
                [1.5, 3.0, 4.5]
                [0.0, 0.25, 0.5, 0.75]
                stone|\u00e9\ud83d\ude00
                HELLO, ADA! Hello, Zo\u00eb.
                6 4 3
                panic: index out of bounds: the len is 3 but the index is 3
                panic: 7 is odd
                panic: a size is not negative: TryFromIntError(())
                5
                12 Some[value=3.0] None[] Some[value=2] None[]
                Some[value=] Some[value=\u00e9] None[]
                error: invalid digit found in string
                error: NaN has no root \ud83c\udf31
                error: negative""", run(build(EXAMPLE.resolve("physics.rs"), "demo.rustfile.PhysicsApp", List.of(EXAMPLE.resolve("PhysicsApp.java")), boundary)));
    }

    /** The Rust file is listed as any other source; native Java code calls its functions without the boundary. */
    @ParameterizedTest
    @ValueSource(strings = {NativeJarPackager.FFM, NativeJarPackager.JNI})
    void nativeJavaCallsTheFile(String boundary) throws Exception {
        assertEquals("""
                42.0 42.0
                5.0 5.5
                HELLO, ROSE! Hello, oak.
                5 20
                panic: 5 is odd
                116.0
                error: invalid digit found in string""", run(build(EXAMPLE.resolve("Garden.java"), "demo.rustfile.GardenApp",
                List.of(EXAMPLE.resolve("GardenApp.java"), EXAMPLE.resolve("physics.rs")), boundary)));
        try (var code = Files.walk(directory)) {
            String rust = Files.readString(code.filter(path -> path.endsWith("kernels.rs")).findFirst().orElseThrow());
            assertTrue(rust.contains("local0 + __rjc_call_Physics_kinetic_energy("), "a direct call");
        }
    }

    /** The message of a Panic is read where Rust keeps it, so native Java code throws none itself. */
    @Test
    void nativeJavaThrowsNoPanic() throws Exception {
        Path source = Files.writeString(directory.resolve("Thrower.java"), """
                import dev.rjc.rust.Panic;
                public final class Thrower {
                    public static int run(int x) { if (x > 1) throw new Panic("text"); return x; }
                }
                """);
        var refused = assertThrows(UnsupportedJava.class, () -> build(source, "", List.of(), NativeJarPackager.FFM));
        assertTrue(refused.getMessage().contains("native code cannot throw dev.rjc.rust.Panic"), refused.getMessage());
    }

    /** Two files with one function name, and texts and arrays of native code. */
    @Test
    void filesHaveTheirOwnNames() throws Exception {
        Files.writeString(directory.resolve("one_thing.rs"), """
                pub fn twice(x: i64) -> i64 { x * 2 }
                pub fn shout(s: &str) -> String { s.to_uppercase() }
                pub fn sum(v: &[i32]) -> i64 { v.iter().map(|x| *x as i64).sum() }
                """);
        Files.writeString(directory.resolve("other.rs"), "pub fn twice(x: i64) -> i64 { x * 20 }");
        Path mix = Files.writeString(directory.resolve("Mix.java"), """
                package mix;
                public final class Mix {
                    public static long both(long x) { return OneThing.twice(x) + Other.twice(x); }
                    public static long kept(String s) {
                        String loud = OneThing.shout(s);
                        for (int i = 0; i < 3; i++) loud = OneThing.shout(loud);
                        return dev.rjc.rust.primitive.Str.len(loud);
                    }
                    public static long arrays(int n) {
                        int[] a = new int[n];
                        for (int i = 0; i < n; i++) a[i] = i;
                        return OneThing.sum(a) + a.length;
                    }
                }
                """);
        Path app = Files.writeString(directory.resolve("App.java"), """
                package mix;
                public final class App {
                    public static void main(String[] args) {
                        System.out.println(Mix.both(1) + " " + Mix.kept("abc") + " " + Mix.arrays(5) + " " + Other.twice(2) + " " + OneThing.sum(new int[] {1, 2}));
                    }
                }
                """);
        assertEquals("22 3 15 40 3", run(build(mix, "mix.App", List.of(app, directory.resolve("one_thing.rs"), directory.resolve("other.rs")), NativeJarPackager.FFM)));
    }

    private static String run(Path jar) throws Exception {
        String java = ProcessHandle.current().info().command().orElse("java");
        var process = new ProcessBuilder(java, "--enable-native-access=ALL-UNNAMED", "-Dstdout.encoding=UTF-8", "-jar", jar.toString())
                .redirectErrorStream(true).start();
        String printed = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertEquals(0, process.waitFor(), printed);
        return printed.strip().replace("\r", "");
    }

    private Path build(Path source, String main, List<Path> application, String boundary) throws Exception {
        assumeFalse(Boolean.getBoolean("rjc.skipNative"), "native execution skipped by -PrjcSkipNative=true");
        var host = NativeTarget.detect(System.getProperty("os.name"), System.getProperty("os.arch")).orElseThrow();
        return NativeJarPackager.build(source, directory.resolve("out"), System.getProperty("rjc.rustc", ""), List.of(host), main,
                false, List.of(), application, boundary);
    }
}
