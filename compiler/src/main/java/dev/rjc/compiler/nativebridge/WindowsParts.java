package dev.rjc.compiler.nativebridge;

import dev.rjc.runtime.bridge.NativeTarget;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * How rustc builds a library for one target: Rust's own target, or for Windows, with {@code -Drjc.windowsParts=<folder>}, the
 * target {@code *-pc-windows-gnullvm}, which needs no linker or SDK of Microsoft. The folder holds what Rust's archives
 * {@code rust-std} and {@code rust-mingw} of that target have in {@code lib}; the linker is the {@code rust-lld} of every Rust.
 *
 * <p>Not {@code *-pc-windows-gnu}: its static C library has a sin and cos that are far off for large arguments (D-2026-12-26-02).
 * The library loads like one of the MSVC target, so it has the same place in the JAR.
 */
record WindowsParts(String triple, List<String> arguments, boolean used) {
    static final String PROPERTY = "rjc.windowsParts";
    /** The notice that MinGW-w64 asks for beside a binary with its runtime in it. */
    static final String NOTICE = "META-INF/licenses/MinGW-w64-runtime.txt";

    static WindowsParts of(NativeTarget target, String sysroot, String host) {
        String folder = System.getProperty(PROPERTY, "");
        if (folder.isBlank() || !target.triple().contains("-windows-")) return new WindowsParts(target.triple(), List.of(), false);
        String triple = target.triple().replace("-msvc", "-gnullvm");
        Path parts = Path.of(folder).toAbsolutePath();
        if (!Files.isDirectory(parts.resolve("lib/rustlib").resolve(triple).resolve("lib/self-contained"))) {
            throw new IllegalArgumentException(parts + " has no Rust parts for " + triple
                    + ". It needs the lib folders of Rust's archives rust-std and rust-mingw for that target");
        }
        Path linker = Path.of(sysroot, "lib", "rustlib", host, "bin", host.contains("-windows-") ? "rust-lld.exe" : "rust-lld");
        if (!Files.isRegularFile(linker)) throw new IllegalArgumentException("this Rust has no linker of its own: " + linker);
        return new WindowsParts(triple, List.of("--sysroot", parts.toString(), "-C", "link-self-contained=yes", "-C", "linker=" + linker,
                // Static: the unwinder is in the library, and no libunwind.dll beside it.
                "-C", "linker-flavor=ld.lld", "-C", "target-feature=+crt-static"), true);
    }

    static String notice() throws IOException {
        try (var text = WindowsParts.class.getResourceAsStream("MinGW-w64-runtime.txt")) {
            return new String(text.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        }
    }
}
