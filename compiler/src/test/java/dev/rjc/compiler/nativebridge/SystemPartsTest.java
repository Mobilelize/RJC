package dev.rjc.compiler.nativebridge;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.rjc.runtime.bridge.NativeTarget;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

/** Libraries for other systems, linked against names. That they load and run there is shown by the workflow every-system.yml. */
class SystemPartsTest {
    @TempDir Path directory;

    private static int number(byte[] file, int at) { return file[at] & 0xff | (file[at + 1] & 0xff) << 8; }

    /** The processor in the header of a library: what the file says, whatever its name. */
    private static String kind(byte[] file) {
        if (file[0] == 'M' && file[1] == 'Z') {
            int header = number(file, 0x3c) | number(file, 0x3e) << 16;
            return "windows " + Integer.toHexString(number(file, header + 4));
        }
        if (file[0] == 0x7f && file[1] == 'E') return "linux " + number(file, 18);
        return "mac " + Integer.toHexString(number(file, 0)) + " " + number(file, 4) + " " + (file[7] & 0xff);
    }

    @Test
    void oneBuildMakesTheLibrariesOfAllSystems() throws Exception {
        String rustc = System.getProperty("rjc.rustc", "");
        if (rustc.isEmpty()) rustc = RunCommand.rustc("");
        String version = RunCommand.said(List.of(rustc, "-Vv"));
        String sysroot = RunCommand.said(List.of(rustc, "--print", "sysroot")).strip();
        var targets = List.of(NativeTarget.values());
        String usual = System.clearProperty(SystemParts.EVERYWHERE);
        try {
            System.setProperty(SystemParts.EVERYWHERE, "true");
            boolean known = RustInstall.table().contains("release\t" + RustToolchain.require(version).release() + "\n");
            if (!known || !SystemParts.missing(targets, rustc, version, sysroot).isEmpty()) {
                System.out.println("NOT RUN: a build for all systems, as Rust's parts for them are not here. They come with: rjc install-rust --target all");
                return;
            }
            Path source = Files.createDirectories(directory.resolve("src"));
            Files.writeString(source.resolve("words.rs"), """
                    pub fn count(text: &str) -> i32 {
                        let path = std::env::temp_dir().join("words.txt");
                        std::fs::write(&path, text).unwrap();
                        let read = std::fs::read_to_string(&path).unwrap();
                        std::thread::spawn(move || read.split_whitespace().count() as i32).join().unwrap()
                    }
                    """);
            Files.writeString(source.resolve("Twice.java"), "public final class Twice { public static double root(double x) { return 2 * Math.sqrt(x); } }\n");
            Path jar = directory.resolve("all.jar");
            var said = new ByteArrayOutputStream();
            var to = new PrintStream(said, true, StandardCharsets.UTF_8);
            assertEquals(0, BuildCommand.run(List.of("--target", "all", "--rustc", rustc, "--out", jar.toString(), source.toString()), to, to), said.toString(StandardCharsets.UTF_8));
            var kinds = new HashMap<String, String>();
            try (var file = new java.util.zip.ZipFile(jar.toFile())) {
                for (NativeTarget target : targets) {
                    var names = new ArrayList<>(List.of(target.resource()));
                    if (target.advancedResource() != null) names.add(target.advancedResource());
                    for (String name : names) {
                        byte[] library = file.getInputStream(file.getEntry(name)).readAllBytes();
                        kinds.put(name.replace("META-INF/rjc/native/", ""), kind(library));
                        // Who built it is nobody's business.
                        assertFalse(new String(library, StandardCharsets.ISO_8859_1).contains(System.getProperty("user.home")), name);
                    }
                }
            }
            assertEquals(Map.of("x86_64-pc-windows-msvc/rjc_kernel.dll", "windows 8664", "x86_64-pc-windows-msvc/x86-64-v3/rjc_kernel.dll", "windows 8664",
                    "aarch64-pc-windows-msvc/rjc_kernel.dll", "windows aa64",
                    "x86_64-unknown-linux-gnu/librjc_kernel.so", "linux 62", "x86_64-unknown-linux-gnu/x86-64-v3/librjc_kernel.so", "linux 62",
                    "aarch64-unknown-linux-gnu/librjc_kernel.so", "linux 183",
                    "x86_64-apple-darwin/librjc_kernel.dylib", "mac facf 7 1", "x86_64-apple-darwin/x86-64-v3/librjc_kernel.dylib", "mac facf 7 1",
                    "aarch64-apple-darwin/librjc_kernel.dylib", "mac facf 12 1"), kinds);

            // A function that no system has must not wait for the user's program.
            Files.writeString(source.resolve("words.rs"), "extern \"C\" { fn nowhere_at_all() -> i32; }\npub fn count(_text: &str) -> i32 { unsafe { nowhere_at_all() } }\n");
            for (String target : List.of("x86_64-unknown-linux-gnu", "aarch64-apple-darwin")) {
                said.reset();
                assertEquals(1, BuildCommand.run(List.of("--target", target, "--rustc", rustc, "--out", jar.toString(), source.toString()), to, to));
                assertTrue(said.toString(StandardCharsets.UTF_8).contains("nowhere_at_all"), said.toString(StandardCharsets.UTF_8));
            }
        } finally {
            if (usual == null) System.clearProperty(SystemParts.EVERYWHERE);
            else System.setProperty(SystemParts.EVERYWHERE, usual);
        }
    }

    @Test
    void theOwnSystemKeepsItsLinker() {
        assertFalse(SystemParts.usedFor(NativeTarget.WINDOWS_X64, "x86_64-pc-windows-msvc"));
        assertFalse(SystemParts.usedFor(NativeTarget.WINDOWS_X64, "x86_64-pc-windows-gnullvm"));
        assertFalse(SystemParts.usedFor(NativeTarget.LINUX_X64, "x86_64-unknown-linux-gnu"));
        assertTrue(SystemParts.usedFor(NativeTarget.LINUX_ARM64, "x86_64-unknown-linux-gnu"));
        assertTrue(SystemParts.usedFor(NativeTarget.MAC_X64, "aarch64-apple-darwin"));
        assertEquals(List.of(NativeTarget.values()), BuildCommand.targets("all"));
        assertEquals(List.of(), BuildCommand.targets("beos"));
    }

    /** A name that libSystem does not have would link here and fail when a user's Mac loads the library. */
    @Test
    @EnabledOnOs(OS.MAC)
    void aMacHasEveryNameThatIsLinkedAgainst() throws Exception {
        String processor = System.getProperty("os.arch").equals("aarch64") ? "aarch64-apple-darwin" : "x86_64-apple-darwin";
        var system = java.lang.foreign.Linker.nativeLinker().defaultLookup();
        // Part of the program's own start, and not found by name.
        var unnamed = List.of("__tlv_bootstrap");
        assertArrayEquals(new String[0], SystemParts.macNames(processor).stream().filter(name -> !unnamed.contains(name) && system.find(name.substring(1)).isEmpty()).toArray());
    }
}
