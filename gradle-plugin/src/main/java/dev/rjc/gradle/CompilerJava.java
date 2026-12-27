package dev.rjc.gradle;

import java.nio.file.Path;
import java.util.List;
import org.gradle.api.Project;
import org.gradle.api.plugins.JavaPluginExtension;
import org.gradle.jvm.toolchain.JavaLanguageVersion;
import org.gradle.jvm.toolchain.JavaToolchainService;

/** Finds the Java for the compiler without a change to that of the project: the one of the project or of Gradle if it is new enough, RJC's own, or any that Gradle finds. */
final class CompilerJava {
    /** Tried in this order: first those that are supported for long. */
    private static final List<Integer> VERSIONS = List.of(25, 26, 24, 23, 22);

    private final Project project;
    private final JavaPluginExtension java;
    private String command;
    private int toolchain;

    CompilerJava(Project project, JavaPluginExtension java) {
        this.project = project;
        this.java = java;
    }

    /** The java command; empty when there is none. */
    String command() {
        find();
        return command;
    }

    /** The version of a toolchain that Gradle has for it, or 0. */
    int toolchain() {
        find();
        return toolchain;
    }

    private void find() {
        if (command != null) return;
        var own = java.getToolchain().getLanguageVersion();
        int running = Runtime.version().feature();
        if (own.isPresent() && own.get().asInt() >= RjcPlugin.COMPILER_JAVA && toolchain(own.get().asInt())) return;
        if (running >= RjcPlugin.COMPILER_JAVA) {
            command = Path.of(System.getProperty("java.home"), "bin", "java").toString();
            toolchain = running;
            return;
        }
        var installed = JavaInstall.here().flatMap(JavaInstall::java);
        if (installed.isPresent()) {
            command = installed.get();
            return;
        }
        for (int version : VERSIONS) if (toolchain(version)) return;
        command = "";
    }

    private boolean toolchain(int version) {
        try {
            command = project.getExtensions().getByType(JavaToolchainService.class).launcherFor(wanted -> wanted.getLanguageVersion().set(JavaLanguageVersion.of(version)))
                    .get().getExecutablePath().getAsFile().getPath();
            toolchain = version;
            return true;
        } catch (RuntimeException missing) {
            // Gradle says with an exception that it has none of this version.
            return false;
        }
    }
}
