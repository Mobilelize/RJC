package demo.bench;

import dev.rjc.rust.primitive.slice.SliceI32;

/** Two methods over a Java array, one that does little for each number and one that does much: what a lent array makes a collection wait. */
public final class LendKernels {
    private LendKernels() {}

    /** About 0.05 ns for each number. */
    public static long cheap(SliceI32 values) {
        return values.iter().map(value -> (long) value * value).fold(0L, (total, value) -> total + value);
    }

    /** Some ns for each number: every step needs the one before it. */
    public static long heavy(SliceI32 values) {
        long total = 7;
        for (int index = 0; index < values.len(); index++) {
            total += values.index(index);
            for (int round = 0; round < 6; round++) total = (total ^ (total >>> 29)) * 0xBF58476D1CE4E5B9L;
        }
        return total;
    }
}
