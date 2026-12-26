package dev.rjc.runtime.bridge;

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
        return extract(binding, false);
    }

    /**
     * Extracts the library built for {@link NativeTarget#ADVANCED_LEVEL} and returns its path, or
     * null when the baseline library stays in use: the processor lacks a feature (level, as the
     * baseline library reports it), the JAR has no such library, or
     * {@code -Drjc.native.cpuLevel=baseline} is set.
     */
    public static String advanced(Class<?> binding, long level) {
        if (level < 3 || "baseline".equals(System.getProperty("rjc.native.cpuLevel"))) return null;
        return extract(binding, true);
    }

    private static String extract(Class<?> binding, boolean advanced) {
        String os = System.getProperty("os.name", "");
        String arch = System.getProperty("os.arch", "");
        var platform = NativeTarget.detect(os, arch);
        if (!platform.isPresent()) throw NativeLibraryFile.missing(os + "/" + arch);
        NativeTarget target = platform.get();
        String resource = advanced ? target.advancedResource() : target.resource();
        if (resource == null) return null;
        var source = binding.getProtectionDomain().getCodeSource();
        if (source == null || !source.getLocation().getProtocol().equals("file")) {
            throw new IllegalStateException("RJC native JAR requires a local file code source");
        }
        try (var jar = new java.util.jar.JarFile(java.nio.file.Paths.get(source.getLocation().toURI()).toFile())) {
            var manifest = jar.getManifest();
            if (manifest == null) throw new IllegalStateException("missing RJC native JAR manifest");
            if (manifest.getAttributes(resource) == null && jar.getJarEntry(resource) == null) {
                // A JAR may carry the baseline library alone.
                if (advanced) return null;
                throw NativeLibraryFile.missing(target.triple());
            }
            return NativeLibraryFile.extract(jar, manifest, target, resource).toString();
        } catch (IOException | java.net.URISyntaxException | NoSuchAlgorithmException failure) {
            throw new IllegalStateException("could not extract " + resource, failure);
        }
    }

    /**
     * Fails unless the second library took over the native methods of the binding class: its
     * registration succeeded and a call now answers from a library built for the advanced level.
     */
    public static void requireAdopted(long registered, long built) {
        if (registered != 0 || built != 3) {
            throw new IllegalStateException("the RJC native library for " + NativeTarget.ADVANCED_LEVEL
                    + " did not replace the baseline library (registration " + registered + ", level " + built
                    + "). Run with -Drjc.native.cpuLevel=baseline.");
        }
    }

    /**
     * The result of a function that reads an {@code int[]} argument. The function refuses memory
     * that is not a valid slice; the generated JNI function never passes such memory.
     */
    public static int sliceResult(long result) {
        // The value of NativeSignature.INVALID_SLICE, a class this JAR does not carry.
        if (result == 1L << 32) throw new IllegalStateException("native kernel rejected the slice");
        return Math.toIntExact(result);
    }

    /** Reports the level of the library in use when {@code -Drjc.native.profileStartup=true}. */
    public static void loaded(long built) {
        if (Boolean.getBoolean("rjc.native.profileStartup")) System.err.println("rjc-native-startup jni-library level=" + built);
    }

    /** Fails unless the loaded library was generated for the contract the binding class was generated for. */
    public static void requireAbi(long found, long required) {
        if (found != required) {
            throw new IllegalStateException("RJC ABI mismatch: the native library has version " + found
                    + "; this binding requires version " + required + ". Rebuild the native JAR.");
        }
        if (!RuntimeVersion.serves(found)) {
            throw new IllegalStateException("RJC ABI mismatch: the native library was built for ABI version " + found
                    + ", this runtime serves versions " + RuntimeVersion.OLDEST + " to " + RuntimeVersion.ABI + ". Rebuild the native JAR.");
        }
    }
}
