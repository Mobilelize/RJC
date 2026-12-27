package dev.rjc.gradle;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import javax.inject.Inject;
import org.gradle.api.DefaultTask;
import org.gradle.api.GradleException;
import org.gradle.api.file.ConfigurableFileCollection;
import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.file.FileSystemOperations;
import org.gradle.api.provider.Property;
import org.gradle.api.tasks.CacheableTask;
import org.gradle.api.tasks.Classpath;
import org.gradle.api.tasks.InputFiles;
import org.gradle.api.tasks.Internal;
import org.gradle.api.tasks.OutputDirectory;
import org.gradle.api.tasks.PathSensitive;
import org.gradle.api.tasks.PathSensitivity;
import org.gradle.api.tasks.TaskAction;
import org.gradle.process.ExecOperations;

/** Writes the Java classes of the Rust files as sources, for the IDE and for source JARs. It needs no Rust compiler. */
@CacheableTask
public abstract class RjcSources extends DefaultTask {
    @InputFiles @PathSensitive(PathSensitivity.RELATIVE)
    public abstract ConfigurableFileCollection getSources();

    @Internal public abstract DirectoryProperty getSourceFolder();

    @Classpath public abstract ConfigurableFileCollection getCompiler();

    /** The java command that runs the compiler: Java 22 or later. */
    @Internal public abstract Property<String> getJava();

    @OutputDirectory public abstract DirectoryProperty getJavaFiles();

    @Inject protected abstract FileSystemOperations getFiles();

    @Inject protected abstract ExecOperations getProcesses();

    @TaskAction void write() {
        var folder = getJavaFiles().get().getAsFile();
        // Those of a Rust file that is gone go too.
        getFiles().delete(files -> files.delete(folder));
        folder.mkdirs();
        if (getSources().getFiles().stream().noneMatch(file -> file.getName().endsWith(".rs"))) return;
        var said = new ByteArrayOutputStream();
        var result = getProcesses().javaexec(java -> {
            java.setExecutable(getJava().get());
            java.setClasspath(getCompiler());
            java.getMainClass().set("dev.rjc.compiler.Rjc");
            java.args("sources", "--out", folder.getPath(), getSourceFolder().get().getAsFile().getPath());
            java.jvmArgs("-Dstderr.encoding=UTF-8", "-XX:+UseSerialGC", "-XX:TieredStopAtLevel=1");
            java.setErrorOutput(said);
            java.setIgnoreExitValue(true);
        });
        String text = said.toString(StandardCharsets.UTF_8).strip();
        if (result.getExitValue() != 0) throw new GradleException(text);
        if (!text.isEmpty()) getLogger().warn(text);
    }
}
