package demo.nativejar.records;

import dev.rjc.runtime.bridge.SharedArray;
import dev.rjc.runtime.bridge.SharedView;
import java.util.Random;

/** Prints the results of SliceSearch; the same on the JVM and in native code. */
public final class SliceSearchApp {
    private SliceSearchApp() {}

    private static SharedArray<Float> floats(float... values) {
        SharedArray<Float> array = SharedArray.of(float.class, values.length);
        for (int index = 0; index < values.length; index++) array.set(index, values[index]);
        return array;
    }

    private static SharedArray<Double> doubles(double... values) {
        SharedArray<Double> array = SharedArray.of(double.class, values.length);
        for (int index = 0; index < values.length; index++) array.set(index, values[index]);
        return array;
    }

    private static SharedArray<Integer> ints(int... values) {
        SharedArray<Integer> array = SharedArray.of(int.class, values.length);
        for (int index = 0; index < values.length; index++) array.set(index, values[index]);
        return array;
    }

    public static void main(String[] args) {
        StringBuilder text = new StringBuilder();
        float minusNaN = Float.intBitsToFloat(0xffc00000);
        float[] floatTargets = {minusNaN, Float.NEGATIVE_INFINITY, -1, -0f, 0f, 0.7f, 1.5f, 2, Float.POSITIVE_INFINITY, Float.NaN};
        try (SharedArray<Float> sortedFloats = floats(minusNaN, Float.NEGATIVE_INFINITY, -1, -0f, 0f, 0f, 1.5f, 1.5f, 1.5f, Float.POSITIVE_INFINITY, Float.NaN);
             SharedView<Float> view = sortedFloats.view()) {
            for (float target : floatTargets) text.append(SliceSearch.findFloat(view, target)).append(' ');
            text.append('\n');
        }
        double minusNaND = Double.longBitsToDouble(0xfff8000000000000L);
        try (SharedArray<Double> sortedDoubles = doubles(minusNaND, -2, -0.0, 0.0, 3, 3, Double.NaN);
             SharedView<Double> view = sortedDoubles.view()) {
            for (double target : new double[] {minusNaND, -2, -0.0, 0.0, 1, 3, Double.NaN, Double.POSITIVE_INFINITY}) {
                text.append(SliceSearch.findDouble(view, target)).append(':').append(SliceSearch.hasDouble(view, target)).append(' ');
            }
            text.append('\n');
        }
        for (int length = 0; length < 12; length++) {
            int[] values = new int[length];
            for (int index = 0; index < length; index++) values[index] = index / 3 * 2;
            try (SharedArray<Integer> array = ints(values)) {
                for (int target = -1; target < 9; target++) text.append(SliceSearch.findInt(array, target)).append(' ');
                text.append("| ");
            }
        }
        text.append('\n');
        try (SharedArray<Character> chars = SharedArray.of(char.class, 5)) {
            chars.set(0, 'a'); chars.set(1, 'c'); chars.set(2, 'c'); chars.set(3, 'x'); chars.set(4, '\uffff');
            try (SharedView<Character> view = chars.view()) {
                for (char target : "abcxz\uffff".toCharArray()) text.append(SliceSearch.findChar(view, target)).append(' ');
            }
        }
        try (SharedArray<Long> longs = SharedArray.of(long.class, 3)) {
            longs.set(0, Long.MIN_VALUE); longs.set(1, 5L); longs.set(2, Long.MAX_VALUE);
            for (long target : new long[] {Long.MIN_VALUE, 4, 5, Long.MAX_VALUE}) text.append(SliceSearch.hasLong(longs, target)).append(' ');
        }
        text.append('\n');
        float[][] floatCases = {{}, {1}, {-0f, 0f}, {0f, -0f}, {1, Float.NaN}, {Float.NaN, 1}, {minusNaN, Float.NEGATIVE_INFINITY}, {2, 2, 2}};
        for (float[] floatCase : floatCases) {
            try (SharedArray<Float> f = floats(floatCase); SharedView<Float> fv = f.view();
                 SharedArray<Double> d = doubles(-0.0, 0.0, Double.NaN); SharedView<Double> dv = d.view();
                 SharedArray<Integer> i = ints(floatCase.length, 3, 3); SharedArray<Boolean> b = SharedArray.of(boolean.class, 3)) {
                b.set(0, false); b.set(1, floatCase.length % 2 == 0); b.set(2, true);
                try (SharedView<Boolean> bv = b.view()) {
                    text.append(SliceSearch.sorted(fv, dv, i, bv)).append(' ');
                }
            }
        }
        text.append('\n');
        int[][] heads = {{}, {1}, {1, 2}, {2}, {1, 2, 3, 4}, {1, 2, 3, 4, 5}};
        for (int[] head : heads) {
            int[] tail = new int[head.length];
            for (int index = 0; index < head.length; index++) tail[index] = head[index] + 4 - head.length;
            try (SharedArray<Integer> values = ints(1, 2, 3, 4); SharedArray<Integer> h = ints(head); SharedArray<Integer> t = ints(tail);
                 SharedView<Integer> tv = t.view()) {
                text.append(SliceSearch.arrayEdges(values, h, tv));
                try (SharedView<Integer> vv = values.view(); SharedView<Integer> hv = h.view()) {
                    text.append(SliceSearch.viewEdges(vv, hv, tv)).append(' ');
                }
            }
        }
        text.append('\n');
        float[] speeds = {-3, -1, 0, 0, 1.5f, 1.5f, 2, 7, Float.NaN};
        float[] unsorted = {5, -1, 3, 0, 9, -4, 2, 2, 8};
        for (float[] order : new float[][] {speeds, unsorted}) {
            try (SharedArray<Body> bodies = SharedArray.of(Body.class, order.length)) {
                for (int index = 0; index < order.length; index++) bodies.set(index, new Body(new Position(0, 0, 0), order[index], index));
                try (SharedView<Body> view = bodies.view()) {
                    for (float limit : new float[] {-5, 0, 1.5f, 2, 100, Float.NaN}) text.append(SliceSearch.slower(view, limit)).append(' ');
                    for (int divisor : new int[] {-1, 4, 8}) {
                        try {
                            text.append(SliceSearch.failing(view, divisor)).append(' ');
                        } catch (ArithmeticException failure) {
                            text.append("ArithmeticException ");
                        }
                    }
                }
            }
            text.append('\n');
        }
        float[] bySpeed = {minusNaN, -2, -0f, 0f, 0f, 1.5f, 1.5f, 1.5f, 1.5f, 4, Float.NaN};
        float[] speedTargets = {minusNaN, -3, -2, -0f, 0f, 1, 1.5f, 4, 9, Float.NaN};
        try (SharedArray<Body> bodies = SharedArray.of(Body.class, bySpeed.length)) {
            for (int index = 0; index < bySpeed.length; index++) {
                bodies.set(index, new Body(new Position(index / 2, 0, 0), bySpeed[index], index * 3 - 6));
            }
            for (int id = -7; id < 30; id += 2) text.append(SliceSearch.findById(bodies, id)).append(' ');
            text.append("| ");
            try (SharedView<Body> view = bodies.view()) {
                for (float speed : speedTargets) text.append(SliceSearch.findBySpeed(view, speed)).append(' ');
                text.append("| ");
                for (double x = -1; x < 7; x += 0.5) text.append(SliceSearch.findByX(view, x)).append(' ');
                text.append("| ");
                for (int divisor : new int[] {-100, 9, 12, 24}) {
                    try {
                        text.append(SliceSearch.findFailing(view, divisor)).append(' ');
                    } catch (ArithmeticException failure) {
                        text.append("ArithmeticException ");
                    }
                }
            }
            text.append('\n');
        }
        for (float speed : speedTargets) {
            try (SharedArray<Body> bodies = SharedArray.of(Body.class, 20)) {
                for (int index = 0; index < 20; index++) {
                    bodies.set(index, new Body(new Position(0, 0, 0), bySpeed[(index * 7) % bySpeed.length], index));
                }
                text.append(SliceSearch.sortThenFind(bodies, speed)).append(' ');
            }
        }
        text.append('\n');
        Random random = new Random(11);
        int[] values = new int[1000];
        for (int index = 0; index < values.length; index++) values[index] = random.nextInt(400);
        java.util.Arrays.sort(values);
        int[] targets = new int[2000];
        for (int index = 0; index < targets.length; index++) targets[index] = random.nextInt(420) - 10;
        try (SharedArray<Integer> array = ints(values); SharedArray<Integer> wanted = ints(targets);
             SharedView<Integer> view = array.view(); SharedView<Integer> targetView = wanted.view()) {
            text.append(SliceSearch.searchMany(view, targetView)).append('\n');
        }
        System.out.print(text);
    }
}
