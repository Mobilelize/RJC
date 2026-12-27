package dev.rjc.gradle;

import java.io.ByteArrayOutputStream;
import java.util.List;
import javax.inject.Inject;
import org.gradle.api.provider.Property;
import org.gradle.api.provider.ValueSource;
import org.gradle.api.provider.ValueSourceParameters;
import org.gradle.process.ExecOperations;

/** What the Rust compiler of the build says of itself, so that a newer one builds again. Empty without rustup: RJC's own Rust has one version. */
public abstract class RustVersion implements ValueSource<String, RustVersion.Of> {
    public interface Of extends ValueSourceParameters {
        Property<String> getRustc();
    }

    @Inject protected abstract ExecOperations getProcesses();

    @Override public String obtain() {
        var said = new ByteArrayOutputStream();
        try {
            var result = getProcesses().exec(command -> {
                command.commandLine(getParameters().getRustc().isPresent() ? List.of(getParameters().getRustc().get(), "-vV") : List.of("rustup", "run", "stable", "rustc", "-vV"));
                command.setStandardOutput(said);
                command.setErrorOutput(new ByteArrayOutputStream());
                command.setIgnoreExitValue(true);
            });
            return result.getExitValue() == 0 ? said.toString() : "";
        } catch (RuntimeException missing) {
            return "";
        }
    }
}
