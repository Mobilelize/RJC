package demo.nativejar.iterators;

import dev.rjc.rust.Panic;
import java.util.function.LongSupplier;

/** Prints the results of RustIterators; the test compares a plain Java run with the native run. */
public final class RustIteratorsApp {
    private RustIteratorsApp() {}

    public static void main(String[] args) {
        var text = new StringBuilder();
        for (int count : new int[] {0, 1, 2, 5, 9, 40}) {
            for (long n : new long[] {0, 1, 2, 3, 8, 50, -1}) {
                text.append(count).append(' ').append(n).append(": ")
                        .append(guard(() -> RustIterators.consumed(count, n))).append(' ')
                        .append(guard(() -> RustIterators.drained(count, n))).append(' ')
                        .append(guard(() -> RustIterators.paired(count, n))).append(' ')
                        .append(guard(() -> RustIterators.closures(count, n))).append(' ')
                        .append(guard(() -> RustIterators.searched(count, n))).append(' ')
                        .append(guard(() -> RustIterators.sources(count, n))).append(' ')
                        .append(guard(() -> RustIterators.effects(count, n))).append(' ')
                        .append(guard(() -> RustIterators.blocks(count, n))).append(' ')
                        .append(guard(() -> RustIterators.everyday(count, n))).append(' ')
                        .append(guard(() -> RustIterators.ranges(count, n))).append(' ')
                        .append(guard(() -> RustIterators.summed(count, n))).append(' ')
                        .append(guard(() -> RustIterators.multiplied(count, n))).append(' ')
                        .append(guard(() -> RustIterators.shifted(count, n))).append(' ')
                        .append(guard(() -> RustIterators.cloned(count, n))).append(' ')
                        .append(guard(() -> RustIterators.compared(count, n))).append(' ')
                        .append(guard(() -> RustIterators.sourcesAndBounds(count, n))).append(' ')
                        .append(guard(() -> RustIterators.chainedAndZipped(count, n))).append(' ')
                        .append(guard(() -> RustIterators.sizeHints(count, n))).append(' ')
                        .append(guard(() -> RustIterators.floats(count, n))).append('\n');
            }
        }
        System.out.print(text);
    }

    private static String guard(LongSupplier body) {
        try {
            return String.valueOf(body.getAsLong());
        } catch (Panic panic) {
            return "panic";
        } catch (ArithmeticException zero) {
            return "zero";
        }
    }
}
