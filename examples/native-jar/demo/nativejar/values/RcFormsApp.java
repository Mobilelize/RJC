package demo.nativejar.values;

/** Runs {@link RcForms}. */
public final class RcFormsApp {
    private RcFormsApp() {}

    public static void main(String[] args) {
        for (int value : new int[] {0, 1, 5, 12}) {
            System.out.println(RcForms.shared(value) + " " + RcForms.counts(value) + " " + RcForms.written(value)
                    + " " + RcForms.taken(value) + " " + RcForms.lent(value) + " " + RcForms.cyclic(value) + " " + RcForms.list(value));
        }
    }
}
