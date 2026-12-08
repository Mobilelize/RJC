package dev.rjc.runtime;

import java.io.IOException;
import java.nio.file.Path;
import java.security.NoSuchAlgorithmException;

/**
 * The JNI boundary of a native JAR, for JVMs without the foreign-function API (Java 21 and
 * lower). The generated binding class declares {@code native} methods and loads the library this
 * class extracts; the library exports the matching JNI functions.
 */
public final class JniNative {
    private JniNative() {}

    /**
     * Extracts the host library of the JAR that holds the binding class and returns its path. The
     * binding class itself calls {@link System#load}, so that the library belongs to its class
     * loader. A missing target or a damaged library fails here; there is no JVM fallback.
     */
    public static String extract(Class<?> binding) {
        String os = System.getProperty("os.name", "");
        String arch = System.getProperty("os.arch", "");
        var platform = NativeTarget.detect(os, arch);
        if (platform.isEmpty()) throw NativeLibraryFile.missing(os + "/" + arch);
        NativeTarget target = platform.orElseThrow();
        var source = binding.getProtectionDomain().getCodeSource();
        if (source == null || !source.getLocation().getProtocol().equals("file")) {
            throw new IllegalStateException("RJC native JAR requires a local file code source");
        }
        try (var jar = new java.util.jar.JarFile(Path.of(source.getLocation().toURI()).toFile())) {
            var manifest = jar.getManifest();
            if (manifest == null) throw new IllegalStateException("missing RJC native JAR manifest");
            if (manifest.getAttributes(target.resource()) == null && jar.getJarEntry(target.resource()) == null) {
                throw NativeLibraryFile.missing(target.triple());
            }
            return NativeLibraryFile.extract(jar, manifest, target, target.resource()).toString();
        } catch (IOException | java.net.URISyntaxException | NoSuchAlgorithmException failure) {
            throw new IllegalStateException("could not extract " + target.resource(), failure);
        }
    }

    /** Fails unless the loaded library was generated for the contract the binding class was generated for. */
    public static void requireAbi(long found, long required) {
        if (found != required) {
            throw new IllegalStateException("RJC ABI mismatch: the native library has version " + found
                    + "; this binding requires version " + required + ". Rebuild the native JAR.");
        }
    }
}
