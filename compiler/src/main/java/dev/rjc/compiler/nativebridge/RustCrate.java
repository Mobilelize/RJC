package dev.rjc.compiler.nativebridge;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * A user's Rust source of several files, compiled as a crate of its own, so that {@code crate::} means what the user means. The
 * types that Java has too may be in modules that are private there, so RJC compiles a copy, whose root names them at its end.
 * Errors show the user's files.
 */
final class RustCrate {
    private static final String NAME = "rjc_file_";
    /** The module at the end of the copied root. */
    static final String TYPES = "__rjc_types";

    /** What rustc reads for a source file: the files, and the environment variables whose values are in the program. */
    record Read(List<Path> files, String variables) {
        /** Reads what rustc wrote with --emit=dep-info: a line with a colon at its end for each file. */
        static Read of(String written) {
            return new Read(written.lines().filter(line -> line.endsWith(":")).map(line -> Path.of(line.substring(0, line.length() - 1).replace("\\ ", " "))).toList(),
                    written.lines().filter(line -> line.startsWith("# env-dep:")).collect(Collectors.joining("\n")));
        }
    }

    private RustCrate() {}

    static String name(String className) {
        return NAME + className;
    }

    /** Asks rustc which files a source has. It reads and expands them only, which is short. crates: the arguments for the crates it uses, if any. */
    static Read read(String rustc, Path source, Path folder, List<String> crates) throws IOException, InterruptedException {
        Path written = Files.createTempFile(folder, "files-", ".d");
        var command = new ArrayList<>(List.of(rustc, "--edition=2021", "--crate-type=rlib", "--crate-name=" + NAME, "-A", "warnings", "--emit=dep-info=" + written,
                source.toAbsolutePath().normalize().toString()));
        command.addAll(crates);
        var process = new ProcessBuilder(command).redirectErrorStream(true).start();
        process.getOutputStream().close();
        String said = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        if (process.waitFor() != 0) throw new IllegalStateException("rustc could not read " + source + ":\n" + said.strip());
        return Read.of(Files.readString(written));
    }

    /** The digest of a source of several files: their contents and places, and the variables. */
    static String digest(Path root, Read read) throws IOException {
        var all = new StringBuilder(read.variables());
        for (Path file : read.files()) all.append('\n').append(root.getParent().relativize(file.toAbsolutePath().normalize())).append(' ').append(NativeJarPackager.sha256(file));
        return NativeJarPackager.sha256(all.toString().getBytes(StandardCharsets.UTF_8));
    }

    /** The copy: its root, and the folder that stands for the user's. */
    record Copy(Path root, Path folder, Path original) {}

    static Copy copy(RustFile file, Read read, Path folder) throws IOException {
        Path original = file.path.getParent();
        for (Path used : read.files()) {
            Path place = used.toAbsolutePath().normalize();
            while (original != null && !place.startsWith(original)) original = original.getParent();
        }
        if (original == null) throw new UnsupportedJava(file.path + ": its files are on different drives");
        for (Path used : read.files()) {
            Path target = folder.resolve(original.relativize(used.toAbsolutePath().normalize()).toString());
            Files.createDirectories(target.getParent());
            Files.copy(used, target);
        }
        Path root = folder.resolve(original.relativize(file.path).toString());
        Files.writeString(root, Files.readString(file.path) + file.names());
        return new Copy(root, folder, original);
    }

    static List<String> command(RustFile file, Copy copy, WindowsParts target, Path library, RustCrates.Built crates) {
        var command = new ArrayList<>(List.of("--edition=2021", "--crate-type=rlib", "--crate-name=" + name(file.className), "-O", "--target", target.triple(),
                "-o", library.toString(), copy.root().toString(), "-A", "warnings", "-C", "panic=unwind", "-C", "overflow-checks=on"));
        // The first for messages: they are to name the user's file, not its copy.
        command.addAll(PlaceNames.without(copy.original(), copy.folder()));
        command.addAll(target.arguments());
        command.addAll(crates.all());
        return command;
    }

    /** The arguments for {@link #read} of a file with crates: these are built for one target. */
    static List<String> reading(WindowsParts target, RustCrates.Built crates) {
        if (crates.externs().isEmpty()) return List.of();
        var arguments = new ArrayList<>(List.of("--target", target.triple()));
        arguments.addAll(target.arguments());
        arguments.addAll(crates.all());
        return arguments;
    }

    /** What a library that calls it adds to its own command. */
    static List<String> arguments(RustFile file, Path library) {
        return List.of("--extern", name(file.className) + "=" + library);
    }

    /** An argument for the key of the library cache: without the temporary folders. The digest of the files is in the generated source. */
    static String key(String argument) {
        return argument.startsWith(NAME) ? argument.substring(0, argument.indexOf('=') + 1) : argument;
    }
}
