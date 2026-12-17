package demo.nativejar.iterators;

/** Runs {@link IterForms}. */
public final class IterFormsApp {
    private IterFormsApp() {}

    public static void main(String[] args) {
        for (int count = 0; count < 14; count++) {
            System.out.println(IterForms.lent(count));
            for (int other : new int[] {0, 1, 3, 9}) {
                System.out.println(count + " " + other + " " + IterForms.parts(count, other, 6) + " " + IterForms.flat(count, other)
                        + " " + IterForms.sums(count, other));
            }
        }
    }
}
