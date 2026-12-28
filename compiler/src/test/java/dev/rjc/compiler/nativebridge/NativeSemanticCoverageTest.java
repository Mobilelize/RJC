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

    @Test void unprovedBoundsAndExtraEffectsKeepTheirChecks() throws Exception {
        for (String loop : List.of(
                "for (int i = 0; i <= values.length; i++) total += values[i];",
                "for (int i = 0; i < values.length; i++) total += values[i + 1];",
                "int i = 0; while (i < values.length) total += values[++i];",
                "for (int i = 0; i < values.length; i++) { values[i] = 0; total += values[i]; }",
                "int i = 0; while (i < values.length) total += values[i];",
                "for (int value : values) total += Math.abs(value);")) {
            // Not the sum without checks: a loop whose reads are checked, or that calls and writes as Java does.
            String rust;
            try {
                rust = compileLoop(loop);
            } catch (UnsupportedJava refused) {
                continue;
            }
            assertFalse(rust.contains("for &value in values"), loop);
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
        assertEquals(List.of(dev.rjc.runtime.bridge.NativeSignature.CHECKED_SCALAR, dev.rjc.runtime.bridge.NativeSignature.SCALAR),
                translation.bindings().stream().map(RustKernelEmitter.Binding::signature).toList());
        String rust = translation.rust();
        assertTrue(rust.contains("fn rjc_div(arg0: i64, arg1: u16) -> Result<i64, JavaFault>"));
        assertTrue(rust.contains("if rhs == 0 { return Err(JavaFault::DivideByZero); }"));
        assertTrue(rust.contains("if arg2 { rjc_div(arg0, arg1)? }"));
        // Through int, as Java narrows (JLS 5.1.3), in the vector form of D-2026-12-22-17.
        assertTrue(rust.contains("(" + RustRegionSource.floatToInteger("arg0", Primitive.F64, Primitive.I32) + " as i8)"));
        // Its to_int_unchecked is the only unsafe operation here.
        assertEquals(rust.split("unsafe", -1).length - 1, rust.split("unsafe \\{ rjc_float", -1).length - 1);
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
        assertEquals(dev.rjc.runtime.bridge.NativeSignature.CHECKED_SCALAR, translation.bindings().getFirst().signature());
        assertTrue(translation.rust().contains("'l0: loop {"));
        assertTrue(translation.rust().contains("'l1: {"));
        assertTrue(translation.rust().contains("break 'l1;"));
        assertTrue(translation.rust().contains("break 'l0;"));
        assertFalse(translation.rust().contains("match pc"));
        assertTrue(translation.rust().contains("return Err(JavaFault::DivideByZero);"));
        assertTrue(translation.rust().contains("Err(fault) => RjcResult::fault(fault)"));
        assertTrue(translation.rust().contains("return Ok("));
        assertFalse(translation.rust().contains("unreachable!"));
        Files.writeString(entry, Files.readString(entry).replace("value /= index - 1;", "System.out.println(value);"));
        assertThrows(IllegalArgumentException.class, () -> RustKernelEmitter.translate(entry, true));
    }

    @Test void structuredFlowRejectsInvalidExitsAndMissingResults() {
        var value = new Local("value", Primitive.I32);
        var signature = new Signature(Primitive.I32, List.of(Primitive.I32));
        var result = new ScalarFlow.Return(new Read(value));
        var gate = new Binary(PrimitiveOperator.LESS, new Read(value), new Constant(1));
        java.util.function.Function<List<ScalarFlow.Statement>, ScalarFlow.Graph> graph =
                body -> new ScalarFlow.Graph(signature, List.of(value), List.of(), body);

        var valid = graph.apply(List.of(new ScalarFlow.Loop(0, List.of(
                new ScalarFlow.If(gate, List.of(new ScalarFlow.Break(0)), List.of()),
                new ScalarFlow.Scope(1, List.of(new ScalarFlow.Break(1))))), result));
        assertEquals(Set.of(0, 1), valid.breakTargets());
        assertFalse(valid.mayFail());
        assertEquals(Set.of(), valid.assigned());
        // A loop without an exit never completes, so no result is needed after it.
        graph.apply(List.of(new ScalarFlow.Loop(0, List.of(new ScalarFlow.If(gate, List.of(result), List.of())))));

        assertThrows(IllegalArgumentException.class, () -> graph.apply(List.of()));
        assertThrows(IllegalArgumentException.class, () -> graph.apply(List.of(new ScalarFlow.If(gate, List.of(result), List.of()))));
        assertThrows(IllegalArgumentException.class, () -> graph.apply(List.of(
                new ScalarFlow.Loop(0, List.of(new ScalarFlow.Break(0))))));
        assertThrows(IllegalArgumentException.class, () -> graph.apply(List.of(new ScalarFlow.Break(0), result)));
        assertThrows(IllegalArgumentException.class, () -> graph.apply(List.of(
                new ScalarFlow.Scope(0, List.of()), new ScalarFlow.Break(0), result)));
        assertThrows(IllegalArgumentException.class, () -> graph.apply(List.of(
                new ScalarFlow.Scope(0, List.of(new ScalarFlow.Scope(0, List.of()))), result)));
        assertThrows(IllegalArgumentException.class, () -> graph.apply(List.of(
                new ScalarFlow.Store(new Local("other", Primitive.I32), new Constant(1)), result)));
        assertThrows(IllegalArgumentException.class, () -> graph.apply(List.of(
                new ScalarFlow.Return(new Constant(Primitive.I64, 1L)))));
        assertThrows(IllegalArgumentException.class, () -> new ScalarFlow.If(new Constant(1), List.of(), List.of()));
    }

    @Test void lowersLabeledExitsAndKeepsThePostTestOnContinue() throws Exception {
        Path entry = Files.writeString(directory.resolve("Labels.java"), """
                class Labels {
                    public static int run(int rows, int columns) {
                        int total = 0;
                        outer:
                        for (int row = 0; row < rows; row++) {
                            int column = 0;
                            do {
                                column++;
                                if (column == row) continue;
                                if (column > 4) continue outer;
                                if (total > 100) break outer;
                                total += column;
                            } while (column < columns);
                        }
                        guard: {
                            if (total < 0) break guard;
                            total *= 2;
                        }
                        return total;
                    }
                }
                """);
        String rust = RustKernelEmitter.translate(entry, true).rust();
        // Outer for: loop l0 with continue scope l1. Inner do-while: loop l2 with continue scope l3. Labeled block: l4.
        int inner = rust.indexOf("'l2: loop {");
        int scope = rust.indexOf("'l3: {", inner);
        int test = rust.indexOf("if !((local2 < arg1))", scope);
        assertTrue(inner > 0 && scope > inner && test > scope);
        assertTrue(rust.indexOf("break 'l3;") > scope && rust.indexOf("break 'l3;") < test);
        assertTrue(rust.contains("break 'l1;") && rust.contains("break 'l0;") && rust.contains("break 'l2;"));
        assertTrue(rust.contains("'l4: {") && rust.contains("break 'l4;"));
        assertFalse(rust.contains("match pc"));

        Files.writeString(entry, "class Labels { public static int run(int n) { while (n > 0) { n--; } } }");
        assertThrows(IllegalArgumentException.class, () -> RustKernelEmitter.translate(entry, true));
    }

    @Test void declaresTheLocalsOfAJavaBlockInItsRustBlock() throws Exception {
        Path entry = Files.writeString(directory.resolve("Blocks.java"), """
                class Blocks {
                    public static int run(int count) {
                        int total = 0;
                        for (int index = 0; index < count; index++) {
                            int square = index * index;
                            total += square;
                        }
                        {
                            int doubled = total * 2;
                            total = doubled + 1;
                        }
                        return total;
                    }
                }
                """);
        String rust = RustKernelEmitter.translate(entry, true).rust();
        // The method's locals are the function's; a block's are declared inside the Rust block, after its brace.
        int function = rust.indexOf("let mut local0: i32");
        int loop = rust.indexOf("loop {");
        int square = rust.indexOf("local2: i32");
        int doubled = rust.indexOf("local3: i32");
        assertTrue(function > 0 && loop > function && square > loop, rust);
        assertTrue(doubled > square && rust.lastIndexOf("{\n", doubled) > square, rust);
        var flow = new ScalarFlow.Scope(-1, List.of(new Local("twice", Primitive.I32)), List.of());
        var duplicate = new Local("once", Primitive.I32);
        assertThrows(InvalidIr.class, () -> new ScalarFlow.Graph(new Signature(Primitive.I32, List.of()), List.of(),
                List.of(duplicate), List.of(new ScalarFlow.Scope(-1, List.of(duplicate), List.of()),
                        new ScalarFlow.Return(new Constant(0)))));
        assertTrue(flow.locals().size() == 1);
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
        assertTrue(source.contains("values.get(position as usize).ok_or(JavaFault::IndexOutOfBounds(position, values.len() as i32))?"));
        assertTrue(source.contains("(values.len() as i32)"));
        String fault = ".ok_or(JavaFault::IndexOutOfBounds(position, length))?";
        assertTrue(source.contains("let value = (rjc_divide(size)? as i8);\n"
                + "        *values.get_mut(position as usize)" + fault + " = value;"));
        assertTrue(source.contains("let previous = *values.get(position as usize)" + fault + ";\n"
                + "        let value = ((previous as i32).wrapping_add(rjc_divide("));
        assertFalse(source.contains("unsafe"));
        assertEquals(1, translated.bindings().getFirst().elementBytes());

        Files.writeString(file, "class Arrays { public static int run(int[] values) { return values[0]; } }");
        assertTrue(RustKernelEmitter.translate(file, true).rust().contains("fn rjc_run(arg0: &[i32]) -> Result<i32, JavaFault>"));
    }

    @Test void forwardsStableBorrowsWithPrimitiveArguments() throws Exception {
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
        assertTrue(result.rust().contains("fn rjc_pick(arg0: i32, arg1: &[i32]) -> Result<i32, JavaFault>"));
        assertTrue(result.rust().contains("rjc_pick(1_i32, values)?"));
        assertTrue(result.rust().contains("rjc_relay(&values)?"));
        // A panic of a library function is caught once, at the exported function.
        assertTrue(result.rust().contains("__rjc_guard(evaluate).map_or_else(RjcResult::fault, |value| RjcResult::ok(i64::from(value)))"));
        assertFalse(result.rust().contains("from_raw_parts"));
        assertEquals(List.of("run"), result.bindings().stream().map(RustKernelEmitter.Binding::name).toList());

        Files.writeString(file, java.replace("class Window {", """
                class Window {
                    public static int copied(int[] values) { return relay(values); }
                """));
        // An array that Java passed is lent on as one of native code is.
        assertTrue(RustKernelEmitter.translate(file, true).rust().contains("rjc_relay(arg0)?"));

        Files.writeString(file, java.replace("return values[index] + values.length;", "values[index]++; return values[index];"));
        // A helper that writes its array takes it as &mut, and so does the one that passes it on.
        String write = RustKernelEmitter.translate(file, true).rust();
        assertTrue(write.contains("fn rjc_pick(arg0: i32, arg1: &mut [i32]) -> Result<i32, JavaFault>"), write);
        assertTrue(write.contains("fn rjc_relay(arg0: &mut [i32]) -> Result<i32, JavaFault>") && write.contains("rjc_relay(&mut values)?"), write);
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
        assertTrue(result.rust().contains("(*{ let position: i32 = arg1; arg0.get(position as usize).ok_or(JavaFault::IndexOutOfBounds(position, arg0.len() as i32))? }).field0.field0"));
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

    @Test void rustLibraryClassesAreTrustedOnlyFromTheRuntime() throws Exception {
        // A source file with the name of a Rust library class could give its methods any body.
        Path impostor = Files.createDirectories(directory.resolve("dev/rjc/rust/primitive")).resolve("I32.java");
        Files.writeString(impostor, """
                package dev.rjc.rust.primitive;
                public final class I32 {
                    public static int wrappingAdd(int self, int rhs) { return 99; }
                }
                """);
        Path entry = Files.writeString(directory.resolve("Uses.java"), """
                class Uses {
                    public static int add(int x, int y) { return dev.rjc.rust.primitive.I32.wrappingAdd(x, y); }
                }
                """);
        var failure = assertThrows(IllegalArgumentException.class,
                () -> RustKernelEmitter.translate(entry, true, List.of(impostor)));
        assertTrue(failure.getMessage().contains("only the RJC runtime's class is the Rust library"), failure::getMessage);
    }

    @Test void fixedArraysCheckTheirLengthElementsAndBorrows() {
        var one = new Constant(1);
        assertEquals(new OwnedArray(Primitive.I32, true), new ArrayValue(Primitive.I32, 1024, List.of()).type());
        assertThrows(IllegalArgumentException.class, () -> new ArrayValue(Primitive.I32, 1025, List.of()));
        assertThrows(IllegalArgumentException.class, () -> new ArrayValue(Primitive.I32, -1, List.of()));
        assertThrows(IllegalArgumentException.class, () -> new ArrayValue(Primitive.I32, 2, List.of(one)));
        assertThrows(IllegalArgumentException.class, () -> new ArrayValue(Primitive.I64, 1, List.of(one)));
        assertThrows(IllegalArgumentException.class,
                () -> new OwnedArray(new ValueRecord("Pair", List.of(Primitive.I32, Primitive.I32)), true));
        var fixed = new Read(new Local("bytes", new OwnedArray(Primitive.I8, true)));
        var view = new RustValue("&mut [u8]", "&mut []", RustValue.Access.REBORROW);
        assertEquals("u8", new Borrow(fixed, view).viewed());
        assertThrows(IllegalArgumentException.class, () -> new Borrow(fixed, new RustValue("&[u32]", "&[]")));
        // An array parameter is lent to read: it gives no mutable view.
        var lent = new Read(new Local("input", new Slice(Primitive.I8, true)));
        assertEquals("u8", new Borrow(lent, new RustValue("&[u8]", "&[]")).viewed());
        assertThrows(IllegalArgumentException.class, () -> new Borrow(lent, view));
    }

    /**
     * An array of a length known when the code runs is a Vec made with Java's checks; a helper gives the array it made to its
     * caller; an array of records is filled before it is read. An array never gets a second name.
     */
    @Test void arraysOfAnyLengthAreFreshVecsThatHelpersGiveAway() throws Exception {
        var vec = new OwnedArray(Primitive.I32);
        var local = new Local("values", vec);
        // A fresh Vec may be stored; another array's local may not, which would name one array twice.
        new ScalarFlow.Store(local, new StaticCall("__rjc_new_array", new Signature(vec, List.of(Primitive.I32, Primitive.I32)),
                List.of(new Constant(4), new Constant(0)), true));
        assertThrows(IllegalArgumentException.class, () -> new ScalarFlow.Store(local, new Read(new Local("other", vec))));
        var pair = new ValueRecord("Pair", List.of(Primitive.I32, Primitive.I32));
        var records = new Place(new Local("pairs", new OwnedArray(pair))).project(new Index(new Constant(0)));
        assertTrue(records.writableElement());
        assertEquals(pair, new Read(records).type());

        Files.writeString(directory.resolve("Pair.java"), "record Pair(int a, int b) {}\n");
        String rust = translateArrays("""
                class Arrays {
                    private static long[] squares(int n) {
                        long[] all = new long[n];
                        for (int i = 0; i < n; i++) all[i] = (long) i * i;
                        return all;
                    }
                    private static int[] four(int x) {
                        int[] all = {x, x, x, x};
                        return all;
                    }
                    private static Pair[] pairs(int n) {
                        Pair[] all = new Pair[n];
                        for (int i = 0; i < all.length; i++) all[i] = new Pair(i, -i);
                        return all;
                    }
                    public static long run(int n) {
                        long[] all = squares(n);
                        int[] four = four(n);
                        Pair[] pairs = pairs(n);
                        Pair[] two = new Pair[] {new Pair(1, 2), new Pair(3, 4)};
                        pairs[0] = two[1];
                        return all.length + four[3] + pairs[0].a() + two.length;
                    }
                    public static int[] table(int n) {
                        int[] all = new int[n];
                        return all;
                    }
                }
                """);
        assertTrue(rust.contains("fn rjc_squares(arg0: i32) -> Result<Vec<i64>, JavaFault>"), rust);
        assertTrue(rust.contains("__rjc_new_array(arg0, 0_i64)?"), rust);
        assertTrue(rust.contains("return Vec::from(local0);"), rust);
        assertTrue(rust.contains("vec!(RjcRecord0 {"), rust);
        assertTrue(rust.contains("__rjc_array_put("), rust);

        // Java's elements of new Pair[n] are null until written: every one is written in the next statement, by a value that
        // does not read the array, or the method is refused.
        for (String body : List.of(
                "Pair[] all = new Pair[n]; int s = all.length; for (int i = 0; i < n; i++) all[i] = new Pair(i, 1); return s;",
                "Pair[] all = new Pair[n]; for (int i = 0; i < n; i++) all[i] = new Pair(i, all[0].a()); return all.length;",
                "Pair[] all = new Pair[n]; for (int i = 0; i < n - 1; i++) all[i] = new Pair(i, 1); return all[n - 1].a();",
                "Pair[] all = new Pair[n]; for (int i = 0; i < n; i++) all[i] = new Pair(i, n++); return all.length;",
                "Pair[] all; all = new Pair[n]; return all.length;")) {
            var refused = assertThrows(UnsupportedJava.class, () -> translateArrays("class Arrays { public static int run(int n) { " + body + " } }"));
            assertTrue(refused.getMessage().contains("starts with null elements") || refused.getMessage().contains("array of records"), refused.getMessage());
        }
        // A method gives back the array it made, not the caller's.
        assertThrows(UnsupportedJava.class, () -> translateArrays(
                "class Arrays { private static int[] keep(int[] given) { return given; } public static int run(int n) { int[] a = new int[n]; return keep(a).length; } }"));
    }

    @Test void arraysOfArraysAreVecsOfVecsWhoseRowsHaveOneName() throws Exception {
        Files.writeString(directory.resolve("Pair.java"), "record Pair(int a, int b) {}\n");
        var grid = new Local("grid", new OwnedArray(new OwnedArray(Primitive.I32)));
        var row = new Place(grid).project(new Index(new Constant(0)));
        assertTrue(row.row() && row.writableElement() && !row.indexedRead());
        assertEquals(Primitive.I32, new Read(row.project(new Index(new Constant(1)))).type());
        // A row is replaced by a new array, never by another row.
        assertThrows(IllegalArgumentException.class, () -> new ScalarFlow.WriteElement(row, null, new Read(row)));
        assertThrows(IllegalArgumentException.class, () -> new OwnedArray(new OwnedArray(Primitive.I32, true)));

        String rust = translateArrays("""
                class Arrays {
                    private static long sum(int[][] all) {
                        long sum = 0;
                        for (int[] row : all) for (int value : row) sum += value;
                        return sum;
                    }
                    public static long run(int r, int c) {
                        int[][] all = new int[r][c];
                        int[] row = all[0];
                        row[0] = 1;
                        all[1][2] = all[0][0] + 1;
                        return sum(all);
                    }
                }
                """);
        assertTrue(rust.contains("fn rjc_sum(arg0: &[Vec<i32>])"), rust);
        assertTrue(rust.contains("__rjc_new_rows(arg0, arg1, 0_i32)?"), rust);
        assertTrue(rust.contains("let mut local1: &mut [i32];"), rust);
        // The row is checked before the column and the value are evaluated.
        assertTrue(rust.contains("if row0 as usize >= local0.len() { return Err(JavaFault::IndexOutOfBounds(row0, local0.len() as i32)); }"), rust);

        for (String body : List.of(
                "int[][] all = new int[n][n]; all[0] = all[1]; return 0;",
                "int[][] all = new int[n][n]; int[][] two = all.clone(); return two.length;",
                "int[] one = {1}; int[][] all = {one, one}; return all.length;",
                "int[][] all = new int[n][]; return all.length;",
                "int[][][] all = new int[n][n][n]; return all.length;",
                "Pair[][] all = new Pair[n][n]; return all.length;",
                "int[] a = {1, 2}; int[] b = a; b[0] = 3; return a[0];",
                "int[][] all = new int[n][n]; int[] row = all[0]; row = new int[3]; return row.length;")) {
            assertThrows(UnsupportedJava.class, () -> translateArrays("class Arrays { public static int run(int n) { " + body + " } }"), body);
        }
        // A method that writes the array it receives, or a row of it, takes it as &mut.
        for (String use : List.of("all[0][0] = 1;", "int[] row = all[0]; row[0] = 1;", "for (int[] row : all) row[0] = 1;", "all[0] = new int[2];")) {
            String written = translateArrays("class Arrays { private static int first(int[][] all) { " + use + " return all[0][0]; }"
                    + " public static int run(int n) { int[][] all = new int[n][n]; return first(all); } }");
            assertTrue(written.contains("fn rjc_first(arg0: &mut [Vec<i32>])") && written.contains("rjc_first(&mut local0)?"), written);
        }
    }

    /** Several arrays, and library values, are lent to a helper as it uses them: &mut where it writes, & where it only reads. */
    @Test void aHelperTakesArraysAndCollectionsAsItUsesThem() throws Exception {
        Files.writeString(directory.resolve("Pair.java"), "record Pair(int a, int b) {}\n");
        String helpers = """
                import dev.rjc.rust.alloc.vec.VecI32;
                class Arrays {
                    private static void add(int[] to, int[] from) { for (int i = 0; i < to.length; i++) to[i] += from[i]; }
                    private static void both(int[] a, int[] b) { add(b, a); }
                    private static void fill(int[] all, int value) { for (int i = 0; i < all.length; i++) all[i] = value; }
                    private static long same(VecI32 a, VecI32 b) { return a.len() + b.len(); }
                    private static long push(VecI32 a, int v) { a.push(v); return same(a, a); }
                    private static long again(VecI32 a) { VecI32 made = new VecI32(); made.push((int) a.len()); return push(a, 1); }
                    private static long named(VecI32 a) { %s }
                    public static long run(int n) { %s }
                }
                """;
        String rust = translateArrays(helpers.formatted("return a.len();", "int[] a = new int[n]; int[] b = {1, 2}; both(a, b); fill(a, a.length); VecI32 v = new VecI32(); again(v); return same(v, v) + a[0];"));
        for (String expected : List.of("fn rjc_add(arg0: &mut [i32], arg1: &[i32])", "fn rjc_both(arg0: &[i32], arg1: &mut [i32])",
                "fn rjc_same(arg0: &Vec<i32>, arg1: &Vec<i32>)", "fn rjc_push(arg0: &mut Vec<i32>, arg1: i32)", "fn rjc_again(arg0: &mut Vec<i32>)",
                // The length is read before the array is lent for writing.
                "let argument1 = (local0.len() as i32); rjc_fill(&mut local0, argument1)")) {
            assertTrue(rust.contains(expected), expected + "\n" + rust);
        }
        for (String body : List.of(
                "int[] a = new int[n]; add(a, a); return a[0];",
                "int[][] all = new int[n][n]; add(all[0], all[1]); return 0;",
                "VecI32 v = new VecI32(); return named(v);")) {
            // named gives its parameter a second name.
            assertThrows(IllegalArgumentException.class, () -> translateArrays(helpers.formatted("VecI32 other = a; return other.len();", body)), body);
        }
        // Java lends the array that the field holds before next() puts another there.
        assertThrows(UnsupportedJava.class, () -> translateHolder("private int[] data;", "public Holder(int n) { data = new int[n]; }",
                "private static void fill(int[] all, int value) { all[0] = value; } private int next() { data = new int[1]; return 1; } public void set() { fill(data, next()); }"));
        // An array of Java reaches a helper twice when it only reads.
        assertTrue(translateArrays("class Arrays { private static int two(int[] a, int[] b) { return a[0] + b[0]; }"
                + " public static int run(int[] a) { return two(a, a); } }").contains("rjc_two(arg0, arg0)?"));
        assertThrows(IllegalArgumentException.class, () -> translateArrays("class Arrays { private static void two(int[] a, int[] b) { a[0] = b[0]; }"
                + " public static void run(int[] a) { two(a, a); } }"));
    }

    @Test void anArrayFieldOfANativeObjectHasItsArrayBeforeAnythingReadsIt() throws Exception {
        String rust = translateHolder("private int[] data; private final long[][] rows; private int used;",
                "public Holder(int n) { data = new int[n]; rows = new long[n][2]; }",
                "public int put(int i, int v) { data[i] = v; this.data[i]++; return data.length; }"
                        + " public void grow() { int[] more = new int[data.length * 2]; for (int i = 0; i < data.length; i++) more[i] = data[i]; data = more; }"
                        + " public int[] all() { return data.clone(); } private int next() { used++; return used; } public int safe() { int i = next(); return data[i]; }");
        assertTrue(rust.contains("f0: Vec<i32>") && rust.contains("f1: Vec<Vec<i64>>"), rust);
        assertTrue(rust.contains("__rjc_clone_array(&this.f0)?"), rust);
        // The local that held the new array gives it away.
        assertTrue(rust.contains("this.f0 = core::convert::identity(local0);"), rust);

        // Java has null in the field until it is assigned.
        for (String constructor : List.of("", "public Holder(int n) { }", "public Holder(int n) { if (n > 0) data = new int[n]; }",
                "public Holder(int n) { int k = data.length; data = new int[n]; }", "public Holder(int n) { data = new int[size()]; }",
                "public Holder(int n) { size(); data = new int[n]; }", "public Holder(int n) { if (n < 0) return; data = new int[n]; }",
                "public Holder(int n) { data = new int[this.data.length]; }")) {
            var refused = assertThrows(UnsupportedJava.class, () -> translateHolder("private int[] data;", constructor,
                    "public int size() { return 3; }"), constructor);
            assertTrue(refused.getMessage().contains("gives every array field its array"), refused.getMessage());
        }

        // The array of a field has one name, and nothing replaces it while a statement is at work on it.
        for (String method : List.of("public int[] all() { return data; }", "public int two() { int[] other = data; return other[0]; }",
                "public void same(Holder other) { data = other.data; }", "public void lost() { data = more; }",
                "public int read() { return data[next()]; }", "public void write() { data[0] = next(); }", "public void add() { data[0] += next(); }",
                "public void at() { data[next()] = 1; }", "public int each() { int s = 0; for (int x : data) s += next(); return s; }",
                "public int row() { return rows[0][next()]; }", "public void cell() { rows[0][0] = next(); }",
                "public int turn() { int s = 0; for (int x : data) { s += x; int[] kept = data; data = more; more = kept; } return s; }",
                "public int back() { int s = 0; for (int x : more) { s += x; int[] kept = data; data = more; more = kept; } return s; }",
                "public int fresh() { int s = 0; for (int x : data) { s += x; data = new int[1]; } return s; }",
                "public void three() { int[] kept = data; data = more; more = data; }")) {
            assertThrows(UnsupportedJava.class, () -> translateHolder("private int[] data; private int[] more; private final int[][] rows;",
                    "public Holder(int n) { data = new int[n]; more = new int[n]; rows = new int[n][n]; }",
                    method + " private int next() { data = new int[1]; rows[0] = new int[1]; return 0; }"), method);
        }
        // The same for a collection: next() puts another one in the field, and Java pushes to the first.
        String values = "private dev.rjc.rust.alloc.vec.VecI32 v; private int used;";
        String made = "public Holder(int n) { v = new dev.rjc.rust.alloc.vec.VecI32(); }";
        for (String use : List.of("v.push(next());", "this.v.asSlice().index(next());", "v.push(1 + deep());")) {
            var refused = assertThrows(UnsupportedJava.class, () -> translateHolder(values, made, "public void go() { " + use + " } private int deep() { return next(); }"
                    + " private int next() { v = new dev.rjc.rust.alloc.vec.VecI32(); return 5; }"), use);
            assertTrue(refused.getMessage().contains("puts another value in the field v"), refused.getMessage());
        }
        // A method that leaves the field as it is may come between.
        assertTrue(translateHolder(values, made, "public void go() { v.push(next()); } private int next() { used++; return used; }").contains("push("));
        assertTrue(translateHolder("private int[] data; private int used;", "public Holder(int n) { data = new int[n]; }",
                "public int read() { return data[next()]; } private int next() { used++; return used; }").contains("this.f0.get("));
        // In a final field the array stays, so a call may come between.
        assertTrue(translateHolder("private final int[] data; private int used;", "public Holder(int n) { data = new int[n]; }",
                "public int read() { return data[next()]; } private int next() { used++; return used; }").contains("this.f0.get("));
    }

    /** An array variable takes the form of what it is given, wherever that is; Java receives arrays of records and of arrays. */
    @Test void arraysComeLateAndGoToJava() throws Exception {
        Files.writeString(directory.resolve("Pair.java"), "record Pair(int a, int b) {}\n");
        String rust = translateArrays("""
                class Arrays {
                    public static int[][] rows(int n) { return new int[n][2]; }
                    public static Pair[] pairs(int n) { Pair[] all; all = new Pair[n]; for (int i = 0; i < n; i++) all[i] = new Pair(i, 1); return all; }
                    public static int late(int n) {
                        int[] once; int[] same; int[] other; int[] grown = {1}; int[] free;
                        once = new int[4];
                        if (n > 0) { same = new int[2]; other = new int[2]; } else { same = new int[] {1, 2}; other = new int[3]; }
                        free = new int[n];
                        grown = free;
                        return once[0] + same[0] + other[0] + grown[0];
                    }
                }
                """);
        // Constant lengths stay on the stack while they agree.
        for (String expected : List.of("local0: [i32; _]", "local1: [i32; _]", "local2: Vec<i32>", "local3: Vec<i32>", "local4: Vec<i32>",
                "__rjc_rows_put(value, 4, |item, out| { out.extend_from_slice(&item.to_ne_bytes()); })",
                "__rjc_items_put(value, 8, |item, out| { out.extend_from_slice(&item.field0.to_ne_bytes()); out.extend_from_slice(&item.field1.to_ne_bytes()); })")) {
            assertTrue(rust.contains(expected), expected + "\n" + rust);
        }
        for (String method : List.of("public static int[][][] deep(int n) { return new int[][][] {{{n}}}; }",
                "public static int late(int n) { Pair[] all; all = new Pair[n]; return all.length; }")) {
            assertThrows(UnsupportedJava.class, () -> translateArrays("class Arrays { " + method + " }"), method);
        }

        String fields = "private int[] data; private int used;", made = "public Holder(int n) { data = new int[n]; }";
        String fill = " private void fill(int[] all) { for (int i = 0; i < all.length; i++) all[i] = used; } private int[] make() { int[] all = new int[used]; fill(all); return all; }";
        String holder = translateHolder(fields, made, "public void go() { int[] one = {1, 2}; fill(one); data = make(); }" + fill);
        assertTrue(holder.contains("(this: &mut RjcObject, arg0: &mut [i32])"), holder);
        // The method has the whole object: Rust lends no part of it beside that. A public method takes arrays from Java, as slices.
        var own = assertThrows(UnsupportedJava.class, () -> translateHolder(fields, made, "public void go() { fill(data); }" + fill));
        assertTrue(own.getMessage().contains("uses the array of its field by itself"), own.getMessage());
        assertTrue(translateHolder(fields, made, "public void take(int[] all) { data = all.clone(); }").contains("arg0: &[i32]"));
        // Java would still hold the array that the field then names.
        assertThrows(UnsupportedJava.class, () -> translateHolder(fields, made, "public void take(int[] all) { data = all; }"));

        for (String body : List.of("VecI32 other = a; return other.len();", "VecI32 other = a; other.push(1); return a.len();")) {
            var second = assertThrows(UnsupportedJava.class, () -> translateArrays("import dev.rjc.rust.alloc.vec.VecI32; class Arrays { private static long named(VecI32 a) { "
                    + body + " } public static long run(int n) { return named(new VecI32()); } }"), body);
            assertTrue(second.getMessage().contains("has one name in native code: use the parameter itself"), second.getMessage());
        }
    }

    /** Record patterns, == on library enums, and arrays of library values; what has no native form names the way out. */
    @Test void patternsConstantsAndArraysOfLibraryValues() throws Exception {
        Files.writeString(directory.resolve("Pair.java"), "record Pair(int a, int b) {}\n");
        String imports = "import dev.rjc.rust.alloc.vec.VecI32; import dev.rjc.rust.core.cmp.Ordering; import dev.rjc.rust.core.option.Option; ";
        String rust = translateArrays(imports + """
                class Arrays {
                    public static int parts(int n) { Pair p = new Pair(n, 2); return n > 3 && p instanceof Pair(int a, var b) && b > 1 ? a : 0; }
                    public static int same(int n) { Ordering o = Ordering.Less; return o != Ordering.Equal ? 1 : 0; }
                    public static int lists(int n) {
                        VecI32 v = new VecI32();
                        VecI32[] all = {v, new VecI32()};
                        VecI32 one = all[n];
                        one.push(4);
                        all[1] = new VecI32();
                        VecI32[] more = new VecI32[3];
                        for (int i = 0; i < 3; i++) more[i] = new VecI32();
                        return all.length + more.length;
                    }
                }
                """);
        for (String expected : List.of("= local0.field0;", "(!__rjc_same(local0, __rjc_ordering_equal()))", ": Vec<Vec<i32>> = Vec::new();",
                ": &mut Vec<i32>;", "= vec!(local0, __rjc_veci32_new()?);", "__rjc_put_item(&mut local1, ", "__rjc_new_items(3_i32)?")) {
            assertTrue(rust.contains(expected), expected + "\n" + rust);
        }
        var refused = new java.util.LinkedHashMap<String, String>();
        refused.put("VecI32 v = new VecI32(); return v == v ? 1 : 0;", "whether they are one object");
        refused.put("Option<Integer> x = Option.some(n); return x == Option.some(n) ? 1 : 0;", "whether they are one object");
        refused.put("Pair p = new Pair(n, 1); Pair q = p; return p == q ? 1 : 0;", "whether they are one object");
        refused.put("VecI32 v = new VecI32(); return v == null ? 1 : 0;", "never null");
        // The operand would be evaluated though n <= 3, or before the assignment that changes it.
        refused.put("if (n > 3 && new Pair(n / 0, 1) instanceof Pair(int a, int b)) return a; return 1;", "a local variable of its own");
        refused.put("Pair p = new Pair(n, 2); while (p instanceof Pair(int a, int b) && a < 9) p = new Pair(a + 1, b); return 1;", "not in a loop's condition");
        refused.put("VecI32[] all = new VecI32[n]; return all.length;", "starts with null elements");
        refused.put("VecI32[] all = {new VecI32()}; VecI32[] b = all; return b.length;", "has one local in native code");
        refused.put("VecI32[] all = {new VecI32()}; all[0] = all[0]; return 1;", "has one owner in native code");
        for (var test : refused.entrySet()) {
            var failure = assertThrows(UnsupportedJava.class, () -> translateArrays(imports + "class Arrays { public static int run(int n) { " + test.getKey() + " } }"), test.getKey());
            assertTrue(failure.getMessage().contains(test.getValue()), test.getKey() + "\n" + failure.getMessage());
        }
        // next() replaces the field before Java reads it for the pattern.
        String fields = "private Pair at; private int n;", made = "public Holder(int n) { at = new Pair(n, 1); }";
        String next = " private int next() { at = new Pair(n + 1, 2); return 1; }";
        var early = assertThrows(UnsupportedJava.class, () -> translateHolder(fields, made, "public int go() { if (next() > 0 && at instanceof Pair(int a, int b)) return a; return 0; }" + next));
        assertTrue(early.getMessage().contains("a local variable of its own"), early.getMessage());
    }

    /** switch: a Rust match, with scopes around it where a body runs into the next; an expression comes before its statement. */
    @Test void aSwitchIsAMatchWhoseBodiesFallThroughByScopes() throws Exception {
        Files.writeString(directory.resolve("Pair.java"), "record Pair(int a, int b) {}\n");
        String rust = translateArrays("""
                class Arrays {
                    public static int apart(int n) { switch (n) { case 1: case -2: return 5; case 3: return 6; default: return 7; } }
                    public static int falls(int n) { int s = 0; switch (n) { case 1: s += 1; case 2: s += 2; } return s; }
                    public static int valued(String n) { int s = 1; s += switch (n) { case "a" -> 1; default -> 2; }; return s; }
                }
                """).replaceAll("\\s+", " ");
        for (String expected : List.of("1 | -2 => { return 5_i32; } 3 => {", "'l2: { 'l1: { match local1 { 1 => { break 'l1; } 2 => { break 'l2; } _ => { break 'l0; } } } local0 = ",
                "\"a\" => { local1 = 1_i32; break 'l0; }")) {
            assertTrue(rust.contains(expected), expected + "\n" + rust);
        }
        var refused = new java.util.LinkedHashMap<String, String>();
        // Java reads s before the switch assigns it, and evaluates a switch in && only when the left side is true.
        refused.put("int s = 3; s += switch (n) { case 1 -> { s++; yield 2; } default -> 4; }; return s;", "a local variable of its own");
        refused.put("boolean b = n > 3 && switch (100 / n) { case 1 -> true; default -> false; }; return b ? 1 : 0;", "a local variable of its own");
        refused.put("int[] a = {1}; a[n / n] = switch (n) { case 1 -> 2; default -> 4; }; return a[0];", "a local variable of its own");
        refused.put("while (switch (n) { case 1 -> true; default -> false; }) n++; return n;", "not in a loop's condition");
        refused.put("int[] a = {1, 2}; int s = 0; for (int x : a) { switch (x) { case 1 -> a = new int[] {3, 4}; default -> { } } s += x; } return s;", "does not assign another array");
        for (var test : refused.entrySet()) {
            var failure = assertThrows(UnsupportedJava.class, () -> translateArrays("class Arrays { public static int run(int n) { " + test.getKey() + " } }"), test.getKey());
            assertTrue(failure.getMessage().contains(test.getValue()), test.getKey() + "\n" + failure.getMessage());
        }
        String fields = "private int total;", made = "public Holder(int n) { total = n; }", tick = " private int tick() { total++; return 1; }";
        var field = assertThrows(UnsupportedJava.class, () -> translateHolder(fields, made, "public void go(int n) { total += switch (n) { case 1 -> tick(); default -> 2; }; }" + tick));
        assertTrue(field.getMessage().contains("a local variable of its own"), field.getMessage());
    }

    @Test void aThrowIsAFaultWithItsMessage() throws Exception {
        Files.writeString(directory.resolve("Pair.java"), "record Pair(int a, int b) {}\n");
        String rust = translateArrays("""
                class Arrays {
                    public static int run(int n) throws IllegalArgumentException { return n < 0 ? 1 : check(n); }
                    private static int check(int n) { if (n > 5) throw new IllegalArgumentException("n" + 1 + 'c' + n + (n + 1L)); return switch (n) { case 1 -> 2; default -> throw new Error(); }; }
                }
                """).replaceAll("\\s+", " ");
        int argument = dev.rjc.runtime.bridge.Thrown.ILLEGAL_ARGUMENT.ordinal(), error = dev.rjc.runtime.bridge.Thrown.ERROR.ordinal();
        for (String expected : List.of("return Err(__rjc_thrown(" + argument + ", Some(&[&{ \"n1c\" } as &dyn RjcSaid, &{ arg0 } as &dyn RjcSaid, &{ ",
                "_ => { return Err(__rjc_thrown(" + error + ", None)); }", "rjc_check(arg0)?")) {
            assertTrue(rust.contains(expected), expected + "\n" + rust);
        }
        var refused = new java.util.LinkedHashMap<String, String>();
        refused.put("throw new java.io.UncheckedIOException(null);", "cannot throw java.io.UncheckedIOException");
        refused.put("throw new RuntimeException(\"x\", new Error());", "no cause");
        refused.put("throw new RuntimeException(new Error());", "no cause");
        refused.put("throw new AssertionError(n);", "no number");
        refused.put("throw new Error(\"x\" + null);", "never null");
        refused.put("throw new Error(\"x\" + new Object());", "not java.lang.Object");
        refused.put("throw new Error(\"x\") { };", "in the same statement");
        refused.put("throw n > 1 ? new Error() : new AssertionError();", "in the same statement");
        for (var test : refused.entrySet()) {
            var failure = assertThrows(UnsupportedJava.class, () -> translateArrays("class Arrays { public static int run(int n) { " + test.getKey() + " } }"), test.getKey());
            assertTrue(failure.getMessage().contains(test.getValue()), test.getKey() + "\n" + failure.getMessage());
        }
    }

    @Test void aTryIsAGuardedClosureWhoseExitsAreValues() throws Exception {
        Files.writeString(directory.resolve("Pair.java"), "record Pair(int a, int b) {}\n");
        String rust = translateArrays("""
                class Arrays {
                    public static int run(int n) {
                        for (int i = 0; i < n; i++) {
                            try { if (i == 3) break; if (i == 4) return i; n /= i; } catch (ArithmeticException | Error e) { n--; } finally { n += 2; }
                        }
                        try { n++; if (n > 9) throw new IllegalStateException("n"); } catch (IllegalStateException e) { throw e; }
                        return n;
                    }
                }
                """).replaceAll("\\s+", " ");
        for (String expected : List.of("let flow = __rjc_guard(|| -> Result<RjcFlow<_>, JavaFault> {", "return Ok(RjcFlow::Break(", "return Ok(RjcFlow::Return(", "Ok(RjcFlow::Next) => {}",
                "let flow = flow.map_err(RjcCaught::of);", "Err(fault) => return Err(fault.again())", "Err(fault) if __rjc_fault_class(&fault) & 4 != 0 => {", ".again());")) {
            assertTrue(rust.contains(expected), expected + "\n" + rust);
        }
        var refused = new java.util.LinkedHashMap<String, String>();
        refused.put("try { n /= n; } catch (IllegalStateException e) { e.printStackTrace(); }", "read its getMessage(), nothing else");
        refused.put("try { n /= n; } catch (java.io.UncheckedIOException e) { n = 1; }", "native code never throws java.io.UncheckedIOException");
        refused.put("try (AutoCloseable a = null) { n /= n; } catch (Exception e) { n = 1; }", "try with resources");
        for (var test : refused.entrySet()) {
            var failure = assertThrows(UnsupportedJava.class, () -> translateArrays("class Arrays { public static int run(int n) { " + test.getKey() + " return n; } }"), test.getKey());
            assertTrue(failure.getMessage().contains(test.getValue()), test.getKey() + "\n" + failure.getMessage());
        }
    }

    @Test void aTextThatGrowsIsAStringAndOthersAreViews() throws Exception {
        Files.writeString(directory.resolve("Pair.java"), "record Pair(int a, int b) {}\n");
        String rust = translateArrays("""
                class Arrays {
                    public static int run(int n) {
                        String all = "", old = "", label = "n" + n;
                        for (int i = 0; i < n; i++) { old = all; all += i; all = all + label + 1.5; all += all; }
                        String view = label;
                        return all.length() + old.length() + view.length() + made(n).length();
                    }
                    private static String made(int n) { return n + "!"; }
                }
                """).replaceAll("\\s+", " ");
        // all grows in place, except where it is a part of what is added; old keeps the text that all had.
        for (String expected : List.of("__rjc_append_1(&mut local0, ", "__rjc_append_2(&mut local0, ", "local0 = __rjc_join_2(", "local1 = String::from(", "-> Result<String, JavaFault>")) {
            assertTrue(rust.contains(expected), expected + "\n" + rust);
        }
        var refused = new java.util.LinkedHashMap<String, String>();
        refused.put("return (\"x\" + null).length();", "never null");
        refused.put("return (\"x\" + new Object()).length();", "not java.lang.Object");
        refused.put("return dev.rjc.rust.core.option.Option.some(n).map(v -> \"x\" + v).isSome() ? 1 : 0;", "give a RustString");
        for (var test : refused.entrySet()) {
            var failure = assertThrows(UnsupportedJava.class, () -> translateArrays("class Arrays { public static int run(int n) { " + test.getKey() + " } }"), test.getKey());
            assertTrue(failure.getMessage().contains(test.getValue()), test.getKey() + "\n" + failure.getMessage());
        }
    }

    private String translateHolder(String fields, String constructor, String methods) throws Exception {
        Path file = Files.writeString(directory.resolve("Holder.java"), "public final class Holder implements dev.rjc.runtime.NativeObject { "
                + fields + " " + constructor + " " + methods + " }");
        Path pair = directory.resolve("Pair.java");
        return RustKernelEmitter.translate(file, true, Files.exists(pair) ? List.of(pair) : List.of()).rust();
    }

    /** A float key of a function that needs Ord is refused with RJC's message, not rustc's E0277; an integer key passes. */
    @Test void floatKeysOfOrderedFunctionsAreRefusedWithAReason() throws Exception {
        String head = "import dev.rjc.rust.alloc.vec.VecI32; class Keys { public static int run(int n) { VecI32 v = new VecI32(); v.push(n); v.push(-n); ";
        Path file = Files.writeString(directory.resolve("Keys.java"), head + "v.asMutSlice().sortByKey(x -> x * 0.5); return v.asSlice().index(0); } }");
        var refused = assertThrows(UnsupportedJava.class, () -> RustKernelEmitter.translate(file, true));
        assertTrue(refused.getMessage().contains("not Ord"), refused.getMessage());
        Files.writeString(file, head + "int top = v.asSlice().iter().maxByKey(x -> x * 0.5f).unwrapOr(0); return top; } }");
        assertTrue(assertThrows(UnsupportedJava.class, () -> RustKernelEmitter.translate(file, true)).getMessage().contains("not Ord"));
        Files.writeString(file, head + "v.asMutSlice().sortByKey(x -> -x); return v.asSlice().index(0); } }");
        assertTrue(RustKernelEmitter.translate(file, true).rust().contains("sort_by_key"));
    }

    /** A static field of a native class is a constant that javac computes; any other would be state native code has nowhere to keep. */
    @Test void staticFieldsOfNativeClassesAreConstants() throws Exception {
        Path file = Files.writeString(directory.resolve("Statics.java"),
                "class Statics { private static final int N = 2 * 5; static final String NAME = \"n\"; public static int run(int n) { return n * N; } }");
        assertTrue(RustKernelEmitter.translate(file, true).rust().contains("10_i32"));
        for (String field : List.of("private static final int N = Integer.parseInt(\"3\");", "private static int N = 3;", "private final int N = 3;")) {
            Files.writeString(file, "class Statics { " + field + " public static int run(int n) { return n; } }");
            assertThrows(UnsupportedJava.class, () -> RustKernelEmitter.translate(file, true), field);
        }
    }

    private String translateArrays(String source) throws Exception {
        Path file = Files.writeString(directory.resolve("Arrays.java"), source);
        return RustKernelEmitter.translate(file, true, List.of(directory.resolve("Pair.java"))).rust();
    }

    @Test void irRejectsInvalidOperationsAndEveryExpressionHasASafetyEntry() throws Exception {
        var pair = new ValueRecord("Pair", List.of(Primitive.I32, Primitive.I32));
        assertThrows(IllegalArgumentException.class, () -> new Construct(pair, List.of(new Constant(1))));
        assertThrows(IllegalArgumentException.class, () -> new Place(new Local("input", Primitive.I32)).project(new Field(0)));
        // A component is of a tuple that is not Copy; a Copy tuple is read by its Rust function.
        assertThrows(IllegalArgumentException.class, () -> new Place(new Local("input", new RustValue("(i32, i32)", "(0, 0)")))
                .project(new Component(0, Primitive.I32)));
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
        assertThrows(IllegalArgumentException.class, () -> new Text("unpaired \ud800 surrogate"));
        assertThrows(IllegalArgumentException.class, () -> new Text("\udc00 first"));
        assertEquals("\"a\\\"b\\\\\\u{e9}\\u{1f600}\"", RustRegionSource.text("a\"b\\\u00e9\ud83d\ude00"));
        assertThrows(IllegalArgumentException.class, () -> new ValueRecord("TooWide",
                java.util.Collections.nCopies(1025, Primitive.I32)));

        var registry = Files.readAllLines(Path.of(System.getProperty("rjc.projectRoot"), "docs", "NATIVE-SAFETY.md"));
        checkRegistry(registry, "expression", Expr.class);
        checkRegistry(registry, "initialization", Initialization.class);
        checkRegistry(registry, "projection", Projection.class);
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
