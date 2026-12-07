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

    @Test void promotesPrimitivesAndPropagatesArithmeticFailureThroughTypedCalls() throws Exception {
        Path entry = Files.writeString(directory.resolve("Scalars.java"), """
                class Scalars {
                    public static long run(long n, char c, boolean b) { return b ? div(n, c) : c; }
                    public static byte cast(double d) { return (byte) d; }
                    private static long div(long n, char c) { return n / c; }
                }
                """);
        var translation = RustKernelEmitter.translate(entry, true);
        assertEquals(List.of(dev.rjc.runtime.NativeSignature.CHECKED_SCALAR, dev.rjc.runtime.NativeSignature.SCALAR),
                translation.bindings().stream().map(RustKernelEmitter.Binding::signature).toList());
        String rust = translation.rust();
        assertTrue(rust.contains("fn rjc_div(arg0: i64, arg1: u16) -> Result<i64, ()>"));
        assertTrue(rust.contains("if rhs == 0 { return Err(()); }"));
        assertTrue(rust.contains("if arg2 { rjc_div(arg0, arg1)? }"));
        assertTrue(rust.contains("(arg0 as i32 as i8)"));
        assertFalse(rust.contains("unsafe"));
    }

    @Test void composesPrimitiveRecordLayoutWithArrayPlacement() throws Exception {
        Path entry = Files.writeString(directory.resolve("Placement.java"), """
                class Placement {
                    public static int run(int length) {
                        Bits[] items = new Bits[length];
                        for (int index = 0; index < length; index++) items[index] = new Bits((byte) index, index, true);
                        return sum(items);
                    }
                    private static int sum(Bits[] items) {
                        int sum = 0;
                        for (Bits item : items) sum += item.enabled() ? (int) (item.big() + item.small()) : 0;
                        return sum;
                    }
                }
                """);
        Path record = Files.writeString(directory.resolve("Bits.java"), "record Bits(byte small, long big, boolean enabled) {}");
        var translation = RustKernelEmitter.translate(entry, true, List.of(record));
        assertEquals(24, translation.bindings().getFirst().elementBytes());
        assertTrue(translation.rust().contains("field0: i8,\n    field1: i64,\n    field2: bool"));
        assertTrue(translation.rust().contains("core::mem::size_of::<RjcRecord0>() == 24"));
        assertTrue(translation.rust().contains("value.field2"));
    }

    @Test void lowersPrimitiveStatementsToCheckedBlocksAndRejectsUnverifiedEffects() throws Exception {
        Path entry = Files.writeString(directory.resolve("Flow.java"), """
                class Flow {
                    public static long run(int limit, long value) {
                        for (int index = 0; index < limit; index++) {
                            if (index == 0) continue;
                            value /= index - 1;
                        }
                        if (value > 0) return value;
                        else return -value;
                    }
                }
                """);
        var translation = RustKernelEmitter.translate(entry, true);
        assertEquals(dev.rjc.runtime.NativeSignature.CHECKED_SCALAR, translation.bindings().getFirst().signature());
        assertTrue(translation.rust().contains("enum Block"));
        assertTrue(translation.rust().contains("match pc"));
        assertTrue(translation.rust().contains("return Err(());"));
        assertTrue(translation.rust().contains("return Ok("));
        assertFalse(translation.rust().contains("unreachable!"));
        Files.writeString(entry, Files.readString(entry).replace("value /= index - 1;", "System.out.println(value);"));
        assertThrows(IllegalArgumentException.class, () -> RustKernelEmitter.translate(entry, true));
    }

    @Test void checksOwnedArrayReadsAndPreservesStoreEvaluationOrder() throws Exception {
        Path file = Files.writeString(directory.resolve("Arrays.java"), """
                class Arrays {
                    public static int run(int size) {
                        byte[] values = new byte[size];
                        values[0] = (byte) divide(size);
                        values[1] += divide(values[0]);
                        return values[(byte) 1] + values.length;
                    }
                    private static int divide(int divisor) { return 32 / divisor; }
                }
                """);
        var translated = RustKernelEmitter.translate(file, true);
        String source = translated.rust();
        assertTrue(source.contains("Vec::<i8>::new()"));
        assertTrue(source.contains("(*values.get("));
        assertTrue(source.contains("(values.len() as i32)"));
        assertTrue(source.contains("let value = (rjc_divide(size)? as i8);\n"
                + "                *values.get_mut(index).ok_or(())? = value;"));
        assertTrue(source.contains("let previous = *values.get(index).ok_or(())?;\n"
                + "                let value = ((previous as i32).wrapping_add(rjc_divide("));
        assertFalse(source.contains("unsafe"));
        assertEquals(1, translated.bindings().getFirst().elementBytes());

        Files.writeString(file, "class Arrays { public static int run(int[] values) { return values[0]; } }");
        var failure = assertThrows(IllegalArgumentException.class, () -> RustKernelEmitter.translate(file, true));
        assertTrue(failure.getMessage().contains("fresh owned storage or a verified stable borrow"));
    }

    @Test void forwardsStableBorrowsWithPrimitiveArgumentsButRejectsCopiedOrigins() throws Exception {
        Path file = Files.writeString(directory.resolve("Window.java"), """
                class Window {
                    public static int run(int size) {
                        int[] values = new int[size];
                        return relay(values);
                    }
                    private static int relay(int[] values) { return pick(1, values); }
                    private static int pick(int index, int[] values) { return values[index] + values.length; }
                }
                """);
        String java = Files.readString(file);
        var result = RustKernelEmitter.translate(file, true);
        assertTrue(result.rust().contains("fn rjc_pick(arg0: i32, arg1: &[i32]) -> Result<i32, ()>"));
        assertTrue(result.rust().contains("rjc_pick(1_i32, values)?"));
        assertTrue(result.rust().contains("rjc_relay(&values)?"));
        assertTrue(result.rust().contains("evaluate().map_or(RETRY_ON_JVM, i64::from)"));
        assertFalse(result.rust().contains("from_raw_parts"));
        assertEquals(List.of("run"), result.bindings().stream().map(RustKernelEmitter.Binding::name).toList());

        Files.writeString(file, java.replace("class Window {", """
                class Window {
                    public static int copied(int[] values) { return relay(values); }
                """));
        var failure = assertThrows(IllegalArgumentException.class, () -> RustKernelEmitter.translate(file, true));
        assertTrue(failure.getMessage().contains("copied JVM input can reach this helper"));
        assertEquals(List.of("run"), RustKernelEmitter.translate(file, true, List.of(), Set.of("run"), List.of())
                .bindings().stream().map(RustKernelEmitter.Binding::name).toList());

        Files.writeString(file, java.replace("return values[index] + values.length;", "values[index]++; return values[index];"));
        var write = assertThrows(IllegalArgumentException.class, () -> RustKernelEmitter.translate(file, true));
        assertTrue(write.getMessage().contains("array assignment requires fresh owned primitive storage"));
    }

    @Test void checksBorrowedRecordIndexBeforeProjectingNestedPrimitiveFields() throws Exception {
        Path entry = Files.writeString(directory.resolve("Window.java"), """
                class Window {
                    public static int run(int size) {
                        Item[] values = new Item[size];
                        for (int i = 0; i < size; i++) values[i] = new Item(new Count(i));
                        return last(values, size - 1);
                    }
                    private static int last(Item[] values, int index) { return values[index].count().value(); }
                }
                """);
        Path item = Files.writeString(directory.resolve("Item.java"), "record Item(Count count) {}");
        Path count = Files.writeString(directory.resolve("Count.java"), "record Count(int value) {}");
        var result = RustKernelEmitter.translate(entry, true, List.of(item, count));
        assertTrue(result.rust().contains("(*arg0.get((arg1) as usize).ok_or(())?).field0.field0"));
        assertTrue(result.rust().contains("values.push(RjcRecord1"));
        assertFalse(result.rust().contains("unsafe"));
        assertEquals(4, result.bindings().getFirst().elementBytes());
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
            assertFalse(bindings.matches(VectorOperation.CREATE, constructor,
                    NativeLibraryMappings.Access.OWNED));
        }
    }

    @Test void irRejectsInvalidOperationsAndEveryExpressionHasASafetyEntry() throws Exception {
        var pair = new ValueRecord("Pair", List.of(Primitive.I32, Primitive.I32));
        assertThrows(IllegalArgumentException.class, () -> new Construct(pair, List.of(new Constant(1))));
        assertThrows(IllegalArgumentException.class, () -> new Place(new Local("input", Primitive.I32)).project(new Field(0)));
        assertThrows(IllegalArgumentException.class, () -> new Read(new Place(new Local("input", new Slice(Primitive.I32)))
                .project(new Index(new Constant(0)))));
        assertThrows(IllegalArgumentException.class, () -> new Borrow(new Read(new Local("input", new Slice(Primitive.I32)))));
        assertTrue(new Binary(PrimitiveOperator.DIVIDE, new Constant(1), new Constant(0)).checksZero());
        assertThrows(IllegalArgumentException.class, () -> new StaticCall("helper",
                new Signature(Primitive.I64, List.of(new Slice(Primitive.I32))), List.of(new Constant(1))));
        assertThrows(IllegalArgumentException.class, () -> new Reduction(
                new Local("input", new Slice(Primitive.I32)), new Local("item", pair), new Constant(0)));
        assertThrows(IllegalArgumentException.class, () -> new OwnedRegion(new Local("size", Primitive.I32),
                new Local("values", new OwnedArray(pair)), Zeroed.PRIMITIVES, new Constant(0)));
        assertThrows(IllegalArgumentException.class, () -> new ValueRecord("TooWide",
                java.util.Collections.nCopies(1025, Primitive.I32)));

        var registry = Files.readAllLines(Path.of(System.getProperty("rjc.projectRoot"), "docs", "NATIVE-SAFETY.md"));
        checkRegistry(registry, "expression", Expr.class);
        checkRegistry(registry, "initialization", Initialization.class);
        checkRegistry(registry, "projection", Projection.class);
        checkRegistry(registry, "terminator", ScalarFlow.Terminator.class);
        checkRegistry(registry, "statement", ScalarFlow.Statement.class);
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
