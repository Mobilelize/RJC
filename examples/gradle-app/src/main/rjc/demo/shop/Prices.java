package demo.shop;

import demo.shop.math.Rounding;

/** Native code: every public static method is called from ordinary Java as it is. */
public final class Prices {
    private Prices() {}

    public static long total(int[] cents, int percentOff) {
        long sum = 0;
        for (int one : cents) sum += one;
        return Rounding.half(sum * (100 - percentOff), 100);
    }

    public static Line line(int price, int count) {
        return new Line(price, count, (long) price * count);
    }

    public static String label(String name, long cents) {
        return name + ": " + cents / 100 + "." + cents % 100 / 10 + cents % 10;
    }
}
