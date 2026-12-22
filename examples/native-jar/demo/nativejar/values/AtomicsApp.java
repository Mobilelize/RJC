package demo.nativejar.values;

import dev.rjc.rust.Panic;

/** Runs {@link Atomics}. */
public final class AtomicsApp {
    private AtomicsApp() {}

    public static void main(String[] args) {
        for (int first : new int[] {Integer.MIN_VALUE, -1, 0, 7, 255, Integer.MAX_VALUE}) {
            for (int step : new int[] {-3, 0, 7, 1 << 30}) {
                System.out.println(first + " " + step + " " + Atomics.integers(first, step, 5) + " " + Atomics.exchanges(first, step, 100));
            }
        }
        for (int count = 0; count < 9; count++) System.out.println(Atomics.flags(true, count) + " " + Atomics.flags(false, count) + " " + Atomics.summed(count));
        System.out.println(Atomics.refused(5, false));
        try {
            System.out.println(Atomics.refused(5, true));
        } catch (Panic panic) {
            System.out.println("Panic");
        }
    }
}
