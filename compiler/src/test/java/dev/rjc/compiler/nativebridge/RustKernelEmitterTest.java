package dev.rjc.compiler.nativebridge;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class RustKernelEmitterTest {
    @TempDir Path dir;

    @Test void emitsSafeSliceAndWrappingScalarArithmeticFromAttributedJava() throws Exception {
        String rust = emit("""
                final class Kernels {
                    static int total(int[] input) {
                        int accumulator = 0;
                        for (int n : input) accumulator += n;
                        return accumulator;
                    }
                    public static int combine(int x, int y) { return x + (y * 2 - x); }
                }
                """);
        assertTrue(rust.contains("fn rjc_total(values: &[i32]) -> i32"), rust);
        assertTrue(rust.contains("sum.wrapping_add(value)"), rust);
        assertTrue(rust.contains("extern \"C\" fn rjc_combine"), rust);
        assertTrue(rust.contains("arg0.wrapping_add(arg1.wrapping_mul(2_i32).wrapping_sub(arg0))"), rust);
        assertTrue(rust.contains("pub unsafe extern \"C\" fn __rjc_total_slice"), rust);
        assertTrue(rust.contains("data.addr().checked_add(bytes).is_none()"), rust);
    }

    @Test void rejectsObservableInitializationAndArithmeticOutsideTheSubset() {
        assertThrows(IllegalArgumentException.class, () ->
                emit("class Kernels { static { System.out.println(1); } static int add(int a,int b) {return a+b;} }"));
        assertThrows(IllegalArgumentException.class, () ->
                emit("class Kernels { public static int unbox(Integer a, int b) {return a/b;} }"));
        assertThrows(IllegalArgumentException.class, () ->
                emit("class Kernels { static int value(int a, int b) {return (int) Math.random()+b;} }"));
        assertThrows(IllegalArgumentException.class, () ->
                emit("class Kernels { static synchronized int add(int a,int b) {return a+b;} }"));
    }

    @Test void foldsCompileTimeConstantFieldsAndRejectsOtherFields() throws Exception {
        String rust = emit("""
                final class Kernels {
                    public static double nan(double x) { return x + Double.NaN; }
                    public static int largest(int x) { return x + Integer.MAX_VALUE + Thread.MAX_PRIORITY; }
                    public static long bits(long x) { return x + Long.MIN_VALUE + Character.MAX_VALUE; }
                }
                """);
        assertTrue(rust.contains("f64::from_bits(0x7ff8000000000000)"), rust);
        assertTrue(rust.contains("2147483647_i32"), rust);
        assertTrue(rust.contains("10_i32"), rust);
        assertTrue(rust.contains("65535_u16"), rust);
        // A static final field that is not a compile-time constant is initialized when its class
        // is: reading it runs Java code, so it has no native form.
        assertThrows(IllegalArgumentException.class, () -> emit("""
                final class Kernels {
                    public static int read(int x) { return x + java.io.File.separatorChar; }
                }
                """));
    }

    @Test void rejectsASimilarLoopThatChangesTheAccumulatorSemantics() {
        assertThrows(IllegalArgumentException.class, () -> emit("""
                class Kernels {
                    static int total(int[] input) {
                        int result = 0;
                        for (int value : input) result += result;
                        return result;
                    }
                }
                """));
    }

    @Test void lowersSameClassCallsAndGuardsTheStackOfRecursiveOnes() throws Exception {
        String rust = emit("""
                class Kernels {
                    public static int first(int a, int b) { return second(a, a+b); }
                    private static int second(int a, int b) { return a*b; }
                }
                """);
        assertTrue(rust.contains("rjc_second(arg0, arg0.wrapping_add(arg1))"), rust);
        assertTrue(rust.contains("\nfn rjc_second("), rust);
        assertFalse(rust.contains("__rjc_deeper"), rust);
        String circle = emit("""
                class Kernels {
                    public static int a(int x, int y) { return b(y, x); }
                    private static int b(int x, int y) { return a(y, x); }
                }
                """);
        assertEquals(2, circle.split("    __rjc_deeper_or_unwind\\(\\);\n", -1).length - 1, circle);
    }

    @Test void lowersAVecToActualRustVecAndKeepsItInOneLocal() throws Exception {
        String source = """
                import dev.rjc.rust.alloc.vec.VecI32;
                class Kernels {
                    public static int pick(int x, int y) {
                        VecI32 values = new VecI32();
                        values.push(x);
                        values.push((int) values.len() + y);
                        return values.pop().unwrapOr(-1);
                    }
                }
                """;
        String rust = emit(source);
        assertTrue(rust.contains("let mut local0: Vec<i32> = Vec::new();"), rust);
        // An allocating function reserves first, so a failed allocation is a fault and not an abort.
        assertTrue(rust.contains("__rjc_reserve(a0, 1, false)?;"), rust);
        // An argument that reads the vector is evaluated before the vector is borrowed.
        assertTrue(rust.contains("let argument1 = "), rust);
        assertTrue(rust.contains("__rjc_veci32_push(&mut local0, argument1)?"), rust);
        // A Vec has one local: no copy, no second borrow in one call, and only functions with a native form.
        for (var rejected : java.util.Map.of(
                "return values.pop().unwrapOr(-1);", "VecI32 alias = values; return (int) alias.len();",
                "values.push(x);", "values.append(values);",
                "values.push((int) values.len() + y);",
                "values.toString();").entrySet()) {
            var failure = assertThrows(IllegalArgumentException.class, () -> emit(source.replace(rejected.getKey(), rejected.getValue())),
                    rejected.getValue());
            assertTrue(!failure.getMessage().contains("cannot"), failure.getMessage());     // refused by RJC, not by javac
        }
    }

    @Test void helpersTakeAndReturnRustLibraryValuesButReturnNoOwnedValue() throws Exception {
        String source = """
                import dev.rjc.rust.alloc.vec.VecI32;
                import dev.rjc.rust.core.ops.Bound;
                import dev.rjc.rust.core.option.Option;
                class Kernels {
                    private static Bound<Long> start(long value) { return Bound.included(value); }
                    private static void fill(VecI32 values, int count) { for (int i = 0; i < count; i++) values.push(i); }
                    private static Option<Integer> last(VecI32 values) { return values.pop(); }
                    public static int run(int count) {
                        VecI32 values = new VecI32();
                        fill(values, count);
                        Bound<Long> bound = start(count);
                        return last(values).unwrapOr(-1) + (bound.equals(bound) ? 0 : 1);
                    }
                }
                """;
        String rust = emit(source.replace(" + (bound.equals(bound) ? 0 : 1)", ""));
        // An owned vector is lent to the helper as &mut; a Copy value is returned by value.
        assertTrue(rust.contains("arg0: &mut Vec<i32>"), rust);
        assertTrue(rust.contains("-> Result<core::ops::Bound<i64>, JavaFault>") || rust.contains("-> core::ops::Bound<i64>"), rust);
        assertTrue(rust.contains("(&mut local0"), rust);
        // A helper returns no value that it was given: the caller still has it.
        assertThrows(IllegalArgumentException.class, () -> emit(source.replace(" + (bound.equals(bound) ? 0 : 1)", "")
                .replace("private static Option<Integer> last(VecI32 values) { return values.pop(); }",
                        "private static VecI32 same(VecI32 values) { return values; }\n"
                                + "    private static Option<Integer> last(VecI32 values) { return values.pop(); }")
                .replace("fill(values, count);", "fill(values, count); same(values);")));
    }

    /** A helper gives away a value it made. Not one that it received, and no borrow but a text. */
    @Test void aHelperReturnsAValueItMade() throws Exception {
        String head = """
                import dev.rjc.rust.alloc.vec.VecI32;
                import dev.rjc.rust.core.cell.Ref;
                import dev.rjc.rust.core.cell.RefCell;
                import dev.rjc.rust.core.option.Option;
                import dev.rjc.rust.core.result.Result;
                import dev.rjc.rust.std.io.IoError;
                class Kernels {
                    private static VecI32 made(int x) { VecI32 values = new VecI32(); values.push(x); return (values); }
                    private static Result<String, IoError> checked(String text, int x) { return x > 0 ? Result.ok(text) : Result.err(IoError.other("low")); }
                    private static String name(int x) { return x > 0 ? "yes" : "no"; }
                """;
        String rust = emit(head + "    public static long run(int x) { return made(x).len() + (checked(name(x), x).isOk() ? 1 : 0); }\n}\n");
        assertTrue(rust.contains("return Ok(core::convert::identity(local0));") || rust.contains("return core::convert::identity(local0);"), rust);
        assertTrue(rust.contains("<'a>(arg0: &'a str, arg1: i32) -> Result<core::result::Result<&'a str, std::io::Error>, JavaFault>"), rust);
        assertTrue(rust.contains("<'a>(arg0: i32) -> &'a str"), rust);
        String received = "not one that it received", run = "    public static long run(int x) { VecI32 v = new VecI32(); return ";
        for (String[] refused : new String[][] {
                {"    private static VecI32 same(VecI32 v) { return v; }\n" + run + "same(v).len(); }\n}\n", received},
                {"    private static VecI32 pick(VecI32 v, int x) { VecI32 w = made(x); return x > 0 ? w : v; }\n" + run + "pick(v, x).len(); }\n}\n", received},
                {"    private static Option<VecI32> kept(VecI32 v) { return Option.some(v); }\n" + run + "kept(v).unwrap().len(); }\n}\n", "uses up a value that the caller"},
                {"    private static Ref<Integer> look(RefCell<Integer> c) { return c.borrow(); }\n"
                        + "    public static int run(int x) { RefCell<Integer> c = new RefCell<>(x); Ref<Integer> r = look(c); int k = r.get(); dev.rjc.rust.core.mem.Mem.drop(r); return k; }\n}\n",
                        "returns no slice, iterator or guard"},
                {"    public static VecI32 run(int x) { return made(x); }\n}\n", "only a private helper method"}}) {
            var failure = assertThrows(IllegalArgumentException.class, () -> emit(head + refused[0]), refused[0]);
            assertTrue(failure.getMessage().contains(refused[1]), failure::getMessage);
        }
    }

    /** A helper's collection belongs to its caller: a call that uses it up is refused before rustc sees it. */
    @Test void aHelperDoesNotUseUpItsCallersCollection() {
        var failure = assertThrows(IllegalArgumentException.class, () -> emit("""
                import dev.rjc.rust.alloc.collections.binary_heap.BinaryHeapI32;
                class Kernels {
                    private static long drain(BinaryHeapI32 heap) { return heap.intoSortedVec().len(); }
                    public static long run(int x) {
                        BinaryHeapI32 heap = new BinaryHeapI32();
                        heap.push(x);
                        return drain(heap);
                    }
                }
                """));
        assertTrue(failure.getMessage().contains("uses up a value that the caller"), failure.getMessage());
    }

    private String emit(String source) throws Exception {
        return RustKernelEmitter.emit(Files.writeString(dir.resolve("Kernels.java"), source));
    }
}
