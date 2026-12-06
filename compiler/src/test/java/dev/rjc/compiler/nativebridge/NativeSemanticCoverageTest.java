package dev.rjc.compiler.nativebridge;

import com.sun.source.util.JavacTask;
import com.sun.source.util.Trees;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.element.ElementKind;
import javax.tools.ToolProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static dev.rjc.compiler.nativebridge.NativeIr.*;
import static org.junit.jupiter.api.Assertions.*;

class NativeSemanticCoverageTest {
    @TempDir Path directory;

    @Test void arrayLoopSyntaxConvergesOnOneCheckedReduction() throws Exception {
        String enhanced = compileLoop("for (int value : values) total += value;");
        String indexed = compileLoop("for (int i = 0; i < values.length; ++i) total += values[i];");
        String whileLoop = compileLoop("int i = 0; while (i < values.length) total += values[i++];");
        assertEquals(enhanced, indexed);
        assertEquals(enhanced, whileLoop);
        assertTrue(enhanced.contains("for &value in values"));
    }

    @Test void rejectsUnprovedBoundsAndExtraEffects() {
        for (String loop : List.of(
                "for (int i = 0; i <= values.length; i++) total += values[i];",
                "for (int i = 0; i < values.length; i++) total += values[i + 1];",
                "int i = 0; while (i < values.length) total += values[++i];",
                "for (int i = 0; i < values.length; i++) { values[i] = 0; total += values[i]; }",
                "int i = 0; while (i < values.length) total += values[i];",
                "for (int value : values) total += Math.abs(value);")) {
            assertThrows(IllegalArgumentException.class, () -> compileLoop(loop), loop);
        }
    }

    @Test void nestedRecordsRequireFreshNonNullConstructionAtEveryLevel() throws Exception {
        Path entry = Files.writeString(directory.resolve("Entry.java"), """
                class Entry {
                    public static int run(int x, int y) {
                        Outer item = new Outer(new Inner(x), y);
                        return item.inner().x() + item.y();
                    }
                }
                """);
        Path inner = Files.writeString(directory.resolve("Inner.java"), "record Inner(int x) {}");
        Path outer = Files.writeString(directory.resolve("Outer.java"), "record Outer(Inner inner, int y) {}");
        String rust = RustKernelEmitter.translate(entry, true, List.of(outer, inner)).rust();
        assertTrue(rust.contains("RjcRecord1 { field0: RjcRecord0 { field0: arg0 }, field1: arg1 }"));
        assertTrue(rust.contains("local0.field0.field0.wrapping_add(local0.field1)"));
        Files.writeString(entry, Files.readString(entry).replace("new Inner(x)", "null"));
        assertThrows(IllegalArgumentException.class, () -> RustKernelEmitter.translate(entry, true, List.of(outer, inner)));
        Files.writeString(inner, "record Inner(Outer outer, int x) {}");
        var recursive = assertThrows(IllegalArgumentException.class,
                () -> RustKernelEmitter.translate(entry, true, List.of(outer, inner)));
        assertTrue(recursive.getMessage().contains("recursive record layout"));
    }

    @Test void libraryBindingsRefuseEvenAnExactSourceImpostor() throws Exception {
        Path source = Files.writeString(directory.resolve("RjcIntVector.java"), """
                package dev.rjc.runtime;
                public class RjcIntVector {
                    public RjcIntVector() {}
                    public void push(int value) {}
                    public int get(int index) { return 99; }
                }
                """);
        var compiler = ToolProvider.getSystemJavaCompiler();
        try (var files = compiler.getStandardFileManager(null, null, null)) {
            var task = (JavacTask) compiler.getTask(null, files, null, List.of("-proc:none"), null,
                    files.getJavaFileObjects(source));
            task.analyze();
            var bindings = new NativeLibraryMappings(task.getElements(), Trees.instance(task));
            var type = task.getElements().getTypeElement("dev.rjc.runtime.RjcIntVector");
            var constructor = type.getEnclosedElements().stream().filter(e -> e.getKind() == ElementKind.CONSTRUCTOR)
                    .map(ExecutableElement.class::cast).findFirst().orElseThrow();
            assertFalse(bindings.matches(NativeLibraryMappings.VectorOperation.CREATE, constructor,
                    NativeLibraryMappings.Access.OWNED));
        }
    }

    @Test void irRejectsInvalidOperationsAndEveryExpressionHasASafetyEntry() throws Exception {
        var pair = new ValueRecord("Pair", List.of(Int.I32, Int.I32));
        assertThrows(IllegalArgumentException.class, () -> new Construct(pair, List.of(new Constant(1))));
        assertThrows(IllegalArgumentException.class, () -> new TakeField(new Constant(1), 0));
        assertThrows(IllegalArgumentException.class, () -> new Borrow(new Read(new Local("input", new Slice(Int.I32)))));
        assertThrows(IllegalArgumentException.class, () -> new IntBinary(Operator.DIVIDE, new Constant(1), new Constant(0)));
        assertThrows(IllegalArgumentException.class, () -> new StaticCall("helper", List.of(new Slice(Int.I32)), List.of(new Constant(1))));
        assertThrows(IllegalArgumentException.class, () -> new Reduction(
                new Local("input", new Slice(Int.I32)), new Local("item", pair), new Constant(0)));
        assertThrows(IllegalArgumentException.class, () -> new OwnedRegion(new Local("size", Int.I32),
                new Local("values", new OwnedArray(pair)), Zeroed.INTS, new Constant(0)));
        assertThrows(IllegalArgumentException.class, () -> new ValueRecord("TooWide",
                java.util.Collections.nCopies(1025, Int.I32)));

        var registry = Files.readAllLines(Path.of(System.getProperty("rjc.projectRoot"), "docs", "NATIVE-SAFETY.md"));
        checkRegistry(registry, "expression", Expr.class);
        checkRegistry(registry, "initialization", Initialization.class);
    }

    private static void checkRegistry(List<String> registry, String category, Class<?> sealed) {
        var expected = Arrays.stream(sealed.getPermittedSubclasses()).map(Class::getSimpleName).collect(Collectors.toSet());
        Set<String> registered = registry.stream().filter(line -> line.startsWith("| IR " + category + " | "))
                .map(line -> line.split("\\|")[2].strip()).collect(Collectors.toSet());
        assertEquals(expected, registered);
    }

    private String compileLoop(String loop) throws Exception {
        Path file = Files.writeString(directory.resolve("Loops.java"), """
                class Loops {
                    public static int sum(int[] values) {
                        int total = 0;
                        %s
                        return total;
                    }
                }
                """.formatted(loop));
        String rust = RustKernelEmitter.translate(file, true).rust();
        return rust.substring(rust.indexOf("fn rjc_sum"));
    }
}
