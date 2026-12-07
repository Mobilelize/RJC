package dev.rjc.compiler.nativebridge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

class RustToolchainTest {
    private static String verbose(String release) {
        return "rustc " + release + " (e408947bf 2026-03-25)\nbinary: rustc\n"
                + "commit-hash: e408947bfd200af42db322daf0fadfe7e26d3bd1\nhost: x86_64-pc-windows-msvc\n"
                + "release: " + release + "\nLLVM version: 21.1.8\n";
    }

    @Test
    void acceptsStableReleasesFromTheMinimum() {
        assertEquals("1.91.0", RustToolchain.require(verbose("1.91.0")).release());
        var later = RustToolchain.require(verbose("1.94.1"));
        assertEquals("1.94.1", later.release());
        assertEquals("e408947bfd200af42db322daf0fadfe7e26d3bd1", later.commit());
        assertEquals("2.0.0", RustToolchain.require(verbose("2.0.0")).release());
    }

    @Test
    void rejectsOlderPreReleaseAndUnreadableCompilers() {
        assertTrue(assertThrows(IllegalArgumentException.class, () -> RustToolchain.require(verbose("1.90.9")))
                .getMessage().contains("or later"));
        for (String release : new String[] {"1.96.0-nightly", "1.95.0-beta.3", "1.94.1-dev"}) {
            assertTrue(assertThrows(IllegalArgumentException.class, () -> RustToolchain.require(verbose(release)))
                    .getMessage().contains("stable"));
        }
        assertThrows(IllegalArgumentException.class, () -> RustToolchain.require("not a compiler"));
    }

    @Test
    void minimumMatchesTheCanonicalDefinition() throws IOException {
        Path root = Path.of("").toAbsolutePath();
        while (root != null && !Files.exists(root.resolve("definitions/toolchain.json"))) root = root.getParent();
        var matcher = Pattern.compile("\"minimum\"\\s*:\\s*\"([^\"]+)\"")
                .matcher(Files.readString(root.resolve("definitions/toolchain.json")));
        assertTrue(matcher.find());
        assertEquals(matcher.group(1), RustToolchain.MINIMUM);
    }
}
