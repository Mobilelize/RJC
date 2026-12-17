package demo.nativejar.values;

/** Runs {@link BoxForms}. */
public final class BoxFormsApp {
    private BoxFormsApp() {}

    public static void main(String[] args) {
        for (int value : new int[] {0, 1, 2, 5, 12}) {
            System.out.println(BoxForms.boxed(value) + " " + BoxForms.list(value) + " " + BoxForms.counted(value)
                    + " " + BoxForms.polled(value) + " " + BoxForms.results(value));
        }
    }
}
