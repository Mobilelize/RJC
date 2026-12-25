package demo.nativejar.arrays;

/** Runs {@link Patterns}; it prints whole numbers only, whose text is the same on every Java version. */
public final class PatternsApp {
    private PatternsApp() {}

    public static void main(String[] args) {
        for (int x : new int[] {-1, 0, 1, 2, 3, 7, 50, 200}) {
            System.out.println(x + " " + Patterns.apart(x) + " " + Patterns.rounds(x) + " " + Patterns.chosen(x));
        }
    }
}
