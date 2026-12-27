package dev.rjc.compiler.nativebridge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import dev.rjc.compiler.nativebridge.CompiledEffects.Effect;
import dev.rjc.runtime.bridge.NativeTarget;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** Builds with rustc what {@code @Guarantee} accepts and what it must refuse. */
@org.junit.jupiter.api.parallel.Execution(org.junit.jupiter.api.parallel.ExecutionMode.CONCURRENT)
class GuaranteeTest {
    @TempDir Path directory;

    private static final ScopeConfig STANDARD = ScopeConfig.standard();
    private static final ScopeConfig DECLARED = ScopeConfig.parse("rjc.toml", "[execution]\ncritical_calls = \"declared\"\n");

    private static final String BODIES = """
            import static dev.rjc.runtime.Guarantee.Property.*;
            import dev.rjc.runtime.Guarantee;
            import dev.rjc.rust.alloc.vec.VecI32;
            public final class Kernel {
                %s
                public static long run(int x) { %s }
                private static long step(int x) { return grow(x) + 1; }
                private static long grow(int x) { VecI32 values = new VecI32(); values.push(x); return values.len(); }
                private static int divide(int x) { return 7 / x; }
                private static int loop(int x) { int sum = 0; for (int i = 0; i < x; i++) sum += i; return sum; }
            }
            """;

    private Path build(String annotation, String body, ScopeConfig scope) throws Exception {
        return build(BODIES.formatted(annotation, body), List.of(), scope);
    }

    private Path build(String text, List<Path> jvmSources, ScopeConfig scope) throws Exception {
        assumeFalse(Boolean.getBoolean("rjc.skipNative"), "native execution skipped by -PrjcSkipNative=true");
        var host = NativeTarget.detect(System.getProperty("os.name"), System.getProperty("os.arch")).orElseThrow();
        Path source = Files.writeString(directory.resolve("Kernel.java"), text);
        return NativeJarPackager.build(source, directory.resolve("packaged"), System.getProperty("rjc.rustc", ""), List.of(host),
                "", false, List.of(), jvmSources, NativeJarPackager.FFM, JniBoundary.RELEASE, scope);
    }

    private static String entry(Path jar, String name) throws Exception {
        try (var packaged = new java.util.jar.JarFile(jar.toFile())) {
            var entry = packaged.getEntry(name);
            return entry == null ? null : new String(packaged.getInputStream(entry).readAllBytes(), StandardCharsets.ISO_8859_1);
        }
    }

    @Test
    void namesTheJavaCallsThatLeadToAnAllocation() {
        var failure = assertThrows(UnsupportedJava.class, () -> build("@Guarantee(NO_ALLOCATION)", "return step(x);", STANDARD));
        String message = failure.getMessage();
        assertTrue(message.contains("Kernel.java:5: NO_ALLOCATION is violated for Kernel.run"), message);
        assertTrue(message.contains("Kernel.run\n    -> Kernel.step\n    -> Kernel.grow\n"), message);
        assertTrue(message.contains("__rust_"), message);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            NO_FREE             | violated   | return grow(x);
            NO_EXCEPTIONS       | violated   | return divide(x);
            NO_EXCEPTIONS       | violated   | return grow(x);
            NO_EXCEPTIONS       | violated   | if (x < 0) throw new IllegalStateException("x" + x); return x;
            NO_EXCEPTIONS       | violated   | return dev.rjc.rust.primitive.I32.strictAdd(x, 1);
            NO_UNBOUNDED_LOOPS  | not proven | int n = 0; for (int i = 0; i <= x; i++) n ^= i; return n;
            NO_UNBOUNDED_LOOPS  | not proven | int n = 0; for (int i = 0; i < x; i += 2) n ^= i; return n;
            NO_UNBOUNDED_LOOPS  | not proven | long n = x; while (n != 1) n = (n & 1) == 0 ? n >> 1 : n * 3 + 1; return n;
            NO_UNBOUNDED_LOOPS  | not proven | int n = 0; for (int i = 0; i < 3; i++) { int k = x; while (k != i) k = k * 5 + 1; n ^= k; } return n;
            NO_INDIRECT_CALLS   | violated   | var map = new dev.rjc.rust.std.collections.hash_map.HashMapI32<Long>(); map.insert(x, 1L); return map.len();
            NO_ALLOCATION       | not proven | try { return 7 / x; } catch (ArithmeticException e) { return 0; }
            NO_EXCEPTIONS       | violated   | try { return 7 / x; } catch (ArithmeticException e) { return 0; }
            NO_LOCKING          | not proven | var map = new dev.rjc.rust.std.collections.hash_map.HashMapI32<Long>(); map.insert(x, 1L); return map.len();
            NO_BLOCKING         | not proven | var map = new dev.rjc.rust.std.collections.hash_map.HashMapI32<Long>(); map.insert(x, 1L); return map.len();
            NO_IO               | not proven | var map = new dev.rjc.rust.std.collections.hash_map.HashMapI32<Long>(); map.insert(x, 1L); return map.len();
            NO_RECURSION        | violated   | VecI32 v = new VecI32(); v.resize(40, x); v.asMutSlice().sortUnstable(); return v.len();
            """)
    void refusesWhatTheCompiledCodeMayDo(String property, String status, String body) {
        var failure = assertThrows(UnsupportedJava.class, () -> build("@Guarantee(" + property + ")", body, STANDARD));
        assertTrue(failure.getMessage().contains(property + " is " + status + " for Kernel.run"), failure::getMessage);
    }

    /** Java code may do anything, so nothing is proven about a method that calls it. */
    @Test
    void refusesEveryPropertyOfAMethodThatCallsJava() {
        var failure = assertThrows(UnsupportedJava.class, () -> build(BODIES.formatted("@Guarantee({NO_ALLOCATION, NO_LOCKING, NO_IO, NO_EXCEPTIONS, NO_RECURSION})",
                "return out(x);").replace("private static int loop", "@dev.rjc.runtime.Jvm static int out(int x) { return x; } private static int loop"), List.of(), STANDARD));
        for (String property : List.of("NO_ALLOCATION", "NO_LOCKING", "NO_IO", "NO_EXCEPTIONS", "NO_RECURSION")) {
            assertTrue(java.util.regex.Pattern.compile(property + " is (not proven|violated) for Kernel.run").matcher(failure.getMessage()).find(), failure::getMessage);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "return loop(x);",
            "int n = x; for (int i = 10; i > 0; i--) n = n * 31 + i; return n;",
            "int n = 0; for (int i = 0; i < 100; i += 7) for (int k = 0; k < i; k++) n ^= k * x; return n;",
            "int n = 0; int k = x; while (k != 0) { k >>>= 1; n++; } return n;",
            "int n = 0; for (int i = 0; i < x; i++) { if (i == 77) break; n += i; } return n;"})
    void provesLoopsWhoseStepsAreKnownWhenTheyStart(String body) throws Exception {
        String report = entry(build("@Guarantee(NO_UNBOUNDED_LOOPS)", body, STANDARD), "META-INF/rjc/guarantees.json");
        assertTrue(report.contains("\"NO_UNBOUNDED_LOOPS\": {\"status\": \"PROVEN\", \"stage\": \"loops\"}"), report);
    }

    /** A property is about the normal path: the message of a throw is made on the way out, as that of a panic is. */
    @Test
    void theMessageOfAThrowIsNoAllocationOfTheNormalPath() throws Exception {
        String report = entry(build("@Guarantee(NO_ALLOCATION)", "if (x < 0) throw new IllegalStateException(\"x\" + x); return x;", STANDARD), "META-INF/rjc/guarantees.json");
        assertTrue(report.contains("\"NO_ALLOCATION\": {\"status\": \"PROVEN\""), report);
    }

    private static final String OPTIMIZED = "@Guarantee(value = NO_ALLOCATION, stage = Guarantee.Stage.OPTIMIZED)";

    /** A vector that never leaves the method and never grows: LLVM removes its allocation, which only the optimized stage sees. */
    @Test
    void anAllocationThatLlvmRemovesIsAbsentOnlyFromOptimizedCode() throws Exception {
        String body = "VecI32 v = VecI32.withCapacity(4); v.push(x); v.push(x); return v.len();";
        var failure = assertThrows(UnsupportedJava.class, () -> build("@Guarantee(NO_ALLOCATION)", body, STANDARD));
        assertTrue(failure.getMessage().contains("NO_ALLOCATION is violated for Kernel.run"), failure::getMessage);
        String report = entry(build(OPTIMIZED, body, STANDARD), "META-INF/rjc/guarantees.json");
        assertTrue(report.contains("\"NO_ALLOCATION\": {\"status\": \"PROVEN\", \"stage\": \"optimized\"}"), report);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            // Allocations that stay: their size is an argument.
            "VecI32 v = new VecI32(); v.resize(x, 1); return v.len();",
            "int[] a = new int[x & 7]; return a.length;",
            // A push onto an empty vector: the growth is a call LLVM keeps.
            "VecI32 v = new VecI32(); v.push(x); return v.len();"})
    void anAllocationThatStaysIsRefusedOnOptimizedCode(String body) {
        var failure = assertThrows(UnsupportedJava.class, () -> build(OPTIMIZED, body, STANDARD));
        assertTrue(failure.getMessage().contains("NO_ALLOCATION is violated for Kernel.run"), failure::getMessage);
    }

    /** A helper that allocates is named on the path, also in optimized code. */
    @Test
    void aHelperThatAllocatesIsNamedOnOptimizedCode() {
        var failure = assertThrows(UnsupportedJava.class, () -> build(OPTIMIZED, "return grow(x);", STANDARD));
        assertTrue(failure.getMessage().contains("NO_ALLOCATION is violated for Kernel.run\n  Kernel.run\n    -> Kernel.grow\n"),
                failure::getMessage);
    }

    /** An outer annotation on source code is not relaxed by an inner one on optimized code. */
    @Test
    void anInnerOptimizedStageDoesNotRelaxAnOuterSourceStage() {
        String body = "VecI32 v = VecI32.withCapacity(4); v.push(x); v.push(x); return v.len();";
        var failure = assertThrows(UnsupportedJava.class, () -> build(BODIES.formatted(OPTIMIZED, body)
                .replace("public final class Kernel {", "@Guarantee(NO_ALLOCATION)\npublic final class Kernel {"), List.of(), STANDARD));
        assertTrue(failure.getMessage().contains("NO_ALLOCATION is violated for Kernel.run"), failure::getMessage);
    }

    /** What the crossing does is listed apart from the properties, which it does not touch. */
    @Test
    void theBoundaryIsReportedApart() throws Exception {
        String report = entry(build("""
                package demo;
                import dev.rjc.runtime.Guarantee;
                import dev.rjc.rust.primitive.slice.SliceI32;
                public final class Kernel {
                    @Guarantee(value = Guarantee.Property.NO_ALLOCATION, stage = Guarantee.Stage.OPTIMIZED)
                    public static long sum(SliceI32 values) {
                        long n = 0;
                        for (int i = 0; i < values.len(); i++) n += values.index(i);
                        return n;
                    }
                }
                """, List.of(), STANDARD), "META-INF/rjc/guarantees.json");
        assertTrue(report.contains("\"NO_ALLOCATION\": {\"status\": \"PROVEN\", \"stage\": \"optimized\"}"), report);
        // A panic is caught at the crossing, and its payload freed there.
        assertTrue(report.contains("\"boundary\": {\"FREE\": [\"__rjc_guard\""), report);
    }

    /** A proven PURE method is listed in the JAR for ChunkResults, by class and JVM descriptor. */
    @Test
    void aProvenPureMethodIsListedForChunkResults() throws Exception {
        Path jar = build("""
                package demo;
                import dev.rjc.runtime.Guarantee;
                import dev.rjc.runtime.bridge.SharedView;
                public final class Kernel {
                    @Guarantee(profile = Guarantee.Profile.PURE)
                    public static long sum(SharedView<Long> rows, int from, int to) {
                        long sum = 0;
                        for (int row = from; row < to; row++) sum += rows.get(row);
                        return sum;
                    }
                    public static long other(int x) { return x; }
                }
                """, List.of(), STANDARD);
        assertEquals("sum(Ldev/rjc/runtime/bridge/SharedView;II)J\n", entry(jar, "META-INF/rjc/pure/demo.Kernel"));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            dev.rjc.rust.primitive.slice.SliceMutI32 values | return values.len();                                                      | PURE needs arguments that native code can only read
            int x                                           | var map = new dev.rjc.rust.std.collections.hash_map.HashMapI32<Long>(); map.insert(x, 1L); return map.len(); | NO_IO is not proven
            """)
    void refusesWhatIsNotPure(String parameters, String body, String expected) {
        var failure = assertThrows(UnsupportedJava.class, () -> build("""
                package demo;
                import dev.rjc.runtime.Guarantee;
                public final class Kernel {
                    @Guarantee(profile = Guarantee.Profile.PURE)
                    public static long run(%s) { %s }
                }
                """.formatted(parameters, body), List.of(), STANDARD));
        assertTrue(failure.getMessage().contains(expected), failure::getMessage);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            REALTIME | NO_ALLOCATION is violated         | return step(x);
            REALTIME | NO_UNBOUNDED_LOOPS is not proven  | int n = 0; for (int i = 0; i <= x; i++) n ^= i; return n;
            HOT_PATH | NO_ALLOCATION is violated         | return step(x);
            HOT_PATH | NO_RECURSION is violated          | VecI32 v = new VecI32(); v.resize(40, x); v.asMutSlice().sortUnstable(); return v.len();
            """)
    void aProfileRefusesWhatItsPropertiesRefuse(String profile, String expected, String body) {
        var failure = assertThrows(UnsupportedJava.class,
                () -> build("@Guarantee(profile = Guarantee.Profile." + profile + ")", body, STANDARD));
        assertTrue(failure.getMessage().contains(expected), failure::getMessage);
    }

    private static final String ALLOCATES = """
            public static long run(int x) {
                var values = new dev.rjc.rust.alloc.vec.VecI32();
                values.push(x);
                return values.len();
            }
            """;

    @Test
    void aRequirementOfTheClassAppliesToItsMethodsAndIsNotRelaxedByOne() {
        String allocation = "dev.rjc.runtime.Guarantee.Property.NO_ALLOCATION";
        for (String method : List.of("", "@dev.rjc.runtime.Guarantee(value = " + allocation + ", mode = dev.rjc.runtime.Guarantee.Mode.WARN)\n")) {
            var failure = assertThrows(UnsupportedJava.class, () -> build("@dev.rjc.runtime.Guarantee(" + allocation
                    + ")\npublic final class Kernel {\n" + method + ALLOCATES + "}\n", List.of(), STANDARD));
            assertTrue(failure.getMessage().contains("NO_ALLOCATION is violated for Kernel.run"), failure::getMessage);
        }
    }

    @Test
    void aRequirementOfThePackageAppliesToItsNativeCodeWithoutBeingListed() throws Exception {
        Files.writeString(directory.resolve("package-info.java"),
                "@dev.rjc.runtime.Guarantee(dev.rjc.runtime.Guarantee.Property.NO_ALLOCATION)\npackage demo;\n");
        var failure = assertThrows(UnsupportedJava.class,
                () -> build("package demo;\npublic final class Kernel {\n" + ALLOCATES + "}\n", List.of(), STANDARD));
        assertTrue(failure.getMessage().contains("NO_ALLOCATION is violated for Kernel.run"), failure::getMessage);
        // JVM code of the package allocates as it likes.
        Path app = Files.writeString(directory.resolve("App.java"), """
                package demo;
                public final class App { public static String run() { return "x" + Kernel.run(1); } }
                """);
        String report = entry(build("package demo;\npublic final class Kernel { public static int run(int x) { return x; } }\n",
                List.of(app), STANDARD), "META-INF/rjc/guarantees.json");
        assertTrue(report.contains("\"NO_ALLOCATION\": {\"status\": \"PROVEN\", \"stage\": \"source\"}"), report);
    }

    @Test
    void aStrictRequirementOfTheConfigurationIsNotRelaxedByTheMethod() {
        var failure = assertThrows(UnsupportedJava.class, () -> build(
                "@Guarantee(value = NO_ALLOCATION, mode = Guarantee.Mode.WARN)", "return grow(x);",
                ScopeConfig.parse("rjc.toml", "[guarantees]\nrequire = [\"NO_ALLOCATION\"]\n")));
        assertTrue(failure.getMessage().contains("NO_ALLOCATION is violated for Kernel.run"), failure::getMessage);
    }

    @Test
    void aWarningIsReportedAndDoesNotFail() throws Exception {
        String report = entry(build("@Guarantee(value = NO_ALLOCATION, mode = Guarantee.Mode.WARN)", "return grow(x);", STANDARD),
                "META-INF/rjc/guarantees.json");
        assertTrue(report.contains("\"NO_ALLOCATION\": {\"status\": \"VIOLATED\""), report);
    }

    @Test
    void aProvenShortMethodIsBoundAsACriticalCallAndNoOtherIs() throws Exception {
        Path jar = build("@Guarantee(profile = Guarantee.Profile.NATIVE_CRITICAL)", "return x * 3L;", STANDARD);
        assertTrue(entry(jar, "__RjcNative_Kernel.class").contains("bindCritical"));
        assertTrue(entry(jar, "META-INF/rjc/guarantees.json").contains("\"critical\": true"));
        Path plain = build("", "return x * 3L;", DECLARED);
        assertFalse(entry(plain, "__RjcNative_Kernel.class").contains("bindCritical"));
        assertNull(entry(plain, "META-INF/rjc/guarantees.json"));
    }

    @Test
    void aCriticalMethodMayLoopAFewTimesOnly() throws Exception {
        String critical = "@Guarantee(profile = Guarantee.Profile.NATIVE_CRITICAL)";
        Path jar = build(critical, "int n = x; for (int i = 0; i < 8; i++) n = n * 31 + i; return n;", STANDARD);
        assertTrue(entry(jar, "__RjcNative_Kernel.class").contains("bindCritical"));
        // Finite, but far too long to hold off the garbage collector.
        var failure = assertThrows(UnsupportedJava.class, () -> build(critical, "return loop(x);", STANDARD));
        assertTrue(failure.getMessage().matches("(?s).*it may run \\d{10,} instructions; the limit is 2000.*"), failure::getMessage);
        var nested = assertThrows(UnsupportedJava.class, () -> build(critical,
                "int n = x; for (int i = 0; i < 50; i++) for (int k = 0; k < 50; k++) n = n * 31 + (i ^ k); return n;", STANDARD));
        assertTrue(nested.getMessage().contains("the limit is 2000"), nested::getMessage);
    }

    @Test
    void aRefusedLoopIsNamedByTheMethodThatHasIt() {
        var failure = assertThrows(UnsupportedJava.class, () -> build("@Guarantee(NO_UNBOUNDED_LOOPS)",
                "return loop(x) + endless(x); }\n private static int endless(int x) { int n = 0; for (int i = 0; i <= x; i++) n ^= i; return n;",
                STANDARD));
        assertTrue(failure.getMessage().contains("Kernel.run\n    -> Kernel.endless\n    -> a loop whose number"), failure::getMessage);
    }

    @Test
    void anAbortAfterAPanicIsNotAnExceptionButThePanicIs() throws Exception {
        String critical = "@Guarantee(profile = Guarantee.Profile.NATIVE_CRITICAL)";
        // Too long for rustc to inline before LLVM, so the export guards the call.
        String body = "int n = x; " + "n = n * 31 + (n >>> 7) ^ (n << 3); ".repeat(40) + "return n;";
        assertTrue(entry(build(critical, body, STANDARD), "__RjcNative_Kernel.class").contains("bindCritical"));
        var failure = assertThrows(UnsupportedJava.class, () -> build(critical, body.replace("return n;", "return n / (n & 1);"), STANDARD));
        assertTrue(failure.getMessage().contains("NO_EXCEPTIONS is violated"), failure::getMessage);
    }

    @Test
    void aShortMethodIsACriticalCallWithoutAskingForIt() throws Exception {
        Path jar = build("""
                public final class Kernel {
                    public static long shortOne(int x) { return x * 3L; }
                    public static double floating(double x, float y) { return (x + 1.5) * y; }
                    public static int shortLoop(int x) { for (int i = 0; i < 4; i++) x = x * 31 + i; return x; }
                    public static int longLoop(int x) { for (int i = 0; i < 999; i++) x = x * 31 + i; return x; }
                    public static int argumentLoop(int x) { int n = 0; for (int i = 0; i < x; i++) n ^= i * n + x; return n; }
                    public static int endless(int x) { int n = 0; for (int i = 0; i <= x; i++) n ^= i; return n; }
                    public static int throwing(int x) { return 7 / x; }
                    public static long allocating(int x) {
                        var values = new dev.rjc.rust.alloc.vec.VecI32();
                        values.push(x);
                        return values.len();
                    }
                }
                """, List.of(), STANDARD);
        String report = entry(jar, "META-INF/rjc/guarantees.json");
        // x86-64 has a second library, for x86-64-v3.
        int libraries = dev.rjc.runtime.bridge.NativeTarget.detect(System.getProperty("os.name"), System.getProperty("os.arch")).orElseThrow().advancedResource() == null ? 1 : 2;
        for (String fast : List.of("shortOne", "floating", "shortLoop")) {
            assertEquals(libraries, count(report, "\"method\": \"Kernel." + fast + "\", \"library\": \"[^\"]*\", \"critical\": true"), report);
        }
        for (String reason : List.of("longLoop\\W.*the limit is 64", "argumentLoop\\W.*the limit is 64", "endless\\W.*NO_UNBOUNDED_LOOPS")) {
            assertEquals(libraries, count(report, "\"Kernel\\." + reason), report);
        }
        assertEquals(3 * libraries, count(report, "\"critical\": true"), report);
    }

    private static long count(String text, String line) {
        return text.lines().filter(java.util.regex.Pattern.compile(line).asPredicate()).count();
    }

    @Test
    void inferenceNeitherAppliesToJniNorRefusesABuild() throws Exception {
        assumeFalse(Boolean.getBoolean("rjc.skipNative"), "native execution skipped by -PrjcSkipNative=true");
        var host = NativeTarget.detect(System.getProperty("os.name"), System.getProperty("os.arch")).orElseThrow();
        Path source = Files.writeString(directory.resolve("Kernel.java"),
                "public final class Kernel { public static int run(int x) { return x * 3; } }\n");
        Path jar = NativeJarPackager.build(source, directory.resolve("jni"), System.getProperty("rjc.rustc", ""), List.of(host),
                "", false, List.of(), List.of(), NativeJarPackager.JNI, JniBoundary.RELEASE, STANDARD);
        assertNull(entry(jar, "META-INF/rjc/guarantees.json"));

        var method = new GuaranteeCheck.Method("Kernel.run", "Kernel.java:1", "rjc_run", "rjc_export", List.of(), null,
                GuaranteeCheck.Requirement.NONE);
        var check = new GuaranteeCheck(List.of(method), "rustc", true);
        assertTrue(check.needed());
        assertFalse(check.required());
        check.stopInferring();
        assertEquals(Set.of(), check.criticalExports());
    }

    @Test
    void aMethodIsCriticalOnlyIfEveryLibraryAllowsIt() throws Exception {
        String small = """
                ; rjc_kernel::rjc_run
                define i64 @run(i64 %a) {
                  ret i64 %a
                }

                ; rjc_kernel::rjc_export
                define i64 @rjc_export(i64 %a) {
                  %r = call i64 @run(i64 %a)
                  ret i64 %r
                }
                """;
        var method = new GuaranteeCheck.Method("Kernel.run", "Kernel.java:1", "rjc_run", "rjc_export", List.of(), null,
                GuaranteeCheck.Requirement.NONE);
        var check = new GuaranteeCheck(List.of(method), "rustc", true);
        check.examine("baseline", small, () -> { throw new AssertionError("there is no loop to count"); });
        assertEquals(Set.of("rjc_export"), check.criticalExports());
        check.examine("advanced", small.replaceFirst("  ret i64 %a", "  %x = load atomic i64, ptr %p acquire\n  ret i64 %a"),
                () -> { throw new AssertionError("there is no loop to count"); });
        assertEquals(Set.of(), check.criticalExports());
    }

    /** Two nested loops, and one that can be entered at two places, which LLVM does not count. */
    private static final String LOOPS = """
            ; k::nested
            define void @nested(i1 %c) {
            start:
              br label %outer

            outer:
              br label %inner

            inner:
              call void @leaf()
              br i1 %c, label %inner, label %next

            next:
              br i1 %c, label %outer, label %done

            done:
              ret void
            }

            ; k::leaf
            define void @leaf() {
              ret void
            }

            ; k::twice
            define void @twice(i1 %c) {
            start:
              br i1 %c, label %a, label %b

            a:
              br label %b

            b:
              br i1 %c, label %a, label %done

            done:
              ret void
            }
            """;

    private static String counts(String function, String... lines) {
        return "Printing analysis 'Scalar Evolution Analysis' for function '" + function + "':\n" + String.join("\n", lines) + "\n";
    }

    @Test
    void countsMultiplyThroughNestedLoopsAndCalls() {
        var module = CompiledEffects.read(LOOPS, counts("nested",
                "Loop %outer: constant max backedge-taken count is i32 3", "Loop %outer: symbolic max backedge-taken count is i32 3",
                "Loop %inner: constant max backedge-taken count is i8 -1", "Loop %inner: symbolic max backedge-taken count is (-1 + %n)"));
        var reach = module.reach("k::nested");
        assertFalse(reach.paths().containsKey(Effect.LOOP));
        // Four times the outer loop of two, 256 times each the inner one of two and its call of one, and two outside.
        assertEquals(2 + 4 * 2 + 4 * 256 * 3, reach.instructions());
    }

    @Test
    void aCountThatLlvmDoesNotGiveIsNotAssumed() {
        String outer = "Loop %outer: constant max backedge-taken count is i32 3\nLoop %outer: symbolic max backedge-taken count is i32 3";
        for (String inner : List.of("",
                "Loop %inner: Unpredictable constant max backedge-taken count. ",
                "Loop %inner: Predicated constant max backedge-taken count is i32 7\nLoop %inner: Predicated symbolic max backedge-taken count is i32 7",
                "Loop %inner: constant max backedge-taken count is i32 -1\nLoop %inner: Unpredictable symbolic max backedge-taken count. ")) {
            var reach = CompiledEffects.read(LOOPS, counts("nested", outer, inner)).reach("k::nested");
            assertTrue(reach.paths().containsKey(Effect.LOOP), inner);
            assertEquals(CompiledEffects.UNBOUNDED, reach.instructions());
        }
        var twoEntries = CompiledEffects.read(LOOPS, counts("twice",
                "Loop %b: constant max backedge-taken count is i32 3", "Loop %b: symbolic max backedge-taken count is i32 3"));
        assertTrue(twoEntries.reach("k::twice").paths().containsKey(Effect.LOOP));
    }

    @Test
    void refusesAGuaranteeThatNothingWouldCheck() {
        var jvm = assertThrows(UnsupportedJava.class, () -> build("@dev.rjc.runtime.Jvm @Guarantee(NO_ALLOCATION)", "return 1;", STANDARD));
        assertTrue(jvm.getMessage().contains("runs on the JVM"), jvm::getMessage);
        var empty = assertThrows(UnsupportedJava.class, () -> build("@Guarantee", "return 1;", STANDARD));
        assertTrue(empty.getMessage().contains("names no property"), empty::getMessage);
        var text = assertThrows(UnsupportedJava.class, () -> RustKernelEmitter.emit(Files.writeString(directory.resolve("Kernel.java"), """
                @dev.rjc.runtime.Guarantee(dev.rjc.runtime.Guarantee.Property.NO_ALLOCATION)
                public final class Kernel { public static int run(int x) { return x; } }
                """)));
        assertTrue(text.getMessage().contains("checked when a native JAR is packaged"), text::getMessage);
    }

    @Test
    void theReaderFailsClosed() {
        var module = CompiledEffects.read("""
                ; k::root
                ; Function Attrs: uwtable
                define internal i32 @root(i32 %a) unnamed_addr #0 {
                start:
                  %0 = call i32 %f(i32 %a)
                  call void asm sideeffect "cpuid", ""()
                  %1 = load atomic i32, ptr %p acquire, align 4
                  call void @outside(ptr @inside)
                  %2 = invoke i32 @inside(i32 1)
                          to label %bb1 unwind label %bb2

                bb1:
                  br label %bb1

                bb2:
                  call void @"quiet$name"()
                  ret i32 %0
                }

                ; k::inside
                define internal i32 @inside(i32 %a) {
                  %x = call i32 @root(i32 %a)
                  ret i32 %x
                }

                ; k::quiet
                ; Function Attrs: noreturn
                declare void @"quiet$name"() #1

                ; k::outside
                declare void @outside(ptr) #1
                """);
        var paths = module.reach("k::root").paths();
        assertEquals(Set.of(Effect.INDIRECT, Effect.UNKNOWN, Effect.ATOMIC, Effect.LOOP, Effect.RECURSION, Effect.EXCEPTION), paths.keySet());
        assertEquals(List.of("k::root", "k::inside", "k::root"), paths.get(Effect.RECURSION));
        assertEquals(CompiledEffects.UNBOUNDED, module.reach("k::root").instructions());
        assertNull(module.reach("k::absent"));
    }

    @Test
    void onlyBlocksThatABranchLeadsToAreCounted() {
        var module = CompiledEffects.read("""
                ; k::root
                define void @root(i8 %a) {
                start:
                  switch i8 %a, label %other [
                    i8 0, label %"bb 1"
                    i8 1, label %done
                  ]

                "bb 1":
                  %0 = call ptr @taken()
                  br label %done

                dead:                                             ; No predecessors!
                  call void %a()
                  br label %dead

                other:
                  unreachable

                done:
                  ret void
                }

                ; __rustc::__rust_alloc
                declare ptr @taken()
                """);
        var reach = module.reach("k::root");
        assertEquals(Set.of(Effect.ALLOCATE), reach.paths().keySet());
        assertEquals(8, reach.instructions());
    }
}
