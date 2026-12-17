package dev.rjc.runtime.support;

import dev.rjc.rust.core.result.Result;
import dev.rjc.rust.std.ffi.OsString;
import dev.rjc.rust.std.io.ErrorKind;
import dev.rjc.rust.std.io.IoError;
import dev.rjc.rust.std.path.Component;
import dev.rjc.rust.std.path.PathBuf;
import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Rust's {@code std::path::absolute}. It asks for no file: on Unix it is written in Rust (std/src/sys/path/unix.rs), on
 * Windows it is the system's GetFullPathNameW, whose rules are here: a path without a disk is put after the current
 * directory, dots are resolved by the text alone, and dots and spaces at the end of a name are dropped. Not a Rust item.
 */
public final class AbsolutePath {
    private static final Set<String> DEVICES = new HashSet<>(Arrays.asList("CON", "PRN", "AUX", "NUL", "COM1", "COM2", "COM3", "COM4", "COM5", "COM6", "COM7", "COM8",
            "COM9", "LPT1", "LPT2", "LPT3", "LPT4", "LPT5", "LPT6", "LPT7", "LPT8", "LPT9"));

    private AbsolutePath() {}

    /** The current directory of the process, as Java has it. */
    public static String currentDirectory() {
        return System.getProperty("user.dir");
    }

    /** The absolute path of this system. */
    public static Result<PathBuf, IoError> of(String path) {
        if (path.isEmpty()) return Result.err(IoError.simple(ErrorKind.InvalidInput, "cannot make an empty path absolute"));
        if (!PathParts.WINDOWS) return Result.ok(made(unix(path, currentDirectory())));
        if (path.indexOf(0) >= 0) return Result.err(IoError.simple(ErrorKind.InvalidInput, "strings passed to WinAPI cannot contain NULs"));
        return Result.ok(made(path.startsWith("\\\\?\\") ? path : windows(path, currentDirectory())));
    }

    private static PathBuf made(String path) {
        return PathBuf.fromOsString(OsString.from(path));
    }

    /** By the rules of Unix. */
    public static String unix(String path, String directory) {
        String stripped = PathParts.stripPrefix(path, ".", false);
        PathParts parts = new PathParts(stripped == null ? path : stripped, false);
        OsText made = new OsText(path.startsWith("/") ? "" : directory);
        if (path.startsWith("//") && !path.startsWith("///")) {
            parts.next();
            made = new OsText("//");
        }
        for (Component part = parts.next(); part != null; part = parts.next()) PathParts.push(made, part.isRootDir() ? "/" : part.asOsStr().text(), false);
        if (path.endsWith("/")) PathParts.push(made, "", false);
        return made.text;
    }

    /** By the rules of Windows. */
    public static String windows(String given, String directory) {
        String path = given.replace('/', '\\');
        if (path.startsWith("\\\\")) {
            if (path.length() > 2 && (path.charAt(2) == '.' || path.charAt(2) == '?') && (path.length() == 3 || path.charAt(3) == '\\')) {
                return path.length() == 3 ? path + "\\" : resolved(path.substring(0, 4), path.substring(4));
            }
            int server = path.indexOf('\\', 2), share = server < 0 ? -1 : path.indexOf('\\', server + 1);
            return share < 0 ? path : resolved(path.substring(0, share + 1), path.substring(share + 1));
        }
        if (path.startsWith("\\")) return resolved(root(directory), path.substring(1));
        if (path.length() > 1 && path.charAt(1) == ':') {
            if (path.length() > 2 && path.charAt(2) == '\\') return resolved(path.substring(0, 3), path.substring(3));
            boolean here = directory.length() > 1 && directory.charAt(1) == ':' && Character.toUpperCase(directory.charAt(0)) == Character.toUpperCase(path.charAt(0));
            String there = here ? directory : new File(path.substring(0, 2)).getAbsolutePath();
            return under(there, path.substring(2));
        }
        String name = path;
        while (name.endsWith(" ") || name.endsWith(".")) name = name.substring(0, name.length() - 1);
        if (DEVICES.contains(name.toUpperCase(java.util.Locale.ROOT))) return "\\\\.\\" + name;
        return under(directory, path);
    }

    private static String root(String directory) {
        if (!directory.startsWith("\\\\")) return directory.substring(0, 2) + "\\";
        int server = directory.indexOf('\\', 2), share = directory.indexOf('\\', server + 1);
        return share < 0 ? directory + "\\" : directory.substring(0, share + 1);
    }

    private static String under(String directory, String path) {
        String root = root(directory), below = directory.length() > root.length() ? directory.substring(root.length()) : "";
        return resolved(root, below.isEmpty() ? path : below + "\\" + path);
    }

    /** The parts after the root, with the dots resolved and the end cleaned as Windows does it. */
    private static String resolved(String root, String rest) {
        List<String> parts = new ArrayList<>();
        String[] names = rest.split("\\\\", -1);
        for (int index = 0; index < names.length; index++) {
            String name = names[index];
            boolean last = index == names.length - 1;
            if (name.equals("..")) {
                if (!parts.isEmpty()) parts.remove(parts.size() - 1);
                continue;
            }
            if (last) {
                while (name.endsWith(" ") || name.endsWith(".")) name = name.substring(0, name.length() - 1);
            } else if (name.endsWith(".") && !name.endsWith("..")) {
                name = name.substring(0, name.length() - 1);
            }
            if (!name.isEmpty()) parts.add(name);
        }
        String joined = String.join("\\", parts), end = names[names.length - 1];
        // A separator at the end stays, also before a name of dots and spaces alone, which is dropped.
        boolean separated = names.length > 1 && !end.equals(".") && !end.equals("..") && end.replace(".", "").replace(" ", "").isEmpty();
        return root + joined + (separated && !joined.isEmpty() ? "\\" : "");
    }
}
