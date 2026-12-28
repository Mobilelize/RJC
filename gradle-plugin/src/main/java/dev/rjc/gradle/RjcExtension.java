package dev.rjc.gradle;

import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.provider.ListProperty;
import org.gradle.api.provider.Property;

/** The {@code rjc { }} block of a build script. Nothing in it is needed for a first native method. */
public abstract class RjcExtension {
    /** The folder of the native code; src/main/rjc. */
    public abstract DirectoryProperty getSourceFolder();

    /** The folder of native code for the project's tests; src/test/rjc. It is not in the project's JAR. */
    public abstract DirectoryProperty getTestSourceFolder();

    /** The lowest Java version that runs the result: 8, 11, 17, 21 or 22. By default the highest of these that the project's own classes allow. */
    public abstract Property<Integer> getJavaRelease();

    /**
     * The systems that the project's JAR is for: "all", "host" for the one that runs the build, or names such as x86_64-pc-windows-msvc.
     * All of them unless this is set. Running and testing the project builds for this computer only.
     */
    public abstract ListProperty<String> getTargets();

    /** The policy of the native code, an rjc.toml. */
    public abstract RegularFileProperty getConfig();

    /** Whether RJC downloads its own Rust when the computer has none. */
    public abstract Property<Boolean> getInstallRust();

    /** Whether RJC downloads its own Java for its compiler when the computer has none of version 22 or later. The project does not use it. */
    public abstract Property<Boolean> getInstallJava();

    /** The Rust compiler to use, instead of rustup's stable one or RJC's own. */
    public abstract Property<String> getRustc();
}
