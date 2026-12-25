package demo.nativejar.values;

/** Runs {@link Switches} for the values that its cases name and those beside them. */
public final class SwitchesApp {
    private SwitchesApp() {}

    public static void main(String[] args) {
        for (int x : new int[] {-129, -6, -5, -2, -1, 0, 1, 2, 3, 4, 7, 8, 40, 41, 51, 97, 98, 99, 127, 255, 65535, 65536 + 97, Integer.MIN_VALUE}) {
            System.out.println(x + " " + Switches.falling(x) + " " + Switches.loops(x) + " " + shown(() -> Switches.valued(x)) + " " + Switches.small(x)
                    + " " + Switches.order(x, 3) + " " + Switches.name(x) + " " + shown(() -> Switches.element(x, x)) + " " + shown(() -> Switches.element(-1, x)));
        }
        for (String word : new String[] {"Aa", "BB", "AaBB", "", "C#", "Bb", "\uD83D\uDE00 \u00e9\n", "\uD83D\uDE00", "aa", null}) {
            System.out.println(shown(() -> Switches.word(word)));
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
