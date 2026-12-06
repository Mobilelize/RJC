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
                emit("class Kernels { static int unbox(Integer a, int b) {return a/b;} }"));
        assertThrows(IllegalArgumentException.class, () ->
                emit("class Kernels { static int value(int a, int b) {return Math.abs(a)+b;} }"));
        assertThrows(IllegalArgumentException.class, () ->
                emit("class Kernels { static synchronized int add(int a,int b) {return a+b;} }"));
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

    @Test void lowersAcyclicSameClassCallsAndRejectsRecursiveGraphs() throws Exception {
        String rust = emit("""
                class Kernels {
                    public static int first(int a, int b) { return second(a, a+b); }
                    private static int second(int a, int b) { return a*b; }
                }
                """);
        assertTrue(rust.contains("rjc_second(arg0, arg0.wrapping_add(arg1))"), rust);
        assertTrue(rust.contains("\nfn rjc_second("), rust);
        var failure = assertThrows(IllegalArgumentException.class, () -> emit("""
                class Kernels {
                    static int a(int x, int y) { return b(y, x); }
                    static int b(int x, int y) { return a(y, x); }
                }
                """));
        assertTrue(failure.getMessage().contains("recursive native calls"));
    }

    @Test void lowersAConfinedVectorToActualRustVecAndRejectsUnprovenBounds() throws Exception {
        String source = """
                import dev.rjc.runtime.RjcIntVector;
                class Kernels {
                    public static int pick(int x, int y) {
                        try (var values = new RjcIntVector()) {
                            values.push(x);
                            values.push(y);
                            return values.get(1);
                        }
                    }
                }
                """;
        String rust = emit(source);
        assertTrue(rust.contains("Vec::<i32>::new()"), rust);
        assertTrue(rust.contains("try_reserve_exact(2)"), rust);
        assertTrue(rust.contains("values.get(1).copied()"), rust);
        assertThrows(IllegalArgumentException.class, () -> emit(source.replace("values.get(1)", "values.get(2)")));
    }

    private String emit(String source) throws Exception {
        return RustKernelEmitter.emit(Files.writeString(dir.resolve("Kernels.java"), source));
    }
}
