package demo.shop;

public record Fixed(long amount) implements Discount {
    public long off(long cents) {
        return amount > cents ? cents : amount;
    }
}
