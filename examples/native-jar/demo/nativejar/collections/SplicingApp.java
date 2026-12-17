package demo.nativejar.collections;

/** Runs {@link Splicing} for empty, whole, growing, shrinking and impossible ranges. */
public final class SplicingApp {
    private SplicingApp() {}

    public static void main(String[] args) {
        for (int count : new int[] {0, 1, 4, 5, 9}) {
            for (int start = 0; start <= count + 1; start++) {
                for (int end = start == 0 ? 0 : start - 1; end <= count + 1; end++) {
                    for (int fresh : new int[] {0, 1, 2, 3, 20}) {
                        int from = start, to = end;
                        System.out.println(count + " " + start + " " + end + " " + fresh + " "
                                + shown(() -> Splicing.replace(count, from, to, fresh)));
                    }
                }
            }
            for (int start = 0; start < count; start++) {
                for (int keep = 0; keep < 6; keep++) System.out.println(Splicing.filtered(count, start, keep));
                System.out.println(start == 0 ? 0 : Splicing.kinds(count, start));
            }
        }
        for (int zero = -1; zero < 5; zero++) {
            int at = zero;
            System.out.println(shown(() -> Splicing.failing(5, at)));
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
