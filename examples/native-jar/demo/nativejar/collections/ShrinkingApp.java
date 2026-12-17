package demo.nativejar.collections;

/** Runs {@link Shrinking} for collections with and without spare room; -1 is Rust's largest usize. */
public final class ShrinkingApp {
    private ShrinkingApp() {}

    public static void main(String[] args) {
        long[] least = {0, 1, 5, 7, 12, 40, 1000, -1};
        for (long to : least) {
            for (int count : new int[] {0, 1, 5, 9}) {
                System.out.println(to + " " + count + " " + Shrinking.vector(12, count, to) + " " + Shrinking.heap(count, to) + " "
                        + Shrinking.text(count, to) + " " + Shrinking.tables(100, count, to) + " " + Shrinking.tables(3, count, to));
                for (int turned = 0; turned < 12; turned++) System.out.print(Shrinking.deque(12, turned, count, to) + " ");
                System.out.println();
            }
        }
        for (int count : new int[] {0, 1, 4, 100}) System.out.println(Shrinking.emptied(count));
        for (int kept : new int[] {0, 1, 3, 100, 800, 1000}) System.out.println(kept + " " + Shrinking.removed(1000, kept));
    }
}
