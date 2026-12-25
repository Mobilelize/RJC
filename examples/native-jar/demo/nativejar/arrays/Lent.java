package demo.nativejar.arrays;

import dev.rjc.rust.alloc.vec.VecI32;
import dev.rjc.rust.std.collections.hash_map.HashMapI32;

/** Helpers that receive several arrays, write the arrays of their caller, or take one collection twice. */
public final class Lent {
    private Lent() {}

    private static void fill(int[] all, int start) {
        for (int i = 0; i < all.length; i++) all[i] = start + i * i;
    }

    private static void add(int[] to, int[] left, int[] right) {
        for (int i = 0; i < to.length; i++) to[i] = left[i] + right[i];
    }

    private static long dot(int[] left, int[] right) {
        long sum = 0;
        for (int i = 0; i < left.length; i++) sum += (long) left[i] * right[i];
        return sum;
    }

    /** Writes through another helper, and returns a number. */
    private static int refill(int[] all, int start) {
        fill(all, start);
        all[0]++;
        return all[all.length - 1];
    }

    /** An array made from one that it received. */
    private static int[] doubled(int[] all) {
        int[] made = new int[all.length];
        add(made, all, all);
        return made;
    }

    public static long arrays(int size, int start) {
        int[] left = new int[size];
        int[] right = new int[size];
        int[] to = new int[size];
        fill(left, start);
        fill(left, left.length + left[0] + start);
        int last = refill(right, -start);
        add(to, left, right);
        int[] twice = doubled(to);
        return dot(to, twice) * 7 + dot(left, left) + last;
    }

    /** The second array is shorter: the elements before the fault are written, and the fault ends the call. */
    public static long shorter(int size) {
        int[] left = new int[size];
        int[] right = new int[size / 2];
        fill(left, 1);
        return dot(left, right);
    }

    /** A constant length: the array is on the stack, and is lent in the same way. */
    public static long small(int start) {
        int[] four = new int[4];
        int[] given = {1, 2, 3, 4};
        fill(four, start);
        return dot(four, given);
    }

    private static void grow(int[][] all, int[] more, int row) {
        all[row][0] += more[row];
        all[row] = new int[] {more[0], all[row][0]};
        fill(all[0], 3);
    }

    public static long rows(int size, int row) {
        int[][] all = new int[size][size];
        int[] more = new int[size];
        fill(more, 5);
        for (int[] each : all) fill(each, each.length);
        grow(all, more, row);
        long sum = 0;
        for (int[] each : all) sum = sum * 3 + dot(each, each) + each.length;
        return sum;
    }

    private static double move(Step[] steps, double[] weights, Step first) {
        steps[0] = first;
        double sum = 0;
        for (int i = 0; i < steps.length; i++) sum += steps[i].at() * weights[i] + steps[i].weight();
        weights[0] = sum;
        return sum;
    }

    public static double records(int size) {
        Step[] steps = new Step[size];
        for (int i = 0; i < size; i++) steps[i] = new Step(i, i * 0.5);
        double[] weights = new double[size];
        weights[size - 1] = 2;
        return move(steps, weights, new Step(9, 1.25)) + weights[0] + steps[0].at();
    }

    private static long common(VecI32 left, VecI32 right) {
        long sum = left.len() * 100 + right.len();
        for (int i = 0; i < left.len(); i++) sum += (long) left.asSlice().index(i) * right.asSlice().index(i);
        return sum;
    }

    /** Changes one collection, and lends it to a helper that only reads. */
    private static long pushed(VecI32 values, HashMapI32<Integer> known, int value) {
        values.push(value);
        known.insert(value, 1);
        return common(values, values) + count(known, values);
    }

    private static long count(HashMapI32<Integer> known, VecI32 values) {
        return known.len() * 10 + (known.containsKey(3) ? 1 : 0) + values.len();
    }

    private static long into(int[] to, VecI32 from) {
        for (int i = 0; i < to.length; i++) to[i] = from.asSlice().index(i);
        return from.len();
    }

    public static long collections(int size) {
        VecI32 values = new VecI32();
        HashMapI32<Integer> known = new HashMapI32<>();
        long sum = 0;
        for (int i = 0; i < size; i++) sum += pushed(values, known, i * 3);
        int[] copy = new int[size];
        sum += into(copy, values);
        return sum + common(values, values) + dot(copy, copy);
    }
}
