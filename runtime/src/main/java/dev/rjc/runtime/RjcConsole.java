package dev.rjc.runtime;

/** Small explicit output boundary available to the strict Java subset. */
public final class RjcConsole {
    private RjcConsole() {}

    /** Writes one integer to the process standard output. */
    public static void printInt(int value) {
        System.out.println(value);
    }
}
