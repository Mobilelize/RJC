package demo.nativejar;

public final class Arithmetic {
    public static int add(int left, int right) {
        return left + right;
    }

    public static int combine(int left, int right) {
        return scale(add(left, right), right);
    }

    private static int scale(int value, int adjustment) {
        return value * 3 - adjustment;
    }
}
