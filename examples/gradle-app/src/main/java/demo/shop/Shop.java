package demo.shop;

import demo.shop.math.Rounding;
import dev.rjc.rust.primitive.slice.SliceI32;

/** Ordinary Java on the JVM. */
public final class Shop {
    private Shop() {}

    public static void main(String[] arguments) {
        System.out.println(receipt());
    }

    static String receipt() {
        StringBuilder text = new StringBuilder();
        long total = Prices.total(SliceI32.of(1999, 501, 250), 10);
        text.append(Prices.label("Total", total)).append('\n');
        text.append(Prices.line(250, 3)).append('\n');
        text.append(Checkout.pay(total, new Percent(50))).append(' ').append(Checkout.pay(total, new Fixed(100))).append('\n');
        try (Stock stock = new Stock(5)) {
            text.append(stock.take(3)).append(' ').append(stock.take(3)).append(' ').append(stock.left()).append('\n');
        }
        return text.append(Rounding.half(7, 2)).append(' ').append(Barcode.checkDigit("400638133393")).toString();
    }
}
