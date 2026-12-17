package demo.nativejar.iterators;

import dev.rjc.rust.Panic;

/** Runs {@link FunctionSources}. */
public final class FunctionSourcesApp {
    private FunctionSourcesApp() {}

    public static void main(String[] args) {
        for (int count : new int[] {0, 1, 5, 30}) {
            for (int other = -4; other < 12; other++) {
                System.out.println(count + " " + other + " " + FunctionSources.popped(count, other) + " " + FunctionSources.stepped(other, count)
                        + " " + FunctionSources.powers(other, 3, count * 100) + " " + FunctionSources.ends(other, count, Math.abs(other) % 3));
            }
        }
        for (int divisor = -2; divisor < 3; divisor++) {
            try {
                System.out.println(FunctionSources.once(41, divisor));
            } catch (Panic | ArithmeticException refused) {
                System.out.println(refused.getClass().getSimpleName());
            }
        }
    }
}
