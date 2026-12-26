package demo.market;

import dev.rjc.rust.Panic;
import dev.rjc.rust.RustException;
import dev.rjc.rust.primitive.Tuple2;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;

/** Calls the methods of Rust types on Java's records, enums and sealed interfaces. */
public final class MarketApp {
    private MarketApp() {}

    public static void main(String[] args) {
        Basket basket = Basket.of("Zoë").add("bread", new Money(3)).add("apples", new Money(40));
        System.out.println(basket.owner() + " " + basket.prices() + " " + basket.total() + " " + Arrays.toString(basket.corner()));
        System.out.println(basket.pick(new Fruit[] {Fruit.APPLE, Fruit.APPLE}).counts() + " " + Market.basketOwner(basket) + " " + Fruit.APPLE.other());
        Tuple2<Basket, dev.rjc.rust.core.option.Option<Money>> taken = basket.take("bread");
        System.out.println(taken._0().prices() + " " + taken._1() + " " + basket.prices().size());

        Payment small = new Payment.Card("12", 10), half = new Payment.Split(small, new Payment.Cash());
        System.out.println(basket.pay(new Payment.Money(new Money(43))).prices() + " " + half.covers(new Money(20)) + " " + Payment.card("7"));
        fails(() -> basket.pay(half));
        for (Payment part : half.parts()) System.out.println(part instanceof Payment.Card card ? "card " + card.number() : part.toString());

        Point point = new Point(3, 4);
        System.out.println(point.length() + " " + point.doubled().length() + " " + Point.middle(new Point[] {point, new Point(5, 0)}));
        System.out.println(Market.words("b a b") + " " + Market.sum(Collections.singletonMap("x", 5)) + " "
                + Market.shared(new HashSet<>(Arrays.asList(1L, 2L)), new HashSet<>(Arrays.asList(2L, 3L))));
        System.out.println(Market.bounds(new double[] {2, 1, 5}) + " " + Market.bounds(new double[0]));
        System.out.println(Market.turned(new Tuple2<>("t", Fruit.RED_PLUM), new int[] {1, 2, 3})._0() + " "
                + Arrays.toString(Market.turned(new Tuple2<>("t", Fruit.APPLE), new int[] {1, 2, 3})._2()));
        fails(() -> Market.turned(new Tuple2<>("t", Fruit.APPLE), new int[2]));
        fails(() -> new Payment.Split(small, null).covers(new Money(1)));
    }

    private static void fails(Runnable call) {
        try {
            call.run();
            System.out.println("no failure");
        } catch (Panic | RustException | IllegalArgumentException | NullPointerException failure) {
            System.out.println(failure.getClass().getSimpleName() + ": " + failure.getMessage());
        }
    }
}
