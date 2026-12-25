package demo.bench;
/** Times {@link ArrayFields}: the best call in two seconds. */
public final class ArrayFieldsApp {
    interface Work { double run(); }
    static void time(String name, Work work) {
        double best = 1e18, value = 0;
        long end = System.nanoTime() + 2_000_000_000L;
        while (System.nanoTime() < end) { long t = System.nanoTime(); value = work.run(); best = Math.min(best, System.nanoTime() - t); }
        System.out.printf(java.util.Locale.ROOT, "%s %.1f us  %s%n", name, best / 1000, value);
    }
    public static void main(String[] x) {
        try (ArrayFields k = new ArrayFields(4096, 200)) {
            time("wave", () -> k.wave(100)); time("multiply", k::multiply); time("rows", k::rows);
        }
    }
}
