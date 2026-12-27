package dev.rjc.compiler.nativebridge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.jar.JarFile;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Rust files that name crates: how the names are read, and a build with crates from a folder that stands for crates.io, so without a network. */
class RustCratesTest {
    @TempDir Path directory;

    private record Ran(int status, String text) {}

    private static String named(String text) {
        return RustCrates.named(Path.of("a.rs"), text.replace('|', '\n'));
    }

    @Test
    void theFormsOfRustScript() {
        assertEquals("[dependencies]\na = \"*\"\nb=\"1.2\"\nc = { version = \"1\", features = [\"x\", \"y\"] }\n",
                named("#!/usr/bin/env rust-script||// cargo-deps: a, b=\"1.2\", c = { version = \"1\", features = [\"x\", \"y\"] }|fn main() {}"));
        assertEquals("[dependencies]\na = \"1\"\n\n[dependencies.b]\nversion = \"2\"\n",
                named("//! What it does.|//! ```cargo|//! [dependencies]|//! a = \"1\"|//!|//! [dependencies.b]|//! version = \"2\"|//! ```|//! More.|"));
        // Only a comment at the start, and only this kind of block.
        assertEquals("", named("use a::B;|// cargo-deps: a|"));
        assertEquals("", named("//! ```|//! [dependencies]|//! ```|"));
        assertEquals("", named("#![allow(unused)]|"));
        assertEquals("", named(""));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '~', quoteCharacter = '^', value = {
            "//! ```cargo|//! [profile.release]|//! ```~a.rs:2: RJC reads only [dependencies]",
            "//! ```cargo|//! [dependencies]|//! a = { path = \"../a\" }|//! ```~a.rs:3: a crate of a folder",
            "//! ```cargo|//! [dependencies]|fn main() {}~has no end",
    })
    void whatIsRefused(String text, String reason) {
        String message = assertThrows(UnsupportedJava.class, () -> named(text)).getMessage();
        assertTrue(message.contains(reason), message);
    }

    @Test
    void json() {
        assertEquals("{a=[1, -2.5e3, true, null], b={}, c=x\"\n\u00e9/}", String.valueOf(Json.read(" {\"a\": [1, -2.5e3, true, null], \"b\": {}, \"c\": \"x\\\"\\n\\u00e9\\/\"} ")));
        for (String wrong : List.of("", "{", "[1", "[1]]", "{\"a\" 1}", "\"a")) assertThrows(IllegalArgumentException.class, () -> Json.read(wrong), wrong);
    }

    /** A crate of the folder that replaces crates.io: files are pairs of a path and a text. */
    private void crate(String name, String version, String manifest, String... files) throws Exception {
        Path folder = Files.createDirectories(directory.resolve("registry").resolve(name).resolve("src")).getParent();
        Files.writeString(folder.resolve("Cargo.toml"), "[package]\nname = \"" + name + "\"\nversion = \"" + version + "\"\nedition = \"2021\"\nlicense = \"MIT\"\n" + manifest);
        Files.writeString(folder.resolve(".cargo-checksum.json"), "{\"files\":{}}");
        for (int index = 0; index < files.length; index += 2) Files.writeString(folder.resolve(files[index]), files[index + 1]);
    }

    private Ran rjc(String... arguments) throws Exception {
        var command = new ArrayList<>(List.of(Path.of(System.getProperty("java.home"), "bin", "java").toString(), "-Drjc.home=" + directory.resolve("home"),
                "-Drjc.cargoHome=" + directory.resolve("cargo"), "-cp", System.getProperty("java.class.path"), "dev.rjc.compiler.Rjc", "run"));
        if (!System.getProperty("rjc.rustc", "").isEmpty()) command.addAll(List.of("--rustc", System.getProperty("rjc.rustc")));
        command.addAll(List.of(arguments));
        var process = new ProcessBuilder(command).directory(directory.toFile()).redirectErrorStream(true).start();
        process.getOutputStream().close();
        String text = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        return new Ran(process.waitFor(), text.replace("\r\n", "\n"));
    }

    @Test
    void aProgramWithCrates() throws Exception {
        assumeFalse(Boolean.getBoolean("rjc.skipNative"), "native execution skipped by -PrjcSkipNative=true");
        // A build script, a feature, a macro, a crate that needs another, and one with another name here.
        crate("tiny-base", "1.2.0", "build = \"build.rs\"\n[features]\nloud = []\n", "build.rs",
                "fn main() { std::fs::write(std::path::Path::new(&std::env::var(\"OUT_DIR\").unwrap()).join(\"made.rs\"), \"pub const MADE: i32 = 40;\").unwrap(); }\n",
                "src/lib.rs", "include!(concat!(env!(\"OUT_DIR\"), \"/made.rs\"));\npub fn say(x: &str) -> String { if cfg!(feature = \"loud\") { x.to_uppercase() } else { x.to_string() } }\n"
                        + "pub fn fail() { panic!(\"from the crate at {}\", file!()) }\n", "LICENSE-MIT", "the license of tiny-base\n");
        crate("tiny-macro", "0.3.0", "[lib]\nproc-macro = true\n", "src/lib.rs",
                "#[proc_macro]\npub fn two(_: proc_macro::TokenStream) -> proc_macro::TokenStream { \"2\".parse().unwrap() }\n");
        crate("tiny-top", "2.0.0", "[dependencies]\ntiny-base = \"1\"\n", "src/lib.rs", "pub fn made() -> i32 { tiny_base::MADE }\n");
        Files.createDirectories(directory.resolve("cargo"));
        Files.writeString(directory.resolve("cargo").resolve("config.toml"), "[source.crates-io]\nreplace-with = \"folder\"\n[source.folder]\ndirectory = '" + directory.resolve("registry") + "'\n");
        Path words = Files.writeString(directory.resolve("words.rs"), """
                //! ```cargo
                //! [dependencies]
                //! tiny-base = { version = "1", features = ["loud"] }
                //! tiny-macro = "0.3"
                //! top = { package = "tiny-top", version = "2" }
                //! ```
                pub fn answer() -> i32 { top::made() + tiny_macro::two!() }
                pub fn say(text: &str) -> String { tiny_base::say(text) }
                pub fn fail() { tiny_base::fail() }
                """);
        Files.writeString(directory.resolve("App.java"), """
                public final class App {
                    public static void main(String[] args) {
                        System.out.println(Words.answer() + " " + Words.say("hello"));
                        try {
                            Words.fail();
                        } catch (RuntimeException panic) {
                            System.out.println(panic.getMessage().contains("from the crate at"));
                            System.out.println(panic.getMessage().contains(args[0]));
                        }
                    }
                }
                """);
        var arguments = new String[] {"App.java", "words.rs", "--", directory.getFileName().toString()};
        var first = rjc(arguments);
        assertEquals(0, first.status(), first.text());
        assertTrue(first.text().endsWith("42 HELLO\ntrue\nfalse\n") && first.text().contains("RJC builds the crates of words.rs"), first.text());
        String lock = Files.readString(directory.resolve("words.lock"));
        assertTrue(lock.contains("name = \"tiny-top\"\nversion = \"2.0.0\"") && lock.contains("name = \"tiny-macro\""), lock);
        // The JAR has the licenses of the code in it.
        try (var files = Files.walk(directory.resolve("home").resolve("runs")); var jar = new JarFile(files.filter(file -> file.endsWith("program.jar")).findFirst().orElseThrow().toFile())) {
            assertEquals("the license of tiny-base\n", new String(jar.getInputStream(jar.getEntry("META-INF/licenses/crates/tiny-base-1.2.0/LICENSE-MIT")).readAllBytes(), StandardCharsets.UTF_8));
            assertEquals("tiny-base-1.2.0\tMIT\t|tiny-macro-0.3.0\tMIT\t|tiny-top-2.0.0\tMIT\t",
                    String.join("|", new String(jar.getInputStream(jar.getEntry("META-INF/licenses/crates/crates.txt")).readAllBytes(), StandardCharsets.UTF_8).lines().toList()));
        }
        assertEquals("42 HELLO\ntrue\nfalse\n", rjc(arguments).text());
        // Another function, the same crates: only the file is built again.
        Files.writeString(words, Files.readString(words).replace("tiny_base::say(text)", "tiny_base::say(text) + \"!\""));
        assertEquals("42 HELLO!\ntrue\nfalse\n", rjc(arguments).text());
        // A program of its own, whose crate does not exist, and then does.
        Files.writeString(directory.resolve("solo.rs"), "// cargo-deps: tiny-none=\"1\"\nfn main() { println!(\"{}\", tiny_base::MADE); }\n");
        var missing = rjc("solo.rs");
        assertEquals(1, missing.status());
        assertTrue(missing.text().contains("cargo could not resolve the crates of solo.rs") && missing.text().contains("tiny-none"), missing.text());
        assertFalse(missing.text().contains("\tat "), missing.text());
        Files.writeString(directory.resolve("solo.rs"), "// cargo-deps: tiny-base\nfn main() { println!(\"{}\", tiny_base::MADE); }\n");
        var solo = rjc("solo.rs");
        assertTrue(solo.status() == 0 && solo.text().endsWith("40\n"), solo.text());
    }
}
