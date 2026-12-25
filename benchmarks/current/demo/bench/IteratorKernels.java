package demo.bench;

import dev.rjc.rust.alloc.vec.VecI32;
import dev.rjc.rust.core.ops.range.RangeI32;
import dev.rjc.rust.primitive.slice.SliceI32;

/**
 * Each work twice: as a chain of Rust's iterators and, with the ending Loop, as a loop over the
 * slice. Compiled by javac this is RJC on the JVM; packaged, native code. IteratorKernelsApp has the same work as loops over Java arrays
 * and on Java's streams, iterators.rs in Rust.
 */
public final class IteratorKernels {
    private IteratorKernels() {}

    /** The sum of the squares. */
    public static long squares(SliceI32 values) {
        return values.iter().map(value -> (long) value * value).fold(0L, (total, value) -> total + value);
    }

    public static long squaresLoop(SliceI32 values) {
        long total = 0;
        for (int index = 0; index < (int) values.len(); index++) total += (long) values.index(index) * values.index(index);
        return total;
    }

    /** How many are divisible by 4: half a chance would be the worst for a branch, a quarter is close. */
    public static long count(SliceI32 values) {
        return values.iter().filter(value -> (value & 3) == 0).count();
    }

    public static long countLoop(SliceI32 values) {
        long count = 0;
        for (int index = 0; index < (int) values.len(); index++) if ((values.index(index) & 3) == 0) count++;
        return count;
    }

    /** Three times the even ones, added. */
    public static long evens(SliceI32 values) {
        return values.iter().filter(value -> (value & 1) == 0).map(value -> value * 3L).fold(0L, (total, value) -> total + value);
    }

    public static long evensLoop(SliceI32 values) {
        long total = 0;
        for (int index = 0; index < (int) values.len(); index++) if ((values.index(index) & 1) == 0) total += values.index(index) * 3L;
        return total;
    }

    /** Two slices multiplied number by number. */
    public static long dot(SliceI32 values, SliceI32 others) {
        return values.iter().zip(others.iter()).map(pair -> (long) pair._0() * pair._1()).fold(0L, (total, value) -> total + value);
    }

    public static long dotLoop(SliceI32 values, SliceI32 others) {
        long total = 0;
        int length = Math.min((int) values.len(), (int) others.len());
        for (int index = 0; index < length; index++) total += (long) values.index(index) * others.index(index);
        return total;
    }

    /** The greatest. */
    public static long max(SliceI32 values) {
        return values.iter().max().unwrapOr(-1);
    }

    public static long maxLoop(SliceI32 values) {
        int most = Integer.MIN_VALUE;
        for (int index = 0; index < (int) values.len(); index++) most = Math.max(most, values.index(index));
        return (int) values.len() == 0 ? -1 : most;
    }

    /** The place of a number that is not there. */
    public static long position(SliceI32 values, int wanted) {
        return values.iter().position(value -> value == wanted).unwrapOr(-1L);
    }

    public static long positionLoop(SliceI32 values, int wanted) {
        for (int index = 0; index < (int) values.len(); index++) if (values.index(index) == wanted) return index;
        return -1;
    }

    /** All, then all but the first ten again. */
    public static long chained(SliceI32 values) {
        return values.iter().chain(values.iter().skip(10L)).map(value -> (long) (value ^ 5)).fold(0L, (total, value) -> total + value);
    }

    public static long chainedLoop(SliceI32 values) {
        long total = 0;
        for (int index = 0; index < (int) values.len(); index++) total += values.index(index) ^ 5;
        for (int index = 10; index < (int) values.len(); index++) total += values.index(index) ^ 5;
        return total;
    }

    /** Groups of eight numbers, count in all, with an order that matters. */
    public static long nested(int count) {
        return new RangeI32(0, count / 8).flatMap(group -> new RangeI32(0, 8).map(place -> group ^ place))
                .fold(7L, (total, value) -> total * 31 + value);
    }

    public static long nestedLoop(int count) {
        long total = 7;
        for (int group = 0; group < count / 8; group++) {
            for (int place = 0; place < 8; place++) total = total * 31 + (group ^ place);
        }
        return total;
    }

    /** A new Vec of the numbers changed. */
    public static long collected(SliceI32 values) {
        VecI32 made = VecI32.fromIter(values.iter().map(value -> value * 3 + 1));
        return made.asSlice().index(made.len() - 1) + made.len();
    }

    public static long collectedLoop(SliceI32 values) {
        int[] made = new int[(int) values.len()];
        for (int index = 0; index < (int) values.len(); index++) made[index] = values.index(index) * 3 + 1;
        return made[made.length - 1] + made.length;
    }

    /** The differences of neighbours, added. */
    public static long windows(SliceI32 values) {
        return values.windows(2L).map(two -> (long) (two.index(1) - two.index(0))).map(value -> Math.abs(value)).fold(0L, (total, value) -> total + value);
    }

    public static long windowsLoop(SliceI32 values) {
        long total = 0;
        for (int index = 1; index < (int) values.len(); index++) total += Math.abs((long) (values.index(index) - values.index(index - 1)));
        return total;
    }

    /** The greatest sum of sixteen numbers beside each other. */
    public static long chunks(SliceI32 values) {
        return values.chunks(16L).map(part -> part.iter().fold(0L, (total, value) -> total + value)).max().unwrapOr(-1L);
    }

    public static long chunksLoop(SliceI32 values) {
        long most = Long.MIN_VALUE;
        for (int start = 0; start < (int) values.len(); start += 16) {
            long total = 0;
            int end = Math.min(start + 16, (int) values.len());
            for (int index = start; index < end; index++) total += values.index(index);
            most = Math.max(most, total);
        }
        return (int) values.len() == 0 ? -1 : most;
    }
}
