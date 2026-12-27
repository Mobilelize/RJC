package demo.shop.math;

/** Another package: native code and ordinary Java both call it. */
public final class Rounding {
    private Rounding() {}

    public static long half(long value, long unit) {
        return Math.floorDiv(value + unit / 2, unit);
    }
}
