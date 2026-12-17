package demo.nativejar.values;

import dev.rjc.rust.Panic;

/** Runs {@link LockForms}. */
public final class LockFormsApp {
    private LockFormsApp() {}

    public static void main(String[] args) {
        for (int value : new int[] {0, 1, 2, 5, 12}) {
            String twice;
            try {
                twice = String.valueOf(LockForms.twice(value));
            } catch (Panic panic) {
                twice = "panic";
            }
            System.out.println(LockForms.locked(value) + " " + LockForms.shared(value) + " " + LockForms.poisoned(value)
                    + " " + LockForms.readers(value) + " " + twice);
        }
    }
}
