package demo.nativejar.values;

/** Runs {@link Compared}. */
public final class ComparedApp {
    private ComparedApp() {}

    public static void main(String[] args) {
        int[] all = {0, 1, 3, -5, 200};
        for (int x : all) {
            System.out.println(x + " " + Compared.copies(x));
            for (int y : all) System.out.println(x + " " + y + " " + Compared.order(x, y) + " " + Compared.options(x, y) + (x >= 0 && y >= 0 && x < 9 ? " " + Compared.others(x, y) : ""));
        }
    }
}
