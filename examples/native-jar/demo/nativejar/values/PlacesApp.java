package demo.nativejar.values;

/** Runs {@link Places} for several sizes, the empty one included. */
public final class PlacesApp {
    private PlacesApp() {}

    public static void main(String[] args) {
        for (int count : new int[] {0, 1, 2, 3, 5, 8, 33}) {
            System.out.println(count + " " + Places.doubled(count) + " " + Places.halves(count) + " " + Places.ends(count)
                    + " " + Places.queues(count) + " " + Places.maps(count) + " " + Places.running(count, 60) + " " + Places.slots(count));
        }
    }
}
