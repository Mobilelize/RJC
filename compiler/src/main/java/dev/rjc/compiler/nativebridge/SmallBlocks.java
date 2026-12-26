package dev.rjc.compiler.nativebridge;

import dev.rjc.runtime.bridge.NativeTarget;
import java.nio.file.Path;
import java.util.List;

/**
 * The allocator crate of a library ({@code rust/small_blocks.rs}). Used for Windows, where the system heap is slow for small
 * blocks and where it was measured, and from the Rust version whose std was read: before it, std may keep its list of
 * thread-local destructors in memory of the global allocator, which would call itself (std/src/sys/thread_local/destructors/list.rs,
 * core/src/alloc/global.rs "Re-entrance", 1.94.1).
 */
final class SmallBlocks {
    static final String SINCE = "1.94.1";
    static final String CRATE = "rjc_small_blocks";
    /** Last in the source of every library. */
    static final String USE = "\n#[cfg(rjc_small_blocks)]\nextern crate " + CRATE + " as _;\n";

    private SmallBlocks() {}

    static boolean usedFor(NativeTarget target, RustToolchain.Version toolchain) {
        return target.triple().contains("-windows-") && RustToolchain.compare(toolchain.release(), SINCE) >= 0;
    }

    static List<String> command(WindowsParts target, Path source, Path library) {
        var command = new java.util.ArrayList<>(List.of("--edition=2021", "--crate-type=rlib", "--crate-name=" + CRATE, "-O", "-C", "codegen-units=1",
                "--target", target.triple(), "-o", library.toString(), source.toString()));
        command.addAll(target.arguments());
        return command;
    }

    /** What a library that uses it adds to its own command. */
    static List<String> arguments(Path library) {
        return List.of("--cfg", CRATE, "--extern", CRATE + "=" + library);
    }

    /** An argument for the key of the library cache: the crate by its contents, not by its place in a temporary folder. */
    static String key(String argument) {
        return argument.startsWith(CRATE + "=") ? CRATE + "=" + RustSources.text("small_blocks") : argument;
    }
}
