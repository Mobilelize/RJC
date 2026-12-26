package dev.rjc.runtime.bridge;

import java.io.IOException;
import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.nio.file.Path;
import java.security.NoSuchAlgorithmException;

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
        if (Runtime.getRuntime().availableProcessors() > 1) new LinkerStart().start();
        String os = System.getProperty("os.name", "");
        String arch = System.getProperty("os.arch", "");
        var platform = NativeTarget.detect(os, arch);
        if (platform.isEmpty()) throw NativeLibraryFile.missing(os + "/" + arch);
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
                throw NativeLibraryFile.missing(target.triple());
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

    /**
     * Makes the first downcall handles on another thread while this one extracts the library: the JVM takes about
     * 30 ms to start its linker. It uses classes of the JDK only, so it never waits for the binding class that the
     * loading thread initializes. A failure is left to the binding, which meets it again and reports it.
     */
    private static final class LinkerStart extends Thread {
        LinkerStart() {
            super("rjc-native-linker");
            setDaemon(true);
        }

        @Override public void run() {
            try {
                var linker = java.lang.foreign.Linker.nativeLinker();
                var words = java.lang.foreign.MemoryLayout.structLayout(ValueLayout.JAVA_LONG, ValueLayout.JAVA_LONG);
                linker.downcallHandle(java.lang.foreign.FunctionDescriptor.of(ValueLayout.JAVA_LONG));
                linker.downcallHandle(java.lang.foreign.FunctionDescriptor.of(words, ValueLayout.JAVA_LONG));
            } catch (Throwable reportedByTheBinding) {
                // See above.
            }
        }
    }

    /** Extracts one library of the JAR, checks its digest and its ABI version, and loads it. */
    private static SymbolLookup load(java.util.jar.JarFile jar, java.util.jar.Manifest manifest, NativeTarget target,
                                     String resource, long stamp) throws IOException, NoSuchAlgorithmException {
        var library = NativeLibraryFile.extract(jar, manifest, target, resource);
        var directory = library.getParent();
        stamp = elapsed("extract-and-verify", stamp);
        boolean loaded = false;
        try {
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
            if (!loaded) NativeLibraryFile.delete(library);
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
        // The constant is this class's own; the method answers for the class that the JVM found.
        if (RuntimeVersion.running() != NativeSignature.ABI_VERSION) throw RuntimeVersion.mixed(PackagedNative.class);
        if (!RuntimeVersion.serves(found)) {
            throw new IllegalStateException("RJC ABI mismatch: " + library + " was built for ABI version " + found
                    + ", this runtime serves versions " + RuntimeVersion.OLDEST + " to " + NativeSignature.ABI_VERSION + ". Rebuild the native JAR.");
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

    /** Whether another library has addresses of functions of a library loaded here. */
    private static volatile boolean shared;

    /** For another native JAR: the address of the index-th function that this library offers. */
    public static long api(SymbolLookup symbols, long index) {
        shared = true;
        return ask(symbols, "rjc_api", index, 0);
    }

    /** Gives this library the address of a function of another one, before any native method of it runs. */
    public static void give(SymbolLookup symbols, long index, long address) {
        if (ask(symbols, "rjc_import", index, address) != index) throw new IllegalStateException("the RJC library has no import " + index);
    }

    private static long ask(SymbolLookup symbols, String export, long first, long second) {
        try {
            return (long) java.lang.foreign.Linker.nativeLinker().downcallHandle(symbols.find(export).orElseThrow(),
                    java.lang.foreign.FunctionDescriptor.of(ValueLayout.JAVA_LONG, ValueLayout.JAVA_LONG, ValueLayout.JAVA_LONG)).invokeExact(first, second);
        } catch (Throwable failure) {
            throw new IllegalStateException("could not call " + export + " of the RJC library", failure);
        }
    }

    private static void unload(Arena scope, Path library, Path directory) {
        // A daemon thread may still be in this library through another one, which nothing here can see. The process ends anyway.
        if (shared) return;
        NativeCleaner.stop();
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
        NativeLibraryFile.delete(library);
    }

    public static MethodHandle bind(SymbolLookup symbols, NativeSignature signature, String name) {
        return signature.bind(symbols, name);
    }

    public static MethodHandle bindScalar(SymbolLookup symbols, NativeSignature signature, String name, int arity) {
        return signature.bindScalar(symbols, name, arity);
    }

    /** Binds an export that the compiler proved short enough to run without a thread transition. */
    public static MethodHandle bindCritical(SymbolLookup symbols, NativeSignature signature, String name, int arity) {
        return signature.bindCritical(symbols, name, arity);
    }

    public static MethodHandle bindSlices(SymbolLookup symbols, NativeSignature signature, String name, String shape, boolean borrow) {
        return signature.bindSlices(symbols, name, shape, borrow);
    }

    /** Returns the value of a native result, or throws the Java exception that the native code reported. */
    public static long result(MemorySegment result) {
        long status = result.get(ValueLayout.JAVA_LONG, Long.BYTES);
        long value = result.get(ValueLayout.JAVA_LONG, 0);
        if (status == NativeSignature.STATUS_OK) return value;
        throw JavaCalls.unchecked(fault(status, value));
    }

    /** The exception class and message match what the JVM produces for the same Java operation. */
    static Throwable fault(long status, long value) {
        if (status == NativeSignature.STATUS_JAVA) return JavaCalls.taken();
        if (status == NativeSignature.STATUS_NEGATIVE_ARRAY_SIZE) return JvmFaults.negativeSize(value);
        if (status == NativeSignature.STATUS_OUT_OF_MEMORY) {
            return new OutOfMemoryError("RJC native allocation failed" + (value < 0 ? "" : " for " + value + " bytes"));
        }
        if (status == NativeSignature.STATUS_DIVIDE_BY_ZERO) return new ArithmeticException("/ by zero");
        if (status == NativeSignature.STATUS_OVERFLOW) {
            return new ArithmeticException(value == 0 ? "integer overflow" : value == 1 ? "long overflow"
                    : "Overflow to represent absolute value of " + (value == 2 ? "Integer" : "Long") + ".MIN_VALUE");
        }
        if (status == NativeSignature.STATUS_PANIC) return new dev.rjc.rust.Panic("a Rust library function panicked in native code");
        if (status == NativeSignature.STATUS_INDEX_OUT_OF_BOUNDS) {
            return JvmFaults.index((int) value, (int) (value >>> 32));
        }
        if (status == NativeSignature.STATUS_STRING_INDEX_OUT_OF_BOUNDS) {
            return JvmFaults.stringIndex((int) value, (int) (value >>> 32) & Integer.MAX_VALUE, value < 0);
        }
        if ((status & 0xff) == NativeSignature.STATUS_STRING_RANGE_OUT_OF_BOUNDS && (status & 0xffff_fe00L) == 0) {
            return JvmFaults.stringRange((int) value, (int) (value >>> 32), (int) (status >>> 32), (status & 0x100) != 0);
        }
        if ((status & 0xff) == NativeSignature.STATUS_THROWN && (status & 0xfffe_0000L) == 0
                && (int) (status >>> 8 & 0xff) < THROWN.length) {
            var kind = THROWN[(int) (status >>> 8 & 0xff)];
            // The text of a panic is UTF-8, as Rust made it.
            if (kind == Thrown.PANIC) return kind.create(new String(MemorySegment.ofAddress(value).reinterpret(status >>> 32).toArray(ValueLayout.JAVA_BYTE),
                    java.nio.charset.StandardCharsets.UTF_8));
            return kind.create((status & 0x1_0000) == 0 ? null : message(value, status >>> 32));
        }
        return new IllegalStateException("unknown RJC native result status " + status);
    }

    private static final Thrown[] THROWN = Thrown.values();

    /** The UTF-16 units at the address, as the text of an exception. */
    private static String message(long address, long length) {
        if (length == 0) return "";
        return new String(MemorySegment.ofAddress(address).reinterpret(length * Character.BYTES).toArray(ValueLayout.JAVA_CHAR));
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
        long bytes = NativeMemoryBudget.admitArray(size, elementBytes);
        try (var arena = Arena.ofConfined()) {
            var result = (MemorySegment) handle.invokeExact((java.lang.foreign.SegmentAllocator) arena, size);
            return Math.toIntExact(result(result));
        } catch (Throwable failure) {
            throw JavaCalls.unchecked(failure);
        } finally {
            NativeMemoryBudget.releaseArray(bytes);
        }
    }
}
