package dev.rjc.compiler.nativebridge;

import dev.rjc.runtime.NativeTarget;
import dev.rjc.runtime.NativeSignature;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.jar.Attributes;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;
import javax.tools.ToolProvider;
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

    @Test void selectsOneNativeEntryInAMixedJavaSource() throws Exception {
        String java = """
                package sample;
                import java.util.Objects;
                class Mixed {
                    public static int apply(State state, int delta) {
                        int next = compute(Objects.requireNonNull(state).value, delta);
                        state.value = next;
                        return next;
                    }
                    public static int apply(State state) { return apply(state, 1); }
                    public static int compute(int left, int right) { return add(left, right); }
                    public static int add(int left, int right) { return left + right; }
                }
                """;
        Path entry = Files.writeString(dir.resolve("Mixed.java"), java);
        Path state = Files.writeString(dir.resolve("State.java"), "package sample; class State { int value; }");
        var translation = RustKernelEmitter.translate(entry, true, List.of(), Set.of("compute"), List.of(state));
        assertEquals(List.of("compute"), translation.bindings().stream().map(RustKernelEmitter.Binding::name).toList());
        assertTrue(translation.rust().contains("pub extern \"C\" fn rjc_compute"));
        assertTrue(translation.rust().contains("fn __rjc_helper_"));
        assertFalse(translation.rust().contains("rjc_apply"));
        assertFalse(translation.rust().contains("rjc_add"));
        String facade = NativeJarPackager.facade(translation, "Binding");
        assertTrue(facade.contains("state.value = next;"));
        assertTrue(facade.contains("public static int add(int left, int right) { return left + right; }"));
        assertTrue(facade.contains("return Binding.call_compute(left, right);"));
        assertEquals(java, Files.readString(entry));
    }

    @Test void rejectsUnknownOrUnverifiedMixedNativeSelections() throws Exception {
        Path entry = Files.writeString(dir.resolve("Mixed.java"), """
                package sample;
                class Mixed {
                    public static int external(int x, int y) { return Managed.add(x, y); }
                    public static int object(Object value, int y) { return value.hashCode() + y; }
                    public static int compute(int x, int y) { return x + y; }
                    public static int compute(int x) { return x; }
                    private static int hidden(int x, int y) { return x + y; }
                }
                """);
        Path managed = Files.writeString(dir.resolve("Managed.java"),
                "package sample; class Managed { static int add(int a, int b) { return a + b; } }");
        var cases = java.util.Map.of("external", "native call requires a static method in a selected native source",
                "object", "native export requires", "compute", "overloaded kernel names",
                "hidden", "selected native method must be public", "missing", "unknown selected native methods");
        for (var test : cases.entrySet()) {
            var failure = assertThrows(IllegalArgumentException.class, () ->
                    RustKernelEmitter.translate(entry, true, List.of(), Set.of(test.getKey()), List.of(managed)));
            assertTrue(failure.getMessage().contains(test.getValue()), failure::getMessage);
        }
        Files.writeString(entry, """
                package sample;
                import static sample.Managed.*;
                class Mixed {
                    public static int compute(int x, int y) { return x + y; }
                }
                """);
        var shadowing = assertThrows(IllegalArgumentException.class, () ->
                RustKernelEmitter.translate(entry, true, List.of(), Set.of("compute"), List.of(managed)));
        assertTrue(shadowing.getMessage().contains("static imports"));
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

    @Test void exportsTheArrayEntryButKeepsItsDependenciesInsideRust() throws Exception {
        Path source = Files.writeString(dir.resolve("Batch.java"), """
                class Batch {
                    public static int process(int[] a) { return half(sum(a)); }
                    private static int sum(int[] a) {
                        int total = 0;
                        for (int next : a) total += next;
                        return total;
                    }
                    private static int half(int value) { return value / 2; }
                }
                """);
        var translation = RustKernelEmitter.translate(source, true);
        assertEquals(List.of(NativeSignature.READ_ONLY_INTS),
                translation.bindings().stream().map(RustKernelEmitter.Binding::signature).toList());
        String rust = translation.rust();
        assertTrue(rust.contains("pub unsafe extern \"C\" fn __rjc_process_slice(data: *const i32, len: i32) -> i64"));
        assertFalse(rust.contains("__rjc_sum_slice"));
        assertTrue(rust.contains("rjc_half(rjc_sum(values))"));
        assertTrue(rust.contains("arg0.wrapping_div(2_i32)"));
        assertTrue(NativeJarPackager.facade(translation, "Binding").contains("if (a != null && Binding.AVAILABLE)"));
    }

    @Test void rejectsAnArrayGraphThatWouldRereadTheJavaArray() throws Exception {
        Path source = Files.writeString(dir.resolve("Batch.java"), """
                class Batch {
                    public static int process(int[] a) { return sum(a) + sum(a); }
                    private static int sum(int[] a) {
                        int total = 0;
                        for (int next : a) total += next;
                        return total;
                    }
                }
                """);
        var failure = assertThrows(IllegalArgumentException.class, () -> RustKernelEmitter.translate(source, true));
        assertTrue(failure.getMessage().contains("traverse its input array only once"));
    }

    @Test void rejectsUnsupportedExportsBeforeGeneratingBindings() throws Exception {
        Path source = Files.writeString(dir.resolve("Batch.java"),
                "class Batch { public static int process(long[] a) { return 0; } }");
        var failure = assertThrows(IllegalArgumentException.class, () -> RustKernelEmitter.translate(source, true));
        assertTrue(failure.getMessage().contains("native export requires"));
    }

    @Test void rejectsScalarArityThatCannotFitTheCheckedDowncallAdapter() throws Exception {
        int limit = NativeSignature.MAX_SCALAR_PARAMETERS;
        var parameters = java.util.stream.IntStream.range(0, limit + 1).mapToObj(i -> "byte n" + i).toList();
        Path source = dir.resolve("Wide.java");
        String template = "class Wide { public static int divide(%s) { return n0 / n1; } }";
        Files.writeString(source, template.formatted(String.join(", ", parameters.subList(0, limit))));
        assertEquals(NativeSignature.CHECKED_SCALAR, RustKernelEmitter.translate(source, true).bindings().getFirst().signature());
        Files.writeString(source, template.formatted(String.join(", ", parameters)));
        var failure = assertThrows(IllegalArgumentException.class, () -> RustKernelEmitter.translate(source, true));
        assertTrue(failure.getMessage().contains("too many native scalar parameters"));
    }

    @Test void lowersAnOwnedArrayAndBorrowsItAcrossClassesWithoutAHeapArrayParameter() throws Exception {
        Path entry = Files.writeString(dir.resolve("Batch.java"), """
                class Batch {
                    public static int run(int size) {
                        int[] data = new int[size];
                        for (int i = 0; i < size; ++i) data[i] = i * 2;
                        return Helper.sum(data);
                    }
                    public static int zeroed(int size) {
                        int[] data = new int[size];
                        return Helper.sum(data);
                    }
                }
                """);
        Path helper = writeSumHelper();
        var translation = RustKernelEmitter.translate(entry, true, List.of(helper));
        assertTrue(translation.bindings().stream().allMatch(entryPoint -> entryPoint.signature() == NativeSignature.OWNED_INT_ARRAY));
        String rust = translation.rust();
        assertTrue(rust.contains("fn __rjc_run_owned_array(size: i32) -> i64"));
        assertTrue(rust.contains("try_reserve_exact(count)"));
        assertTrue(rust.contains("values.extend((0..size).map(|index| index.wrapping_mul(2_i32)))"));
        assertTrue(rust.contains("values.resize(count, 0_i32)"));
        assertTrue(rust.contains("__rjc_helper_0(&values)"));
        assertFalse(rust.contains("from_raw_parts"));
        String facade = NativeJarPackager.facade(translation, "Binding");
        assertTrue(facade.contains("if (size >= 0 && size <= " + NativeSignature.MAX_NATIVE_ARRAY_LENGTH));
        assertTrue(facade.contains("__RjcNative_result != " + NativeSignature.RETRY_ARRAY_ON_JVM + "L"));
        assertTrue(facade.contains("int[] data = new int[size];"));
    }

    @Test void rejectsEscapingAliasesAndUnprovenFillBounds() throws Exception {
        Path entry = dir.resolve("Batch.java");
        Path helper = writeSumHelper();
        String source = """
                class Batch {
                    public static int run(int size) {
                        int[] data = new int[size];
                        %s
                        return Helper.sum(%s);
                    }
                }
                """;
        Files.writeString(entry, source.formatted("for (int i = 0; i < size; i++) data[i + 1] = i;", "data"));
        var checked = RustKernelEmitter.translate(entry, true, List.of(helper));
        assertTrue(checked.rust().contains(".get_mut(index).ok_or(())?"));
        assertTrue(checked.rust().contains(".map_or(RETRY_ON_JVM, i64::from)"));
        Files.writeString(entry, source.formatted("int[] alias = data;", "alias"));
        assertThrows(IllegalArgumentException.class, () -> RustKernelEmitter.translate(entry, true, List.of(helper)));

        Files.writeString(entry, source.formatted("", "data"));
        Files.writeString(helper, """
                class Helper {
                    static int sum(int[] data) { return System.identityHashCode(data); }
                }
                """);
        var escape = assertThrows(IllegalArgumentException.class,
                () -> RustKernelEmitter.translate(entry, true, List.of(helper)));
        assertTrue(escape.getMessage().contains("static method in a selected native source"));
    }

    @Test void lowersLocalRecordsAndFullyInitializedRecordArraysAcrossClasses() throws Exception {
        Path entry = Files.writeString(dir.resolve("Batch.java"), """
                class Batch {
                    public static int pair(int a, int b) {
                        Point p = new Point(a, b);
                        return p.x() + p.y();
                    }
                    public static int many(int size) {
                        Point[] points = new Point[size];
                        for (int i = 0; i < size; i++) points[i] = new Point(i, i * 2);
                        return Helper.sum(points);
                    }
                }
                """);
        Path point = Files.writeString(dir.resolve("Point.java"), "record Point(int x, int y) {}");
        Path helper = Files.writeString(dir.resolve("Helper.java"), """
                class Helper {
                    static int sum(Point[] values) {
                        int total = 0;
                        for (Point value : values) total += value.x() + value.y();
                        return total;
                    }
                }
                """);
        var translation = RustKernelEmitter.translate(entry, true, List.of(helper, point));
        assertTrue(translation.rust().contains("struct RjcRecord0"));
        assertTrue(translation.rust().contains("RjcRecord0 { field0: arg0, field1: arg1 }"));
        assertTrue(translation.rust().contains("RjcRecord0 { field0: index, field1: index.wrapping_mul(2_i32) }"));
        assertTrue(translation.rust().contains("values: &[RjcRecord0]"));
        assertTrue(translation.rust().contains("value.field0.wrapping_add(value.field1)"));
        assertFalse(translation.rust().contains("from_raw_parts"));
        assertEquals(8, translation.bindings().get(1).elementBytes());
        assertTrue(NativeJarPackager.facade(translation, "Binding").contains("size <= 524288"));

        Files.writeString(entry, Files.readString(entry)
                .replace("for (int i = 0; i < size; i++) points[i] = new Point(i, i * 2);", ""));
        var nullSlots = assertThrows(IllegalArgumentException.class,
                () -> RustKernelEmitter.translate(entry, true, List.of(helper, point)));
        assertTrue(nullSlots.getMessage().contains("complete fill"));
    }

    @Test void rejectsRecordIdentityAndAuthoredRecordBehavior() throws Exception {
        Path entry = Files.writeString(dir.resolve("Batch.java"), """
                class Batch {
                    public static int pair(int a, int b) {
                        Point p = new Point(a, b);
                        return System.identityHashCode(p);
                    }
                }
                """);
        Path point = Files.writeString(dir.resolve("Point.java"), "record Point(int x, int y) {}");
        var identity = assertThrows(IllegalArgumentException.class,
                () -> RustKernelEmitter.translate(entry, true, List.of(point)));
        assertTrue(identity.getMessage().contains("static method in a selected native source"));

        Files.writeString(entry, Files.readString(entry).replace("System.identityHashCode(p)", "p.x()"));
        Files.writeString(point, "record Point(int x, int y) { public int x() {return x + 1;} }");
        var accessor = assertThrows(IllegalArgumentException.class,
                () -> RustKernelEmitter.translate(entry, true, List.of(point)));
        assertTrue(accessor.getMessage().contains("default members"));
        Files.writeString(point, "record Point(int x, int y) { Point { x++; } }");
        assertThrows(IllegalArgumentException.class, () -> RustKernelEmitter.translate(entry, true, List.of(point)));
    }

    @Test void executesTheOriginalJavaAllocationAfterANativeReservationFailure() throws Exception {
        Path entry = Files.writeString(dir.resolve("Batch.java"), """
                public class Batch {
                    public static int run(int size) {
                        int[] data = new int[size];
                        for (int i = 0; i < size; i++) data[i] = i * 2;
                        return Helper.sum(data);
                    }
                }
                """);
        Path helper = writeSumHelper();
        var translation = RustKernelEmitter.translate(entry, true, List.of(helper));
        Files.writeString(entry, NativeJarPackager.facade(translation, "Binding"));
        Path binding = Files.writeString(dir.resolve("Binding.java"), """
                final class Binding {
                    static final boolean AVAILABLE = true;
                    static long call_run(int size) { return %dL; }
                }
                """.formatted(NativeSignature.RETRY_ARRAY_ON_JVM));
        Path classes = Files.createDirectory(dir.resolve("classes"));
        assertEquals(0, ToolProvider.getSystemJavaCompiler().run(null, null, null, "-d", classes.toString(),
                entry.toString(), helper.toString(), binding.toString()));
        try (var loader = new URLClassLoader(new URL[] { classes.toUri().toURL() })) {
            assertEquals(137 * 136, loader.loadClass("Batch").getMethod("run", int.class).invoke(null, 137));
        }
    }

    private Path writeSumHelper() throws Exception {
        return Files.writeString(dir.resolve("Helper.java"), """
                class Helper {
                    static int sum(int[] values) {
                        int total = 0;
                        for (int value : values) total += value;
                        return total;
                    }
                }
                """);
    }

    @Test void followsAttributedOverloadsAcrossSourceFilesWithoutExportingHelpers() throws Exception {
        Path entry = Files.writeString(dir.resolve("Batch.java"), """
                public class Batch {
                    public static int run(int a, int b) { return Helper.run(Helper.run(a, b)); }
                }
                """);
        Path helper = Files.writeString(dir.resolve("Helper.java"), """
                class Helper {
                    public static int run(int a, int b) { return a + b; }
                    public static int run(int value) { return value / 2; }
                    static long jvmOnly() { return System.nanoTime(); }
                }
                """);
        var translation = RustKernelEmitter.translate(entry, true, List.of(helper));
        assertEquals(List.of("run"), translation.bindings().stream().map(RustKernelEmitter.Binding::name).toList());
        assertTrue(translation.rust().contains("__rjc_helper_1(__rjc_helper_0(arg0, arg1))"));
        assertEquals(1, translation.rust().split("#\\[no_mangle\\]", -1).length - 1);
        assertFalse(translation.rust().contains("__rjc_helper_2"));
    }

    @Test void rejectsObservableCrossClassInitializationAndCycles() throws Exception {
        Path entry = Files.writeString(dir.resolve("Batch.java"),
                "class Batch { public static int run(int a,int b) { return Helper.run(a,b); } }");
        Path helper = Files.writeString(dir.resolve("Helper.java"),
                "class Helper { static { System.nanoTime(); } static int run(int a,int b) { return a+b; } }");
        var init = assertThrows(IllegalArgumentException.class,
                () -> RustKernelEmitter.translate(entry, true, List.of(helper)));
        assertTrue(init.getMessage().contains("initializers"));

        Files.writeString(helper, "class Helper { static int run(int a,int b) { return Batch.run(a,b); } }");
        var cycle = assertThrows(IllegalArgumentException.class,
                () -> RustKernelEmitter.translate(entry, true, List.of(helper)));
        assertTrue(cycle.getMessage().contains("recursive native calls"));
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
