package dev.rjc.gradle;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import javax.inject.Inject;
import org.gradle.api.DefaultTask;
import org.gradle.api.GradleException;
import org.gradle.api.file.ArchiveOperations;
import org.gradle.api.file.ConfigurableFileCollection;
import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.file.FileSystemOperations;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.provider.ListProperty;
import org.gradle.api.provider.Property;
import org.gradle.api.tasks.CacheableTask;
import org.gradle.api.tasks.Classpath;
import org.gradle.api.tasks.Input;
import org.gradle.api.tasks.InputFile;
import org.gradle.api.tasks.InputFiles;
import org.gradle.api.tasks.Internal;
import org.gradle.api.tasks.Optional;
import org.gradle.api.tasks.OutputDirectory;
import org.gradle.api.tasks.OutputFile;
import org.gradle.api.tasks.PathSensitive;
import org.gradle.api.tasks.PathSensitivity;
import org.gradle.api.tasks.SkipWhenEmpty;
import org.gradle.api.tasks.TaskAction;
import org.gradle.process.ExecOperations;

/** Compiles a folder of native code to a JAR, with {@code rjc build} in a JVM of its own. */
@CacheableTask
public abstract class RjcBuild extends DefaultTask {
    /** All files of the folder: a Rust file can read others. */
    @InputFiles @SkipWhenEmpty @PathSensitive(PathSensitivity.RELATIVE)
    public abstract ConfigurableFileCollection getSources();

    @Internal public abstract DirectoryProperty getSourceFolder();

    @Classpath public abstract ConfigurableFileCollection getCompiler();

    /** The JARs that the native code uses. */
    @Classpath public abstract ConfigurableFileCollection getLibraries();

    @Input public abstract Property<Integer> getJavaRelease();

    @Input public abstract ListProperty<String> getTargets();

    /** The system that runs the build, for which it builds when no target is named. */
    @Input public abstract Property<String> getHost();

    @InputFile @Optional @PathSensitive(PathSensitivity.NONE)
    public abstract RegularFileProperty getConfig();

    @Internal public abstract Property<Boolean> getInstallRust();

    @Input @Optional public abstract Property<String> getRustc();

    /** What rustc says of itself: a newer Rust builds again. */
    @Input public abstract Property<String> getRustVersion();

    /** The java command that runs the compiler: Java 22 or later. */
    @Internal public abstract Property<String> getJava();

    @OutputFile public abstract RegularFileProperty getJar();

    /** What the JAR holds, for the JAR of the project and for projects that compile against this one. */
    @OutputDirectory public abstract DirectoryProperty getClasses();

    @Inject protected abstract FileSystemOperations getFiles();

    @Inject protected abstract ArchiveOperations getArchives();

    @Inject protected abstract ExecOperations getProcesses();

    @TaskAction void build() {
        var arguments = new ArrayList<>(List.of("build", "--out", getJar().get().getAsFile().getPath(), "--java-release", getJavaRelease().get().toString()));
        for (var library : getLibraries()) if (library.getName().endsWith(".jar")) arguments.addAll(List.of("--jar", library.getPath()));
        for (String target : getTargets().get()) arguments.addAll(List.of("--target", target));
        if (getConfig().isPresent()) arguments.addAll(List.of("--config", getConfig().get().getAsFile().getPath()));
        if (getRustc().isPresent()) arguments.addAll(List.of("--rustc", getRustc().get()));
        if (getInstallRust().get()) arguments.add("--install-rust");
        arguments.add(getSourceFolder().get().getAsFile().getPath());
        var said = new ByteArrayOutputStream();
        var result = getProcesses().javaexec(java -> {
            java.setExecutable(getJava().get());
            java.setClasspath(getCompiler());
            java.getMainClass().set("dev.rjc.compiler.Rjc");
            java.setArgs(arguments);
            java.jvmArgs("-Dstderr.encoding=UTF-8", "-XX:+UseSerialGC");
            java.setErrorOutput(said);
            java.setIgnoreExitValue(true);
        });
        String text = said.toString(StandardCharsets.UTF_8).strip();
        if (result.getExitValue() != 0) {
            throw new GradleException(text.contains("rjc install-rust")
                    ? "RJC needs a Rust compiler. Let it download its own with  rjc { installRust = true }  in build.gradle, or install Rust from https://rustup.rs" : text);
        }
        getFiles().sync(files -> files.from(getArchives().zipTree(getJar().get().getAsFile())).into(getClasses()));
        if (!text.isEmpty()) getLogger().warn(text);
    }
}
