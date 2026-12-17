package dev.rjc.runtime.bridge;

import dev.rjc.runtime.support.Java8;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/**
 * A library of a native JAR as a file the operating system can load. Both boundaries use it: the
 * foreign-function one (Java 22 and later) and the JNI one.
 */
final class NativeLibraryFile {
    private NativeLibraryFile() {}

    /**
     * Copies one library of the JAR to a new private directory and checks its digest against the
     * manifest. A missing entry, a missing digest or a mismatch fails, and nothing is left behind.
     */
    static Path extract(java.util.jar.JarFile jar, java.util.jar.Manifest manifest, NativeTarget target, String resource)
            throws IOException, NoSuchAlgorithmException {
        var metadata = manifest.getAttributes(resource);
        var entry = jar.getJarEntry(resource);
        String digest = metadata == null ? null : metadata.getValue("RJC-SHA-256");
        if (entry == null || digest == null || !digest.matches("[0-9a-f]{64}")) {
            throw new IllegalStateException("missing library or SHA-256 for " + resource);
        }
        var directory = Files.createTempDirectory("rjc-native-");
        directory.toFile().deleteOnExit();
        var library = directory.resolve(target.libraryName());
        library.toFile().deleteOnExit();
        boolean verified = false;
        try {
            var sha = MessageDigest.getInstance("SHA-256");
            try (var input = new java.security.DigestInputStream(jar.getInputStream(entry), sha);
                 var output = Files.newOutputStream(library, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
                // InputStream.transferTo is Java 9.
                byte[] buffer = new byte[1 << 16];
                for (int read; (read = input.read(buffer)) >= 0; ) output.write(buffer, 0, read);
            }
            if (!digest.equals(Java8.hex(sha.digest()))) {
                throw new IllegalStateException("SHA-256 mismatch for " + resource);
            }
            verified = true;
            return library;
        } finally {
            if (!verified) delete(library);
        }
    }

    /** Removes an extracted library and its directory. */
    static void delete(Path library) {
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
