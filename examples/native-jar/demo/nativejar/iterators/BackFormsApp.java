package demo.nativejar.iterators;

/** Runs {@link BackForms}. */
public final class BackFormsApp {
    private BackFormsApp() {}

    public static void main(String[] args) {
        for (int count : new int[] {0, 1, 2, 3, 6, 11, 40}) {
            System.out.println(count + " " + BackForms.reversed(count, 3) + " " + BackForms.ends(count) + " " + BackForms.lastAbove(count, 4) + " " + BackForms.joined(count));
        }
    }
}
