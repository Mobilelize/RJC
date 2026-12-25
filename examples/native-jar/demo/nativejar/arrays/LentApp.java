package demo.nativejar.arrays;

/** Runs {@link Lent} for edge sizes, the failures included. */
public final class LentApp {
    private LentApp() {}

    public static void main(String[] args) {
        for (int size : new int[] {-1, 0, 1, 2, 5, 33, 500}) {
            System.out.println(size + " " + shown(() -> Lent.arrays(size, 4)) + " " + shown(() -> Lent.shorter(size)) + " " + shown(() -> Lent.small(size))
                    + " " + shown(() -> Lent.rows(Math.min(size, 40), 1)) + " " + shown(() -> Lent.rows(Math.min(size, 40), 0))
                    + " " + shown(() -> Lent.records(size)) + " " + shown(() -> Lent.collections(size)));
        }
    }

    private static String shown(java.util.function.Supplier<Object> call) {
        try {
            return String.valueOf(call.get());
        } catch (RuntimeException failure) {
            return failure.getClass().getSimpleName();
        }
    }
}
