package dev.rjc.runtime.support;

import dev.rjc.rust.core.result.Result;
import dev.rjc.rust.primitive.Tuple0;
import dev.rjc.rust.std.io.ErrorKind;
import dev.rjc.rust.std.io.IoError;
import java.io.IOException;
import java.nio.Buffer;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.AccessDeniedException;
import java.nio.file.DirectoryIteratorException;
import java.nio.file.DirectoryStream;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.OpenOption;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributeView;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.DosFileAttributes;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.List;

/**
 * What the functions of Rust's {@code std::fs} ask of the system, by Java's {@code java.nio.file}. A path is made absolute by
 * Rust's rules first, so that Java gets what Windows would make of it. Not a Rust item.
 */
public final class Disk {
    /** The kinds of a file. */
    public static final int FILE = 0, DIRECTORY = 1, SYMLINK = 2, OTHER = 3;
    private static final boolean WINDOWS = DiskErrors.WINDOWS;
    private static final LinkOption[] FOLLOW = {}, LINK = {LinkOption.NOFOLLOW_LINKS};

    /**
     * Whether Java tells when a file was made. Older ones do not on Linux and give the time of the last change instead; then the
     * two times are one for every file, also for those that were changed long after they were made.
     */
    private static final boolean BIRTHS = WINDOWS || DiskErrors.MAC || births();

    private static boolean births() {
        for (String path : new String[] {System.getProperty("java.home"), "/", System.getProperty("java.io.tmpdir"), "/etc"}) {
            try {
                BasicFileAttributes found = Files.readAttributes(Paths.get(path), BasicFileAttributes.class);
                if (!found.creationTime().equals(found.lastModifiedTime())) return true;
            } catch (IOException | RuntimeException unknown) {
                // The next one tells.
            }
        }
        return false;
    }

    private Disk() {}

    /** What the system knows about a file; the mode is that of Unix, of which Windows has the bit for writing alone. */
    public static final class Attributes {
        public final int kind, mode;
        public final long length;
        public final FileTime modified, accessed;
        /** Null where Java does not tell it. */
        public final FileTime created;

        private Attributes(int kind, int mode, BasicFileAttributes from) {
            this.kind = kind;
            this.mode = mode;
            this.length = kind == DIRECTORY && WINDOWS ? 0 : from.size();
            modified = from.lastModifiedTime();
            accessed = from.lastAccessTime();
            created = BIRTHS ? from.creationTime() : null;
        }
    }

    /** An operation on a path, which Java may refuse. */
    private interface Use<T> {
        T on(Path path) throws IOException;
    }

    private static <T> Result<T, IoError> with(String path, Use<T> use) {
        Path made = null;
        try {
            made = path(path);
            return Result.ok(use.on(made));
        } catch (IOException thrown) {
            return Result.err(DiskErrors.of(thrown, made));
        }
    }

    /** Java's path for one of Rust. */
    private static Path path(String path) throws IOException {
        if (path.isEmpty()) throw new DiskErrors.Refused(WINDOWS ? 3 : 2);
        if (path.indexOf(0) >= 0) throw new DiskErrors.Refused(ErrorKind.InvalidInput, WINDOWS ? "strings passed to WinAPI cannot contain NULs" : "file name contained an unexpected NUL byte");
        String whole = path;
        if (WINDOWS && !path.startsWith("\\\\?\\")) whole = AbsolutePath.windows(path, AbsolutePath.currentDirectory());
        if (whole.startsWith("\\\\?\\UNC\\")) whole = "\\\\" + whole.substring(8);
        else if (whole.startsWith("\\\\?\\")) whole = whole.substring(4);
        try {
            return Paths.get(whole);
        } catch (InvalidPathException refused) {
            throw new DiskErrors.Refused(WINDOWS ? 123 : DiskErrors.MAC ? 92 : 84);
        }
    }

    /** What is the same for two paths of one file. */
    static Object key(Path path) throws IOException {
        Object key = Files.readAttributes(path, BasicFileAttributes.class).fileKey();
        return key != null ? key : path.toRealPath();
    }

    static Attributes read(Path path, boolean follow) throws IOException {
        LinkOption[] options = follow ? FOLLOW : LINK;
        if (!WINDOWS) {
            BasicFileAttributes found = Files.readAttributes(path, BasicFileAttributes.class, options);
            int mode = 0666;
            try {
                mode = (Integer) Files.getAttribute(path, "unix:mode", options);
            } catch (UnsupportedOperationException | IllegalArgumentException unknown) {
                if (!Files.isWritable(path)) mode = 0444;
            }
            return new Attributes(found.isSymbolicLink() ? SYMLINK : found.isDirectory() ? DIRECTORY : found.isRegularFile() ? FILE : OTHER, mode, found);
        }
        DosFileAttributes found = Files.readAttributes(path, DosFileAttributes.class, options);
        // A junction is a link for Rust. Java tells only that a directory is of a special kind, as one of a cloud is too.
        boolean link = found.isSymbolicLink() || !follow && found.isDirectory() && found.isOther() && path.getParent() != null
                && !path.toRealPath().equals(path.getParent().toRealPath().resolve(path.getFileName()));
        return new Attributes(link ? SYMLINK : found.isDirectory() ? DIRECTORY : FILE, found.isReadOnly() ? 0444 : 0666, found);
    }

    static void mode(Path path, int mode) throws IOException {
        if (WINDOWS) Files.setAttribute(path, "dos:readonly", (mode & 0222) == 0);
        else Files.setAttribute(path, "unix:mode", mode);
    }

    /** {@code File::open} and {@code OpenOptions::open}, whose checks come first. */
    public static Result<OpenFile, IoError> open(String path, boolean read, boolean write, boolean append, boolean truncate, boolean create, boolean createNew) {
        boolean access = read || write || append, makes = truncate || create || createNew;
        if (!access && !makes) return Result.err(new IoError(ErrorKind.InvalidInput, "must specify at least one of read, write, or append access"));
        if (append ? truncate && !createNew : !write && makes) return Result.err(new IoError(ErrorKind.InvalidInput, "creating or truncating a file requires write or append access"));
        return with(path, file -> {
            List<OpenOption> options = new ArrayList<>();
            if (read) options.add(StandardOpenOption.READ);
            // Java does not read what it appends to: OpenFile sets the position before each write then.
            if (append && !read) options.add(StandardOpenOption.APPEND);
            else if (write || append) options.add(StandardOpenOption.WRITE);
            if (createNew) {
                options.add(StandardOpenOption.CREATE_NEW);
            } else {
                if (create) options.add(StandardOpenOption.CREATE);
                if (truncate) options.add(StandardOpenOption.TRUNCATE_EXISTING);
            }
            try {
                return new OpenFile(file, FileChannel.open(file, options.toArray(new OpenOption[0])), read, write, append);
            } catch (FileAlreadyExistsException exists) {
                throw new DiskErrors.Refused(WINDOWS ? 80 : 17);
            }
        });
    }

    /** {@code fs::metadata}, {@code fs::symlink_metadata}. */
    public static Result<Attributes, IoError> attributes(String path, boolean follow) {
        return with(path, file -> read(file, follow));
    }

    /** {@code fs::set_permissions}. */
    public static Result<Tuple0, IoError> permissions(String path, int mode) {
        return with(path, file -> {
            mode(file, mode);
            return Tuple0.UNIT;
        });
    }

    /** {@code fs::exists}. */
    public static Result<Boolean, IoError> exists(String path) {
        Result<Attributes, IoError> found = attributes(path, true);
        if (found.isOk()) return Result.ok(true);
        IoError error = found.unwrapErr();
        if (WINDOWS && error.rawOsError().isSome() && (error.rawOsError().unwrap() == 32 || error.rawOsError().unwrap() == 1920)) return Result.ok(true);
        return error.kind() == ErrorKind.NotFound ? Result.ok(false) : Result.err(error);
    }

    /** Deletes a name, and as Rust a file of Windows too that may not be written. */
    private static void delete(Path file) throws IOException {
        try {
            Files.delete(file);
        } catch (AccessDeniedException refused) {
            if (!WINDOWS || !Files.readAttributes(file, DosFileAttributes.class, LINK).isReadOnly()) throw refused;
            Files.getFileAttributeView(file, java.nio.file.attribute.DosFileAttributeView.class, LINK).setReadOnly(false);
            Files.delete(file);
        }
    }

    /** {@code fs::remove_file}. */
    public static Result<Tuple0, IoError> removeFile(String path) {
        return with(path, file -> {
            // Java deletes a directory too.
            if (Files.readAttributes(file, BasicFileAttributes.class, LINK).isDirectory()) throw new DiskErrors.Refused(WINDOWS ? 5 : DiskErrors.MAC ? 1 : 21);
            delete(file);
            return Tuple0.UNIT;
        });
    }

    /** {@code fs::remove_dir}. */
    public static Result<Tuple0, IoError> removeDir(String path) {
        return with(path, file -> {
            boolean directory = Files.readAttributes(file, BasicFileAttributes.class, LINK).isDirectory() || WINDOWS && Files.isDirectory(file);
            if (!directory) throw new DiskErrors.Refused(DiskErrors.NOT_DIRECTORY);
            Files.delete(file);
            return Tuple0.UNIT;
        });
    }

    /** {@code fs::remove_dir_all}: a link in the directory is removed and not followed. */
    public static Result<Tuple0, IoError> removeAll(String path) {
        return with(path, file -> {
            int kind = read(file, false).kind;
            if (kind != DIRECTORY && !(kind == SYMLINK && (!WINDOWS || Files.isDirectory(file)))) throw new DiskErrors.Refused(DiskErrors.NOT_DIRECTORY);
            emptied(file, kind);
            return Tuple0.UNIT;
        });
    }

    private static void emptied(Path file, int kind) throws IOException {
        if (kind == DIRECTORY) {
            for (String name : names(file)) {
                Path inside = file.resolve(name);
                try {
                    emptied(inside, read(inside, false).kind);
                } catch (NoSuchFileException gone) {
                    // Another program was faster, which Rust accepts too.
                }
            }
        }
        delete(file);
    }

    private static List<String> names(Path directory) throws IOException {
        List<String> names = new ArrayList<>();
        try (DirectoryStream<Path> found = Files.newDirectoryStream(directory)) {
            for (Path one : found) names.add(one.getFileName().toString());
        } catch (DirectoryIteratorException thrown) {
            throw thrown.getCause();
        }
        return names;
    }

    /** {@code fs::read_dir}: the names, all read at once. */
    public static Result<List<String>, IoError> list(String path) {
        return with(path, file -> {
            // Windows gets the name with a separator after it, and then a space at its end belongs to it.
            if (WINDOWS && path.endsWith(" ")) throw new DiskErrors.Refused(3);
            try {
                return names(file);
            } catch (NoSuchFileException none) {
                throw new DiskErrors.Refused(WINDOWS ? 3 : 2);
            }
        });
    }

    /** {@code fs::create_dir}. */
    public static Result<Tuple0, IoError> createDir(String path) {
        return with(path, file -> {
            Files.createDirectory(file);
            return Tuple0.UNIT;
        });
    }

    /** The second path of two; that the first is not there comes before a name that cannot be. */
    private static Path target(Path from, String to) throws IOException {
        try {
            return path(to);
        } catch (DiskErrors.Refused refused) {
            if (refused.error.rawOsError().isSome()) read(from, false);
            throw refused;
        }
    }

    /** {@code fs::rename}. */
    public static Result<Tuple0, IoError> rename(String from, String to) {
        return with(from, file -> {
            Path target = target(file, to);
            try {
                Files.move(file, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (NoSuchFileException none) {
                if (WINDOWS && Files.exists(file, LINK)) throw new DiskErrors.Refused(3);
                throw none;
            } catch (AccessDeniedException refused) {
                // Rust asks Windows for the rules of Unix then: a directory takes the place of one that is empty.
                if (!WINDOWS || read(file, false).kind != DIRECTORY || read(target, false).kind != DIRECTORY || Files.isSameFile(file, target)) throw refused;
                Files.delete(target);
                Files.move(file, target, StandardCopyOption.ATOMIC_MOVE);
            }
            return Tuple0.UNIT;
        });
    }

    /** {@code fs::copy}: the bytes, and the permissions. */
    public static Result<Long, IoError> copy(String from, String to) {
        return with(from, file -> {
            Attributes found = read(file, true);
            if (found.kind == DIRECTORY && WINDOWS) throw new DiskErrors.Refused(5);
            Path target = path(to);
            if (found.kind != FILE) throw new DiskErrors.Refused(ErrorKind.InvalidInput, "the source path is neither a regular file nor a symlink to a regular file");
            if (WINDOWS && !Files.exists(target)) {
                if (target.getParent() != null && !Files.isDirectory(target.getParent())) throw new DiskErrors.Refused(3);
                Files.copy(file, target, StandardCopyOption.COPY_ATTRIBUTES);
                return Files.size(target);
            }
            if (WINDOWS) {
                Attributes there = read(target, true);
                if (there.kind == DIRECTORY || (there.mode & 0222) == 0) throw new DiskErrors.Refused(5);
                if (Files.isSameFile(file, target)) throw new DiskErrors.Refused(32);
            }
            long length = 0;
            try (FileChannel source = FileChannel.open(file, StandardOpenOption.READ);
                 FileChannel sink = FileChannel.open(target, StandardOpenOption.WRITE, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING)) {
                ByteBuffer buffer = ByteBuffer.allocateDirect(1 << 16);
                while (source.read(buffer) >= 0) {
                    ((Buffer) buffer).flip();          // Java 8 has it there alone
                    while (buffer.hasRemaining()) length += sink.write(buffer);
                    ((Buffer) buffer).clear();
                }
            }
            if (WINDOWS) Files.getFileAttributeView(target, BasicFileAttributeView.class).setTimes(found.modified, null, null);
            mode(target, found.mode);
            return length;
        });
    }

    /** {@code fs::hard_link}. */
    public static Result<Tuple0, IoError> hardLink(String original, String link) {
        return with(original, file -> {
            boolean directory = WINDOWS && Files.isDirectory(file);
            Path made;
            try {
                made = target(file, link);
            } catch (DiskErrors.Refused refused) {
                // A directory is refused before a name that cannot be.
                throw directory && refused.error.rawOsError().isSome() ? new DiskErrors.Refused(5) : refused;
            }
            if (WINDOWS && Files.exists(file) && made.getParent() != null && !Files.isDirectory(made.getParent())) throw new DiskErrors.Refused(3);
            if (directory) throw new DiskErrors.Refused(5);
            Files.createLink(made, file);
            return Tuple0.UNIT;
        });
    }

    /** {@code fs::soft_link}. */
    public static Result<Tuple0, IoError> softLink(String original, String link) {
        return with(link, file -> {
            try {
                Files.createSymbolicLink(file, Paths.get(original));
            } catch (InvalidPathException refused) {
                throw new DiskErrors.Refused(WINDOWS ? 123 : 22);
            }
            return Tuple0.UNIT;
        });
    }

    /** {@code fs::read_link}. */
    public static Result<String, IoError> readLink(String path) {
        return with(path, file -> {
            try {
                return Files.readSymbolicLink(file).toString();
            } catch (java.nio.file.FileSystemException refused) {
                // Java does not read a junction, only follows it, through further ones too.
                if (WINDOWS && read(file, false).kind == SYMLINK && !Files.isSymbolicLink(file)) return file.toRealPath().toString();
                throw refused;
            }
        });
    }

    /** {@code fs::canonicalize}: on Windows a verbatim path. */
    public static Result<String, IoError> canonicalize(String path) {
        return with(path, file -> {
            String real;
            try {
                real = file.toRealPath().toString();
            } catch (java.nio.file.FileSystemException refused) {
                // A file where a directory should be is a path that is not there for Windows.
                if (WINDOWS && file.getParent() != null && Files.isRegularFile(file.getParent())) throw new DiskErrors.Refused(3);
                throw refused;
            }
            return !WINDOWS ? real : real.startsWith("\\\\") ? "\\\\?\\UNC\\" + real.substring(2) : "\\\\?\\" + real;
        });
    }
}
