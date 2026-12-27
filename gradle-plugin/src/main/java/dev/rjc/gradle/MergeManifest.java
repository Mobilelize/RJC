package dev.rjc.gradle;

import java.io.File;
import org.gradle.api.Action;
import org.gradle.api.Task;
import org.gradle.api.provider.Provider;
import org.gradle.api.tasks.bundling.Jar;

/** Adds the manifest of the native JAR to that of the project's JAR; what the project says itself stays. Public for the configuration cache of Gradle 8. */
public record MergeManifest(Provider<File> manifest) implements Action<Task> {
    @Override public void execute(Task task) {
        if (!manifest.get().isFile()) return;
        ((Jar) task).getManifest().from(manifest.get(), merge -> merge.eachEntry(entry -> {
            if (entry.getBaseValue() != null) entry.setValue(entry.getBaseValue());
        }));
    }
}
