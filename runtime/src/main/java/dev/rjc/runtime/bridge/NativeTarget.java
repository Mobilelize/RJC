package dev.rjc.runtime.bridge;

import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;

/** Target names shared by the native packager and the packaged loader. */
public enum NativeTarget {
    WINDOWS_X64("x86_64-pc-windows-msvc", "rjc_kernel.dll"),
    WINDOWS_ARM64("aarch64-pc-windows-msvc", "rjc_kernel.dll"),
    LINUX_X64("x86_64-unknown-linux-gnu", "librjc_kernel.so"),
    LINUX_ARM64("aarch64-unknown-linux-gnu", "librjc_kernel.so"),
    MAC_X64("x86_64-apple-darwin", "librjc_kernel.dylib"),
    MAC_ARM64("aarch64-apple-darwin", "librjc_kernel.dylib");

    private final String triple;
    private final String libraryName;

    NativeTarget(String triple, String libraryName) {
        this.triple = triple;
        this.libraryName = libraryName;
    }

    public String triple() { return triple; }
    public String libraryName() { return libraryName; }
    public String resource() { return "META-INF/rjc/native/" + triple + "/" + libraryName; }

    /** The processor level above the baseline that a JAR can also carry for x86-64. */
    public static final String ADVANCED_LEVEL = "x86-64-v3";

    /**
     * The library built for {@link #ADVANCED_LEVEL} (AVX2 and the features that came with it), or
     * null when the target has no such level. It is loaded only on a processor that has them all.
     */
    public String advancedResource() {
        return triple.startsWith("x86_64-") ? "META-INF/rjc/native/" + triple + "/" + ADVANCED_LEVEL + "/" + libraryName : null;
    }

    public static NativeTarget parse(String triple) {
        return Arrays.stream(values()).filter(target -> target.triple.equals(triple)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("unsupported RJC native target: " + triple));
    }

    public static Optional<NativeTarget> detect(String osName, String archName) {
        String os = osName.toLowerCase(Locale.ROOT);
        String arch = archName.toLowerCase(Locale.ROOT);
        boolean arm = arch.equals("aarch64") || arch.equals("arm64");
        if (!arm && !arch.equals("amd64") && !arch.equals("x86_64")) return Optional.empty();
        if (os.startsWith("windows")) return Optional.of(arm ? WINDOWS_ARM64 : WINDOWS_X64);
        if (os.startsWith("linux")) return Optional.of(arm ? LINUX_ARM64 : LINUX_X64);
        if (os.startsWith("mac") || os.equals("darwin")) return Optional.of(arm ? MAC_ARM64 : MAC_X64);
        return Optional.empty();
    }
}
