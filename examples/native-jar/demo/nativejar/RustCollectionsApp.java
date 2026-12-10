package demo.nativejar;

import dev.rjc.rust.Panic;
import java.util.function.LongSupplier;

/** Prints the results of RustCollections (VecDeque, BinaryHeap, HashSet, BTreeSet and LinkedList); the test compares a plain Java run with the native run. */
public final class RustCollectionsApp {
    private RustCollectionsApp() {}

    public static void main(String[] args) {
        var text = new StringBuilder();
        for (int count : new int[] {0, 1, 2, 3, 4, 5, 9, 100}) {
            text.append(RustCollections.pushAndPop(count, 7)).append('\n');
            for (long at : new long[] {0, 1, 2, 4, 9, 101, -1}) {
                text.append(guard(() -> RustCollections.edit(count, at))).append(' ')
                        .append(guard(() -> RustCollections.rotate(count, at))).append(' ')
                        .append(guard(() -> RustCollections.splitAndAppend(count, at))).append('\n');
            }
        }
        text.append(RustCollections.bytes((byte) -1, (byte) 2)).append('\n');
        for (int count : new int[] {0, 1, 2, 5, 9, 40}) {
            text.append(RustCollections.heap(count, 7)).append(' ').append(RustCollections.heap(count, 13)).append('\n');
            for (int second : new int[] {0, 1, 4, 30}) {
                for (long reserve : new long[] {0, 3, 50, -1}) {
                    text.append(guard(() -> RustCollections.merge(count, second, reserve))).append(' ');
                }
                text.append('\n');
            }
        }
        text.append(RustCollections.heapBytes((char) 65535, (char) 2)).append(' ').append(RustCollections.heapBytes((char) 1, (char) 2)).append('\n');
        for (int count : new int[] {0, 1, 3, 4, 7, 8, 14, 15, 29, 60}) {
            for (long reserve : new long[] {0, 3, 14, 15, 100}) {
                text.append(RustCollections.set(count, reserve)).append(' ');
            }
            text.append(guard(() -> RustCollections.set(count, -1))).append('\n');
            for (int second : new int[] {0, 1, 3, 8}) {
                text.append(RustCollections.compare(count, second)).append(' ');
            }
            text.append('\n');
        }
        for (int count : new int[] {0, 1, 2, 5, 12, 19, 40}) {
            for (int at : new int[] {-9, 0, 3, 9, 20}) {
                text.append(RustCollections.ordered(count, at)).append(' ');
            }
            for (long at : new long[] {0, 1, 3, 7, 50}) {
                text.append(guardDouble(count, at)).append(' ');
            }
            text.append('\n');
        }
        text.append(RustCollections.orderedBytes((byte) -1, (byte) 2)).append('\n');
        System.out.print(text);
        System.out.flush();
    }

    private static String guardDouble(int count, long at) {
        try {
            return String.valueOf(RustCollections.list(count, at));
        } catch (Panic panic) {
            return "panic";
        }
    }

    private static String guard(LongSupplier body) {
        try {
            return String.valueOf(body.getAsLong());
        } catch (Panic panic) {
            return "panic";
        }
    }
}
