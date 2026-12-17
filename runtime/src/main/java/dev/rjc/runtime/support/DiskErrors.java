package dev.rjc.runtime.support;

import dev.rjc.rust.std.io.ErrorKind;
import dev.rjc.rust.std.io.IoError;
import java.io.IOException;
import java.nio.file.AccessDeniedException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.DirectoryNotEmptyException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.NotDirectoryException;
import java.nio.file.NotLinkException;
import java.nio.file.Path;

/**
 * The code of the system behind a Java {@link IOException}, so that an error of a file has the code and the kind that Rust
 * gives it. Java keeps the code for itself: the class of the exception tells the common ones, the text of the system some
 * more. On a Windows in another language than English the text is not known, and the error is one without a code. Not a Rust item.
 */
public final class DiskErrors {
    static final boolean WINDOWS = PathParts.WINDOWS, MAC = System.getProperty("os.name", "").startsWith("Mac");
    static final int DENIED = WINDOWS ? 5 : 13, NOT_DIRECTORY = WINDOWS ? 267 : 20, NOT_OPEN_SO = WINDOWS ? 5 : 9, EXISTS = WINDOWS ? 183 : 17;
    private static final Object[] TEXTS = WINDOWS ? new Object[] {"used by another process", 32, "locked a portion of the file", 33, "different disk drive", 17,
            "not enough space", 112, "privilege is not held", 1314, "directory name is invalid", 267, "volume label syntax is incorrect", 123, "extension is too long", 206,
            "parameter is incorrect", 87, "cannot be accessed by the system", 1920, "cannot be resolved by the system", 1921, "not a reparse point", 4390, "handle is invalid", 6,
            "device is not ready", 21, "network path was not found", 53, "network name cannot be found", 67, "request is not supported", 50, "Incorrect function", 1,
            "more links on a file than", 1142, "Access is denied", 5, "media is write protected", 19}
            : new Object[] {"Operation not permitted", 1, "Permission denied", 13, "No such file", 2, "Input/output error", 5, "Bad file descriptor", 9, "Text file busy", 26, "busy", 16,
            "File exists", 17, "ross-device link", 18, "Not a directory", 20, "Is a directory", 21, "Invalid argument", 22, "Too many open files", 24, "File too large", 27,
            "No space left", 28, "Read-only file system", 30, "Too many links", 31, "Broken pipe", 32, "File name too long", MAC ? 63 : 36, "Too many levels of symbolic links", MAC ? 62 : 40,
            "Directory not empty", MAC ? 66 : 39, "quota exceeded", MAC ? 69 : 122, "not supported", MAC ? 45 : 95};

    private DiskErrors() {}

    /** An error that this library has made already, on its way through code that throws. */
    static final class Refused extends IOException {
        private static final long serialVersionUID = 1L;
        final transient IoError error;

        Refused(IoError error) {
            super(error.toString());
            this.error = error;
        }

        Refused(int code) {
            this(IoError.fromRawOsError(code));
        }

        Refused(ErrorKind kind, String message) {
            this(IoError.simple(kind, message));
        }
    }

    /** The code for a name that is not there: Windows tells apart whether its directory is. */
    private static int missing(Path path) {
        if (!WINDOWS) return 2;
        Path parent = path == null ? null : path.getParent();
        return parent == null || Files.isDirectory(parent) ? 2 : 3;
    }

    /** The error of an exception; the path is the one that was used, or null. */
    static IoError of(IOException thrown, Path path) {
        if (thrown instanceof Refused) return ((Refused) thrown).error;
        if (thrown instanceof NoSuchFileException) return IoError.fromRawOsError(missing(path));
        if (thrown instanceof FileAlreadyExistsException) return IoError.fromRawOsError(EXISTS);
        if (thrown instanceof AccessDeniedException) return IoError.fromRawOsError(DENIED);
        if (thrown instanceof DirectoryNotEmptyException) return IoError.fromRawOsError(WINDOWS ? 145 : MAC ? 66 : 39);
        if (thrown instanceof NotDirectoryException) return IoError.fromRawOsError(NOT_DIRECTORY);
        if (thrown instanceof NotLinkException) return IoError.fromRawOsError(WINDOWS ? 4390 : 22);
        if (thrown instanceof AtomicMoveNotSupportedException) return IoError.fromRawOsError(WINDOWS ? 17 : 18);
        String text = thrown instanceof FileSystemException ? ((FileSystemException) thrown).getReason() : thrown.getMessage();
        for (int index = 0; text != null && index < TEXTS.length; index += 2) if (text.contains((String) TEXTS[index])) return IoError.fromRawOsError((Integer) TEXTS[index + 1]);
        return IoError.other(text == null ? thrown.toString() : text);
    }
}
