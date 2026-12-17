package demo.nativejar.collections;

import dev.rjc.rust.Panic;

/** Runs {@link Collected}; the texts are printed as code points, so the console's encoding does not matter. */
public final class CollectedApp {
    private CollectedApp() {}

    private static String points(String text) {
        StringBuilder points = new StringBuilder();
        text.codePoints().forEach(point -> points.append(Integer.toHexString(point)).append(' '));
        return points.toString();
    }

    public static void main(String[] args) {
        for (int count : new int[] {0, 1, 2, 5, 8, 23, 100}) {
            System.out.println(count + " " + Collected.deques(count, 3) + " " + Collected.deques(count, -2) + " " + Collected.others(count));
            for (int taken : new int[] {0, 1, 3, 12, 60, 101}) {
                System.out.println(count + " " + taken + " " + Collected.kept(count, taken) + " " + Collected.vectors(count, taken));
            }
        }
        for (int count : new int[] {0, 1, 2, 7}) {
            System.out.println(points(Collected.chars(count, 0x7E)) + "| " + points(Collected.texts(count, "b\u00E9")) + "| " + points(Collected.drained("a\u20ACbc\uD83D\uDE00d", count)));
        }
        System.out.println(Collected.errors(2, 2) + " " + Collected.errors(2, 3));
        try {
            System.out.println(points(Collected.chars(3, 0xD7FE)));
        } catch (Panic panic) {
            System.out.println("Panic");
        }
    }
}
