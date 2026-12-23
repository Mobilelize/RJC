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
        var failure = assertThrows(IllegalArgumentException.class, () -> RustKernelEmitter.translate(file, true));
        assertTrue(failure.getMessage().contains("copied JVM input can reach this helper"));

        Files.writeString(file, java.replace("return values[index] + values.length;", "values[index]++; return values[index];"));
        var write = assertThrows(IllegalArgumentException.class, () -> RustKernelEmitter.translate(file, true));
        assertTrue(write.getMessage().contains("array assignment requires fresh owned storage of primitives or records"));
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
        // A method gives back the array it made, not the caller's; arrays of arrays have no native form yet.
        assertThrows(UnsupportedJava.class, () -> translateArrays(
                "class Arrays { private static int[] keep(int[] given) { return given; } public static int run(int n) { int[] a = new int[n]; return keep(a).length; } }"));
        assertThrows(UnsupportedJava.class, () -> translateArrays("class Arrays { public static int run(int n) { int[][] grid = new int[n][n]; return grid.length; } }"));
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
