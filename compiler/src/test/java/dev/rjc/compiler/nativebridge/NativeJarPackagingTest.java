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
        assertTrue(facade.contains("public static int add(int x, int y) { return __RjcNative_Arithmetic.call_add(x, y); }"));
        // No authored native body survives as JVM code: the bound method dispatches and the private one cannot run.
        assertFalse(facade.contains("return helper(x,y)"));
        assertFalse(facade.contains("return x+y"));
        assertTrue(facade.contains("private static int helper(int x, int y) { throw new java.lang.IllegalStateException("));
        assertEquals(java.lines().count(), facade.lines().count());
        assertEquals(java, Files.readString(file));
    }

    @Test void methodsAreNativeUnlessMarkedJvm() throws Exception {
        String java = """
                package sample;
                import dev.rjc.runtime.Jvm;
                import java.util.Objects;
                class Mixed {
                    @Jvm public static int apply(State state, int delta) {
                        int next = compute(Objects.requireNonNull(state).value, delta);
                        state.value = next;
                        return next;
                    }
                    @Jvm public static int apply(State state) { return apply(state, 1); }
                    public static int compute(int left, int right) { return add(left, right); }
                    public static int add(int left, int right) { return left + right; }
                }
                """;
        Path entry = Files.writeString(dir.resolve("Mixed.java"), java);
        Path state = Files.writeString(dir.resolve("State.java"), "package sample; class State { int value; }");
        var translation = RustKernelEmitter.translate(entry, true, List.of(), List.of(state));
        assertEquals(List.of("compute", "add"), translation.bindings().stream().map(RustKernelEmitter.Binding::name).toList());
        assertTrue(translation.rust().contains("pub extern \"C\" fn rjc_compute"));
        assertTrue(translation.rust().contains("pub extern \"C\" fn rjc_add"));
        assertFalse(translation.rust().contains("rjc_apply"));
        String facade = NativeJarPackager.facade(translation, "Binding");
        assertTrue(facade.contains("state.value = next;"));
        assertTrue(facade.contains("{ return Binding.call_add(left, right); }"));
        assertTrue(facade.contains("{ return Binding.call_compute(left, right); }"));
        assertFalse(facade.contains("return left + right;"));
        assertEquals(java, Files.readString(entry));
    }

    @Test void nativeDesignatedCodeCompilesOrTheBuildFails() throws Exception {
        Path managed = Files.writeString(dir.resolve("Managed.java"),
                "package sample; class Managed { static int add(int a, int b) { return a + b; } }");
        Path entry = dir.resolve("Mixed.java");
        String template = """
                package sample;
                import dev.rjc.runtime.Jvm;
                import dev.rjc.runtime.NativeOnly;
                class Mixed {
                    %s
                    public static int compute(int x, int y) { return x + y; }
                }
                """;
        var cases = new java.util.LinkedHashMap<String, String>();
        // Unsupported code is never moved to the JVM on its own.
        cases.put("public static int external(int x, int y) { return Managed.add(x, y); }",
                "native call requires a static method in a selected native source");
        cases.put("public static int object(Object value, int y) { return value.hashCode() + y; }",
                "a native method takes primitives and slices of primitives");
        // A Java array is not a slice parameter: the caller wraps it, which states what native code may write.
        cases.put("public static int array(int[] values, int y) { return values.length + y; }",
                "a native method takes primitives and slices of primitives");
        // An owned Rust value cannot cross the boundary.
        cases.put("public static long owned(dev.rjc.rust.alloc.vec.VecI32 values) { return values.len(); }",
                "a native method takes primitives and slices of primitives");
        cases.put("private static long unused() { return System.nanoTime(); }", "is native by default");
        cases.put("public static int compute(int x) { return x; }", "overloaded kernel names");
        // A native method cannot call into the JVM until bridges exist, and never when it is @NativeOnly.
        cases.put("@Jvm static int managed(int x) { return Managed.add(x, 1); } public static int viaJvm(int x) { return managed(x); }",
                "native code calls @Jvm method managed");
        cases.put("@Jvm @NativeOnly public static int both(int x) { return x; }", "@Jvm and @NativeOnly cannot both apply");
        // A Rust library function without a native form is an error in native code, never a JVM call.
        cases.put("public static int mapped(int x, int y) { return dev.rjc.rust.primitive.I32.checkedAdd(x, y).map(v -> v + 1).unwrapOr(0); }",
                "Option.map has no native form yet");
        // Rust library values stay inside one native function, and Java reference semantics are not given a value meaning.
        cases.put("public static boolean same(int x, int y) { return dev.rjc.rust.primitive.I32.checkedAdd(x, y).unwrap() == dev.rjc.rust.primitive.I32.checkedSub(x, y).unwrap(); }",
                "native operators require primitive operands");
        cases.put("public static int nulled(int x, int y) { return dev.rjc.rust.primitive.I32.checkedAdd(x, y) == null ? 0 : 1; }",
                "native operators require primitive operands");
        cases.put("public static int boxed(int x, int y) { Integer sum = dev.rjc.rust.primitive.I32.checkedAdd(x, y).unwrap(); if (sum > 0) { return sum; } return 0; }",
                "locals require unannotated primitive or Rust library value types");
        cases.put("public static dev.rjc.rust.core.cmp.Ordering exported(int x, int y) { return dev.rjc.rust.primitive.I32.cmp(x, y); }",
                "expected a static primitive kernel");
        // JVM code may only enter native code through a binding.
        cases.put("private static int hidden(int x) { return x + 1; } @Jvm public static int leak(int x) { return hidden(x); }",
                "JVM code calls native method Mixed.hidden");
        for (var test : cases.entrySet()) {
            Files.writeString(entry, template.formatted(test.getKey()));
            var failure = assertThrows(IllegalArgumentException.class,
                    () -> RustKernelEmitter.translate(entry, true, List.of(), List.of(managed)));
            assertTrue(failure.getMessage().contains(test.getValue()), failure::getMessage);
        }
        Files.writeString(entry, template.formatted("public static int external(int x, int y) { return Managed.add(x, y); }"));
        var guidance = assertThrows(IllegalArgumentException.class,
                () -> RustKernelEmitter.translate(entry, true, List.of(), List.of(managed))).getMessage();
        assertTrue(guidance.contains("Mixed.java:5"), guidance);
        assertTrue(guidance.contains("Fix:") && guidance.contains("@dev.rjc.runtime.Jvm"), guidance);

        // The explicit boundary makes the same source valid, and @NativeOnly is accepted on native code.
        Files.writeString(entry, template.formatted(
                "@Jvm public static int external(int x, int y) { return Managed.add(compute(x, y), y); } "
                        + "@NativeOnly public static int twice(int x) { return compute(x, x); }"));
        assertEquals(List.of("twice", "compute"), RustKernelEmitter.translate(entry, true, List.of(), List.of(managed))
                .bindings().stream().map(RustKernelEmitter.Binding::name).toList());

        // A class-level @Jvm covers its methods, and a package-level one covers its classes.
        Path jvmClass = Files.writeString(dir.resolve("Helper.java"),
                "package sample; @dev.rjc.runtime.Jvm class Helper { static int twice(int x) { return x * 2; } }");
        Files.writeString(entry, "package sample; class Mixed { public static int compute(int x) { return Helper.twice(x); } }");
        var classLevel = assertThrows(IllegalArgumentException.class,
                () -> RustKernelEmitter.translate(entry, true, List.of(jvmClass), List.of()));
        assertTrue(classLevel.getMessage().contains("native code calls @Jvm method twice"), classLevel::getMessage);
        Files.writeString(jvmClass, "package sample; class Helper { static int twice(int x) { return x * 2; } }");
        Path packageInfo = Files.writeString(dir.resolve("package-info.java"), "@dev.rjc.runtime.Jvm package sample;");
        var packageLevel = assertThrows(IllegalArgumentException.class,
                () -> RustKernelEmitter.translate(entry, true, List.of(jvmClass), List.of(packageInfo)));
        assertTrue(packageLevel.getMessage().contains("has no native method: @Jvm applies to every method of Mixed"),
                packageLevel::getMessage);
        Files.delete(packageInfo);

        // JVM application code is checked too.
        Path helper = Files.writeString(dir.resolve("Helper.java"),
                "package sample; class Helper { static int twice(int x) { return x * 2; } }");
        Path application = Files.writeString(dir.resolve("Main.java"),
                "package sample; class Main { static int run() { return Helper.twice(4); } }");
        Files.writeString(entry, "package sample; class Mixed { public static int compute(int x) { return Helper.twice(x); } }");
        var direct = assertThrows(IllegalArgumentException.class,
                () -> RustKernelEmitter.translate(entry, true, List.of(helper), List.of(application)));
        assertTrue(direct.getMessage().contains("JVM code calls native method Helper.twice"), direct::getMessage);

        Files.writeString(entry, """
                package sample;
                import static sample.Managed.*;
                import dev.rjc.runtime.Jvm;
                class Mixed {
                    @Jvm static int jvm(int x) { return x; }
                    public static int compute(int x, int y) { return x + y; }
                }
                """);
        var shadowing = assertThrows(IllegalArgumentException.class, () ->
                RustKernelEmitter.translate(entry, true, List.of(), List.of(managed)));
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
        String facade = NativeJarPackager.facade(translation, "Binding");
        assertTrue(facade.contains("public static int process(int[] a) { return Binding.call_process(a); }"));
        assertFalse(facade.contains("AVAILABLE"));
        assertFalse(facade.contains("total += next"));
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
        assertTrue(failure.getMessage().contains("a native method takes primitives and slices of primitives"));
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
        assertTrue(rust.contains("fn __rjc_run_owned_array(size: i32) -> RjcResult"));
        assertTrue(rust.contains("try_reserve_exact(count)"));
        assertTrue(rust.contains("values.extend((0..size).map(|index| index.wrapping_mul(2_i32)))"));
        assertTrue(rust.contains("values.resize(count, 0_i32)"));
        assertTrue(rust.contains("__rjc_helper_0(&values)"));
        assertFalse(rust.contains("from_raw_parts"));
        String facade = NativeJarPackager.facade(translation, "Binding");
        assertTrue(facade.contains("{ return Binding.call_run(size); }"));
        assertFalse(facade.contains("int[] data = new int[size];"));
        assertTrue(rust.contains("return RjcResult::fault(JavaFault::NegativeArraySize(size));"));
        assertTrue(rust.contains("return RjcResult::fault(JavaFault::OutOfMemory("));
        assertFalse(rust.contains("RETRY"));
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
        assertTrue(checked.rust().contains(".get_mut(position as usize).ok_or(JavaFault::IndexOutOfBounds(position, length))?"));
        assertTrue(checked.rust().contains(".map_or_else(RjcResult::fault, |value| RjcResult::ok(i64::from(value)))"));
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
        assertTrue(NativeJarPackager.facade(translation, "Binding").contains("Binding.call_"));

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

    @Test void aRejectedNativeAllocationNeverRunsTheAuthoredJavaBody() throws Exception {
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
        var unit = translation.helpers().getFirst();
        Files.writeString(helper, NativeJarPackager.replaceBodies(unit.java(), List.of(), unit.nativeBodies(), ""));
        Path binding = Files.writeString(dir.resolve("Binding.java"), """
                final class Binding {
                    static int call_run(int size) { throw new OutOfMemoryError("native budget"); }
                }
                """);
        Path classes = Files.createDirectory(dir.resolve("classes"));
        assertEquals(0, ToolProvider.getSystemJavaCompiler().run(null, null, null, "-d", classes.toString(),
                entry.toString(), helper.toString(), binding.toString()));
        try (var loader = new URLClassLoader(new URL[] { classes.toUri().toURL() })) {
            var failure = assertThrows(java.lang.reflect.InvocationTargetException.class,
                    () -> loader.loadClass("Batch").getMethod("run", int.class).invoke(null, 137));
            assertInstanceOf(OutOfMemoryError.class, failure.getCause());
            var sum = loader.loadClass("Helper").getDeclaredMethod("sum", int[].class);
            sum.setAccessible(true);
            var internal = assertThrows(java.lang.reflect.InvocationTargetException.class, () -> sum.invoke(null, new int[] {1}));
            assertInstanceOf(IllegalStateException.class, internal.getCause());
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
                    @dev.rjc.runtime.Jvm static long jvmOnly() { return System.nanoTime(); }
                }
                """);
        var translation = RustKernelEmitter.translate(entry, true, List.of(helper));
        // A helper's native bodies are replaced; its @Jvm method keeps its authored body.
        var unit = translation.helpers().getFirst();
        String helperFacade = NativeJarPackager.replaceBodies(unit.java(), List.of(), unit.nativeBodies(), "");
        assertTrue(helperFacade.contains("return System.nanoTime();"));
        assertFalse(helperFacade.contains("return a + b;"));
        assertFalse(helperFacade.contains("return value / 2;"));
        assertEquals(List.of("run"), translation.bindings().stream().map(RustKernelEmitter.Binding::name).toList());
        assertTrue(translation.rust().contains("__rjc_helper_1(__rjc_helper_0(arg0, arg1))"));
        // One export for the entry, one for the ABI version and one for the processor level.
        assertTrue(translation.rust().contains("pub extern \"C\" fn rjc_cpu_level() -> i64"));
        assertEquals(3, translation.rust().split("#\\[no_mangle\\]", -1).length - 1);
        assertTrue(translation.rust().contains("pub extern \"C\" fn rjc_abi_version() -> i64"));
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
