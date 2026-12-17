package demo.nativejar.values;

/** Runs {@link OnceForms}. */
public final class OnceFormsApp {
    private OnceFormsApp() {}

    public static void main(String[] args) {
        for (int value : new int[] {0, 1, 2, 5, 12}) {
            String failing;
            try {
                failing = String.valueOf(OnceForms.failing(value));
            } catch (ArithmeticException zero) {
                failing = "by zero";
            }
            System.out.println(OnceForms.written(value) + " " + OnceForms.made(value) + " " + OnceForms.owned(value)
                    + " " + OnceForms.list(value) + " " + OnceForms.counted(value) + " " + failing);
        }
    }
}
