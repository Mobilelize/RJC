package demo.nativejar.collections;

/** Runs {@link MapsOfValues}. */
public final class MapsOfValuesApp {
    private MapsOfValuesApp() {}

    public static void main(String[] args) {
        for (int x : new int[] {0, 1, 2, 5, 12, 40}) {
            System.out.println(x + " " + MapsOfValues.grouped(x, 3) + " " + MapsOfValues.changed(x) + " " + MapsOfValues.walked(x) + " " + MapsOfValues.sets(x) + " " + MapsOfValues.read(x));
        }
    }
}
