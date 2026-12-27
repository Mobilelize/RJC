package demo.shop;

import demo.shop.math.Rounding;
import dev.rjc.rust.primitive.slice.SliceI32;

/** Native code: every public static method is called from ordinary Java as it is. */
public final class Prices {
    private Prices() {}

    public static long total(SliceI32 cents, int percentOff) {
        long sum = cents.iter().fold(0L, (all, one) -> all + one);
        return Rounding.half(sum * (100 - percentOff), 100);
    }

    public static Line line(int price, int count) {
        return new Line(price, count, (long) price * count);
    }

    public static String label(String name, long cents) {
        return name + ": " + cents / 100 + "." + cents % 100 / 10 + cents % 10;
    }
}
