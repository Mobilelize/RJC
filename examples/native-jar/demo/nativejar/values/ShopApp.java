package demo.nativejar.values;

import dev.rjc.runtime.bridge.SharedArray;
import java.util.Arrays;
import java.util.function.Supplier;

/** Runs {@link Shop}, failures included. */
public final class ShopApp {
    private ShopApp() {}

    private static void show(Supplier<Object> call) {
        String text;
        try {
            text = String.valueOf(call.get());
        } catch (IllegalArgumentException | IndexOutOfBoundsException | NullPointerException failure) {
            text = failure instanceof IllegalArgumentException ? failure.toString() : failure.getClass().getSimpleName().replaceAll("String|Array", "");
        }
        StringBuilder ascii = new StringBuilder();
        for (char unit : text.toCharArray()) ascii.append(unit < 128 ? String.valueOf(unit) : "\\u" + Integer.toHexString(unit));
        System.out.println(ascii);
    }

    public static void main(String[] args) {
        try (Shop shop = new Shop(5); SharedArray<Integer> weights = SharedArray.of(Integer.class, 1)) {
            show(() -> shop.sell(new Shop.Sale(new Shop.Item("tea", 4), "ann \u00e9\ud83d\ude00", 1L << 33)));
            show(() -> shop.sell(new Shop.Sale(new Shop.Item("", 9), "bob", -1)));
            show(() -> shop.at(0) + " " + shop.at(1).equals(new Shop.Sale(new Shop.Item("", 9), "bob", -1)));
            show(() -> Arrays.toString(shop.all()) + shop.sum(new Shop.Item("tea", 4), 10) + shop.best(weights));
            shop.note(new Shop.Item("four", 1), weights);
            show(() -> weights.get(0));
            show(() -> shop.sell(new Shop.Sale(new Shop.Item("bad", -1), "x", 0)));
            show(() -> shop.at(9));
            show(() -> shop.sell(null));
        }
        Shop.Item tea = new Shop.Item("tea", 2);
        for (int n = 0; n < 5; n++) {
            int count = n;
            show(() -> Shop.turn(new Shop.Large(new Shop.Small("\u4e2d" + count, count > 1, (byte) -3, (short) 700, 'q'), 1.5, -0.0f, 1L << 40, Shop.Kind.RED, ""), count));
            show(() -> Arrays.toString(Shop.items(tea, count)));
            show(() -> Shop.cut(new Shop.Item(count == 2 ? "" : "abc", count), new int[] {7, 8, 9}));
            show(() -> Shop.order(tea, new Shop.Item("te" + (char) ('a' + count), 1)));
        }
        show(() -> Arrays.deepToString(Shop.rows(tea, new Shop.Item("", 0))));
        StringBuilder large = new StringBuilder();
        for (int i = 0; i < 100000; i++) large.append((char) ('a' + i % 26));
        show(() -> Shop.items(new Shop.Item(large.toString(), 1), 2)[1].name().hashCode());
    }
}
