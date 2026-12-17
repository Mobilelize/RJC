package demo.nativejar.collections;

/** Runs {@link HeapVectors} for empty, small and larger heaps. */
public final class HeapVectorsApp {
    private HeapVectorsApp() {}

    public static void main(String[] args) {
        for (int count : new int[] {0, 1, 2, 3, 4, 5, 8, 9, 17, 100}) {
            for (int seed = 0; seed < 6; seed++) {
                System.out.println(count + " " + seed + " " + HeapVectors.unsorted(count, seed) + " " + HeapVectors.sorted(count, seed)
                        + " " + HeapVectors.unsigned(count, seed) + " " + HeapVectors.largest(count, 4, seed));
            }
        }
    }
}
