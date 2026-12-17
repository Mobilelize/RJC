package demo.nativejar.iterators;

import dev.rjc.rust.Panic;

/** Runs {@link TryFolds}. */
public final class TryFoldsApp {
    private TryFoldsApp() {}

    public static void main(String[] args) {
        for (int count : new int[] {0, 1, 2, 3, 5, 8, 13, 100}) {
            System.out.println(count + " " + TryFolds.peeked(count) + " " + TryFolds.parse(count * 977) + " " + TryFolds.atomics(count));
            for (int at : new int[] {-2, 0, 1, 4, 10, 19}) {
                System.out.println(count + " " + at + " " + TryFolds.checkedSum(count, at) + " " + TryFolds.stopped(count, at) + " " + TryFolds.each(count, at));
            }
        }
        for (int letter : new int[] {'a', 'Z', '[', 0, 200, 0xe9, 0x1F600, 0xD800, -1}) {
            String made;
            try {
                made = String.valueOf(TryFolds.ascii(letter));
            } catch (Panic panic) {
                made = "Panic";
            }
            System.out.println(letter + " " + made);
        }
    }
}
