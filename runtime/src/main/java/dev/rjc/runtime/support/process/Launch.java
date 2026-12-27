package dev.rjc.runtime.support.process;

import dev.rjc.runtime.support.PathParts;
import dev.rjc.rust.core.option.Option;
import dev.rjc.rust.core.result.Result;
import dev.rjc.rust.primitive.slice.SliceMutU8;
import dev.rjc.rust.primitive.slice.SliceU8;
import dev.rjc.rust.std.io.ErrorKind;
import dev.rjc.rust.std.io.IoError;
import dev.rjc.rust.std.io.Read;
import dev.rjc.rust.std.io.Write;
import java.io.File;
import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.io.IOException;
import java.lang.ProcessBuilder.Redirect;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.regex.Pattern;

/** A child that Java has started for a {@code Command}. Not a Rust item. */
public final class Launch {
    private static final Pattern CODE = Pattern.compile("error=(\\d+)");
    private static final File NOWHERE = new File(PathParts.WINDOWS ? "NUL" : "/dev/null");

    private final Process process;
    private final List<Relay> outputs = new ArrayList<>();
    /** This program's ends of the pipes, each null if there is none. */
    public final ChildEnd stdin, stdout, stderr;

    private Launch(Process process, StreamSource in, StreamSource out, StreamSource err) {
        this.process = process;
        var input = new ChildEnd(null, process.getOutputStream());
        var output = new ChildEnd(process.getInputStream(), null);
        var errors = new ChildEnd(process.getErrorStream(), null);
        stdin = in == StreamSource.PIPED ? input : null;
        stdout = out == StreamSource.PIPED ? output : null;
        stderr = err == StreamSource.PIPED ? errors : null;
        if (in.value() != null) relay(in, ((Read<?>) in.value())::read, input::write, input);
        if (out == StreamSource.ERR || out.value() != null) outputs.add(relay(out, output::read, writer(out), output));
        if (err == StreamSource.OUT || err.value() != null) outputs.add(relay(err, errors::read, writer(err), errors));
    }

    private static Relay relay(StreamSource source, Function<SliceMutU8, Result<Long, IoError>> from, Function<SliceU8, Result<Long, IoError>> to, ChildEnd end) {
        source.started();
        var relay = new Relay(from, to, () -> {
            end.close();
            source.done();
        });
        relay.start();
        return relay;
    }

    private static Function<SliceU8, Result<Long, IoError>> writer(StreamSource source) {
        if (source.value() != null) return ((Write<?>) source.value())::write;
        var stream = new FileOutputStream(source == StreamSource.OUT ? FileDescriptor.out : FileDescriptor.err);
        return bytes -> {
            try {
                stream.write(bytes.data, bytes.offset, bytes.length);
                return Result.ok((long) bytes.length);
            } catch (IOException thrown) {
                return Result.err(IoError.other(String.valueOf(thrown.getMessage())));
            }
        };
    }

    /** {@code imp::Command::spawn}: a stream that is null in the Command is {@code otherwise}. */
    public static Result<Launch, IoError> start(String program, List<String> arguments, Variables variables, String directory, StreamSource in, StreamSource out, StreamSource err,
                                                StreamSource otherwise, boolean needsInput) {
        Map<String, String> environment = variables.capture();
        Result<String, IoError> found = Programs.find(program, environment != null && variables.changedPath() ? environment.get("PATH") : null);
        if (found.isErr()) return Result.err(found.unwrapErr());
        for (String argument : arguments) if (Programs.nul(argument)) return Programs.noNul();
        if (environment != null) {
            for (var variable : environment.entrySet()) {
                if (Programs.nul(variable.getKey()) || Programs.nul(variable.getValue())) return Programs.noNul();
                if (variable.getKey().indexOf('=', PathParts.WINDOWS ? 1 : 0) >= 0) return refused("Java gives a child no variable with an = in its name");
            }
        }
        if (directory != null && Programs.nul(directory)) return Programs.noNul();
        StreamSource input = in != null ? in : needsInput ? otherwise : StreamSource.NULL, output = out == null ? otherwise : out, errors = err == null ? otherwise : err;
        String mismatch = "the child would read what only writes, or write what only reads";
        if (input == StreamSource.OUT || input == StreamSource.ERR || input.value() != null && !(input.value() instanceof Read)) return refused(mismatch);
        for (StreamSource source : new StreamSource[] {output, errors}) if (source.value() != null && !(source.value() instanceof Write)) return refused(mismatch);
        for (StreamSource source : new StreamSource[] {input, output, errors}) if (source.refused() != null) return Result.err(source.refused().unwrapErr());

        List<String> line;
        if (PathParts.WINDOWS) {
            var made = CommandLine.windows(found.unwrap(), arguments);
            if (made.isErr()) return Result.err(made.unwrapErr());
            line = made.unwrap();
        } else {
            line = new ArrayList<>(arguments);
            line.add(0, found.unwrap());
        }
        var builder = new ProcessBuilder(line);
        if (environment != null) {
            builder.environment().clear();
            builder.environment().putAll(environment);
        }
        if (directory != null) builder.directory(new File(directory));
        builder.redirectInput(input == StreamSource.INHERIT ? Redirect.INHERIT : input == StreamSource.NULL ? Redirect.from(NOWHERE) : Redirect.PIPE);
        builder.redirectOutput(redirect(output, StreamSource.OUT));
        builder.redirectError(redirect(errors, StreamSource.ERR));
        try {
            return Result.ok(new Launch(builder.start(), input, output, errors));
        } catch (IOException thrown) {
            var code = CODE.matcher(String.valueOf(thrown.getMessage()));
            if (!code.find()) return Result.err(IoError.other(String.valueOf(thrown.getMessage())));
            int number = Integer.parseInt(code.group(1));
            // For a file where a directory should be, Rust's way to start a program on macOS (posix_spawn) gives the code of a missing one.
            if (number == 20 && System.getProperty("os.name", "").startsWith("Mac")) number = 2;
            // Java lets Windows search for the program, which then does not tell that its directory is missing.
            File parent = new File(found.unwrap()).getParentFile();
            return Result.err(IoError.fromRawOsError(PathParts.WINDOWS && number == 2 && parent != null && !parent.isDirectory() ? 3 : number));
        } catch (IllegalArgumentException refused) {
            return Result.err(IoError.simple(ErrorKind.InvalidInput, String.valueOf(refused.getMessage())));
        }
    }

    private static <T> Result<T, IoError> refused(String why) {
        return Result.err(IoError.simple(ErrorKind.Unsupported, why));
    }

    private static Redirect redirect(StreamSource source, StreamSource own) {
        return source == StreamSource.INHERIT || source == own ? Redirect.INHERIT : source == StreamSource.NULL ? Redirect.to(NOWHERE) : Redirect.PIPE;
    }

    /** The number of the child. */
    public int id() {
        try {
            return (int) (long) (Long) Process.class.getMethod("pid").invoke(process);
        } catch (ReflectiveOperationException old) {
            try {
                Field field = process.getClass().getDeclaredField("pid");       // Java 8 on Unix
                field.setAccessible(true);
                return field.getInt(process);
            } catch (ReflectiveOperationException none) {
                throw new UnsupportedOperationException("Java 8 does not know the number of a child on Windows; Java 9 does");
            }
        }
    }

    /** The number of this program. */
    public static int own() {
        try {
            Class<?> handle = Class.forName("java.lang.ProcessHandle");
            return (int) (long) (Long) handle.getMethod("pid").invoke(handle.getMethod("current").invoke(null));
        } catch (ReflectiveOperationException old) {
            return Integer.parseInt(java.lang.management.ManagementFactory.getRuntimeMXBean().getName().split("@")[0]);       // Java 8
        }
    }

    /** The program this JVM runs as, {@code java} with its whole path, if the JVM tells it: Java 9 and later, where the system does. */
    public static java.util.Optional<String> program() {
        try {
            Class<?> handle = Class.forName("java.lang.ProcessHandle");
            Object info = handle.getMethod("info").invoke(handle.getMethod("current").invoke(null));
            @SuppressWarnings("unchecked")
            // Asked through the public interface: the class of info is not public.
            var command = (java.util.Optional<String>) Class.forName("java.lang.ProcessHandle$Info").getMethod("command").invoke(info);
            return command;
        } catch (ReflectiveOperationException | RuntimeException old) {
            return java.util.Optional.empty();       // Java 8
        }
    }

    /** {@code kill}: no error if the child has ended already. */
    public void kill() {
        process.destroyForcibly();
    }

    private static IllegalStateException interrupted(InterruptedException thrown) {
        Thread.currentThread().interrupt();
        return new IllegalStateException("the thread was interrupted while it waited for a child", thrown);
    }

    /** Waits for the child and for what it wrote; gives its exit code. */
    public int await() {
        try {
            int code = process.waitFor();
            for (Relay output : outputs) output.finish();
            return code;
        } catch (InterruptedException thrown) {
            throw interrupted(thrown);
        }
    }

    /** The exit code, if the child has ended. */
    public Option<Integer> ended() {
        return process.isAlive() ? Option.none() : Option.some(await());
    }

    /** Runs both at once, so that a child never waits for one stream while this program reads the other. */
    public static void both(Runnable one, Runnable other) {
        var failed = new Throwable[1];
        var thread = new Thread(one, "rjc-child-output");
        thread.setDaemon(true);
        thread.setUncaughtExceptionHandler((ignored, thrown) -> failed[0] = thrown);
        thread.start();
        other.run();
        try {
            thread.join();
        } catch (InterruptedException thrown) {
            throw interrupted(thrown);
        }
        if (failed[0] instanceof RuntimeException) throw (RuntimeException) failed[0];
        if (failed[0] instanceof Error) throw (Error) failed[0];
    }
}
