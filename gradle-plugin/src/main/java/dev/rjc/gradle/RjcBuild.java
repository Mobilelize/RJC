package dev.rjc.gradle;

import java.util.ArrayList;
import java.util.List;
import javax.inject.Inject;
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

/** Compiles a folder of native code to a JAR, with {@code rjc build} in a JVM of its own. */
@CacheableTask
public abstract class RjcBuild extends CompilerTask {
    /** All files of the folder: a Rust file can read others. */
    @InputFiles @SkipWhenEmpty @PathSensitive(PathSensitivity.RELATIVE)
    public abstract ConfigurableFileCollection getSources();

    @Internal public abstract DirectoryProperty getSourceFolder();

    /** The JARs that the native code uses. */
    @Classpath public abstract ConfigurableFileCollection getLibraries();

    @Input public abstract Property<Integer> getJavaRelease();

    @Input public abstract ListProperty<String> getTargets();

    /** The system that runs the build, for which it builds when no target is named. */
    @Input public abstract Property<String> getHost();

    @InputFile @Optional @PathSensitive(PathSensitivity.NONE)
    public abstract RegularFileProperty getConfig();

    @Internal public abstract Property<Boolean> getInstallRust();

    /** Whether nothing may be downloaded: Gradle's --offline. */
    @Internal public abstract Property<Boolean> getOffline();

    @Input @Optional public abstract Property<String> getRustc();

    /** What rustc says of itself: a newer Rust builds again. */
    @Input public abstract Property<String> getRustVersion();

    @OutputFile public abstract RegularFileProperty getJar();

    /** What the JAR holds, for the JAR of the project and for projects that compile against this one. */
    @OutputDirectory public abstract DirectoryProperty getClasses();

    @Inject protected abstract FileSystemOperations getFiles();

    @Inject protected abstract ArchiveOperations getArchives();

    @TaskAction void build() {
        String java = java();
        if (java == null) throw new GradleException(missing());
        var arguments = new ArrayList<>(List.of("build", "--out", getJar().get().getAsFile().getPath(), "--java-release", getJavaRelease().get().toString()));
        // A project may have native code for its tests only: there is no JAR of its other native code then.
        for (var library : getLibraries()) if (library.getName().endsWith(".jar") && library.isFile()) arguments.addAll(List.of("--jar", library.getPath()));
        for (String target : getTargets().get()) arguments.addAll(List.of("--target", target));
        if (getConfig().isPresent()) arguments.addAll(List.of("--config", getConfig().get().getAsFile().getPath()));
        if (getRustc().isPresent()) arguments.addAll(List.of("--rustc", getRustc().get()));
        if (getInstallRust().get()) arguments.add("--install-rust");
        boolean others = getTargets().get().stream().anyMatch(target -> !target.equals("host"));
        if (others && !getOffline().get()) arguments.add("--install-targets");
        arguments.add(getSourceFolder().get().getAsFile().getPath());
        var said = run(java, arguments);
        String text = said.text();
        if (said.status() != 0) {
            if (text.contains("rjc install-rust --target")) {
                throw new GradleException(text + "\nA build without --offline downloads them once. For a JAR for this computer's system only:  rjc { targets = ['host'] }");
            }
            throw new GradleException(text.contains("rjc install-rust")
                    ? "RJC needs a Rust compiler. Let it download its own with  rjc { installRust = true }  in build.gradle, or install Rust from https://rustup.rs" : text);
        }
        getFiles().sync(files -> files.from(getArchives().zipTree(getJar().get().getAsFile())).into(getClasses()));
        if (!text.isEmpty()) getLogger().warn(text);
    }
}
