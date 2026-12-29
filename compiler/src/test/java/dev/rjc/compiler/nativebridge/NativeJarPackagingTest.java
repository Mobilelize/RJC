package dev.rjc.compiler.nativebridge;

import dev.rjc.runtime.bridge.NativeTarget;
import dev.rjc.runtime.bridge.NativeSignature;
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

    /** What Java's arrays may not do in native code that receives them. */
    @Test void javaArraysAreLentToTheCallOnly() throws Exception {
        for (var test : java.util.Map.of(
                "public static int[] f(int[] v) { return v; }", "returns an array that it made, not one that it received",
                "public static int f(boolean[] v) { return v.length; }", "a native method takes primitives, arrays of numbers or char (such as int[])",
                "public static int f(int[][] v) { return v.length; }", "a native method takes primitives, arrays of numbers or char (such as int[])",
                "public static int f(int[] v) { v = new int[3]; return v.length; }", "assignment target").entrySet()) {
            Path source = Files.writeString(dir.resolve("Lends.java"), "public final class Lends { " + test.getKey() + " }");
            var refused = assertThrows(IllegalArgumentException.class, () -> RustKernelEmitter.translate(source, true, List.of()), test.getKey());
            assertTrue(refused.getMessage().contains(test.getValue()), refused::getMessage);
        }
        Path writes = Files.writeString(dir.resolve("Lends.java"), "public final class Lends { public static void f(int[] to, int[] from) { to[0] = from[0]; } }");
        var made = RustKernelEmitter.translate(writes, true, List.of());
        assertTrue(made.rust().contains("arg0: &mut [i32], arg1: &[i32]"), made::rust);
        // As a slice that may be written, which SliceRules lets overlap no other one of the call.
        assertTrue(NativeJarPackager.facade(made, "__RjcNative_Lends").contains("SliceMutI32.of(java.util.Objects.requireNonNull(to, \"to\"))"), () -> NativeJarPackager.facade(made, "__RjcNative_Lends"));
    }

    @Test void selectsAllSixTargetsAndRejectsUnknownArchitectures() {
        assertEquals(NativeTarget.WINDOWS_X64, NativeTarget.detect("Windows 11", "amd64").orElseThrow());
        assertEquals(NativeTarget.WINDOWS_ARM64, NativeTarget.detect("Windows 11", "aarch64").orElseThrow());
        assertEquals(NativeTarget.LINUX_X64, NativeTarget.detect("Linux", "x86_64").orElseThrow());
        assertEquals(NativeTarget.LINUX_ARM64, NativeTarget.detect("Linux", "arm64").orElseThrow());
        assertEquals(NativeTarget.MAC_X64, NativeTarget.detect("Mac OS X", "x86_64").orElseThrow());
        assertEquals(NativeTarget.MAC_ARM64, NativeTarget.detect("Darwin", "aarch64").orElseThrow());
        assertTrue(NativeTarget.detect("Linux", "riscv64").isEmpty());
    }

    @Test void packsEverySupportClassThatThePackedClassesUse() {
        for (boolean jni : new boolean[] {true, false}) {
            var packed = new java.util.HashSet<String>();
            for (var type : NativeJarPackager.supportClasses(jni)) packed.add(type.getName().replace('.', '/'));
            for (var type : NativeJarPackager.supportClasses(jni)) {
                for (String name : NativeJarPackager.references(type)) assertTrue(packed.contains(name), type.getName() + " uses " + name);
            }
            // The JVM body of Iterator.max orders by ItemOrder: a @Jvm method in a native JAR needs it.
            assertTrue(packed.contains("dev/rjc/runtime/support/ItemOrder"));
        }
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
                "a native method takes primitives, arrays of numbers or char (such as int[]) and slices of them");
        // The foreign-function API lends no boolean[].
        cases.put("public static int array(boolean[] values, int y) { return values.length + y; }",
                "a native method takes primitives, arrays of numbers or char (such as int[]) and slices of them");
        // An owned Rust value cannot cross the boundary.
        cases.put("public static long owned(dev.rjc.rust.alloc.vec.VecI32 values) { return values.len(); }",
                "a native method takes primitives, arrays of numbers or char (such as int[]) and slices of them");
        cases.put("private static long unused() { return System.nanoTime(); }", "is native by default");
        cases.put("public static int compute(int x) { return x; }", "overloaded kernel names");
        // A native method calls a @Jvm method that the generated binding can see, with primitives and Strings, and none when it is @NativeOnly.
        cases.put("@Jvm private static int managed(int x) { return x; } public static int viaJvm(int x) { return managed(x); }", "it must not be private");
        cases.put("@Jvm static int managed(int x) { return x; } private static int between(int x) { return managed(x); } "
                + "public static int viaTry(int x) { try { return between(x); } catch (RuntimeException e) { return 0; } }", "viaTry has a try, and its code reaches a @Jvm method");
        cases.put("@Jvm static Object made(int x) { return x; } public static int viaJvm(int x) { made(x); return x; }",
                "native code and the @Jvm method Mixed.made exchange primitives and Strings, not java.lang.Object");
        cases.put("@Jvm static int read(int[] x) { return x[0]; } public static int viaJvm(int x) { int[] own = new int[x]; return read(own); }",
                "native code and the @Jvm method Mixed.read exchange primitives and Strings, not int[]");
        cases.put("@Jvm static int many(int... x) { return x.length; } public static int viaJvm(int x) { return many(x, x); }", "without a variable number of arguments");
        cases.put("@Jvm static int managed(int x) { return x; } private static int between(int x) { return managed(x); } "
                + "@NativeOnly public static int only(int x) { return between(x); }", "@NativeOnly method only calls a @Jvm method, itself or through another method");
        cases.put("@Jvm @NativeOnly public static int both(int x) { return x; }", "@Jvm and @NativeOnly cannot both apply");
        // A Rust library function without a native form is an error in native code, never a JVM call.
        cases.put("public static int borrowed(String text) { return (int) text.chars().count(); }",
                "no streams in native code yet");
        // Rust library values stay inside one native function, and Java reference semantics are not given a value meaning.
        cases.put("public static boolean same(int x, int y) { return dev.rjc.rust.primitive.I32.checkedAdd(x, y).unwrap() == dev.rjc.rust.primitive.I32.checkedSub(x, y).unwrap(); }",
                "native operators require primitive operands");
        cases.put("public static int nulled(int x, int y) { return dev.rjc.rust.primitive.I32.checkedAdd(x, y) == null ? 0 : 1; }",
                "a value in native code is never null");
        // A box is its number in native code; == on two of them asks in Java whether they are one object.
        cases.put("public static int boxed(int x, int y) { Integer one = x; Integer two = y; if (one == two) { return 1; } return 0; }",
                "native operators require primitive operands");
        // Java could pass null; a null inside the method is taken (Nulls.unset in JavaCollectionsTest).
        cases.put("public static int unbox(Integer x, int y) { return x + y; }", "a native method takes primitives");
        cases.put("public static dev.rjc.rust.core.cmp.Ordering exported(int x, int y) { return dev.rjc.rust.primitive.I32.cmp(x, y); }",
                "only a private helper method returns another value");
        // A Java null is no Rust str.
        cases.put("public static String none(int x) { return null; }", "native expression requires a primitive type without boxing");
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

        // A helper gives a text on as a borrow (D-2026-12-17-02); only an entry makes a String for Java.
        Files.writeString(entry, template.formatted("private static String inner(String s) { return s; } "
                + "public static long outer(String s) { return dev.rjc.rust.primitive.Str.len(inner(s)); }"));
        var text = RustKernelEmitter.translate(entry, true, List.of(), List.of(managed));
        assertTrue(text.rust().contains("<'a>(arg0: &'a str) -> &'a str"), text::rust);
        assertEquals(List.of("outer", "compute"), text.bindings().stream().map(RustKernelEmitter.Binding::name).toList());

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
        assertEquals(List.of("twice"), RustKernelEmitter.translate(entry, true, List.of(jvmClass), List.of()).javaMethods().stream()
                .map(JavaMethodCalls.Called::method).toList());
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
            // Each library's notices, also those that the other has not.
            for (var notice : java.util.Map.of("RJC.txt", "RJC", "crates/one-1/LICENSE", "WINDOWS_X64", "crates/two-1/LICENSE", "LINUX_ARM64",
                    "crates/crates.txt", "LINUX_ARM64\nWINDOWS_X64\nboth\n").entrySet()) {
                assertEquals(notice.getValue(), new String(combined.getInputStream(combined.getJarEntry("META-INF/licenses/" + notice.getKey())).readAllBytes(), java.nio.charset.StandardCharsets.UTF_8));
            }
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
        assertEquals(List.of(NativeSignature.SCALAR),
                translation.bindings().stream().map(RustKernelEmitter.Binding::signature).toList());
        String rust = translation.rust();
        assertTrue(rust.contains("pub unsafe extern \"C\" fn __rjc_process_scalar(data0: *const i32, len0: i64) -> i64"));
        assertFalse(rust.contains("__rjc_sum_slice"));
        assertTrue(rust.contains("rjc_half(rjc_sum(arg0))"), rust);
        assertTrue(rust.contains("arg0.wrapping_div(2_i32)"));
        String facade = NativeJarPackager.facade(translation, "Binding");
        assertTrue(facade.contains("public static int process(int[] a) { return Binding.call_process(dev.rjc.rust.primitive.slice.SliceI32.of(java.util.Objects.requireNonNull(a, \"a\"))); }"), facade);
        assertFalse(facade.contains("AVAILABLE"));
        assertFalse(facade.contains("total += next"));
    }

    @Test void anArrayOfJavaIsReadAsOftenAsTheMethodLikes() throws Exception {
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
        String rust = RustKernelEmitter.translate(source, true).rust();
        assertTrue(rust.contains("rjc_sum(arg0).wrapping_add(rjc_sum(arg0))"), rust);
    }

    @Test void sliceFunctionsOfSharedArraysAreRustsAndKeepRustsRules() throws Exception {
        Path point = Files.writeString(dir.resolve("Point.java"), "public record Point(float x, long id) {}");
        Path source = Files.writeString(dir.resolve("Kernels.java"), "import dev.rjc.runtime.bridge.SharedArray; public final class Kernels { "
                + "public static void work(SharedArray<Float> values, SharedArray<Point> points, SharedArray<Point> more) { "
                + "values.sortUnstable(); values.swap(0, 1); points.copyFromSlice(more); points.fill(new Point(1, 2)); "
                + "points.sortByKey(Point::x); more.sortByKey(point -> point.id() % 3); "
                + "points.sortBy((a, b) -> Long.compare(b.id(), a.id())); } "
                + "public static int find(dev.rjc.runtime.bridge.SharedView<Float> values, dev.rjc.runtime.bridge.SharedView<Point> points) { "
                + "return values.binarySearch(2f) + points.partitionPoint(point -> point.x() < 1) + (values.isSorted() ? 1 : 0) "
                + "+ points.binarySearchByKey(2f, Point::x) + points.binarySearchByKey(3L, point -> point.id()); } }");
        var sorted = RustKernelEmitter.translate(source, true, List.of(point));
        assertTrue(sorted.rust().contains("a.sort_unstable_by(f32::total_cmp)"), sorted::rust);
        assertTrue(sorted.rust().contains("fn __rjc_shared_copy_from_slice<T: Copy>"), sorted::rust);
        assertFalse(sorted.rust().contains("fn __rjc_shared_reverse"), sorted::rust);
        assertTrue(sorted.rust().contains("|lambda") && sorted.rust().contains("-> f32 { lambda"), sorted::rust);
        assertTrue(sorted.rust().contains("a.sort_by_cached_key(|x| key(*x))"), sorted::rust);
        assertTrue(sorted.rust().contains("sorted.sort_by(|x, y| compare(*x, *y).cmp(&0)); a.copy_from_slice(&sorted);"), sorted::rust);
        assertTrue(sorted.rust().contains("a.binary_search_by(|x| x.total_cmp(&value))"), sorted::rust);
        assertTrue(sorted.rust().contains("a.is_sorted_by(|x, y| x.total_cmp(y).is_le())"), sorted::rust);
        assertTrue(sorted.rust().contains("a.partition_point(|x| before(*x))"), sorted::rust);
        assertFalse(sorted.rust().contains("fn __rjc_shared_binary_search<"), sorted::rust);
        assertTrue(sorted.rust().contains("a.binary_search_by(|x| by(*x).total_cmp(&key))"), sorted::rust);
        assertTrue(sorted.rust().contains("a.binary_search_by_key(&key, |x| by(*x))"), sorted::rust);
        var cases = new java.util.LinkedHashMap<String, String>();
        cases.put("public static void sort(SharedArray<Point> points) { points.sortUnstable(); }", "a record has no order");
        cases.put("public static void copy(SharedArray<Point> points) { points.copyFromSlice(points); }", "use copyWithin");
        cases.put("public static boolean has(dev.rjc.runtime.bridge.SharedView<Point> points) { return points.contains(new Point(1, 2)); }",
                "records are not compared in native code");
        cases.put("public static boolean head(SharedArray<Integer> values) { return values.startsWith(values); }",
                "an array always startsWith itself");
        cases.put("public static void built(SharedArray<Point> points) { points.sortBy(java.util.Comparator.comparingLong(Point::id)); }",
                "a lambda or a method reference written at the call");
        cases.put("public static void byPoint(SharedArray<Point> points) { points.sortByKey(point -> \"name\"); }",
                "whose key is a number, a char or a boolean");
        for (var test : cases.entrySet()) {
            Files.writeString(source, "import dev.rjc.runtime.bridge.SharedArray; public final class Kernels { " + test.getKey() + " }");
            var refused = assertThrows(IllegalArgumentException.class, () -> RustKernelEmitter.translate(source, true, List.of(point)));
            assertTrue(refused.getMessage().contains(test.getValue()), refused::getMessage);
        }
    }

    @Test void rustsConstNIsACompileTimeConstantOfTheCall() throws Exception {
        String head = "import dev.rjc.rust.alloc.vec.VecI32; import dev.rjc.rust.primitive.slice.SliceI32; public final class Kernels { ";
        Path source = Files.writeString(dir.resolve("Kernels.java"), head
                + "public static long work(int count) { final long PAIR = 2; VecI32 values = new VecI32(); values.push(count); "
                + "SliceI32 all = values.asSlice(); var first = all.firstChunk(PAIR); var last = all.splitLastChunk(3); "
                + "return (first.isSome() ? 1 : 0) + (last.isSome() ? 2 : 0) + (all.asArray(1L).isSome() ? 4 : 0); } }");
        var made = RustKernelEmitter.translate(source, true);
        assertTrue(made.rust().contains("__rjc_slicei32_first_chunk::<2>("), made::rust);
        assertTrue(made.rust().contains("__rjc_slicei32_split_last_chunk::<3>("), made::rust);
        assertTrue(made.rust().contains("__rjc_slicei32_as_array::<1>("), made::rust);
        assertTrue(made.rust().contains("fn __rjc_slicei32_first_chunk<const N: usize>(a0: &[i32])"), made::rust);
        assertTrue(made.rust().contains("<[i32]>::first_chunk::<N>(a0).map(|array| &array[..])"), made::rust);
        var cases = new java.util.LinkedHashMap<String, String>();
        cases.put("public static boolean some(long n) { VecI32 values = new VecI32(); return values.asSlice().firstChunk(n).isSome(); }",
                "needs a compile-time constant from 0 to 2147483647");
        cases.put("public static boolean below() { VecI32 values = new VecI32(); return values.asSlice().lastChunk(-1).isSome(); }",
                "needs a compile-time constant from 0 to 2147483647");
        cases.put("public static boolean mutable(long n) { VecI32 values = new VecI32(); return values.asMutSlice().firstChunkMut(n).isSome(); }",
                "needs a compile-time constant from 0 to 2147483647");
        for (var test : cases.entrySet()) {
            Files.writeString(source, head + test.getKey() + " }");
            var refused = assertThrows(IllegalArgumentException.class, () -> RustKernelEmitter.translate(source, true));
            assertTrue(refused.getMessage().contains(test.getValue()), refused::getMessage);
        }
    }

    @Test void onlyALargeSourceIsDividedIntoModulesAndKeepsEveryExport() {
        String small = "fn body() {\n}\n" + "#[no_mangle]\npub extern \"C\" fn e() {\n}\n".repeat(NativeJarPackager.MODULE_EXPORTS - 1);
        assertEquals(small, NativeJarPackager.inModules(small));
        var large = new StringBuilder("fn body() {\n}\n");
        for (int index = 0; index < NativeJarPackager.MODULE_EXPORTS; index++) {
            large.append("#[no_mangle]\npub extern \"C\" fn e").append(index).append("() {\n    body()\n}\n");
        }
        String divided = NativeJarPackager.inModules(large.toString());
        assertTrue(divided.startsWith("fn body() {\n}\n"), divided);
        assertEquals(16, divided.lines().filter(line -> line.startsWith("mod rjc_exports_")).count());
        for (int index = 0; index < NativeJarPackager.MODULE_EXPORTS; index++) {
            assertEquals(2, divided.split("fn e" + index + "\\(\\)", -1).length, "e" + index);
        }
    }

    @Test void smallArraysAreRustArraysAndTheirReferencesAreNotCopied() throws Exception {
        Path source = dir.resolve("Kernels.java");
        String head = "import dev.rjc.rust.primitive.U32; import dev.rjc.rust.primitive.slice.SliceU8; public final class Kernels { "
                + "private static int sum(byte[] bytes) { int total = 0; for (byte value : bytes) total = total * 3 + value; return total; } "
                + "public static int work(int x) { ";
        Files.writeString(source, head + "byte[] bytes = U32.toBeBytes(x); bytes[0] += 1; int[] zeros = new int[4]; int[] table = {1, x}; "
                + "return sum(bytes) + sum(U32.toLeBytes(x)) + zeros.length + table[1] + (int) SliceU8.of(bytes).len(); } }");
        String rust = RustKernelEmitter.translate(source, true).rust();
        assertTrue(rust.contains(": [i8; _]") && rust.contains("[0_i32; 4]") && rust.contains("__rjc_view::<i8, u8>(&local0)"), rust);
        assertFalse(rust.contains("Vec<i8>") || rust.contains("Vec<i32>"), "a small array is on the stack");
        var refused = new java.util.LinkedHashMap<String, String>();
        refused.put("int[] a = {1, 2}; int[] b = a; b[0] = x; return a[0];", "an array has one local");
        refused.put("int[] a = {1, 2}; int[] b = x > 0 ? a : new int[2]; return b[0];", "an array has one local");
        refused.put("int[] a = {1}; int s = 0; for (int v : a) { a = new int[] {2}; s += v; } return s;", "does not assign another array");
        refused.put("int[][] a = new int[2][2]; a[0] = a[1]; return a.length;", "is a new array, not another row");
        // A length known when the code runs, a negative one and one too long for the stack: a Vec with Java's checks (D-2026-12-21-19).
        for (String made : List.of("int[] a = new int[x + 1]; return a.length;", "int[] a = new int[-1]; return a.length;", "int[] a = new int[1025]; return a.length;")) {
            Files.writeString(source, head + made + " } }");
            assertTrue(RustKernelEmitter.translate(source, true).rust().contains("__rjc_new_array("), made);
        }
        for (var entry : refused.entrySet()) {
            Files.writeString(source, head + entry.getKey() + " } }");
            var failure = assertThrows(UnsupportedJava.class, () -> RustKernelEmitter.translate(source, true), entry.getKey());
            assertTrue(failure.getMessage().contains(entry.getValue()), failure::getMessage);
        }
    }

    @Test void aTupleOfMutableReferencesIsReadByComponent() throws Exception {
        String head = "import dev.rjc.rust.alloc.vec.VecU32; import dev.rjc.runtime.Place; public final class Kernels { ";
        Path source = Files.writeString(dir.resolve("Kernels.java"), head + "public static int work(int x) { VecU32 values = new VecU32(); values.push(x); "
                + "values.push(x); var halves = values.asMutSlice().splitAtMut(1); var left = halves._0(); var right = halves._1(); "
                + "left.set(0, x + 1); right.set(0, left.index(0)); bump(values.asMutSlice().firstMut().unwrap()); "
                + "values.asMutSlice().iterMut().enumerate().forEach(pair -> pair._1().set((int) (long) pair._0())); return values.asSlice().index(0); } "
                + "static void bump(Place<Integer> place) { place.set(place.get() + 1); } }");
        String rust = RustKernelEmitter.translate(source, true).rust();
        // Each half is borrowed alone, so both are usable at once.
        assertTrue(java.util.regex.Pattern.compile("&mut \\*local\\d+\\.0").matcher(rust).find(), rust);
        assertTrue(java.util.regex.Pattern.compile("&mut \\*local\\d+\\.1").matcher(rust).find(), rust);
        assertTrue(rust.contains("type Java = &'a mut i32"), "an unsigned element is a Place of its Java carrier");
        // A Place is a parameter of a helper method; Java callers cannot pass one to native code.
        Files.writeString(source, head + "public static void bump(Place<Integer> place) { place.set(place.get() + 1); } }");
        assertThrows(IllegalArgumentException.class, () -> RustKernelEmitter.translate(source, true));
    }

    @Test void recordResultsAreWrittenIntoSlotsAndRecordsOfArraysAreRefused() throws Exception {
        Path point = Files.writeString(dir.resolve("Point.java"), "public record Point(float x, long id, boolean flag) {}");
        Path held = Files.writeString(dir.resolve("Held.java"),
                "public record Held(dev.rjc.runtime.bridge.SharedArray<Integer> values, int count) {}");
        Path source = Files.writeString(dir.resolve("Kernels.java"), "public final class Kernels { "
                + "public static Point make(float x, long id) { return new Point(x * 2, id, x > 0); } }");
        var made = RustKernelEmitter.translate(source, true, List.of(point));
        assertTrue(made.rust().contains("if let [slot0, slot1, slot2, ..] = out {"), made::rust);
        var binding = made.bindings().getFirst();
        assertEquals(3, binding.slots());
        assertTrue(binding.record().startsWith("new Point(java.lang.Float.intBitsToFloat((int) __rjc_out.slot(0)), __rjc_out.slot(1), "),
                binding::record);
        // A record of at most 64 bits is the long that the export returns.
        Path small = Files.writeString(dir.resolve("Small.java"), "public record Small(short count, boolean seen, float x) {}");
        Files.writeString(source, "public final class Kernels { public static Small make(float x) { "
                + "return x > 0 ? new Small((short) -2, true, x) : new Small((short) 3, false, -x); } }");
        var packed = RustKernelEmitter.translate(source, true, List.of(small));
        assertTrue(packed.rust().contains("((value.field0 as u16 as u64) | ((value.field1 as u64) << 16) | ((value.field2.to_bits() as u64) << 17)) as i64"),
                packed::rust);
        assertTrue(packed.rust().contains("(if (arg0 > (0_i32 as f32)) { RjcRecord0 { field0: ((-2_i32) as i16), field1: true, field2: arg0 } } else { RjcRecord0 {"), packed::rust);
        var smallBinding = packed.bindings().getFirst();
        assertEquals(RustKernelEmitter.Binding.PACKED, smallBinding.slots());
        assertEquals("new Small((short) __rjc_bits, (((__rjc_bits >>> 16) & 1L) != 0L), java.lang.Float.intBitsToFloat((int) (__rjc_bits >>> 17)))",
                smallBinding.record());
        Files.writeString(source, "public final class Kernels { "
                + "public static Held keep(Held held) { return held; } }");
        var refused = assertThrows(IllegalArgumentException.class, () -> RustKernelEmitter.translate(source, true, List.of(held)));
        assertTrue(refused.getMessage().contains("returns no record that holds a shared array"), refused::getMessage);
    }

    @Test void nativeObjectRulesFailTheBuild() throws Exception {
        String head = "import dev.rjc.runtime.NativeObject; import dev.rjc.rust.alloc.vec.VecI32; "
                + "public final class Box implements NativeObject { ";
        var cases = new java.util.LinkedHashMap<String, String>();
        // State is changed through methods only.
        cases.put("public long total; public Box(int x) { total = x; } public long get() { return total; }",
                "a field of a native object is private");
        cases.put("private static long shared; public Box(int x) { } public long get() { return 1; }",
                "a field of a native object is private");
        cases.put("private long total = 4; public Box(int x) { } public long get() { return total; }",
                "a field of a native object is private");
        // A field holds data the object owns: not null, not a borrowed slice.
        cases.put("private final String name; public Box(int x) { name = null; } public long get() { return 1; }",
                "null has no form here in native code yet");
        cases.put("private final dev.rjc.rust.primitive.slice.SliceI32 view; public Box(int x) { view = null; } public long get() { return 1; }",
                "a field of a native object is private");
        cases.put("private long total; public long get() { return total; }", "a native object needs a constructor");
        cases.put("private long total; public Box(int x) { total = x; } public Box() { total = 0; } public long get() { return total; }",
                "a native object has one constructor");
        cases.put("private long total; public Box(int x) { total = x; } public void close() { total = 0; }",
                "close() of a native object is generated");
        cases.put("private long total; public Box(int x) { total = x; } public long get(VecI32 other) { return total; }",
                "a method of a native object takes primitives, native objects, shared arrays");
        cases.put("private long total; public Box(int x) { total = x; } public VecI32 get() { return new VecI32(); }",
                "a method of a native object takes primitives, native objects, shared arrays");
        // An array goes to Java, so native code has another way to it.
        cases.put("private long total; public Box(int x) { total = x; } public long[] all() { return new long[3]; } public long get() { return all().length; }",
                "a method of a native object that returns an array gives it to Java");
        cases.put("private long total; public Box(int x) { total = x; } public String[] all() { return new String[3]; }",
                "a method of a native object takes primitives, native objects, shared arrays");
        // Another object's fields are places behind the reference that holds it; a Vec in one is used through its methods.
        cases.put("private VecI32 values; public Box(int x) { values = new VecI32(); } public long peek(Box other) { return other.values.len(); }",
                "a field of another native object that holds a Rust value or an object is used through the methods");
        cases.put("private long total; public Box(int x) { total = x; } public long pick(Box other, boolean mine) { return (mine ? this : other).total; }",
                "a field of another native object is used through the local, parameter or field that holds the object");
        cases.put("private final dev.rjc.rust.alloc.vec.VecI32 held; public Box(int x) { held = new dev.rjc.rust.alloc.vec.VecI32(); } "
                + "private dev.rjc.rust.alloc.vec.VecI32 give() { return held; } public long get() { return give().len(); }", "that its object holds");
        cases.put("private final dev.rjc.rust.alloc.vec.VecI32 held; public Box(int x) { held = new dev.rjc.rust.alloc.vec.VecI32(); } "
                + "private dev.rjc.rust.alloc.vec.VecI32 give() { return this.held; } public long get() { return give().len(); }", "that its object holds");
        // The constructor takes primitives only; a static method has no object to call a method on.
        cases.put("private long total; public Box(dev.rjc.rust.primitive.slice.SliceI32 x) { total = x.len(); } public long get() { return total; }",
                "a method of a native object takes primitives, native objects, shared arrays");
        cases.put("private long total; public Box(int x) { total = x; } public long get() { return total; } "
                + "public static long apart(int x) { return get() + x; }", "");
        for (var test : cases.entrySet()) {
            Path source = Files.writeString(dir.resolve("Box.java"), head + test.getKey() + " }");
            var failure = assertThrows(IllegalArgumentException.class, () -> RustKernelEmitter.translate(source, true), test.getKey());
            assertTrue(failure.getMessage().contains(test.getValue()), failure::getMessage);
        }
        // A native object class in a helper source: its own struct, exports named after the class, and the same rules.
        Path main = Files.writeString(dir.resolve("Main.java"), "public final class Main { public static int run(int x) { return x; } }");
        Path helper = Files.writeString(dir.resolve("Box.java"), head
                + "private long total; public Box(int x) { total = x; } public long get() { return total; } }");
        var two = RustKernelEmitter.translate(main, true, List.of(helper));
        assertTrue(two.rust().contains("pub struct RjcObject1 {"), two::rust);
        assertEquals(List.of("run", "Box_new", "Box_get"), two.bindings().stream().map(RustKernelEmitter.Binding::name).toList());
        assertTrue(two.rust().contains(dev.rjc.runtime.bridge.NativeSignature.SCALAR.symbol("Box_close")), two::rust);
        Path bare = Files.writeString(dir.resolve("Box.java"), head + "private long total; public long get() { return total; } }");
        var failure = assertThrows(IllegalArgumentException.class, () -> RustKernelEmitter.translate(main, true, List.of(bare)));
        assertTrue(failure.getMessage().contains("a native object needs a constructor"), failure::getMessage);
        Path closing = Files.writeString(dir.resolve("Box.java"), head
                + "private long total; public Box(int x) { total = x; } public void close() { total = 0; } }");
        failure = assertThrows(IllegalArgumentException.class, () -> RustKernelEmitter.translate(main, true, List.of(closing)));
        assertTrue(failure.getMessage().contains("close() of a native object is generated"), failure::getMessage);
        // A native object held by another is a field of its struct; `new` in native code makes a value.
        Path inner = Files.writeString(dir.resolve("Box.java"), head
                + "private long total; public Box(int x) { total = 10 / x; } public long get() { return total; } "
                + "public long join(Box other) { total = total + other.get(); return total; } "
                + "public long fill(dev.rjc.runtime.bridge.SharedArray<Integer> into) { into.set(0, (int) total); return into.length(); } }");
        String outerHead = "import dev.rjc.runtime.NativeObject; public final class Outer implements NativeObject { ";
        Path outer = Files.writeString(dir.resolve("Outer.java"), outerHead + "private final Box box; private long seen; "
                + "public Outer(int x) { box = new Box(x); seen = 0; } "
                + "public long read(int x) { Box once = new Box(x); seen = seen + 1; return box.get() + once.get(); } }");
        var nested = RustKernelEmitter.translate(outer, true, List.of(inner));
        // A shared array that an object's method received goes on to the method of an object it holds.
        Path passing = Files.writeString(dir.resolve("Outer.java"), outerHead + "private final Box box; "
                + "public Outer(int x) { box = new Box(x); } "
                + "public long pass(dev.rjc.runtime.bridge.SharedArray<Integer> shared, int extra) { return box.fill(shared) + extra; } }");
        var passed = RustKernelEmitter.translate(passing, true, List.of(inner));
        String box = Files.readString(inner);
        Path moving = Files.writeString(dir.resolve("Box.java"), head + "private long total; private int moves; public Box(int x) { total = x; moves = 0; } "
                + "public long move(Box other, long amount) { other.total -= amount; other.moves++; total += amount; return other.total; } }");
        var moved = RustKernelEmitter.translate(moving, true);
        assertTrue(moved.rust().contains("arg0.f0 = arg0.f0.wrapping_sub(arg1);"), moved::rust);
        assertTrue(moved.rust().contains("arg0.f1 = arg0.f1.wrapping_add(1_i32);"), moved::rust);
        Files.writeString(inner, box);
        assertTrue(passed.rust().contains("arg0: &mut [i32], arg1: i32)"), passed::rust);
        assertTrue(passed.bindings().stream().anyMatch(binding -> binding.arguments()
                .contains("dev.rjc.runtime.bridge.SharedArray.lend(shared, java.lang.Integer.class, 4)")), passed.bindings()::toString);
        Files.writeString(dir.resolve("Outer.java"), "");
        assertTrue(nested.rust().contains("pub struct RjcObject {\n    f0: RjcObject1,\n    f1: i64,\n}"), nested::rust);
        // The constructor divides, so creating the object may fail and the caller passes the fault on.
        assertTrue(nested.rust().contains("_make(arg0)?"), nested::rust);
        assertFalse(NativeJarPackager.facade(nested, "__RjcNative_Outer").contains("Box box;"));
        // An object as a parameter: its address in Rust, its checked handle in the class the JVM sees.
        Path lending = Files.writeString(dir.resolve("Outer.java"), outerHead + "private final Box box; "
                + "public Outer(int x) { box = new Box(x); } public long take(Box other, int x) { return box.join(other) + x; } }");
        var lent = RustKernelEmitter.translate(lending, true, List.of(inner));
        assertTrue(lent.rust().contains("let object0 = unsafe { &mut *(bits0 as *mut RjcObject1) };"), lent::rust);
        assertTrue(lent.rust().contains("(&mut this.f0, &mut *arg0)"), lent::rust);
        assertTrue(NativeJarPackager.facade(lent, "__RjcNative_Outer").contains(
                "{ dev.rjc.runtime.bridge.NativeHandle.distinct(__rjc, other.__rjc); try { return __RjcNative_Outer.call_take(__rjc.use(), other.__rjc.use(), x); } "
                        + "finally { __rjc.done(); other.__rjc.done(); } }"),
                NativeJarPackager.facade(lent, "__RjcNative_Outer"));
        var holding = new java.util.LinkedHashMap<String, String>();
        holding.put("private final Box box; public Outer(int x) { box = new Box(x); } public long read() { Box other = box; return other.get(); }",
                "an owned Rust value");
        holding.put("private final Box box; public Outer(int x) { box = new Box(x); } public void end() { box.close(); }", "");
        holding.put("private final Outer self; public Outer(int x) { self = new Outer(x); } public long read() { return 1; }",
                "a native object cannot hold an object of its own class");
        holding.put("private final Box box; public Outer(int x) { box = new Box(x); } public static long apart(int x) { return new Box(x).get(); }",
                "a method of a native object is called on a local or a field");
        // One object is not lent twice in a call, nor to a method of the object that holds it.
        holding.put("private final Box box; public Outer(int x) { box = new Box(x); } public long twice() { return box.join(box); }",
                "one native object cannot be passed twice");
        holding.put("private final Box box; public Outer(int x) { box = new Box(x); } public long own() { return take(box); } "
                + "public long take(Box other) { return other.get(); }", "one native object cannot be passed twice");
        holding.put("private final Box box; public Outer(int x) { box = new Box(x); } "
                + "public long both(Box other, dev.rjc.rust.primitive.slice.SliceI32 values) { return other.get(); }",
                "a method of a native object that takes a String, an array or a slice (such as int[] or SliceI32) takes no native object");
        holding.put("private final Box box; public Outer(int x) { box = new Box(x); } "
                + "public long both(dev.rjc.runtime.bridge.SharedArray<Integer> shared, dev.rjc.rust.primitive.slice.SliceI32 values) { return 1; }",
                "use a SharedArray instead");
        holding.put("private final Box box; public Outer(int x) { box = new Box(x); } public long both(Box other, int[] values) { return other.get(); }",
                "a method of a native object that takes a String, an array or a slice (such as int[] or SliceI32) takes no native object");

        holding.put("private final Box box; public Outer(Box other) { box = new Box(1); } public long read() { return 1; }",
                "a method of a native object takes primitives, native objects, shared arrays");
        for (var test : holding.entrySet()) {
            Path source = Files.writeString(dir.resolve("Outer.java"), outerHead + test.getKey() + " }");
            var refused = assertThrows(IllegalArgumentException.class, () -> RustKernelEmitter.translate(source, true, List.of(inner)), test.getKey());
            assertTrue(refused.getMessage().contains(test.getValue()), refused::getMessage);
        }
        // The rules hold: fields become a Rust struct and the class the JVM sees holds a handle.
        Path valid = Files.writeString(dir.resolve("Box.java"), head
                + "private final VecI32 values; private long total; public Box(int x) { values = new VecI32(); total = x; } "
                + "public void add(int x) { values.push(x); total = total + x; } public long total() { return this.total; } "
                + "public long both(int x) { add(x); return total() + mine(); } private long mine() { return values.len(); } }");
        var translation = RustKernelEmitter.translate(valid, true);
        assertTrue(translation.rust().contains("pub struct RjcObject {\n    f0: Vec<i32>,\n    f1: i64,\n}"), translation::rust);
        assertTrue(translation.rust().contains("fn rjc_add(this: &mut RjcObject, arg0: i32)"));
        assertEquals(List.of("new", "add", "total", "both"), translation.bindings().stream().map(RustKernelEmitter.Binding::name).toList());
        // A method calls another method with the object passed on.
        assertTrue(translation.rust().contains("rjc_total(&mut *this)"), translation::rust);
        String facade = NativeJarPackager.facade(translation, "__RjcNative_Box");
        assertTrue(facade.contains(" final dev.rjc.runtime.bridge.NativeHandle __rjc;"));
        assertFalse(facade.contains("VecI32 values;"));
        assertTrue(facade.contains("{ try { __RjcNative_Box.call_add(__rjc.use(), x); } finally { __rjc.done(); } }"), facade);
    }

    @Test void rejectsUnsupportedExportsBeforeGeneratingBindings() throws Exception {
        Path source = Files.writeString(dir.resolve("Batch.java"),
                "class Batch { public static int process(boolean[] a) { return 0; } }");
        var failure = assertThrows(IllegalArgumentException.class, () -> RustKernelEmitter.translate(source, true));
        assertTrue(failure.getMessage().contains("a native method takes primitives, arrays of numbers or char (such as int[]) and slices of them"));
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
        // A second name takes the array from the first (D-2026-12-25-11). rustc refuses a later use of the first:
        // NativeExecutionTest#anArrayUsedAfterAnotherVariableTookItFailsTheBuild.
        Files.writeString(entry, source.formatted("int[] alias = data;", "alias"));
        String moved = RustKernelEmitter.translate(entry, true, List.of(helper)).rust();
        assertTrue(moved.contains("local0 = core::convert::identity(values);"), moved.substring(moved.indexOf("fn rjc_run")));
        // An array of a constant length is copied by Rust, which would hide a write through the other name.
        Files.writeString(entry, source.formatted("int[] four = new int[4]; int[] alias = four;", "alias"));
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
        assertTrue(nullSlots.getMessage().contains("starts with null elements"), nullSlots.getMessage());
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
        // One export for the entry, one for the ABI version, one for the processor level and one that tells other JARs where the entry is.
        assertTrue(translation.rust().contains("pub extern \"C\" fn rjc_cpu_level() -> i64"));
        assertEquals(4, translation.rust().split("#\\[no_mangle\\]", -1).length - 1);
        assertTrue(translation.rust().contains("pub extern \"C\" fn rjc_abi_version() -> i64"));
        assertFalse(translation.rust().contains("__rjc_helper_2"));
    }

    @Test void rejectsObservableCrossClassInitializationAndGuardsCycles() throws Exception {
        Path entry = Files.writeString(dir.resolve("Batch.java"),
                "class Batch { public static int run(int a,int b) { return Helper.run(a,b); } }");
        Path helper = Files.writeString(dir.resolve("Helper.java"),
                "class Helper { static { System.nanoTime(); } static int run(int a,int b) { return a+b; } }");
        var init = assertThrows(IllegalArgumentException.class,
                () -> RustKernelEmitter.translate(entry, true, List.of(helper)));
        assertTrue(init.getMessage().contains("initializers"));

        Files.writeString(helper, "class Helper { static int run(int a,int b) { return Batch.run(a,b); } }");
        String cycle = RustKernelEmitter.translate(entry, true, List.of(helper)).rust();
        assertTrue(cycle.contains("__rjc_deeper_or_unwind();"), "each round asks how much stack is left");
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
            for (var notice : java.util.Map.of("RJC.txt", "RJC", target.name().startsWith("W") ? "crates/one-1/LICENSE" : "crates/two-1/LICENSE", target.name(),
                    "crates/crates.txt", "both\n" + target.name() + "\n").entrySet()) {
                output.putNextEntry(new JarEntry("META-INF/licenses/" + notice.getKey()));
                output.write(notice.getValue().getBytes(StandardCharsets.UTF_8));
                output.closeEntry();
            }
            if (includeLibrary) {
                output.putNextEntry(new JarEntry(target.resource()));
                output.write(library);
            }
        }
        return file;
    }
}
