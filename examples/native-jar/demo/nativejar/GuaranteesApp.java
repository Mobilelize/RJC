package demo.nativejar;

import dev.rjc.rust.Panic;
import dev.rjc.rust.primitive.slice.SliceI32;
import dev.rjc.rust.primitive.slice.SliceMutI32;
import java.util.Arrays;

/** Calls every method of {@link Guarantees} with ordinary and extreme values. */
public final class GuaranteesApp {
    private GuaranteesApp() {}

    public static void main(String[] args) {
        int[] values = {0, 1, -1, 7, Integer.MAX_VALUE, Integer.MIN_VALUE};
        for (int a : values) {
            for (int b : values) System.out.print(Guarantees.mix(a, b) + " ");
            System.out.println(Guarantees.blend(a, 1.5, 0.25f) + " " + Guarantees.blend(Double.NaN, a, 1f) + " " + Guarantees.collected(a & 63)
                    + " " + Guarantees.scramble(a) + " " + Guarantees.triangle(a & 63) + " " + Guarantees.triangle(-1)
                    + " " + Guarantees.pair(a, a ^ 5));
        }
        System.out.println(Guarantees.total(SliceI32.of(values)) + " " + Guarantees.total(SliceI32.of()));
        System.out.println(Guarantees.exchange(SliceMutI32.of(values), 0, 5));
        System.out.println(Arrays.toString(values));
        try {
            Guarantees.exchange(SliceMutI32.of(values), 0, 6);
            throw new AssertionError("an index past the end must fail");
        } catch (Panic expected) {
            System.out.println("refused");
        }
    }
}
