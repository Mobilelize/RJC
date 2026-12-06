package demo.nativejar;

final class BatchMath {
    static int calculate(int[] values) {
        int total = 0;
        for (int value : values) {
            total += value;
        }
        return total;
    }

    static int normalize(int value) {
        return value / 2;
    }
}
