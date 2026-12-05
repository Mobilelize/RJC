import dev.rjc.runtime.RjcIntVector;

public final class NativeKernels {
    public static int sum(int[] values) {
        int result = 0;
        for (int value : values) {
            result += value;
        }
        return result;
    }

    public static int add(int left, int right) {
        return left + right;
    }

    public static int combine(int left, int right) {
        return triple(add(left, right), right);
    }

    private static int triple(int value, int adjustment) {
        return value * 3 - adjustment;
    }

    public static int vectorLookup(int left, int right) {
        try (var values = new RjcIntVector()) {
            values.push(left);
            values.push(right);
            return values.get(1);
        }
    }
}
