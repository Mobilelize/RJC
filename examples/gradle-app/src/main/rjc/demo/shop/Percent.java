package demo.shop;

public record Percent(int percent) implements Discount {
    public long off(long cents) {
        return cents * percent / 100;
    }
}
