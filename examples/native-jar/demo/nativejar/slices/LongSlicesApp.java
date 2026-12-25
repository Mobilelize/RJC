package demo.nativejar.slices;

import dev.rjc.rust.primitive.slice.SliceI32;
import dev.rjc.rust.primitive.slice.SliceMutI32;
import java.util.Arrays;

/** Runs {@link LongSlices} again and again with arrays of changing lengths, so that calls are measured, copied and lent. */
public final class LongSlicesApp {
    private LongSlicesApp() {}

    public static void main(String[] args) {
        int[] from = new int[60_000];
        for (int index = 0; index < from.length; index++) from[index] = index * 7919 % 1009;
        System.out.println(LongSlices.time(new SliceI32(from, 1, 20)) + " " + LongSlices.built(4) + " " + LongSlices.style(4));
        for (int length : new int[] {10, 4_096, 4_097, 9_000, 9_000, 50_000, 5_000, 50_000, 50_000}) {
            int[] to = new int[length + 20];
            Arrays.fill(to, 3);
            long total = 0;
            // Only the middle belongs to the slice; what lies around it must stay.
            for (int round = 0; round < 6; round++) {
                total = total * 17 + LongSlices.add(new SliceI32(from, round, length), new SliceMutI32(to, 10, length), round + 1);
            }
            System.out.println(length + " " + total + " " + Arrays.hashCode(to) + " " + to[9] + " " + to[length + 10]);
            for (int round = 0; round < 3; round++) {
                try {
                    System.out.println(LongSlices.until(new SliceMutI32(to, 10, length), length - 5 - round));
                } catch (ArithmeticException stopped) {
                    System.out.println("stopped " + Arrays.hashCode(to));
                }
            }
        }
    }
}
