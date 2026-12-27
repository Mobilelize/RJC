package demo.shop;

public final class Checkout {
    private Checkout() {}

    public static long pay(long cents, Discount discount) {
        return cents - discount.off(cents);
    }
}
