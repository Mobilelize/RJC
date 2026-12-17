package demo.nativejar.collections;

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
        for (int count : new int[] {0, 1, 3, 2000}) {
            for (String piece : new String[] {"", "xy", "é", "😀"}) {
                String repeated = RustVectors.repeat(count, piece);
                text.append(repeated.length()).append(' ').append(repeated.hashCode()).append(' ')
                        .append(RustVectors.echo(piece).equals(piece)).append('\n');
            }
        }
        text.append(RustVectors.repeat(3, "é")).append('|').append(RustVectors.pick(1)).append('|')
                .append(RustVectors.pick(0)).append('|').append(RustVectors.echo("😀")).append('\n');
        for (String piece : new String[] {"", "aa", "aé😀b", "中😀😀é"}) {
            for (int rejected : new int[] {0x61, 0xE9, 0x1F600}) {
                text.append(RustVectors.retainBytes(piece, rejected, 1)).append(' ');
            }
            text.append('\n');
        }
        try {
            RustVectors.retainBytes("aé😀", 'a', 0);
            throw new AssertionError("retain predicate should throw");
        } catch (ArithmeticException fault) {
            text.append(fault.getMessage()).append('\n');
        }
        for (int count : new int[] {0, 1, 2, 5}) {
            for (long at : new long[] {0, 1, 2, 3, 4, 7, 40, -1}) {
                for (String piece : new String[] {"", "xy", "é", "😀"}) {
                    text.append(guard(() -> RustVectors.text(count, at, piece))).append(' ');
                }
                text.append('\n');
            }
        }
        // UTF-8, so that a text outside the console's code page is compared exactly.
        System.out.write(text.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8), 0,
                text.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8).length);
        System.out.flush();
    }

    private static String guard(LongSupplier body) {
        try {
            return String.valueOf(body.getAsLong());
        } catch (Panic panic) {
            return "panic";
        }
    }
}
