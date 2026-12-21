package dev.rjc.compiler.nativebridge;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.rjc.runtime.Columnar;
import dev.rjc.runtime.bridge.SharedArray;
import dev.rjc.runtime.bridge.SharedColumns;
import dev.rjc.runtime.bridge.SharedStore;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Classes whose objects are elements. NativeExecutionTest compares the Motions example with a plain Java run. */
class ColumnarTest {
    private static final String IMPORTS = "import dev.rjc.runtime.*;\nimport dev.rjc.runtime.bridge.*;\n";
    private static final String PLACE = "public record Place(int x, int y) {}";
    private static final String FIELDS = "private int x; private Place at; public Dot(int x) { at = new Place(x, 1); this.x = x; }\n"
            + "public void go(int by) { x += by; } public int x() { return x; }\n";

    @TempDir Path directory;

    private RustKernelEmitter.Translation translate(String kernel, String dot, String... more) throws Exception {
        Path folder = Files.createTempDirectory(directory, "case");
        Path source = Files.writeString(folder.resolve("Kernel.java"), IMPORTS.replace("dev.rjc.runtime.*", "dev.rjc.runtime.NativeOnly")
                .replace("bridge.*;", "bridge.SharedColumns;\nimport dev.rjc.runtime.bridge.SharedArray;") + "public final class Kernel {\n" + kernel + "\n}\n");
        var helpers = new ArrayList<Path>();
        helpers.add(Files.writeString(folder.resolve("Dot.java"), dot));
        helpers.add(Files.writeString(folder.resolve("Place.java"), PLACE));
        for (String text : more) {
            String name = text.replaceAll("(?s).*(?:class|record) (\\w+).*", "$1");
            helpers.add(Files.writeString(folder.resolve(name + ".java"), text));
        }
        return RustKernelEmitter.translate(source, true, helpers);
    }

    private static String dot(String members) {
        return IMPORTS + "@Columnar public final class Dot {\n" + members + "\n}\n";
    }

    @Test
    void aMethodGetsTheFieldsOfOneElement() throws Exception {
        var translation = translate("public static void step(SharedColumns<Dot> all, int by) { all.each(d -> d.go(by)); }", dot(FIELDS));
        String rust = translation.rust();
        assertTrue(rust.contains("(this: &mut RjcRecord1, arg0: i32)"), rust);
        assertTrue(rust.contains("this.field0 = this.field0.wrapping_add(arg0)"), rust);
        assertTrue(rust.contains("fn rjc_step(arg0_0: &mut [i32], arg0_1_0: &mut [i32], arg0_1_1: &mut [i32], arg1: i32)"), rust);
        // Taken out field by field, or the loop has no vector instructions (D-2026-12-20-05).
        assertTrue(rust.contains("RjcRecord1 { field0: value.field0, field1: RjcRecord0 { field0: value.field1.field0, field1: value.field1.field1 } }"), rust);
        assertTrue(rust.contains("local0 = __rjc_copy_RjcRecord1!("), rust);
        // Put back field by field: a copy of the whole struct made such a loop 50 times slower (D-2026-12-20-04).
        assertTrue(rust.contains("RjcRecord1 { field0: local0.field0, field1: RjcRecord0 { field0: local0.field1.field0, field1: local0.field1.field1 } }"), rust);
        // The JVM reads and makes the objects through members that the build adds to the class.
        assertTrue(translation.shared().getFirst().java().contains("new Dot(this, memory.getInt(c0 + row * 4), new Place("), translation.shared().getFirst().java());
        assertTrue(translation.helpers().getFirst().edits().getFirst().text().contains("Dot(dev.rjc.runtime.bridge.SharedArray<?> __rjc, int x, Place at)"));
        // JVM code has Java objects with their methods, so these keep their bodies.
        assertTrue(translation.helpers().getFirst().nativeBodies().isEmpty());
        var only = translate("public static void step(SharedColumns<Dot> all) { all.each(d -> d.go(1)); }", dot(FIELDS.replace("public void go", "@NativeOnly public void go")));
        assertEquals(List.of("go"), only.helpers().getFirst().nativeBodies().stream().map(RustKernelEmitter.NativeBody::name).toList());
    }

    /** Each of these has a meaning in Java that a copied struct would not have. */
    @Test
    void whatWouldGiveAnObjectASecondNameFailsTheBuild() {
        var cases = Map.ofEntries(
                Map.entry("Dot a = all.get(0); Dot b = a; b.go(1); all.set(0, a);", "'a' would give a @Columnar object a second name"),
                Map.entry("Dot a = all.get(0); Dot b = all.get(1); b = a; b.go(1); all.set(0, a);", "'a' would give"),
                Map.entry("Dot a = all.get(0); Dot b = (a); b.go(1);", "would give a @Columnar object a second name"),
                Map.entry("Dot a = all.get(0); Dot b = by > 0 ? a : all.get(1); b.go(1);", "would give a @Columnar object a second name"),
                Map.entry("Dot a = all.get(0); other(a);", "'a' is not a use"),
                Map.entry("other(all.get(0));", "'all.get(0)' is not a use"),
                Map.entry("Dot a = all.get(0); Dot b = all.get(1); by = a == b ? 1 : 2;", "is not a use"),
                Map.entry("Dot a = null; all.set(0, a);", "'null' would give"),
                Map.entry("Dot[] a = {all.get(0)}; a[0].go(1);", "'a' cannot hold"),
                Map.entry("Object a = all.get(0);", "is not a use"),
                Map.entry("var a = dev.rjc.rust.core.option.Option.some(all.get(0));", "'a' cannot hold"),
                Map.entry("Dot a = all.get(0); java.util.function.IntUnaryOperator f = n -> { a.go(n); return a.x(); };", "is not a use"),
                Map.entry("Dot a = all.get(0); all.set(0, by > 0 ? a : all.get(1));", "is not a use"),
                Map.entry("all.each(d -> other(d));", "'d' is not a use"),
                Map.entry("all.each(d -> d = new Dot(1));", "'d' is a parameter, which keeps"),
                Map.entry("all.pair(0, 1, (a, b) -> { b = new Dot(1); });", "'b' is a parameter, which keeps"),
                Map.entry("all.pair(0, 1, (a, b) -> other(b));", "'b' is not a use"),
                Map.entry("Dot a = all.get(0); all.each(d -> { Runnable r = () -> d.go(a.x()); });", "is not a use"),
                Map.entry("all.each(d -> { Dot e = d; e.go(1); });", "'d' would give"),
                Map.entry("all.each(Dot::x);", "is not a use"));
        assertAll(cases.entrySet().stream().map(entry -> () -> {
            var failure = assertThrows(UnsupportedJava.class, () -> translate("public static void run(SharedColumns<Dot> all, int by) {\n"
                    + entry.getKey() + "\n}\nprivate static void other(Object o) {}", dot(FIELDS)), entry.getKey());
            assertTrue(failure.getMessage().contains(entry.getValue()) && failure.getMessage().contains("Kernel.java:6"), entry.getKey() + ": " + failure.getMessage());
        }));
    }

    /** The columns of a view are shared references, so rustc refuses a write as well as javac. */
    @Test
    void aViewOfColumnsIsReadOnly() throws Exception {
        String view = "dev.rjc.runtime.bridge.SharedColumnsView<Dot> before";
        String rust = translate("public static void run(" + view + ", SharedColumns<Dot> all) {\n"
                + "for (int i = 0; i < all.length(); i++) { Dot d = before.get(i); d.go(before.get(0).x()); all.set(i, d); }\n}", dot(FIELDS)).rust();
        assertTrue(rust.contains("arg0_0: &[i32]") && rust.contains("arg1_0: &mut [i32]"), rust);
        for (String body : List.of("before.set(0, before.get(0));", "before.each(d -> d.go(1));")) {
            assertThrows(Exception.class, () -> translate("public static void run(" + view + ") {\n" + body + "\n}", dot(FIELDS)), body);
        }
    }

    /** Shared ids are two read-only tables in Rust, reached through their parameter only. */
    @Test
    void nativeCodeFindsElementsByKeys() throws Exception {
        String ids = "dev.rjc.runtime.bridge.SharedIds<Dot> ids";
        String rust = translate("public static void run(SharedColumns<Dot> all, " + ids + ", long key) {\n"
                + "int at = ids.row(key); if (at >= 0) all.each(d -> d.go(all.get(at).x() + (int) ids.key(at)));\n}", dot(FIELDS)).rust();
        assertTrue(rust.contains("__rjc_ids_row(arg1_0, arg2)"), rust);
        assertTrue(rust.contains("__rjc_ids_key(arg1_1, "), rust);
        for (String body : List.of("var other = ids; other.row(1);", "java.util.function.LongUnaryOperator f = ids::row;", "Object o = ids;")) {
            assertThrows(UnsupportedJava.class, () -> translate("public static void run(SharedColumns<Dot> all, " + ids + ") {\n" + body + "\n}", dot(FIELDS)), body);
        }
    }

    @Test
    void aMethodCannotReachAnotherElement() {
        var cases = Map.ofEntries(
                Map.entry(FIELDS + "public void take(Dot other) { other = new Dot(1); }", "'other' is a parameter, which keeps"),
                Map.entry(FIELDS + "public void take(Dot other) { other.take(other); }", "'other' would be two objects of one call"),
                Map.entry(FIELDS + "public void take(Dot other) { other.take(this); }", "'this' is not a use"),
                Map.entry(FIELDS + "public void take(Dot other) { Dot same = other; same.go(1); }", "'other' would give"),
                Map.entry(FIELDS + "public void two(Dot a, Dot b) { if (x > 0) two(a, a); }", "'a' would be two objects of one call"),
                Map.entry(FIELDS + "public void many(Dot[] others) { x = others.length; }", "no other element"),
                Map.entry(FIELDS + "public void all(SharedColumns<Dot> all) { all.set(0, new Dot(1)); }", "no other element"),
                Map.entry(FIELDS + "public Dot self() { return this; }", "a native method returns no object"),
                Map.entry(FIELDS + "public void escape() { Dot me = this; me.go(1); }", "'this' would give"),
                Map.entry(FIELDS + "public void escape() { keep(this); } private static void keep(Object o) {}", "'this' is not a use"),
                Map.entry(FIELDS + "public void grow(SharedArray<Integer> n) { x = n.length(); }", "no other element"));
        assertAll(cases.entrySet().stream().map(entry -> () -> {
            var failure = assertThrows(UnsupportedJava.class,
                    () -> translate("public static void run(SharedColumns<Dot> all) { all.each(d -> d.go(1)); }", dot(entry.getKey())), entry.getKey());
            assertTrue(failure.getMessage().contains(entry.getValue()) && failure.getMessage().contains("Dot.java:"), entry.getKey() + ": " + failure.getMessage());
        }));
    }

    @Test
    void theClassHasAFormThatBothSidesUnderstand() {
        String constructor = "public Dot(int x) { this.x = x; }";
        var cases = Map.ofEntries(
                Map.entry(dot("private final int x; " + constructor), "neither static nor final"),
                Map.entry(dot("public int x; " + constructor), "is private"),
                Map.entry(dot("private volatile int x; " + constructor), "is private"),
                Map.entry(dot("private int x = 3; " + constructor), "no initializer"),
                Map.entry(dot("private static int n; private int x; " + constructor), "neither static nor final"),
                Map.entry(dot("private int x; private int[] more; " + constructor), "holds a primitive or a record"),
                Map.entry(dot("private int x; private Dot next; " + constructor), "holds a primitive or a record"),
                Map.entry(dot("private int x; private String name; " + constructor), "holds a primitive or a record"),
                Map.entry(dot("public Dot(int x) {}"), "has a field"),
                Map.entry(dot("private int x; public Dot() {} " + constructor), "one constructor"),
                Map.entry(dot("private int x; private Place at; " + constructor), "first assigns the fields that hold a record (at)"),
                Map.entry(dot("private int x; private Place at; public Dot(int x) { this.x = x; go(); at = new Place(1, 2); } void go() {}"), "first assigns"),
                Map.entry(dot("private int x; private Place at; public Dot(int x) { at = new Place(this.x, 2); }"), "first assigns"),
                Map.entry(dot("private int x; private Place at; public Dot(int x) { if (x > 0) at = new Place(1, 2); }"), "first assigns"),
                Map.entry(dot("private int x; " + constructor).replace("final class", "class"), "is a final class"),
                Map.entry(dot("private int x; " + constructor).replace("class Dot", "class Dot implements Runnable"), "is a final class"),
                Map.entry(dot("private int x; " + constructor + " public synchronized void go() { x++; }"), "a method of a native object"));
        assertAll(cases.entrySet().stream().map(entry -> () -> {
            var failure = assertThrows(IllegalArgumentException.class, () -> translate("public static int run(int n) { return n; }", entry.getKey()), entry.getKey());
            assertTrue(failure.getMessage().contains(entry.getValue()), entry.getKey() + ": " + failure.getMessage());
        }));
        // Nor does anything else of the native scope hold such an object.
        String fine = dot(FIELDS);
        assertAll(Stream.of("public record Pair(Dot one, int two) {}",
                "public final class Held implements dev.rjc.runtime.NativeObject { private Dot dot; public Held() {} }").map(holder -> () ->
                assertThrows(UnsupportedJava.class, () -> translate("public static int run(int n) { return n; }", fine, holder), holder)));
    }

    @Columnar
    static final class Plain {
        private int x;
        private Inner inner;

        Plain(int x) {
            if (x == 0) throw new IllegalArgumentException("the constructor must not run for a copy");
            this.x = x;
            inner = new Inner(x, x);
        }

        void go(int by) { x += by; }
    }

    record Inner(int a, double b) {}

    @Test
    void withoutANativeLayoutElementsAreCopiesToo() {
        try (var rows = SharedArray.of(Plain.class, 3); var columns = SharedColumns.of(Plain.class, 3); var store = SharedStore.rows(Plain.class, 2)) {
            assertEquals(0, rows.get(2).x);
            assertEquals(new Inner(0, 0), rows.get(2).inner);
            var mine = new Plain(4);
            rows.set(0, mine);
            mine.go(1);
            rows.get(0).go(1);
            assertEquals(4, rows.get(0).x);
            assertEquals(new Inner(4, 4), rows.get(0).inner);
            rows.each(element -> element.go(1));
            assertEquals(List.of(5, 1, 1), List.of(rows.get(0).x, rows.get(1).x, rows.get(2).x));
            columns.parallel(2, part -> part.each(element -> element.go(part.start() + 1)));
            assertEquals(List.of(1, 2, 2), List.of(columns.get(0).x, columns.get(1).x, columns.get(2).x));
            // The element that the failure met is as it was; those before it are changed.
            int[] seen = {0};
            assertThrows(IllegalStateException.class, () -> columns.each(element -> {
                element.go(10);
                if (element.x == 12 && element.inner.a() == 0 && ++seen[0] == 2) throw new IllegalStateException("stop");
            }));
            assertEquals(List.of(11, 12, 2), List.of(columns.get(0).x, columns.get(1).x, columns.get(2).x));
            var id = store.spawn(new Plain(1));
            store.get(id).go(5);
            store.update(id, element -> element.go(1));
            assertEquals(2, store.get(id).x);
            assertThrows(java.util.NoSuchElementException.class, () -> store.update(id, element -> store.destroy(id)));
            assertFalse(store.contains(id));
        }
    }
}
