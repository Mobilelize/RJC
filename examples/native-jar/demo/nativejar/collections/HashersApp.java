package demo.nativejar.collections;

/** Runs {@link Hashers}. */
public final class HashersApp {
    private HashersApp() {}

    public static void main(String[] args) {
        for (int x : new int[] {0, 1, 2, 5, 40, 3000}) {
            System.out.println(x + " " + Hashers.maps(x) + " " + Hashers.sets(x) + " " + Hashers.keys(x) + " " + Hashers.kept(x));
        }
    }
}
