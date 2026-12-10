package demo.nativejar;

import dev.rjc.rust.Panic;
import java.util.function.LongSupplier;

/** Prints the results of RustDeques (VecDeque and BinaryHeap); the test compares a plain Java run with the native run. */
public final class RustDequesApp {
    private RustDequesApp() {}

    public static void main(String[] args) {
        var text = new StringBuilder();
        for (int count : new int[] {0, 1, 2, 3, 4, 5, 9, 100}) {
            text.append(RustDeques.pushAndPop(count, 7)).append('\n');
            for (long at : new long[] {0, 1, 2, 4, 9, 101, -1}) {
                text.append(guard(() -> RustDeques.edit(count, at))).append(' ')
                        .append(guard(() -> RustDeques.rotate(count, at))).append(' ')
                        .append(guard(() -> RustDeques.splitAndAppend(count, at))).append('\n');
            }
        }
        text.append(RustDeques.bytes((byte) -1, (byte) 2)).append('\n');
        for (int count : new int[] {0, 1, 2, 5, 9, 40}) {
            text.append(RustDeques.heap(count, 7)).append(' ').append(RustDeques.heap(count, 13)).append('\n');
            for (int second : new int[] {0, 1, 4, 30}) {
                for (long reserve : new long[] {0, 3, 50, -1}) {
                    text.append(guard(() -> RustDeques.merge(count, second, reserve))).append(' ');
                }
                text.append('\n');
            }
        }
        text.append(RustDeques.heapBytes((char) 65535, (char) 2)).append(' ').append(RustDeques.heapBytes((char) 1, (char) 2)).append('\n');
        System.out.print(text);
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
