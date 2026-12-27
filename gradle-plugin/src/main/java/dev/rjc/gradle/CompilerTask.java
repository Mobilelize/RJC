package dev.rjc.gradle;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import javax.inject.Inject;
import org.gradle.api.DefaultTask;
import org.gradle.api.GradleException;
import org.gradle.api.file.ConfigurableFileCollection;
import org.gradle.api.provider.Property;
import org.gradle.api.tasks.Classpath;
import org.gradle.api.tasks.Internal;
import org.gradle.process.ExecOperations;
import org.gradle.work.DisableCachingByDefault;

/** A task that runs the RJC compiler, in a JVM of its own: the project and Gradle may use a Java that is too old for it. */
@DisableCachingByDefault(because = "each kind of task says it for itself")
public abstract class CompilerTask extends DefaultTask {
    @Classpath public abstract ConfigurableFileCollection getCompiler();

    /** The java command that runs the compiler, of Java 22 or later; empty when this computer has none. */
    @Internal public abstract Property<String> getJava();

    @Internal public abstract Property<Boolean> getInstallJava();

    @Inject protected abstract ExecOperations getProcesses();

    /** What to do when there is no Java for the compiler. */
    static String missing() {
        return "RJC's compiler needs Java 22 or later. The project and Gradle can stay on theirs. Let RJC download one for itself with  rjc { installJava = true }  in build.gradle"
                + JavaInstall.here().map(install -> ": " + install.offer()).orElse("") + ". Or install a JDK 25 beside the others";
    }

    /** The java command, or null when there is none and none may be downloaded. */
    String java() {
        if (!getJava().get().isEmpty()) return getJava().get();
        if (!getInstallJava().get()) return null;
        try {
            var install = JavaInstall.here().orElseThrow(() -> new GradleException("RJC knows no Java to download for this system. Install a JDK 25"));
            return install.install(text -> getLogger().lifecycle(text));
        } catch (IOException failure) {
            throw new GradleException(failure.getMessage(), failure);
        } catch (InterruptedException failure) {
            Thread.currentThread().interrupt();
            throw new GradleException("stopped while RJC installed its Java", failure);
        }
    }

    record Said(int status, String text) {}

    Said run(String java, List<String> arguments, String... options) {
        var said = new ByteArrayOutputStream();
        var result = getProcesses().javaexec(process -> {
            process.setExecutable(java);
            process.setClasspath(getCompiler());
            process.getMainClass().set("dev.rjc.compiler.Rjc");
            process.setArgs(arguments);
            process.jvmArgs("-Dstderr.encoding=UTF-8", "-XX:+UseSerialGC");
            process.jvmArgs((Object[]) options);
            process.setErrorOutput(said);
            process.setIgnoreExitValue(true);
        });
        return new Said(result.getExitValue(), said.toString(StandardCharsets.UTF_8).strip());
    }
}
