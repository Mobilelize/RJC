package demo.nativejar.collections;

/** Runs {@link KeySearch} for keys that are there, between two elements, before, after, and for empty collections. */
public final class KeySearchApp {
    private KeySearchApp() {}

    public static void main(String[] args) {
        for (int count : new int[] {0, 1, 2, 7, 8, 12}) {
            for (int wanted = -1; wanted < 14; wanted++) {
                System.out.println(count + " " + wanted + " " + KeySearch.slice(count, wanted) + " " + KeySearch.unsigned(count, wanted) + " "
                        + KeySearch.deque(count, wanted));
            }
        }
        for (int zero = -1; zero < 9; zero++) {
            int at = zero;
            System.out.println(shown(() -> KeySearch.failing(8, at)));
        }
        for (int divisor : new int[] {0, 5, 20}) {
            for (int left = 1; left < 4; left++) {
                int given = left;
                System.out.println(divisor + " " + left + " " + shown(() -> KeySearch.lazy(given, 2, divisor)));
            }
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
