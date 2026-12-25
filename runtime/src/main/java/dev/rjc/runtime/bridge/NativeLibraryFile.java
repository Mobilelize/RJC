package dev.rjc.runtime.bridge;

import dev.rjc.runtime.support.Java8;
import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/**
 * A library of a native JAR as a file the operating system can load. Both boundaries use it: the
 * foreign-function one (Java 22 and later) and the JNI one.
 */
final class NativeLibraryFile {
    private static final String KEPT = "rjc-kept-";

    private NativeLibraryFile() {}

    /**
     * One library of the JAR as a file whose digest matches the manifest: on Windows the kept copy where one can
     * be used, else a copy in a new private directory. A missing entry, a missing digest or a mismatch fails, and
     * nothing is left behind.
     */
    static Path extract(java.util.jar.JarFile jar, java.util.jar.Manifest manifest, NativeTarget target, String resource)
            throws IOException, NoSuchAlgorithmException {
        var metadata = manifest.getAttributes(resource);
        var entry = jar.getJarEntry(resource);
        String digest = metadata == null ? null : metadata.getValue("RJC-SHA-256");
        if (entry == null || digest == null || !isSha256(digest)) {
            throw new IllegalStateException("missing library or SHA-256 for " + resource);
        }
        Path keeping = keptDirectory(digest);
        if (keeping != null) {
            Path kept = keeping.resolve(target.libraryName());
            if (matches(kept, digest)) return kept;
            Path made = null;
            try {
                Files.createDirectories(keeping);
                // Under another name first: another process never sees half a library.
                made = keeping.resolve(Long.toHexString(System.nanoTime()) + ".new");
                copy(jar, entry, made, digest, resource);
                Files.move(made, kept, StandardCopyOption.ATOMIC_MOVE);
                return kept;
            } catch (IOException taken) {
                // Another process made the library and uses it, or the directory cannot be written.
                if (made != null) Files.deleteIfExists(made);
                if (matches(kept, digest)) return kept;
            }
        }
        var directory = privateDirectory();
        directory.toFile().deleteOnExit();
        var library = directory.resolve(target.libraryName());
        library.toFile().deleteOnExit();
        boolean verified = false;
        try {
            copy(jar, entry, library, digest, resource);
            verified = true;
            return library;
        } finally {
            if (!verified) delete(library);
        }
    }

    /** Writes the entry to a new file and checks its digest; a file with another digest is removed again. */
    private static void copy(java.util.jar.JarFile jar, java.util.jar.JarEntry entry, Path file, String digest, String resource)
            throws IOException, NoSuchAlgorithmException {
        var sha = MessageDigest.getInstance("SHA-256");
        try (var input = new java.security.DigestInputStream(jar.getInputStream(entry), sha);
             var output = Files.newOutputStream(file, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
            // InputStream.transferTo is Java 9.
            byte[] buffer = new byte[1 << 16];
            for (int read; (read = input.read(buffer)) >= 0; ) output.write(buffer, 0, read);
        }
        if (!digest.equals(Java8.hex(sha.digest()))) {
            Files.deleteIfExists(file);
            throw new IllegalStateException("SHA-256 mismatch for " + resource);
        }
    }

    private static boolean matches(Path file, String digest) throws NoSuchAlgorithmException {
        try {
            return Files.isRegularFile(file) && digest.equals(Java8.hex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(file))));
        } catch (IOException unreadable) {
            return false;
        }
    }

    /**
     * The directory that keeps a library from run to run, or null for a private copy. Windows cannot delete a
     * library that is loaded, so a private copy for JNI stays behind after every run; and a virus scanner can take
     * 35 ms for each file that is new. A kept copy is one directory for each library, named by its digest, which is
     * checked again on every start.
     *
     * <p>Only in a temporary directory below the user's own LOCALAPPDATA, which other users cannot write. Only for
     * the first use in a JVM: JNI refuses one file in two class loaders, and each needs static data of its own.
     */
    private static Path keptDirectory(String digest) {
        String local = System.getenv("LOCALAPPDATA");
        if (java.io.File.separatorChar != '\\' || local == null || local.isEmpty()
                || "false".equals(System.getProperty("rjc.native.keepLibrary"))) return null;
        try {
            Path parent = Paths.get(System.getProperty("java.io.tmpdir")).toAbsolutePath().normalize();
            if (!parent.startsWith(Paths.get(local).toAbsolutePath().normalize())) return null;
            if (System.getProperties().putIfAbsent("rjc.native.inUse." + digest, "true") != null) return null;
            return parent.resolve(KEPT + digest);
        } catch (java.nio.file.InvalidPathException unusable) {
            return null;
        }
    }

    /** 64 lower-case hexadecimal digits; a regular expression here takes 2 ms of a program's start. */
    private static boolean isSha256(String digest) {
        if (digest.length() != 64) return false;
        for (int index = 0; index < 64; index++) {
            char digit = digest.charAt(index);
            if ((digit < '0' || digit > '9') && (digit < 'a' || digit > 'f')) return false;
        }
        return true;
    }

    /**
     * A new directory for temporary files that, where the system has POSIX permissions, only this user can enter.
     * Files.createTempDirectory starts SecureRandom for the name, 24 ms of a program's start. The name need not be
     * secret: creating a directory fails when the name exists, also as a link, so a prepared one is never used.
     */
    static Path privateDirectory() throws IOException {
        Path parent = Paths.get(System.getProperty("java.io.tmpdir"));
        boolean posix = FileSystems.getDefault().supportedFileAttributeViews().contains("posix");
        for (int attempt = 0; ; attempt++) {
            Path directory = parent.resolve("rjc-native-" + Long.toHexString(System.nanoTime() + attempt));
            try {
                return posix ? Files.createDirectory(directory,
                        PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")))
                        : Files.createDirectory(directory);
            } catch (FileAlreadyExistsException taken) {
                if (attempt == 100) throw taken;
            }
        }
    }

    /** Removes an extracted library and its directory, unless it is a kept one. */
    static void delete(Path library) {
        if (library.getParent().getFileName().toString().startsWith(KEPT)) return;
        try {
            Files.deleteIfExists(library);
            Files.deleteIfExists(library.getParent());
        } catch (IOException failure) {
            System.err.println("RJC could not clean " + library.getParent() + ": " + failure.getMessage());
        }
    }

    static IllegalStateException missing(String target) {
        return new IllegalStateException("no packaged RJC native library for " + target
                + "; this JAR requires native execution and has no JVM fallback");
    }
}
