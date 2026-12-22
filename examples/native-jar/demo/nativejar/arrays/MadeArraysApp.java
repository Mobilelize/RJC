package demo.nativejar.arrays;

/** Runs {@link MadeArrays} for edge lengths, the failures included. */
public final class MadeArraysApp {
    private MadeArraysApp() {}

    public static void main(String[] args) {
        for (int n : new int[] {-1, 0, 1, 2, 7, 1000, 100_000}) {
            int count = n;
            System.out.println(n + " " + shown(() -> MadeArrays.squares(count)) + " " + shown(() -> MadeArrays.corners(count))
                    + " " + shown(() -> MadeArrays.running(count, 0.25)) + " " + shown(() -> MadeArrays.walk(count))
                    + " " + shown(() -> MadeArrays.divided(count, 3)) + " " + shown(() -> MadeArrays.divided(count, 0))
                    + " " + shown(() -> MadeArrays.unnamed(count, 0)) + " " + shown(() -> MadeArrays.unnamed(count, count - 1)) + " " + shown(() -> MadeArrays.unnamed(count, -1)));
            System.out.println("  " + shown(() -> java.util.Arrays.toString(MadeArrays.table(Math.min(count, 9)))) + " " + shown(() -> java.util.Arrays.toString(MadeArrays.longs(Math.min(count, 9))))
                    + " " + shown(() -> java.util.Arrays.toString(MadeArrays.halves(Math.min(count, 9)))) + " " + shown(() -> java.util.Arrays.toString(MadeArrays.thirds(count)))
                    + " " + shown(() -> java.util.Arrays.toString(MadeArrays.odd(Math.min(count, 9)))) + " " + shown(() -> java.util.Arrays.toString(MadeArrays.bytes(Math.min(count, 9))))
                    + " " + shown(() -> java.util.Arrays.toString(MadeArrays.shorts(count))) + " " + shown(() -> new String(MadeArrays.letters(Math.min(count, 30)))));
            if (count >= 1000) {
                int[] large = MadeArrays.table(count);
                long sum = 0;
                for (int value : large) sum += value;
                System.out.println("  " + large.length + " " + sum);
            }
        }
    }

    private static String shown(java.util.function.Supplier<Object> call) {
        try {
            return String.valueOf(call.get());
        } catch (RuntimeException failure) {
            return failure.getClass().getSimpleName();
        }
    }
}
