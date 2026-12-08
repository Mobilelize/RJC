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

    /**
     * Loads the host library of a native JAR. A missing target, an unsupported platform or a
     * damaged library fails here; there is no JVM fallback.
     */
    public static SymbolLookup open(Class<?> binding) {
        long stamp = startProfile();
        String os = System.getProperty("os.name", "");
        String arch = System.getProperty("os.arch", "");
        var platform = NativeTarget.detect(os, arch);
        if (platform.isEmpty()) throw missing(os + "/" + arch);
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
            if (manifest.getAttributes(target.resource()) == null && jar.getJarEntry(target.resource()) == null) {
                throw missing(target.triple());
            }
            var symbols = load(jar, manifest, target, target.resource(), stamp);
            // The baseline library runs on every processor of the target and says what this one has.
            String advanced = target.advancedResource();
            if (advanced != null && jar.getJarEntry(advanced) != null
                    && !"baseline".equals(System.getProperty("rjc.native.cpuLevel")) && cpuLevel(symbols) >= 3) {
                return load(jar, manifest, target, advanced, startProfile());
            }
            return symbols;
        } catch (IOException | java.net.URISyntaxException | NoSuchAlgorithmException failure) {
            throw new IllegalStateException("could not extract " + target.resource(), failure);
        } catch (IllegalArgumentException failure) {
            throw new IllegalStateException("could not load " + target.resource() + " for " + os + "/" + arch, failure);
        }
    }

    /** Extracts one library of the JAR, checks its digest and its ABI version, and loads it. */
    private static SymbolLookup load(java.util.jar.JarFile jar, java.util.jar.Manifest manifest, NativeTarget target,
                                     String resource, long stamp) throws IOException, NoSuchAlgorithmException {
        var metadata = manifest.getAttributes(resource);
        var entry = jar.getJarEntry(resource);
        String digest = metadata == null ? null : metadata.getValue("RJC-SHA-256");
        if (entry == null || digest == null || !digest.matches("[0-9a-f]{64}")) {
            throw new IllegalStateException("missing library or SHA-256 for " + resource);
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
                throw new IllegalStateException("SHA-256 mismatch for " + resource);
            }
            stamp = elapsed("extract-and-verify", stamp);
            var scope = Arena.ofShared();
            try {
                var symbols = SymbolLookup.libraryLookup(library, scope);
                requireAbi(symbols, resource);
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
    }

    /**
     * The processor level the loaded baseline library found: 3 when this processor and operating
     * system have every feature of x86-64-v3, else 1. A library without the export says 1.
     */
    static long cpuLevel(SymbolLookup symbols) {
        var export = symbols.find(NativeSignature.CPU_LEVEL_EXPORT);
        if (export.isEmpty()) return 1;
        try {
            return (long) java.lang.foreign.Linker.nativeLinker().downcallHandle(export.get(),
                    java.lang.foreign.FunctionDescriptor.of(ValueLayout.JAVA_LONG)).invokeExact();
        } catch (Throwable failure) {
            throw new IllegalStateException("could not read the processor level", failure);
        }
    }

    /** Fails unless the library was generated for this runtime's binding contract. */
    static void requireAbi(SymbolLookup symbols, String library) {
        var export = symbols.find(NativeSignature.ABI_VERSION_EXPORT).orElseThrow(() -> new IllegalStateException(
                "RJC ABI mismatch: " + library + " does not declare an ABI version; this runtime requires version "
                        + NativeSignature.ABI_VERSION + ". Rebuild the native JAR."));
        long found;
        try {
            found = (long) java.lang.foreign.Linker.nativeLinker().downcallHandle(export,
                    java.lang.foreign.FunctionDescriptor.of(ValueLayout.JAVA_LONG)).invokeExact();
        } catch (Throwable failure) {
            throw new IllegalStateException("could not read the RJC ABI version of " + library, failure);
        }
        if (found != NativeSignature.ABI_VERSION) {
            throw new IllegalStateException("RJC ABI mismatch: " + library + " was built for ABI version " + found
                    + ", this runtime requires version " + NativeSignature.ABI_VERSION + ". Rebuild the native JAR.");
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

    private static IllegalStateException missing(String target) {
        return new IllegalStateException("no packaged RJC native library for " + target
                + "; this JAR requires native execution and has no JVM fallback");
    }

    public static MethodHandle bind(SymbolLookup symbols, NativeSignature signature, String name) {
        return signature.bind(symbols, name);
    }

    public static MethodHandle bindScalar(SymbolLookup symbols, NativeSignature signature, String name, int arity) {
        return signature.bindScalar(symbols, name, arity);
    }

    public static MethodHandle bindSlices(SymbolLookup symbols, NativeSignature signature, String name, String shape, boolean borrow) {
        return signature.bindSlices(symbols, name, shape, borrow);
    }

    /** Returns the value of a native result, or throws the Java exception that the native code reported. */
    public static long result(MemorySegment result) {
        long status = result.get(ValueLayout.JAVA_LONG, Long.BYTES);
        long value = result.get(ValueLayout.JAVA_LONG, 0);
        if (status == NativeSignature.STATUS_OK) return value;
        var fault = fault(status, value);
        if (fault instanceof Error error) throw error;
        throw (RuntimeException) fault;
    }

    /** The exception class and message match what the JVM produces for the same Java operation. */
    static Throwable fault(long status, long value) {
        if (status == NativeSignature.STATUS_NEGATIVE_ARRAY_SIZE) return new NegativeArraySizeException(Long.toString(value));
        if (status == NativeSignature.STATUS_OUT_OF_MEMORY) {
            return new OutOfMemoryError("RJC native allocation failed" + (value < 0 ? "" : " for " + value + " bytes"));
        }
        if (status == NativeSignature.STATUS_DIVIDE_BY_ZERO) return new ArithmeticException("/ by zero");
        if (status == NativeSignature.STATUS_PANIC) return new dev.rjc.rust.Panic("a Rust library function panicked in native code");
        if (status == NativeSignature.STATUS_INDEX_OUT_OF_BOUNDS) {
            return new ArrayIndexOutOfBoundsException("Index " + (int) value + " out of bounds for length " + (int) (value >>> 32));
        }
        return new IllegalStateException("unknown RJC native result status " + status);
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

    /**
     * Calls a kernel that owns one native array of {@code size} elements. A negative size throws as
     * Java does. A payload over the native memory budget throws OutOfMemoryError; the authored
     * Java allocation is never used instead.
     */
    public static int invokeOwnedArray(MethodHandle handle, int size, int elementBytes) {
        if (elementBytes < 1) throw new IllegalArgumentException("invalid native element size");
        if (size < 0) throw new NegativeArraySizeException(Integer.toString(size));
        long bytes = (long) size * elementBytes;
        var budget = NativeMemoryBudget.configured();
        if (!budget.reserve(bytes)) {
            throw new OutOfMemoryError("RJC native memory budget exceeded: " + bytes + " bytes requested, limit "
                    + budget.read().limitBytes() + " (rjc.native.memoryBudgetBytes)");
        }
        try (var arena = Arena.ofConfined()) {
            var result = (MemorySegment) handle.invokeExact((java.lang.foreign.SegmentAllocator) arena, size);
            return Math.toIntExact(result(result));
        } catch (RuntimeException | Error failure) {
            throw failure;
        } catch (Throwable failure) {
            throw new IllegalStateException("RJC owned-array downcall failed", failure);
        } finally {
            budget.release(bytes);
        }
    }
}
