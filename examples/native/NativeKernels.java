import dev.rjc.rust.alloc.vec.VecI32;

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
        VecI32 values = new VecI32();
        values.push(left);
        values.push(right);
        return values.swapRemove(1);
    }
}
