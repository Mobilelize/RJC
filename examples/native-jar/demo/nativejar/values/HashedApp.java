package demo.nativejar.values;

/** Runs {@link Hashed}. */
public final class HashedApp {
    private HashedApp() {}

    public static void main(String[] args) {
        for (int x : new int[] {0, 1, 2, 7, 20}) System.out.println(x + " " + Hashed.values(x, "caf\u00e9 " + x) + " " + Hashed.random(x) + " " + Hashed.around(x));
    }
}
