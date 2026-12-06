package dev.rjc.compiler.nativebridge;

import dev.rjc.runtime.NativeTarget;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.jar.Attributes;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class NativeJarPackagingTest {
    @TempDir Path dir;

    @Test void selectsAllSixTargetsAndRejectsUnknownArchitectures() {
        assertEquals(NativeTarget.WINDOWS_X64, NativeTarget.detect("Windows 11", "amd64").orElseThrow());
        assertEquals(NativeTarget.WINDOWS_ARM64, NativeTarget.detect("Windows 11", "aarch64").orElseThrow());
        assertEquals(NativeTarget.LINUX_X64, NativeTarget.detect("Linux", "x86_64").orElseThrow());
        assertEquals(NativeTarget.LINUX_ARM64, NativeTarget.detect("Linux", "arm64").orElseThrow());
        assertEquals(NativeTarget.MAC_X64, NativeTarget.detect("Mac OS X", "x86_64").orElseThrow());
        assertEquals(NativeTarget.MAC_ARM64, NativeTarget.detect("Darwin", "aarch64").orElseThrow());
        assertTrue(NativeTarget.detect("Linux", "riscv64").isEmpty());
    }

    @Test void leavesTheAuthoredSourceIntactAndInsertsOnlyPublicDispatch() throws Exception {
        String java = """
                package sample;
                class Arithmetic {
                    public static int add(int x, int y) { return helper(x,y); }
                    private static int helper(int x, int y) { return x+y; }
                }
                """;
        Path file = Files.writeString(dir.resolve("Arithmetic.java"), java);
        var translation = RustKernelEmitter.translate(file, true);
        String facade = NativeJarPackager.facade(translation, "__RjcNative_Arithmetic");
        assertTrue(facade.contains("if (__RjcNative_Arithmetic.AVAILABLE) return __RjcNative_Arithmetic.call_add(x, y);"));
        assertTrue(facade.contains("private static int helper(int x, int y) { return x+y; }"));
        assertEquals(java, Files.readString(file));
    }

    @Test void combinesTargetResourcesAndRejectsConflictingClassesOrDigests() throws Exception {
        Path windows = fixture("windows", NativeTarget.WINDOWS_X64, "classes", true);
        Path linux = fixture("linux", NativeTarget.LINUX_ARM64, "classes", true);
        Path output = dir.resolve("combined.jar");
        NativeJarAssembler.assemble(output, List.of(windows, linux));
        try (var combined = new JarFile(output.toFile())) {
            assertNotNull(combined.getJarEntry(NativeTarget.WINDOWS_X64.resource()));
            assertNotNull(combined.getJarEntry(NativeTarget.LINUX_ARM64.resource()));
            assertEquals(2, combined.getManifest().getEntries().size());
        }
        Path wrongClasses = fixture("wrongClasses", NativeTarget.MAC_ARM64, "other classes", true);
        assertThrows(IllegalArgumentException.class, () ->
                NativeJarAssembler.assemble(dir.resolve("bad-class.jar"), List.of(windows, wrongClasses)));
        Path wrongDigest = fixture("wrongDigest", NativeTarget.MAC_ARM64, "classes", false);
        assertThrows(IllegalArgumentException.class, () ->
                NativeJarAssembler.assemble(dir.resolve("bad-digest.jar"), List.of(windows, wrongDigest)));
        assertFalse(Files.exists(dir.resolve("bad-class.jar")));
        assertFalse(Files.exists(dir.resolve("bad-digest.jar")));
    }

    @Test void rejectsMissingDeclaredLibraryWithoutReplacingOutput() throws Exception {
        Path windows = fixture("windows", NativeTarget.WINDOWS_X64, "classes", true);
        Path incomplete = fixture("incomplete", NativeTarget.LINUX_ARM64, "classes", true, false);
        Path output = Files.writeString(dir.resolve("combined.jar"), "previous output");
        var failure = assertThrows(IllegalArgumentException.class,
                () -> NativeJarAssembler.assemble(output, List.of(windows, incomplete)));
        assertTrue(failure.getMessage().contains(NativeTarget.LINUX_ARM64.resource()));
        assertEquals("previous output", Files.readString(output));
    }

    private Path fixture(String name, NativeTarget target, String classes, boolean validDigest) throws Exception {
        return fixture(name, target, classes, validDigest, true);
    }

    private Path fixture(String name, NativeTarget target, String classes, boolean validDigest,
                         boolean includeLibrary) throws Exception {
        // Fixtures exercise archive assembly only. They are deliberately not executable binaries.
        byte[] library = target.triple().getBytes(StandardCharsets.UTF_8);
        var manifest = new Manifest();
        manifest.getMainAttributes().put(Attributes.Name.MANIFEST_VERSION, "1.0");
        manifest.getMainAttributes().putValue("RJC-Format", "scalar-1");
        var metadata = new Attributes();
        metadata.putValue("RJC-SHA-256", validDigest ? NativeJarPackager.sha256(library) : "invalid");
        manifest.getEntries().put(target.resource(), metadata);
        Path file = dir.resolve(name + ".jar");
        try (var output = new JarOutputStream(Files.newOutputStream(file), manifest)) {
            output.putNextEntry(new JarEntry("Example.class"));
            output.write(classes.getBytes(StandardCharsets.UTF_8));
            output.closeEntry();
            if (includeLibrary) {
                output.putNextEntry(new JarEntry(target.resource()));
                output.write(library);
            }
        }
        return file;
    }
}
