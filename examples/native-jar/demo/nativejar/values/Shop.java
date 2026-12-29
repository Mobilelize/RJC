package demo.nativejar.values;

import dev.rjc.runtime.NativeObject;
import dev.rjc.runtime.bridge.SharedArray;
import java.util.ArrayList;
import java.util.List;

/** A native object, and static methods, that Java gives records with Strings and gets them from. */
public final class Shop implements NativeObject {
    public record Item(String name, int price) { }

    public record Sale(Item item, String buyer, long at) { }

    public record Sum(int count, long total) { }

    private final List<Sale> sales = new ArrayList<>();
    private long total;

    public Shop(int start) { total = start; }

    public int sell(Sale sale) {
        if (sale.item().price() < 0) throw new IllegalArgumentException("price of " + sale.item().name());
        sales.add(sale);
        total += sale.item().price();
        return sales.size();
    }

    public Sale at(int index) { return sales.get(index); }

    public Sale[] all() {
        Sale[] all = new Sale[] {new Sale(new Item("none", 0), "", 0), new Sale(new Item("none", 0), "", 0)};
        for (int i = 0; i < sales.size() && i < 2; i++) all[i] = sales.get(i);
        return all;
    }

    public Sum sum(Item like, int extra) {
        int count = 0;
        for (Sale sale : sales) if (sale.item().equals(like)) count++;
        return new Sum(count, total + extra);
    }

    public Item best(SharedArray<Integer> weights) {
        Item best = new Item("none", weights.get(0));
        for (Sale sale : sales) if (sale.item().price() > best.price()) best = sale.item();
        return best;
    }

    public void note(Item item, SharedArray<Integer> weights) { weights.set(0, item.name().length()); }

    public enum Kind { RED, BLUE }

    public record Small(String text, boolean on, byte one, short two, char letter) { }

    public record Large(Small small, double wide, float narrow, long size, Kind kind, String end) { }

    public static Large turn(Large given, int by) {
        Small small = given.small();
        return new Large(new Small(given.end(), !small.on(), (byte) (small.one() + by), (short) (small.two() - by), small.letter()),
                given.wide() * by, given.narrow(), -given.size(), given.kind() == Kind.RED ? Kind.BLUE : Kind.RED, small.text() + by);
    }

    public static Item[] items(Item first, int count) {
        Item[] all = new Item[] {first, first, first};
        for (int i = 0; i < count; i++) all[i] = new Item(first.name() + i, first.price() * i);
        return all;
    }

    public static Item[][] rows(Item one, Item two) { return new Item[][] {{one}, {two, one}}; }

    public static Item cut(Item item, int[] prices) { return new Item(item.name().substring(1), prices[item.price()]); }

    public static int order(Item one, Item two) { return one.name().compareTo(two.name()) * 1000 + one.price() - two.price(); }
}
