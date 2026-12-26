package dev.rjc.compiler.nativebridge;

import java.util.regex.Pattern;

/**
 * Accepted Rust compilers. {@code definitions/toolchain.json} is the canonical definition;
 * {@code RustToolchainTest} fails when {@link #MINIMUM} differs from it.
 */
final class RustToolchain {
    static final String MINIMUM = "1.91.0";
    private static final Pattern STABLE = Pattern.compile("(\\d+)\\.(\\d+)\\.(\\d+)");

    private RustToolchain() {}

    record Version(String release, String commit) {}

    /** The target of the compiler itself, from {@code rustc -Vv}. */
    static String host(String verbose) {
        return verbose.lines().filter(line -> line.startsWith("host: ")).map(line -> line.substring("host: ".length()).strip()).findFirst().orElse("");
    }

    /** Parses {@code rustc -Vv} and rejects pre-release channels and releases below the minimum. */
    static Version require(String verbose) {
        String release = null;
        String commit = "unknown";
        for (String line : verbose.lines().toList()) {
            if (line.startsWith("release: ")) release = line.substring("release: ".length()).strip();
            if (line.startsWith("commit-hash: ")) commit = line.substring("commit-hash: ".length()).strip();
        }
        if (release == null) throw new IllegalArgumentException("unrecognized rustc version output: " + verbose.strip());
        if (!STABLE.matcher(release).matches()) {
            throw new IllegalArgumentException("native packaging requires stable Rust; found " + release);
        }
        if (compare(release, MINIMUM) < 0) {
            throw new IllegalArgumentException("native packaging requires Rust " + MINIMUM + " or later; found " + release);
        }
        return new Version(release, commit);
    }

    static int compare(String left, String right) {
        String[] a = left.split("\\.");
        String[] b = right.split("\\.");
        for (int i = 0; i < 3; i++) {
            int order = Integer.compare(Integer.parseInt(a[i]), Integer.parseInt(b[i]));
            if (order != 0) return order;
        }
        return 0;
    }
}
