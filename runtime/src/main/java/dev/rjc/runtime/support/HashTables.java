package dev.rjc.runtime.support;

import java.util.Locale;

/**
 * The machine-dependent constants of hashbrown, the table of Rust's HashMap and HashSet, for the
 * machine this JVM runs on: the generated hash collections size their tables by them, so a
 * capacity is what Rust gives on the same machine. Not a Rust item.
 *
 * <p>hashbrown 0.16.1 src/control/group/mod.rs 1-39 picks the control group by target: SSE2 on x86 and
 * x86_64 (16 bytes, sse2.rs), NEON on little-endian aarch64 (8 bytes, neon.rs 17), otherwise a
 * machine word (generic.rs 13-19: 8 bytes on 64-bit targets). The width enters
 * {@code capacity_to_buckets} (raw/mod.rs 105-165: the smallest capacity of a small table) and
 * {@code TableLayout} (205-215, 218-237: control alignment and bytes).
 */
public final class HashTables {
    /** hashbrown's Group::WIDTH on this machine. */
    public static final int GROUP_WIDTH = groupWidth(System.getProperty("os.arch", ""));

    private HashTables() {
    }

    static int groupWidth(String arch) {
        String name = arch.toLowerCase(Locale.ROOT);
        boolean x86 = name.equals("amd64") || name.equals("x86_64") || name.equals("x86") || name.matches("i[3-6]86");
        return x86 ? 16 : 8;
    }

    /** capacity_to_buckets' smallest capacity for an entry of the given size (raw/mod.rs 133-138). */
    public static int minCapacity(int entrySize) {
        return minCapacity(GROUP_WIDTH, entrySize);
    }

    static int minCapacity(int width, int entrySize) {
        if (width == 16) return entrySize <= 1 ? 14 : entrySize <= 3 ? 7 : 3;
        if (width == 8) return entrySize <= 1 ? 7 : 3;
        return 3;
    }
}
