package dev.rjc.runtime.bridge;

import java.security.CodeSource;

/**
 * Which native JARs these runtime classes serve. Every native JAR carries the number of the RJC that built it, and several JARs of one
 * program can share one runtime, the newest: it serves all numbers from {@link #OLDEST} to {@link #ABI}.
 *
 * <p>{@code definitions/runtime-api.txt} records since which number each public member exists. {@code RuntimeApiTest} compares: a new member
 * needs a new ABI, and one that is gone or changed raises OLDEST, because a JAR that was built before may call it.
 */
public final class RuntimeVersion {
    /**
     * Version of the contract between generated bindings, this runtime and the generated library: the runtime's public members, export
     * names, signatures, the result structure and the status codes. Change it with any of them.
     */
    public static final long ABI = 9;
    /** The oldest contract that this runtime still fulfils. Native code of two JARs calls each other when both are built for the same one. */
    public static final long OLDEST = 6;

    private RuntimeVersion() {}

    /** Fails unless this runtime serves a JAR that was built for the version; the first thing a binding class does. */
    public static void require(long version, Class<?> binding) {
        if (version > ABI) {
            throw new IllegalStateException(jar(binding) + " needs version " + version + " of the RJC runtime, and the first one on the class path, in "
                    + jar(RuntimeVersion.class) + ", is version " + ABI + ". Put the newest one first");
        }
        if (version < OLDEST) {
            throw new IllegalStateException(jar(binding) + " was built for version " + version + " of the RJC runtime. The one in " + jar(RuntimeVersion.class)
                    + " serves versions " + OLDEST + " to " + ABI + ". Rebuild " + jar(binding));
        }
        // A runtime from before this class: the JVM takes each class from the first JAR that has it.
        same(NativeHandle.class);
    }

    /** Fails when the class comes from another JAR than this one: two runtimes in one class loader are mixed. */
    private static void same(Class<?> other) {
        CodeSource mine = RuntimeVersion.class.getProtectionDomain().getCodeSource(), its = other.getProtectionDomain().getCodeSource();
        if (mine != null && its != null && mine.getLocation() != null && !mine.getLocation().equals(its.getLocation())) throw mixed(other);
    }

    static IllegalStateException mixed(Class<?> other) {
        return new IllegalStateException("two versions of the RJC runtime are mixed: " + other.getName() + " comes from " + jar(other) + ", and "
                + RuntimeVersion.class.getName() + " from " + jar(RuntimeVersion.class) + ". Put the JAR with the newest one first");
    }

    /** Whether this runtime serves the version that a library reports. */
    static boolean serves(long version) {
        return version >= OLDEST && version <= ABI;
    }

    /** ABI as this class has it when it runs. A use of the constant is copied into the class that uses it. */
    static long running() {
        return ABI;
    }

    /** The name of the JAR a class comes from. */
    static String jar(Class<?> type) {
        CodeSource source = type.getProtectionDomain().getCodeSource();
        if (source == null || source.getLocation() == null) return type.getName();
        String path = source.getLocation().getPath();
        return path.substring(path.lastIndexOf('/') + 1);
    }
}
