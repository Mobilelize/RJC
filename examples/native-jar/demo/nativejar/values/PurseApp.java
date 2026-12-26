package demo.nativejar.values;

/** Runs {@link Purse}: an object lives on after a method of it has thrown, and none is made when its constructor throws. */
public final class PurseApp {
    private PurseApp() {}

    public static void main(String[] args) {
        for (int kinds : new int[] {-2, 0, 3}) {
            for (long total : new long[] {-5, 0, 10}) {
                try (Purse purse = new Purse(kinds, total)) {
                    for (long amount : new long[] {4, 7, -1, 6, 0}) {
                        try {
                            System.out.println(purse.take(amount));
                        } catch (RuntimeException failure) {
                            System.out.println(failure);
                        }
                    }
                    System.out.println(purse.calls());
                } catch (RuntimeException failure) {
                    System.out.println(failure);
                }
            }
        }
    }
}
