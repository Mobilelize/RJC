package dev.rjc.gradle;

import java.util.List;
import javax.inject.Inject;
import org.gradle.api.GradleException;
import org.gradle.api.file.ConfigurableFileCollection;
import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.file.FileSystemOperations;
import org.gradle.api.tasks.CacheableTask;
import org.gradle.api.tasks.InputFiles;
import org.gradle.api.tasks.Internal;
import org.gradle.api.tasks.OutputDirectory;
import org.gradle.api.tasks.PathSensitive;
import org.gradle.api.tasks.PathSensitivity;
import org.gradle.api.tasks.TaskAction;

/** Writes the Java classes of the Rust files as sources, for the IDE and for source JARs. It needs no Rust compiler. */
@CacheableTask
public abstract class RjcSources extends CompilerTask {
    @InputFiles @PathSensitive(PathSensitivity.RELATIVE)
    public abstract ConfigurableFileCollection getSources();

    @Internal public abstract DirectoryProperty getSourceFolder();

    @OutputDirectory public abstract DirectoryProperty getJavaFiles();

    @Inject protected abstract FileSystemOperations getFiles();

    @TaskAction void write() {
        var folder = getJavaFiles().get().getAsFile();
        // Those of a Rust file that is gone go too.
        getFiles().delete(files -> files.delete(folder));
        folder.mkdirs();
        if (getSources().getFiles().stream().noneMatch(file -> file.getName().endsWith(".rs"))) return;
        String java = java();
        if (java == null) {
            // An IDE must be able to load the project; the build says it as an error.
            getLogger().warn(missing());
            return;
        }
        var said = run(java, List.of("sources", "--out", folder.getPath(), getSourceFolder().get().getAsFile().getPath()), "-XX:TieredStopAtLevel=1");
        String text = said.text();
        if (said.status() != 0) throw new GradleException(text);
        if (!text.isEmpty()) getLogger().warn(text);
    }
}
