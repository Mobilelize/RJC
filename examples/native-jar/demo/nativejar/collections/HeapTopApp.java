package demo.nativejar.collections;

/** Runs {@link HeapTop} for empty, small and larger heaps. */
public final class HeapTopApp {
    private HeapTopApp() {}

    public static void main(String[] args) {
        for (int count : new int[] {0, 1, 2, 3, 4, 7, 8, 20, 64}) {
            for (int seed = 0; seed < 5; seed++) {
                for (int limit : new int[] {-9, 0, 6, 13, 20}) {
                    System.out.println(count + " " + seed + " " + limit + " " + HeapTop.lower(count, seed, limit) + " "
                            + HeapTop.take(count, seed, limit) + " " + HeapTop.unsigned(count, seed, limit * 11));
                }
            }
        }
    }
}
