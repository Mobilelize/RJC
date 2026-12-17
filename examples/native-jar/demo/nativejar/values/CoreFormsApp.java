package demo.nativejar.values;

/** Runs {@link CoreForms}. */
public final class CoreFormsApp {
    private CoreFormsApp() {}

    public static void main(String[] args) {
        for (int count : new int[] {0, 1, 2, 3, 5, 8, 13, 100}) {
            System.out.println(count + " " + CoreForms.shared(count));
            for (int at : new int[] {-9, -5, 0, 4, 10, 99}) {
                System.out.println(count + " " + at + " " + CoreForms.search(count, at) + " " + CoreForms.once(count, at)
                        + " " + CoreForms.moved(count, at) + " " + CoreForms.compared(count, at));
            }
        }
    }
}
