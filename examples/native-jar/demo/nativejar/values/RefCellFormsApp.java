package demo.nativejar.values;

import dev.rjc.rust.Panic;

/** Runs {@link RefCellForms}. */
public final class RefCellFormsApp {
    private RefCellFormsApp() {}

    public static void main(String[] args) {
        for (int value : new int[] {0, 1, 2, 5, 12}) {
            String refused;
            try {
                refused = "reads " + RefCellForms.refused(value);
            } catch (Panic panic) {
                refused = "panic";
            }
            System.out.println(RefCellForms.sum(value) + " " + RefCellForms.states(value) + " " + RefCellForms.shared(value)
                    + " " + RefCellForms.calls(value) + " " + refused);
        }
    }
}
