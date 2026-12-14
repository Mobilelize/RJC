package dev.rjc.compiler.nativebridge;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import dev.rjc.runtime.NativeTarget;
import dev.rjc.runtime.SharedArray;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Memory that Java and native code share. NativeExecutionTest compares the SharedBodies example
 * with a plain Java run on Java 8 to the JVM of this build.
 */
class SharedArrayTest {
    @TempDir Path directory;

    record Pair(int left, double right) {}

    private RustKernelEmitter.Translation translate(String body, String... records) throws Exception {
        Path source = Files.writeString(directory.resolve("Kernel.java"), "import dev.rjc.runtime.SharedArray;\n"
                + "public final class Kernel {\n" + body + "\n}\n");
        var helpers = new ArrayList<Path>();
        for (String record : records) {
            String name = record.substring("record ".length(), record.indexOf('('));
            helpers.add(Files.writeString(directory.resolve(name + ".java"), record));
        }
        return RustKernelEmitter.translate(source, true, helpers);
    }

    @Test
    void nativeCodeReadsAndWritesSharedRecordsInPlace() throws Exception {
        var translation = translate("""
                public static void step(SharedArray<Item> items, int by) {
                    for (int i = 0; i < items.length(); i++) {
                        Item item = items.get(i);
                        items.set(i, new Item(item.flag(), item.inner(), item.big() + by));
                    }
                }
                """, "record Item(boolean flag, Inner inner, long big) {}", "record Inner(byte small, short half) {}");
        String rust = translation.rust();
        assertTrue(rust.contains("fn rjc_step(arg0: &mut [RjcRecord1], arg1: i32)"), rust);
        // rustc confirms the offsets that the generated Java class uses.
        assertTrue(rust.contains("size_of::<RjcRecord1>() == 16 && core::mem::offset_of!(RjcRecord1, field0) == 0"
                + " && core::mem::offset_of!(RjcRecord1, field1) == 2 && core::mem::offset_of!(RjcRecord1, field2) == 8"), rust);
        String layout = translation.shared().getFirst().java();
        assertEquals("Item__RjcShared", translation.shared().getFirst().className());
        assertEquals(1, translation.shared().size());
        assertTrue(layout.contains("new Item(memory.get(at + 0) != 0, new Inner(memory.get(at + 2), memory.getShort(at + 4)), memory.getLong(at + 8))"), layout);
        assertTrue(layout.contains("memory.putShort(at + 4, value.inner().half());"), layout);
        assertTrue(NativeJarPackager.facade(translation, "Binding").contains("{ try { Binding.call_step(dev.rjc.runtime.SharedArray.lend(items,"
                + " Item.class, 16), items.length(), by); } finally { dev.rjc.runtime.SharedArray.returned(items); } }"),
                NativeJarPackager.facade(translation, "Binding"));
    }

    @Test
    void whatNativeCodeCannotDoWithASharedArrayFailsTheBuild() {
        String record = "record Item(int x) {}";
        var cases = Map.of(
                "public static int run(SharedArray<String> items) { return items.length(); }", "SharedArray of a primitive or of a record",
                "public static boolean run(SharedArray<Integer> items) { return items.get(0) == items.get(1); }", "native operators require primitive operands",
                "public static int run(SharedArray<Integer> items) { items.release(); return 0; }", "with get, length and the statement set",
                "public static int run(SharedArray<Item> items) { items.close(); return 0; }", "with get, length and the statement set",
                "public static int run(int n) { SharedArray<Item> items = SharedArray.of(Item.class, n); return items.length(); }", "native locals require",
                "public static SharedArray<Item> run(SharedArray<Item> items) { return items; }", "supported signature",
                "public static int run(SharedArray<Item> items) { items.set(0, null); return 0; }", "without boxing",
                "public static int run(SharedArray<Item> items) { SharedArray<Item> same = items; return same.length(); }", "native locals require");
        assertAll(cases.entrySet().stream().map(entry -> () -> {
            var failure = assertThrows(IllegalArgumentException.class, () -> translate(entry.getKey(), record), entry.getKey());
            assertTrue(failure.getMessage().contains(entry.getValue()), entry.getKey() + ": " + failure.getMessage());
        }));
    }

    @Test
    void withoutANativeLayoutTheElementsAreJavaObjects() throws Exception {
        try (var pairs = SharedArray.of(Pair.class, 2)) {
            assertEquals(new Pair(0, 0), pairs.get(1));
            pairs.set(1, new Pair(3, 4));
            assertEquals(new Pair(3, 4), pairs.get(1));
            assertThrows(ArrayIndexOutOfBoundsException.class, () -> pairs.get(2));
            assertThrows(NullPointerException.class, () -> pairs.set(0, null));
            var failure = assertThrows(IllegalStateException.class, () -> SharedArray.lend(pairs, Pair.class, 16));
            assertTrue(failure.getMessage().contains("native layout"), failure.getMessage());
            assertThrows(ClassCastException.class, () -> SharedArray.lend(pairs, String.class, 16));
        }
        assertThrows(IllegalArgumentException.class, () -> SharedArray.of(String.class, 1));
        assertThrows(NegativeArraySizeException.class, () -> SharedArray.of(Pair.class, -1));
    }

    @Test
    void numbersAreSharedWithoutARecord() throws Exception {
        String rust = translate("public static void add(SharedArray<Integer> items, int by) {"
                + " for (int i = 0; i < items.length(); i++) items.set(i, items.get(i) + by); }").rust();
        assertTrue(rust.contains("fn rjc_add(arg0: &mut [i32], arg1: i32)"), rust);
        try (var items = SharedArray.of(int.class, 2)) {
            items.set(1, 5);
            assertEquals(5, items.get(1) + items.get(0));
            assertThrows(NullPointerException.class, () -> items.set(0, null));
            assertThrows(ArrayIndexOutOfBoundsException.class, () -> items.set(2, 1));
            assertThrows(ClassCastException.class, () -> SharedArray.lend(items, Float.class, 4));
        }
    }

    @Test
    void oneThreadAtATimeHoldsAnArray() throws Exception {
        var items = SharedArray.of(long.class, 1);
        assertThrows(IllegalStateException.class, items::claim);
        assertEquals("WrongThreadException", inThread(() -> items.get(0)));
        assertEquals("WrongThreadException", inThread(items::release));
        assertEquals("WrongThreadException", inThread(items::close));
        items.set(0, 7L);
        items.release();
        assertThrows(RuntimeException.class, () -> items.get(0));
        assertThrows(RuntimeException.class, () -> SharedArray.lend(items, Long.class, 8));
        assertEquals("", inThread(() -> {
            items.claim();
            items.set(0, items.get(0) + 1);
            items.release();
        }));
        items.claim();
        assertEquals(8L, items.get(0));
        // Whoever closes a released array takes it first.
        items.release();
        assertEquals("", inThread(items::close));
        assertThrows(IllegalStateException.class, items::claim);
        items.close();
    }

    private static String inThread(Runnable action) throws InterruptedException {
        var failure = new String[] {""};
        var thread = new Thread(() -> {
            try {
                action.run();
            } catch (RuntimeException thrown) {
                failure[0] = thrown.getClass().getSimpleName();
            }
        });
        thread.start();
        thread.join();
        return failure[0];
    }

    @Test
    void memoryLivesAsLongAsItsUseAndNoLonger() throws Exception {
        assumeFalse(Boolean.getBoolean("rjc.skipNative"), "native execution skipped by -PrjcSkipNative=true");
        Path examples = Path.of(System.getProperty("rjc.projectRoot"), "examples", "native-jar", "demo", "nativejar");
        var host = NativeTarget.detect(System.getProperty("os.name"), System.getProperty("os.arch")).orElseThrow();
        Path jar = NativeJarPackager.build(examples.resolve("SharedBodies.java"), directory.resolve("shared"), System.getProperty("rjc.rustc", ""),
                List.of(host), "demo.nativejar.SharedBodiesApp", false, List.of(examples.resolve("Body.java"), examples.resolve("Position.java"),
                        examples.resolve("Mixed.java")), List.of(examples.resolve("SharedBodiesApp.java")), NativeJarPackager.BOTH, 8);
        for (String java : launchers()) {
            assertEquals("collected 600", run(java, jar, "collect"), java);
            assertEquals("java.lang.IllegalArgumentException: a shared array is passed twice to one native call\n0", run(java, jar, "twice"), java);
        }
    }

    /** The collector may take an object while its last method still runs; the Rust value must outlive the call. */
    @Test
    void aNativeObjectIsNotFreedDuringItsOwnCall() throws Exception {
        assumeFalse(Boolean.getBoolean("rjc.skipNative"), "native execution skipped by -PrjcSkipNative=true");
        Path held = Files.writeString(directory.resolve("Held.java"), """
                import dev.rjc.runtime.NativeObject;
                import dev.rjc.rust.alloc.vec.VecI64;
                public final class Held implements NativeObject {
                    private final VecI64 values;
                    public Held(int count) { this.values = new VecI64(); for (int i = 0; i < count; i++) values.push(7L); }
                    public long wrong(int rounds) {
                        long wrong = 0;
                        for (int r = 0; r < rounds; r++) for (int i = 0; i < values.len(); i++) if (values.asSlice().index(i) != 7L) wrong++;
                        return wrong;
                    }
                }
                """);
        Path app = Files.writeString(directory.resolve("HeldApp.java"), """
                public final class HeldApp {
                    static long once() { return new Held(20_000).wrong(100); }
                    public static void main(String[] args) {
                        Thread collector = new Thread(() -> {
                            while (true) {
                                System.gc();
                                try { Thread.sleep(1); } catch (InterruptedException stop) { return; }
                            }
                        });
                        collector.setDaemon(true);
                        collector.start();
                        long wrong = 0;
                        for (int i = 0; i < 400; i++) wrong += once();
                        System.out.println("wrong " + wrong);
                    }
                }
                """);
        var host = NativeTarget.detect(System.getProperty("os.name"), System.getProperty("os.arch")).orElseThrow();
        Path jar = NativeJarPackager.build(held, directory.resolve("held"), System.getProperty("rjc.rustc", ""), List.of(host), "HeldApp",
                false, List.of(), List.of(app), NativeJarPackager.BOTH, 8);
        for (String java : launchers()) assertEquals("wrong 0", run(java, jar), java);
    }

    /** This JVM, over the foreign-function API, and the oldest one the build has, over JNI. */
    private static List<String> launchers() {
        var launchers = new ArrayList<>(List.of(ProcessHandle.current().info().command().orElseThrow()));
        String java8 = System.getProperty("rjc.java8", "");
        launchers.add(java8.isEmpty() || java8.equals("skip") ? System.getProperty("rjc.java21", "") : java8);
        assertFalse(launchers.getLast().isEmpty(), "a launcher for the JNI boundary is required");
        return launchers;
    }

    private String run(String java, Path jar, String... arguments) throws Exception {
        var command = new ArrayList<>(List.of(java));
        if (java.equals(launchers().getFirst())) command.add("--enable-native-access=ALL-UNNAMED");
        command.addAll(List.of("-jar", jar.toString()));
        command.addAll(List.of(arguments));
        Path output = Files.createTempFile(directory, "run", ".txt");
        var process = new ProcessBuilder(command).redirectErrorStream(true).redirectOutput(output.toFile()).start();
        assertTrue(process.waitFor(180, TimeUnit.SECONDS), "timed out: " + command);
        String text = Files.readString(output, StandardCharsets.UTF_8).replace("\r\n", "\n").strip();
        assertEquals(0, process.exitValue(), text);
        return text;
    }
}
