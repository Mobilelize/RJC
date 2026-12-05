public final class Calculator {
    public static int calculate(int value) {
        int[] data = new int[4];
        data[0] = value;
        data[1] = value * 2;
        return data[0] + data[1];
    }
}
