package demo.shop;

public sealed interface Discount permits Percent, Fixed {
    long off(long cents);
}
