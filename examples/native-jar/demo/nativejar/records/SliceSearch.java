package demo.nativejar.records;

import dev.rjc.runtime.bridge.SharedArray;
import dev.rjc.runtime.bridge.SharedView;

/** Rust's functions of a read-only slice, on views and arrays. */
public final class SliceSearch {
    private SliceSearch() {}

    public static int findFloat(SharedView<Float> values, float target) {
        return values.binarySearch(target);
    }

    public static int findDouble(SharedView<Double> values, double target) {
        return values.binarySearch(target);
    }

    public static int findInt(SharedArray<Integer> values, int target) {
        return values.binarySearch(target);
    }

    public static int findChar(SharedView<Character> values, char target) {
        return values.binarySearch(target);
    }

    public static boolean hasDouble(SharedView<Double> values, double target) {
        return values.contains(target);
    }

    public static boolean hasLong(SharedArray<Long> values, long target) {
        return values.contains(target);
    }

    /** One bit per order: floats, doubles, ints, booleans. */
    public static int sorted(SharedView<Float> floats, SharedView<Double> doubles, SharedArray<Integer> ints, SharedView<Boolean> flags) {
        return (floats.isSorted() ? 1 : 0) | (doubles.isSorted() ? 2 : 0) | (ints.isSorted() ? 4 : 0) | (flags.isSorted() ? 8 : 0);
    }

    public static int viewEdges(SharedView<Integer> values, SharedView<Integer> head, SharedView<Integer> tail) {
        return (values.startsWith(head) ? 1 : 0) | (values.endsWith(tail) ? 2 : 0);
    }

    public static int arrayEdges(SharedArray<Integer> values, SharedArray<Integer> head, SharedView<Integer> tail) {
        return (values.startsWith(head) ? 1 : 0) | (values.endsWith(tail) ? 2 : 0);
    }

    /** The first body as fast as the limit, in bodies sorted by speed. */
    public static int slower(SharedView<Body> bodies, float limit) {
        return bodies.partitionPoint(body -> body.speed() < limit);
    }

    public static int failing(SharedView<Body> bodies, int divisor) {
        return bodies.partitionPoint(body -> 100 / (body.id() - divisor) > 0);
    }

    public static int findBySpeed(SharedView<Body> bodies, float speed) {
        return bodies.binarySearchByKey(speed, Body::speed);
    }

    public static int findById(SharedArray<Body> bodies, int id) {
        return bodies.binarySearchByKey(id, body -> body.id());
    }

    public static int findByX(SharedView<Body> bodies, double x) {
        return bodies.binarySearchByKey(x, body -> (double) body.position().x());
    }

    /** Sorts by speed, then searches: the index of a body as fast as the speed, after the sort. */
    public static int sortThenFind(SharedArray<Body> bodies, float speed) {
        bodies.sortByKey(Body::speed);
        return bodies.binarySearchByKey(speed, Body::speed);
    }

    public static int findFailing(SharedView<Body> bodies, int divisor) {
        return bodies.binarySearchByKey(1, body -> 100 / (body.id() - divisor));
    }

    /** Many searches in one call: the sum of the results. */
    public static long searchMany(SharedView<Integer> values, SharedView<Integer> targets) {
        long sum = 0;
        for (int index = 0; index < targets.length(); index++) sum = sum * 31 + values.binarySearch(targets.get(index));
        return sum;
    }
}
