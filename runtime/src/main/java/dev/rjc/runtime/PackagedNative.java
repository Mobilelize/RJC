package dev.rjc.runtime;

import java.io.IOException;
import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/** Loads and binds the ABI embedded by the native JAR packager. */
public final class PackagedNative {
    private static final boolean PROFILE_STARTUP = Boolean.getBoolean("rjc.native.profileStartup");

    private PackagedNative() {}

    public static SymbolLookup open(Class<?> binding, boolean allowJvmFallback) {
        long stamp = startProfile();
        String os = System.getProperty("os.name", "");
        String arch = System.getProperty("os.arch", "");
        var platform = NativeTarget.detect(os, arch);
        if (platform.isEmpty()) return missing(os + "/" + arch, allowJvmFallback);
        NativeTarget target = platform.orElseThrow();
        // Use the same code source as the generated binding, even if another
        // JAR defines the same resource path on the application classpath.
        var source = binding.getProtectionDomain().getCodeSource();
        if (source == null || !source.getLocation().getProtocol().equals("file")) {
            throw new IllegalStateException("RJC native JAR requires a local file code source");
        }
        stamp = elapsed("target-and-code-source", stamp);
        try (var jar = new java.util.jar.JarFile(Path.of(source.getLocation().toURI()).toFile())) {
            stamp = elapsed("jar-open", stamp);
            var manifest = jar.getManifest();
            if (manifest == null) throw new IllegalStateException("missing RJC native JAR manifest");
            var metadata = manifest.getAttributes(target.resource());
            var entry = jar.getJarEntry(target.resource());
            if (metadata == null && entry == null) return missing(target.triple(), allowJvmFallback);
            String digest = metadata == null ? null : metadata.getValue("RJC-SHA-256");
            if (entry == null || digest == null || !digest.matches("[0-9a-f]{64}")) {
                throw new IllegalStateException("missing library or SHA-256 for " + target.resource());
            }
            stamp = elapsed("manifest-and-entry", stamp);
            var directory = Files.createTempDirectory("rjc-native-");
            directory.toFile().deleteOnExit();
            var library = directory.resolve(target.libraryName());
            library.toFile().deleteOnExit();
            stamp = elapsed("scratch-path", stamp);
            boolean loaded = false;
            try {
                var sha = MessageDigest.getInstance("SHA-256");
                try (var input = new java.security.DigestInputStream(jar.getInputStream(entry), sha);
                     var output = Files.newOutputStream(library, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
                    input.transferTo(output);
                }
                if (!digest.equals(HexFormat.of().formatHex(sha.digest()))) {
                    throw new IllegalStateException("SHA-256 mismatch for " + target.resource());
                }
                stamp = elapsed("extract-and-verify", stamp);
                var scope = Arena.ofShared();
                try {
                    var symbols = SymbolLookup.libraryLookup(library, scope);
                    stamp = elapsed("library-load-and-ffm-lookup", stamp);
                    Runtime.getRuntime().addShutdownHook(new Thread(
                            () -> unload(scope, library, directory), "rjc-native-cleanup"));
                    loaded = true;
                    elapsed("register-cleanup", stamp);
                    return symbols;
                } catch (RuntimeException | Error failure) {
                    try { scope.close(); }
                    catch (RuntimeException closeFailure) { failure.addSuppressed(closeFailure); }
                    throw failure;
                }
            } finally {
                if (!loaded) deleteExtraction(library, directory);
            }
        } catch (IOException | java.net.URISyntaxException | NoSuchAlgorithmException failure) {
            throw new IllegalStateException("could not extract " + target.resource(), failure);
        } catch (IllegalArgumentException failure) {
            throw new IllegalStateException("could not load " + target.resource() + " for " + os + "/" + arch, failure);
        }
    }

    static long startProfile() {
        return PROFILE_STARTUP ? System.nanoTime() : 0;
    }

    static long elapsed(String phase, long start) {
        if (!PROFILE_STARTUP) return 0;
        System.err.println("rjc-native-startup " + phase + " ns=" + (System.nanoTime() - start));
        return System.nanoTime();
    }

    private static void unload(Arena scope, Path library, Path directory) {
        // A downcall racing with normal shutdown may still hold the library scope.
        long start = System.nanoTime();
        while (scope.scope().isAlive()) {
            try {
                scope.close();
            } catch (IllegalStateException busy) {
                if (scope.scope().isAlive() && System.nanoTime() - start >= 1_000_000_000L) {
                    System.err.println("RJC could not unload " + library + ": " + busy.getMessage());
                    return;
                }
                java.util.concurrent.locks.LockSupport.parkNanos(1_000_000L);
            }
        }
        deleteExtraction(library, directory);
    }

    private static void deleteExtraction(Path library, Path directory) {
        try {
            Files.deleteIfExists(library);
            Files.deleteIfExists(directory);
        } catch (IOException failure) {
            System.err.println("RJC could not clean " + directory + ": " + failure.getMessage());
        }
    }

    private static SymbolLookup missing(String target, boolean allowJvmFallback) {
        if (allowJvmFallback) return null;
        throw new IllegalStateException("no packaged RJC native library for " + target);
    }

    public static MethodHandle bind(SymbolLookup symbols, NativeSignature signature, String name) {
        return symbols == null ? null : signature.bind(symbols, name);
    }

    public static MethodHandle bindScalar(SymbolLookup symbols, NativeSignature signature, String name, int arity) {
        return symbols == null ? null : signature.bindScalar(symbols, name, arity);
    }

    /** Internal signal to run the authored Java body and reproduce its arithmetic exception. */
    public static final class RetryArithmetic extends RuntimeException {
        private RetryArithmetic() { super(null, null, false, false); }
    }

    public static long arithmeticResult(MemorySegment result) {
        long status = result.get(ValueLayout.JAVA_LONG, Long.BYTES);
        if (status == 1) throw new RetryArithmetic();
        if (status != 0) throw new IllegalStateException("unknown RJC arithmetic result status");
        return result.get(ValueLayout.JAVA_LONG, 0);
    }

    public static int invoke(MethodHandle handle, int left, int right) {
        try {
            return (int) handle.invokeExact(left, right);
        } catch (RuntimeException | Error failure) {
            throw failure;
        } catch (Throwable failure) {
            throw new IllegalStateException("RJC scalar downcall failed", failure);
        }
    }

    public static long invokeOwnedArray(MethodHandle handle, int size, int elementBytes) {
        long bytes = (long) size * elementBytes;
        if (size < 0 || elementBytes < 1 || bytes > NativeSignature.MAX_NATIVE_ARRAY_BYTES) {
            return NativeSignature.RETRY_ARRAY_ON_JVM;
        }
        var budget = NativeMemoryBudget.configured();
        if (!budget.reserve(bytes)) return NativeSignature.RETRY_ARRAY_ON_JVM;
        try {
            long result = (long) handle.invokeExact(size);
            if (result != NativeSignature.RETRY_ARRAY_ON_JVM) Math.toIntExact(result);
            return result;
        } catch (RuntimeException | Error failure) {
            throw failure;
        } catch (Throwable failure) {
            throw new IllegalStateException("RJC owned-array downcall failed", failure);
        } finally {
            budget.release(bytes);
        }
    }
}
