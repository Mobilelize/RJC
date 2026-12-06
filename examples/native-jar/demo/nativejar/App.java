package demo.nativejar;

public final class App {
    public static void main(String[] args) {
        if (Arithmetic.add(Integer.MAX_VALUE, 1) != Integer.MIN_VALUE
                || Arithmetic.add(Integer.MIN_VALUE, -1) != Integer.MAX_VALUE
                || Arithmetic.combine(8, 3) != 30) {
            throw new AssertionError("scalar integration");
        }
        System.out.println("Java calls verified");
    }
}
