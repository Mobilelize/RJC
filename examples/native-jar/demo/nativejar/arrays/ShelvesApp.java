package demo.nativejar.arrays;

/** Runs {@link Shelves} for edge sizes, the failures included. */
public final class ShelvesApp {
    private ShelvesApp() {}

    public static void main(String[] args) {
        for (int x : new int[] {-1, 0, 1, 2, 3, 7, 50}) {
            System.out.println(x + " " + shown(() -> Shelves.order(x, 2))
                    + " " + shown(() -> Shelves.shelves(10, x)) + " " + shown(() -> Shelves.shelves(x, 4)) + " " + shown(() -> Shelves.given(x))
                    + " " + shown(() -> Shelves.texts(x)));
        }
    }

    private static String shown(java.util.function.Supplier<Object> call) {
        try {
            return String.valueOf(call.get());
        } catch (RuntimeException failure) {
            return failure.getClass().getSimpleName() + " " + failure.getMessage();
        }
    }
}
