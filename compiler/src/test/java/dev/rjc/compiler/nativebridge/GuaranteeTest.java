package dev.rjc.compiler.nativebridge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import dev.rjc.compiler.nativebridge.CompiledEffects.Effect;
import dev.rjc.runtime.NativeTarget;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Builds with rustc what {@code @Guarantee} accepts and what it must refuse. */
class GuaranteeTest {
    @TempDir Path directory;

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

    private Path build(String annotation, String body, Set<dev.rjc.runtime.Guarantee.Property> scope) throws Exception {
        assumeFalse(Boolean.getBoolean("rjc.skipNative"), "native execution skipped by -PrjcSkipNative=true");
        var host = NativeTarget.detect(System.getProperty("os.name"), System.getProperty("os.arch")).orElseThrow();
        Path source = Files.writeString(directory.resolve("Kernel.java"), BODIES.formatted(annotation, body));
        return NativeJarPackager.build(source, directory.resolve("packaged"), System.getProperty("rjc.rustc", ""), List.of(host),
                "", false, List.of(), List.of(), NativeJarPackager.FFM, JniBoundary.RELEASE, scope);
    }

    private static String entry(Path jar, String name) throws Exception {
        try (var packaged = new java.util.jar.JarFile(jar.toFile())) {
            var entry = packaged.getEntry(name);
            return entry == null ? null : new String(packaged.getInputStream(entry).readAllBytes(), StandardCharsets.ISO_8859_1);
        }
    }

    @Test
    void namesTheJavaCallsThatLeadToAnAllocation() {
        var failure = assertThrows(UnsupportedJava.class, () -> build("@Guarantee(NO_ALLOCATION)", "return step(x);", Set.of()));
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
            NO_EXCEPTIONS       | violated   | return dev.rjc.rust.primitive.I32.strictAdd(x, 1);
            NO_UNBOUNDED_LOOPS  | not proven | return loop(x);
            NO_IO               | not proven | var map = dev.rjc.rust.std.collections.HashMapI32.<Long>new_(); map.insert(x, 1L); return map.len();
            NO_RECURSION        | violated   | VecI32 v = new VecI32(); v.resize(40, x); v.asMutSlice().sortUnstable(); return v.len();
            """)
    void refusesWhatTheCompiledCodeMayDo(String property, String status, String body) {
        var failure = assertThrows(UnsupportedJava.class, () -> build("@Guarantee(" + property + ")", body, Set.of()));
        assertTrue(failure.getMessage().contains(property + " is " + status + " for Kernel.run"), failure::getMessage);
    }

    @Test
    void aStrictRequirementOfTheClassIsNotRelaxedByTheMethod() {
        var failure = assertThrows(UnsupportedJava.class, () -> build(
                "@Guarantee(value = NO_ALLOCATION, mode = Guarantee.Mode.WARN)", "return grow(x);",
                ScopeConfig.parse("rjc.toml", "[guarantees]\nrequire = [\"NO_ALLOCATION\"]\n").guarantees()));
        assertTrue(failure.getMessage().contains("NO_ALLOCATION is violated for Kernel.run"), failure::getMessage);
    }

    @Test
    void aWarningIsReportedAndDoesNotFail() throws Exception {
        String report = entry(build("@Guarantee(value = NO_ALLOCATION, mode = Guarantee.Mode.WARN)", "return grow(x);", Set.of()),
                "META-INF/rjc/guarantees.json");
        assertTrue(report.contains("\"NO_ALLOCATION\": {\"status\": \"VIOLATED\""), report);
    }

    @Test
    void aProvenShortMethodIsBoundAsACriticalCallAndNoOtherIs() throws Exception {
        Path jar = build("@Guarantee(profile = Guarantee.Profile.NATIVE_CRITICAL)", "return x * 3L;", Set.of());
        assertTrue(entry(jar, "__RjcNative_Kernel.class").contains("bindCritical"));
        assertTrue(entry(jar, "META-INF/rjc/guarantees.json").contains("\"critical\": true"));
        Path plain = build("", "return x * 3L;", Set.of());
        assertFalse(entry(plain, "__RjcNative_Kernel.class").contains("bindCritical"));
        assertNull(entry(plain, "META-INF/rjc/guarantees.json"));
    }

    @Test
    void aCriticalMethodMayNotLoop() {
        var failure = assertThrows(UnsupportedJava.class, () -> build("@Guarantee(profile = Guarantee.Profile.NATIVE_CRITICAL)",
                "return loop(x);", Set.of()));
        assertTrue(failure.getMessage().contains("Kernel.run\n    -> Kernel.loop\n    -> a loop"), failure::getMessage);
    }

    @Test
    void refusesAGuaranteeThatNothingWouldCheck() {
        var jvm = assertThrows(UnsupportedJava.class, () -> build("@dev.rjc.runtime.Jvm @Guarantee(NO_ALLOCATION)", "return 1;", Set.of()));
        assertTrue(jvm.getMessage().contains("runs on the JVM"), jvm::getMessage);
        var empty = assertThrows(UnsupportedJava.class, () -> build("@Guarantee", "return 1;", Set.of()));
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
