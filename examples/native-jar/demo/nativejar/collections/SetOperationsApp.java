package demo.nativejar.collections;

/** Runs {@link SetOperations} for sets that overlap, meet at one element, contain each other, are apart or empty. */
public final class SetOperationsApp {
    private SetOperationsApp() {}

    public static void main(String[] args) {
        // start, end, step of both sets; the last two lie so far apart in size that Rust searches instead of merging
        int[][] pairs = {{0, 20, 2, 0, 20, 3}, {0, 10, 1, 9, 20, 1}, {9, 20, 1, 0, 10, 1}, {0, 5, 1, 10, 15, 1}, {10, 15, 1, 0, 5, 1},
                {0, 0, 1, 0, 5, 1}, {0, 5, 1, 0, 0, 1}, {0, 0, 1, 0, 0, 1}, {0, 9, 1, 0, 9, 1}, {0, 200, 1, 50, 60, 7}, {50, 60, 7, 0, 200, 1}};
        for (int[] p : pairs) System.out.println(SetOperations.ordered(p[0], p[1], p[2], p[3], p[4], p[5]));
        for (int count : new int[] {0, 1, 10, 60, 200}) {
            System.out.println(count + " " + SetOperations.bytes(count, 1) + " " + SetOperations.bytes(count, 0) + " " + SetOperations.chained(count)
                    + " " + SetOperations.hashed(count, 30, 5) + " " + SetOperations.hashed(30, count, 0)
                    + " " + SetOperations.reading(count) + " " + (count == 0 ? 0 : SetOperations.iterators(count)));
        }
        System.out.println(SetOperations.unsigned(-1, 5) + " " + SetOperations.unsigned(7, Integer.MIN_VALUE) + " " + SetOperations.unsigned(3, 3));
    }
}
