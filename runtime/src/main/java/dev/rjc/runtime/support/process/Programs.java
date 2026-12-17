package dev.rjc.runtime.support.process;

import dev.rjc.runtime.support.PathParts;
import dev.rjc.rust.core.result.Result;
import dev.rjc.rust.std.io.ErrorKind;
import dev.rjc.rust.std.io.IoError;
import java.io.File;

/** Finds the file of a program as Rust does: {@code resolve_exe} of std/src/sys/process/windows.rs, and the search of execvp on Unix. Not a Rust item. */
final class Programs {
    private Programs() {}

    /** The directory of Windows for its programs. */
    static String system() {
        return windowsDirectory() + "\\System32";
    }

    private static String windowsDirectory() {
        String root = System.getenv("SystemRoot");
        return root == null ? "C:\\Windows" : root;
    }

    private static boolean separator(char unit) {
        return unit == '\\' || unit == '/';
    }

    /** The file of a program; {@code paths} is the child's PATH if it has one of its own, else null. */
    static Result<String, IoError> find(String program, String paths) {
        return PathParts.WINDOWS ? windows(program, paths) : unix(program, paths);
    }

    private static Result<String, IoError> windows(String program, String paths) {
        if (program.isEmpty() || separator(program.charAt(program.length() - 1))) return Result.err(IoError.simple(ErrorKind.InvalidInput, "program path has no file name"));
        if (nul(program)) return noNul();
        boolean name = true;
        for (int index = 0; index < program.length(); index++) name &= !separator(program.charAt(index));
        if (!name) {
            if (program.length() >= 4 && program.regionMatches(true, program.length() - 4, ".exe", 0, 4)) return Result.ok(program);
            return Result.ok(new File(program + ".exe").exists() ? program + ".exe" : program);
        }
        String file = program.indexOf('.') >= 0 ? program : program + ".exe";
        String found = in(paths, file, ";");
        if (found == null) found = in(System.getProperty("java.home") + "\\bin", file, "\0");       // the directory of this program
        if (found == null) found = in(system(), file, "\0");
        if (found == null) found = in(windowsDirectory(), file, "\0");
        if (found == null) found = in(System.getenv("PATH"), file, ";");
        return found == null ? Result.err(IoError.simple(ErrorKind.NotFound, "program not found")) : Result.ok(found);
    }

    private static Result<String, IoError> unix(String program, String paths) {
        if (nul(program)) return noNul();
        // Java's own search takes the PATH of this program, which is Rust's too where the child has no other.
        if (paths == null || program.indexOf('/') >= 0) return Result.ok(program);
        for (String path : paths.split(":", -1)) {
            var file = new File(path.isEmpty() ? "." : path, program);
            if (file.isFile() && file.canExecute()) return Result.ok(file.getPath());
        }
        return Result.err(IoError.fromRawOsError(2));
    }

    static boolean nul(String text) {
        return text.indexOf(0) >= 0;
    }

    static <T> Result<T, IoError> noNul() {
        return Result.err(IoError.simple(ErrorKind.InvalidInput, "nul byte found in provided data"));
    }

    private static String in(String paths, String name, String between) {
        if (paths == null) return null;
        for (String path : paths.split(between)) {
            String directory = path.replace("\"", "");
            if (directory.isEmpty()) continue;
            var file = new File(directory, name);
            if (file.exists()) return file.getPath();
        }
        return null;
    }
}
