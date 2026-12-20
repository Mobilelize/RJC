package dev.rjc.compiler.nativebridge;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import dev.rjc.runtime.bridge.NativeTarget;
import dev.rjc.runtime.bridge.SharedColumns;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Shared columns. NativeExecutionTest compares the ColumnBodies example with a plain Java run. */
class SharedColumnsTest {
    @TempDir Path directory;

    record Pair(int left, double right) {}

    private RustKernelEmitter.Translation translate(String body, String... records) throws Exception {
        Path source = Files.writeString(directory.resolve("Kernel.java"), "import dev.rjc.runtime.bridge.SharedColumns;\n"
                + "public final class Kernel {\n" + body + "\n}\n");
        var helpers = new ArrayList<Path>();
        for (String record : records) {
            String name = record.substring("record ".length(), record.indexOf('('));
            helpers.add(Files.writeString(directory.resolve(name + ".java"), record));
        }
        return RustKernelEmitter.translate(source, true, helpers);
    }

    @Test
    void everyFieldIsASliceOfItsOwn() throws Exception {
        var translation = translate("""
                public static long step(SharedColumns<Item> items) {
                    long sum = 0;
                    for (int i = 0; i < items.length(); i++) {
                        Item item = items.get(i);
                        sum += items.get(i).inner().half();
                        items.set(i, new Item(!item.flag(), item.inner(), sum));
                    }
                    return sum;
                }
                """, "record Item(boolean flag, Inner inner, long big) {}", "record Inner(byte small, short half) {}");
        String rust = translation.rust();
        assertTrue(rust.contains("fn rjc_step(arg0_0: &mut [bool], arg0_1_0: &mut [i8], arg0_1_1: &mut [i16], arg0_2: &mut [i64])"), rust);
        // One field is read from its column alone.
        assertTrue(rust.contains("arg0_1_1.get(position as usize)"), rust);
        assertEquals(List.of("Item__RjcColumns"), translation.shared().stream().map(RustKernelEmitter.SharedLayout::className).toList());
        String layout = translation.shared().getFirst().java();
        assertTrue(layout.contains("private final int c2 = column(2, 2);") && layout.contains("super(Item.class, length, 12, 4);"), layout);
        assertTrue(layout.contains("new Item(memory.get(c0 + row * 1) != 0, new Inner(memory.get(c1 + row * 1), memory.getShort(c2 + row * 2)), memory.getLong(c3 + row * 8))"), layout);
        String facade = NativeJarPackager.facade(translation, "Binding");
        assertTrue(facade.contains("SharedColumns.lend(items, Item.class, 12, 1), items.length(), dev.rjc.runtime.bridge.SharedColumns.column(items, 1, 1, 1)"), facade);
        assertTrue(facade.contains("finally { dev.rjc.runtime.bridge.SharedColumns.returned(items); }"), facade);
    }

    @Test
    void whatNativeCodeCannotDoWithColumnsFailsTheBuild() {
        String record = "record Item(int x) {}";
        String wide = "record Wide(" + IntStream.range(0, 33).mapToObj(index -> "int f" + index).collect(Collectors.joining(", ")) + ") {}";
        var cases = Map.of(
                "public static int run(SharedColumns<Integer> items) { return items.length(); }", "a native method takes primitives",
                "public static int run(SharedColumns<Wide> items) { return items.length(); }", "at most 32",
                "public static int run(SharedColumns<Item> items) { items.release(); return 0; }", "with get, length and the statement set",
                "public static int run(SharedColumns<Item> items) { items.set(0, null); return 0; }", "Kernel.java:3",
                "public static int run(int n) { SharedColumns<Item> items = SharedColumns.of(Item.class, n); return items.length(); }", "Kernel.java:3",
                "public static SharedColumns<Item> run(SharedColumns<Item> items) { return items; }", "holds a shared array",
                "public static boolean run(SharedColumns<Item> items) { return items.get(0) == items.get(1); }", "Kernel.java:3");
        assertAll(cases.entrySet().stream().map(entry -> () -> {
            var failure = assertThrows(IllegalArgumentException.class, () -> translate(entry.getKey(), record, wide), entry.getKey());
            assertTrue(failure.getMessage().contains(entry.getValue()), entry.getKey() + ": " + failure.getMessage());
        }));
    }

    @Test
    void withoutANativeLayoutTheElementsAreJavaObjects() {
        try (var pairs = SharedColumns.of(Pair.class, 5)) {
            assertEquals(new Pair(0, 0), pairs.get(4));
            pairs.parallel(2, part -> part.set(0, new Pair(part.start(), 1)));
            assertEquals(new Pair(2, 1), pairs.get(2));
            assertThrows(ArrayIndexOutOfBoundsException.class, () -> pairs.get(5));
            assertThrows(NullPointerException.class, () -> pairs.set(0, null));
            assertThrows(IllegalStateException.class, () -> SharedColumns.lend(pairs, Pair.class, 12, 4));
            pairs.release();
            assertThrows(RuntimeException.class, () -> pairs.get(0));
            pairs.claim();
        }
        assertThrows(IllegalArgumentException.class, () -> SharedColumns.of(int.class, 1));
        assertThrows(NegativeArraySizeException.class, () -> SharedColumns.of(Pair.class, -1));
        assertThrows(NullPointerException.class, () -> SharedColumns.lend(null, Pair.class, 12, 4));
    }

    @Test
    void aMethodOfANativeObjectTakesColumns() throws Exception {
        assumeFalse(Boolean.getBoolean("rjc.skipNative"), "native execution skipped by -PrjcSkipNative=true");
        Path mover = Files.writeString(directory.resolve("Mover.java"), """
                import dev.rjc.runtime.NativeObject;
                import dev.rjc.runtime.bridge.SharedColumns;
                public final class Mover implements NativeObject {
                    private double moved;
                    public Mover(double moved) { this.moved = moved; }
                    public double move(SharedColumns<Dot> dots, double by) {
                        for (int i = 0; i < dots.length(); i++) {
                            Dot dot = dots.get(i);
                            dots.set(i, new Dot(dot.id(), dot.at() + by));
                            moved += by;
                        }
                        return moved;
                    }
                }
                """);
        Path dot = Files.writeString(directory.resolve("Dot.java"), "public record Dot(int id, double at) {}");
        Path app = Files.writeString(directory.resolve("MoverApp.java"), """
                import dev.rjc.runtime.bridge.SharedColumns;
                public final class MoverApp {
                    public static void main(String[] args) {
                        try (var dots = SharedColumns.of(Dot.class, 200)) {
                            for (int i = 0; i < 200; i++) dots.set(i, new Dot(i, i));
                            var mover = new Mover(1);
                            mover.move(dots, 0.5);
                            System.out.println(mover.move(dots, 0.25) + " " + dots.get(199).id() + " " + dots.get(199).at());
                        }
                    }
                }
                """);
        var host = NativeTarget.detect(System.getProperty("os.name"), System.getProperty("os.arch")).orElseThrow();
        Path jar = NativeJarPackager.build(mover, directory.resolve("mover"), System.getProperty("rjc.rustc", ""), List.of(host), "MoverApp",
                false, List.of(dot), List.of(app), NativeJarPackager.BOTH, 8);
        for (String java : SharedArrayTest.launchers()) {
            var command = new ArrayList<>(List.of(java));
            if (java.equals(SharedArrayTest.launchers().getFirst())) command.add("--enable-native-access=ALL-UNNAMED");
            command.addAll(List.of("-jar", jar.toString()));
            Path output = Files.createTempFile(directory, "run", ".txt");
            var process = new ProcessBuilder(command).redirectErrorStream(true).redirectOutput(output.toFile()).start();
            assertTrue(process.waitFor(180, TimeUnit.SECONDS), "timed out: " + command);
            assertEquals("151.0 199 199.75", Files.readString(output, StandardCharsets.UTF_8).strip(), java);
        }
    }
}
