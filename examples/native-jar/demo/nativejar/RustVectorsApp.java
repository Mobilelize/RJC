package demo.nativejar;

import dev.rjc.rust.Panic;
import java.util.function.LongSupplier;

/** Prints the results of RustVectors; the test compares a plain Java run with the native run. */
public final class RustVectorsApp {
    private RustVectorsApp() {}

    public static void main(String[] args) {
        var text = new StringBuilder();
        for (int count : new int[] {0, 1, 2, 5, 9, 100}) {
            text.append(RustVectors.pushAndPop(count, 7)).append('\n');
            for (long at : new long[] {0, 1, 4, 9, 101, -1}) {
                text.append(guard(() -> RustVectors.edit(count, at))).append(' ')
                        .append(guard(() -> RustVectors.splitAndAppend(count, at))).append(' ')
                        .append(guard(() -> RustVectors.slices(count, at))).append(' ')
                        .append(guard(() -> RustVectors.iterate(count, at))).append('\n');
            }
        }
        text.append(RustVectors.bytes((byte) -1, (byte) 2)).append('\n');
        for (int count : new int[] {0, 1, 2, 5}) {
            for (long at : new long[] {0, 1, 2, 3, 4, 7, 40, -1}) {
                for (String piece : new String[] {"", "xy", "é", "😀"}) {
                    text.append(guard(() -> RustVectors.text(count, at, piece))).append(' ');
                }
                text.append('\n');
            }
        }
        System.out.print(text);
    }

    private static String guard(LongSupplier body) {
        try {
            return String.valueOf(body.getAsLong());
        } catch (Panic panic) {
            return "panic";
        }
    }
}
