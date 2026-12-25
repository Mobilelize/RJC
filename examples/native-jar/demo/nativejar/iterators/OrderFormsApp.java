package demo.nativejar.iterators;

/** Runs {@link OrderForms}. */
public final class OrderFormsApp {
    private OrderFormsApp() {}

    public static void main(String[] args) {
        for (int seed : new int[] {1, 3, 1000, -7, 2147}) {
            for (int count : new int[] {0, 1, 2, 5}) System.out.println(seed + " " + count + " " + OrderForms.unsigned(seed, count)
                    + " " + OrderForms.counted(seed, count));
            System.out.println(seed + " " + OrderForms.keys(seed));
        }
        for (double x : new double[] {0.5, 1.0, 2.0, 3.0, Double.NaN}) System.out.println(x + " " + OrderForms.floats(x));
        for (int count : new int[] {0, 1, 4, 9}) System.out.println(count + " " + OrderForms.mapped(count));
    }
}
