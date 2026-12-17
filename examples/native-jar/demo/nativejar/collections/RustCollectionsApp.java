package demo.nativejar.collections;

import dev.rjc.rust.Panic;
import java.util.function.LongSupplier;

/** Prints the results of RustCollections (VecDeque, BinaryHeap, HashSet, BTreeSet, LinkedList, HashMap and BTreeMap); the test compares a plain Java run with the native run. */
public final class RustCollectionsApp {
    private RustCollectionsApp() {}

    public static void main(String[] args) {
        var text = new StringBuilder();
        for (int count : new int[] {0, 1, 2, 3, 4, 5, 9, 100}) {
            text.append(RustCollections.pushAndPop(count, 7)).append('\n');
            text.append(RustCollections.consumeMapProjections(count)).append('\n');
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
        text.append(RustCollections.disjointMutableChunks()).append('\n');
        for (int count : new int[] {0, 1, 2, 5, 11}) {
            for (int size : new int[] {0, 1, 2, 3}) {
                text.append(guard(() -> RustCollections.equalViews(count, size))).append(' ');
                for (int which = 0; which < 11; which++) {
                    int kind = which;
                    text.append(guard(() -> RustCollections.mutableSliceParts(count, size, kind))).append(' ');
                }
                text.append('\n');
            }
        }
        for (int count : new int[] {0, 1, 3, 8, 20}) {
            for (int seed : new int[] {1, 2, 5}) {
                text.append(guard(() -> RustCollections.entries(count, seed))).append(' ');
                text.append(guard(() -> RustCollections.sliceClosures(count, seed))).append(' ');
                text.append(guard(() -> RustCollections.entryClosures(count, seed))).append(' ');
                text.append(guard(() -> RustCollections.collectionClosures(count, seed))).append(' ');
                text.append(guard(() -> RustCollections.extractClosures(count, seed))).append(' ');
            }
        }
        text.append('\n');
        for (int a : new int[] {-3, 0, 4}) {
            for (int b : new int[] {-2, 0, 5}) {
                text.append(RustCollections.optionShapes(a, b)).append(' ');
                text.append(guard(() -> RustCollections.optionClosures(a, b))).append(' ');
            }
        }
        text.append('\n');
        for (int count : new int[] {0, 1, 2, 5, 9}) {
            for (int probe : new int[] {-10, -4, -3, 2, 5, 20}) {
                for (int cut : new int[] {0, 1, 3, 9}) {
                    text.append(RustCollections.sliceParts(count, probe, cut)).append(' ');
                }
            }
            for (int size : new int[] {0, 1, 2, 3, 7}) {
                for (int which = 0; which < 5; which++) {
                    final int chosen = which;
                    text.append(guard(() -> RustCollections.sliceChunks(count, size, chosen))).append(' ');
                }
            }
            for (int seed : new int[] {1, 2, 3}) {
                for (int which = 0; which < 7; which++) {
                    final int chosen = which;
                    text.append(guard(() -> RustCollections.sliceSplits(count, seed, chosen))).append(' ');
                }
            }
            text.append('\n');
        }
        for (int count : new int[] {0, 1, 3, 4, 7, 8, 14, 15, 29, 60}) {
            for (long reserve : new long[] {0, 3, 14, 15, 100}) {
                text.append(RustCollections.map(count, reserve)).append(' ');
            }
            text.append(guard(() -> RustCollections.map(count, -1))).append(' ');
            for (int at : new int[] {-9, 0, 3, 20}) {
                text.append(RustCollections.orderedMap(count, at)).append(' ');
            }
            text.append('\n');
        }
        for (long additional : new long[] {0, 1, 5, 30, 1L << 60, 1L << 62, -1}) {
            text.append(RustCollections.tryReserve(additional)).append(' ');
        }
        text.append('\n');
        for (int count : new int[] {0, 1, 4, 9}) {
            for (int startKind = 0; startKind < 3; startKind++) {
                for (int endKind = 0; endKind < 3; endKind++) {
                    for (long[] ends : new long[][] {{0, 0}, {0, 3}, {1, 2}, {2, 1}, {3, 9}, {-1, 2}, {0, -1}}) {
                        int a = startKind, b = endKind;
                        text.append(guard(() -> RustCollections.within(count, a, ends[0], b, ends[1]))).append(' ');
                    }
                }
            }
            text.append('\n');
        }
        for (int count : new int[] {0, 1, 2, 5, 9, 30}) {
            text.append(RustCollections.iterate(count)).append(' ').append(RustCollections.iterateMaps(count)).append(' ')
                    .append(RustCollections.drains(count)).append(' ').append(RustCollections.consume(count)).append(' ');
        }
        text.append('\n');
        for (int count : new int[] {0, 1, 4, 9}) {
            for (int startKind = 0; startKind < 3; startKind++) {
                for (int endKind = 0; endKind < 3; endKind++) {
                    for (long[] ends : new long[][] {{0, 0}, {0, 3}, {1, 2}, {2, 1}, {3, 9}, {-1, 2}, {0, -1}}) {
                        int a = startKind, b = endKind;
                        text.append(guard(() -> RustCollections.ranges(count, a, ends[0], b, ends[1]))).append(' ');
                        text.append(guard(() -> RustCollections.drainText(count, a, ends[0], b, ends[1]))).append(' ');
                        text.append(guard(() -> RustCollections.helpers(count, a, ends[0], b, ends[1]))).append(' ');
                        for (int which = 0; which < 3; which++) {
                            int w = which;
                            text.append(guard(() -> RustCollections.replaceText(count, a, ends[0], b, ends[1], w))).append(' ');
                        }
                    }
                }
            }
            text.append('\n');
        }
        for (int count : new int[] {0, 1, 2, 5, 12, 40}) {
            for (int seed = 0; seed < 5; seed++) {
                text.append(RustCollections.utf16(count, seed)).append(' ');
                text.append(RustCollections.utf8(count, seed)).append(' ');
            }
        }
        text.append('\n');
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
        } catch (ArithmeticException fault) {
            return "fault:" + fault.getMessage();
        }
    }
}
