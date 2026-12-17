package demo.nativejar.slices;

/** Runs {@link ByteArrays} for edge values, the failures included. */
public final class ByteArraysApp {
    private ByteArraysApp() {}

    public static void main(String[] args) {
        for (long x : new long[] {0, 1, -1, 0x80, 0x7fff, 0x12345678L, 0x0123456789abcdefL, Long.MIN_VALUE, Long.MAX_VALUE}) {
            int small = (int) x;
            System.out.println(x + " " + ByteArrays.integers(x) + " " + ByteArrays.wide(x, ~x) + " "
                    + Double.doubleToLongBits(ByteArrays.floats(Double.longBitsToDouble(x >>> 2))) + " " + ByteArrays.edited(small) + " " + ByteArrays.views(small) + " "
                    + ByteArrays.lambdas(small));
        }
        for (int index = -1; index < 5; index++) {
            int at = index;
            System.out.println(index + " " + shown(() -> ByteArrays.at(0x01020384, at)) + " " + shown(() -> ByteArrays.put(0x01020384, at))
                    + " " + shown(() -> ByteArrays.choice(at)));
        }
        for (int count : new int[] {0, 1, 2, 5, 300}) System.out.println(count + " " + ByteArrays.tables(count) + " " + ByteArrays.rounds(count));
        System.out.println(shown(() -> ByteArrays.wrongLength(7)));
    }

    private static String shown(java.util.function.Supplier<Object> call) {
        try {
            return String.valueOf(call.get());
        } catch (RuntimeException failure) {
            // Java 8 words an index failure differently, and native code has one message for every panic.
            return failure.getClass().getSimpleName();
        }
    }
}
