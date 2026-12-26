package dev.rjc.runtime.bridge;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Optional;
import java.util.jar.Attributes;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * A native JAR that cannot run natively fails when its binding initializes. Each case names the
 * cause; none of them continues on the JVM.
 */
class PackagedNativeLoadTest {
    /** Stands in for a generated binding class; its code source selects the JAR. */
    public static final class Probe {}

    @TempDir Path dir;

    private static final NativeTarget HOST =
            NativeTarget.detect(System.getProperty("os.name"), System.getProperty("os.arch")).orElseThrow();

    @Test void aJarWithoutTheHostLibraryFails() throws Exception {
        String message = open(jar("missing.jar", null, null));
        assertTrue(message.contains("no packaged RJC native library for " + HOST.triple()), message);
        assertTrue(message.contains("no JVM fallback"), message);
    }

    @Test void aLibraryThatDoesNotMatchItsDigestFails() throws Exception {
        byte[] library = "not the recorded bytes".getBytes();
        String message = open(jar("digest.jar", library, sha256("other bytes".getBytes())));
        assertTrue(message.contains("SHA-256 mismatch for " + HOST.resource()), message);
    }

    @Test void aLibraryWithoutADigestFails() throws Exception {
        String message = open(jar("unsigned.jar", "bytes".getBytes(), null));
        assertTrue(message.contains("missing library or SHA-256"), message);
    }

    @Test void aLibraryTheSystemLoaderRejectsFails() throws Exception {
        byte[] library = "this is not a shared library".getBytes();
        String message = open(jar("invalid.jar", library, sha256(library)));
        assertTrue(message.contains("could not load " + HOST.resource()), message);
    }

    /** On Windows a library stays from run to run; its bytes are checked each time, and one JVM uses the file once. */
    @Test void aKeptLibraryIsCheckedAndReused() throws Exception {
        String local = System.getenv("LOCALAPPDATA");
        Path parent = Path.of(System.getProperty("java.io.tmpdir")).toAbsolutePath().normalize();
        org.junit.jupiter.api.Assumptions.assumeTrue(java.io.File.separatorChar == '\\' && local != null && parent.startsWith(Path.of(local)));
        byte[] library = ("kept " + java.util.UUID.randomUUID()).getBytes();
        String digest = sha256(library);
        Path jar = jar("kept.jar", library, digest);
        Path directory = parent.resolve("rjc-kept-" + digest);
        Path kept = directory.resolve(HOST.libraryName());
        String used = "rjc.native.inUse." + digest;
        try {
            org.junit.jupiter.api.Assertions.assertEquals(kept, extract(jar));
            org.junit.jupiter.api.Assertions.assertArrayEquals(library, Files.readAllBytes(kept));
            var time = Files.getLastModifiedTime(kept);
            // The same JVM again: a private copy.
            Path second = extract(jar);
            assertFalse(second.startsWith(directory), second::toString);
            org.junit.jupiter.api.Assertions.assertArrayEquals(library, Files.readAllBytes(second));
            NativeLibraryFile.delete(second);
            assertFalse(Files.exists(second.getParent()));
            // As in the next process: the file as it is, and deleting it does nothing.
            System.clearProperty(used);
            org.junit.jupiter.api.Assertions.assertEquals(kept, extract(jar));
            org.junit.jupiter.api.Assertions.assertEquals(time, Files.getLastModifiedTime(kept));
            NativeLibraryFile.delete(kept);
            assertTrue(Files.exists(kept));
            // Damaged: made again.
            System.clearProperty(used);
            Files.write(kept, "damaged".getBytes());
            org.junit.jupiter.api.Assertions.assertEquals(kept, extract(jar));
            org.junit.jupiter.api.Assertions.assertArrayEquals(library, Files.readAllBytes(kept));
            // Something that cannot be replaced is in its place: a private copy.
            System.clearProperty(used);
            Files.delete(kept);
            Files.createDirectory(kept);
            Files.write(kept.resolve("inside"), new byte[1]);
            Path other = extract(jar);
            assertFalse(other.startsWith(directory), other::toString);
            NativeLibraryFile.delete(other);
            Files.delete(kept.resolve("inside"));
            Files.delete(kept);
            try (var left = Files.list(directory)) {
                org.junit.jupiter.api.Assertions.assertEquals(0, left.count(), "no unfinished file stays");
            }
        } finally {
            System.clearProperty(used);
            Files.deleteIfExists(kept);
            Files.deleteIfExists(directory);
        }
    }

    private static Path extract(Path file) throws Exception {
        try (var jar = new java.util.jar.JarFile(file.toFile())) {
            return NativeLibraryFile.extract(jar, jar.getManifest(), HOST, HOST.resource());
        }
    }

    @Test void anUnsupportedPlatformFails() throws Exception {
        Path jar = jar("platform.jar", null, null);
        String os = System.getProperty("os.name");
        System.setProperty("os.name", "Plan 9");
        try {
            String message = open(jar);
            assertTrue(message.contains("no packaged RJC native library for Plan 9/"), message);
        } finally {
            System.setProperty("os.name", os);
        }
    }

    @Test void aLibraryWithoutAnExpectedExportFails() {
        // An export that is absent is the detectable form of an ABI mismatch between binding and library.
        var failure = assertThrows(IllegalStateException.class,
                () -> PackagedNative.bind(name -> Optional.empty(), NativeSignature.TWO_INTS, "add"));
        assertTrue(failure.getMessage().contains("missing native export"), failure::getMessage);
    }

    @Test void aLibraryBuiltForAnotherAbiVersionFails() throws Throwable {
        var absent = assertThrows(IllegalStateException.class, () -> PackagedNative.requireAbi(name -> Optional.empty(), "lib"));
        assertTrue(absent.getMessage().contains("does not declare an ABI version"), absent::getMessage);
        var linker = java.lang.foreign.Linker.nativeLinker();
        var descriptor = java.lang.foreign.FunctionDescriptor.of(java.lang.foreign.ValueLayout.JAVA_LONG);
        try (var arena = java.lang.foreign.Arena.ofConfined()) {
            for (long version : new long[] { RuntimeVersion.OLDEST, NativeSignature.ABI_VERSION, NativeSignature.ABI_VERSION + 1, RuntimeVersion.OLDEST - 1 }) {
                var handle = java.lang.invoke.MethodHandles.constant(long.class, version);
                var export = linker.upcallStub(handle, descriptor, arena);
                java.lang.foreign.SymbolLookup symbols = name ->
                        name.equals(NativeSignature.ABI_VERSION_EXPORT) ? Optional.of(export) : Optional.empty();
                if (version >= RuntimeVersion.OLDEST && version <= NativeSignature.ABI_VERSION) {
                    PackagedNative.requireAbi(symbols, "lib");
                } else {
                    var failure = assertThrows(IllegalStateException.class, () -> PackagedNative.requireAbi(symbols, "lib"));
                    assertTrue(failure.getMessage().contains("was built for ABI version " + version), failure::getMessage);
                }
            }
        }
    }

    @Test void aRuntimeServesTheVersionsItSays() {
        for (long version = RuntimeVersion.OLDEST; version <= RuntimeVersion.ABI; version++) RuntimeVersion.require(version, Probe.class);
        var newer = assertThrows(IllegalStateException.class, () -> RuntimeVersion.require(RuntimeVersion.ABI + 1, Probe.class));
        assertTrue(newer.getMessage().contains("needs version " + (RuntimeVersion.ABI + 1)) && newer.getMessage().contains("Put the newest one first"), newer::getMessage);
        var older = assertThrows(IllegalStateException.class, () -> RuntimeVersion.require(RuntimeVersion.OLDEST - 1, Probe.class));
        assertTrue(older.getMessage().contains("Rebuild"), older::getMessage);
    }

    private String open(Path jar) throws Exception {
        try (var loader = new URLClassLoader(new URL[] { jar.toUri().toURL() }, ClassLoader.getPlatformClassLoader())) {
            Class<?> binding = loader.loadClass(Probe.class.getName());
            assertFalse(binding == Probe.class, "the probe must come from the test JAR");
            return assertThrows(IllegalStateException.class, () -> PackagedNative.open(binding)).getMessage();
        }
    }

    private Path jar(String name, byte[] library, String digest) throws Exception {
        var manifest = new Manifest();
        manifest.getMainAttributes().put(Attributes.Name.MANIFEST_VERSION, "1.0");
        if (digest != null) {
            var attributes = new Attributes();
            attributes.putValue("RJC-SHA-256", digest);
            manifest.getEntries().put(HOST.resource(), attributes);
        }
        Path jar = dir.resolve(name);
        String probe = Probe.class.getName().replace('.', '/') + ".class";
        try (var output = new JarOutputStream(Files.newOutputStream(jar), manifest);
             var bytes = Probe.class.getClassLoader().getResourceAsStream(probe)) {
            output.putNextEntry(new JarEntry(probe));
            bytes.transferTo(output);
            output.closeEntry();
            if (library != null) {
                output.putNextEntry(new JarEntry(HOST.resource()));
                output.write(library);
                output.closeEntry();
            }
        }
        return jar;
    }

    private static String sha256(byte[] bytes) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    }
}
