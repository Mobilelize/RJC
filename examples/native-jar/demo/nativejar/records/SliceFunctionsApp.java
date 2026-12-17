package demo.nativejar.records;

import dev.rjc.runtime.bridge.SharedArray;
import dev.rjc.runtime.bridge.SharedView;
import java.util.Random;

/** Rust slice functions on shared arrays; a plain Java run prints the same. */
public final class SliceFunctionsApp {
    private SliceFunctionsApp() {}

    private static <T> String text(SharedArray<T> array) {
        StringBuilder text = new StringBuilder("[");
        for (int index = 0; index < array.length(); index++) {
            Object value = array.get(index);
            if (value instanceof Float) value = Integer.toHexString(Float.floatToRawIntBits((Float) value));
            if (value instanceof Double) value = Long.toHexString(Double.doubleToRawLongBits((Double) value));
            text.append(index == 0 ? "" : " ").append(value);
        }
        return text.append(']').toString();
    }

    public static void main(String[] args) {
        StringBuilder text = new StringBuilder();
        Random random = new Random(11);
        for (int length : new int[] {1, 2, 7, 64}) {
            try (SharedArray<Integer> values = SharedArray.of(int.class, length); SharedArray<Integer> copy = SharedArray.of(int.class, length)) {
                for (int index = 0; index < length; index++) values.set(index, random.nextInt(41) - 20);
                SliceFunctions.ints(values, copy, length / 3);
                text.append(text(values)).append(' ').append(text(copy)).append('\n');
            }
            float[] specials = {Float.NaN, Float.intBitsToFloat(0xffc00001), -0f, 0f, Float.NEGATIVE_INFINITY, Float.POSITIVE_INFINITY, 1.5f, -2.25f, Float.MIN_VALUE};
            try (SharedArray<Float> floats = SharedArray.of(float.class, length); SharedArray<Double> doubles = SharedArray.of(double.class, length)) {
                for (int index = 0; index < length; index++) {
                    floats.set(index, random.nextBoolean() ? specials[random.nextInt(specials.length)] : random.nextFloat() * 10 - 5);
                    doubles.set(index, random.nextBoolean() ? (double) specials[random.nextInt(specials.length)] : random.nextGaussian());
                }
                if (length > 2) doubles.set(1, Double.longBitsToDouble(0xfff8000000000005L));
                SliceFunctions.floats(floats, doubles);
                text.append(text(floats)).append(' ').append(text(doubles)).append('\n');
            }
            try (SharedArray<Long> longs = SharedArray.of(long.class, length); SharedArray<Character> letters = SharedArray.of(char.class, length);
                 SharedArray<Boolean> flags = SharedArray.of(boolean.class, length); SharedArray<Byte> bytes = SharedArray.of(byte.class, length);
                 SharedArray<Short> shorts = SharedArray.of(short.class, length)) {
                for (int index = 0; index < length; index++) {
                    longs.set(index, random.nextLong());
                    letters.set(index, (char) random.nextInt(65536));
                    flags.set(index, random.nextBoolean());
                    bytes.set(index, (byte) random.nextInt());
                }
                SliceFunctions.others(longs, letters, flags, bytes, shorts);
                text.append(text(longs)).append(' ').append((int) letters.get(0)).append(' ').append(text(flags)).append(' ')
                        .append(text(bytes)).append(' ').append(text(shorts)).append('\n');
            }
            try (SharedArray<Body> bodies = SharedArray.of(Body.class, length); SharedArray<Body> before = SharedArray.of(Body.class, length)) {
                for (int index = 0; index < length; index++) before.set(index, new Body(new Position(index, -index, 0.5f), index % 3, index));
                try (SharedView<Body> view = before.view()) {
                    SliceFunctions.bodies(bodies, view, length);
                }
                for (int index = 0; index < length; index++) text.append(bodies.get(index).id()).append(' ');
                SliceFunctions.fillBodies(bodies, length);
                text.append(bodies.get(0)).append(' ').append(bodies.get(length - 1)).append('\n');
            }
        }
        float[] speeds = {1.5f, -0f, 0f, Float.NaN, 2, 1.5f, -3, Float.intBitsToFloat(0xffc00000), 2, 0f};
        for (int kind = 0; kind < 7; kind++) {
            try (SharedArray<Body> bodies = SharedArray.of(Body.class, 40)) {
                for (int index = 0; index < 40; index++) {
                    bodies.set(index, new Body(new Position(index % 6, (index * 7) % 5 - 2, 0), speeds[index % speeds.length], index));
                }
                SliceFunctions.sortBodies(bodies, kind, 1.5f);
                for (int index = 0; index < 40; index++) text.append(bodies.get(index).id()).append(' ');
                text.append('\n');
            }
        }
        for (int kind = 0; kind < 4; kind++) {
            try (SharedArray<Body> bodies = SharedArray.of(Body.class, 40); SharedArray<Integer> values = SharedArray.of(int.class, 9)) {
                for (int index = 0; index < 40; index++) {
                    bodies.set(index, new Body(new Position(index % 6, (index * 7) % 5 - 2, 0), speeds[index % speeds.length], index));
                }
                for (int index = 0; index < 9; index++) values.set(index, (index * 5) % 9 - 4);
                SliceFunctions.compareBodies(bodies, values, kind);
                for (int index = 0; index < 40; index++) text.append(bodies.get(index).id()).append(' ');
                for (int index = 0; index < 9; index++) text.append(values.get(index)).append(' ');
                text.append('\n');
            }
        }
        try (SharedArray<Body> bodies = SharedArray.of(Body.class, 12)) {
            for (int index = 0; index < 12; index++) bodies.set(index, new Body(new Position(0, 0, 0), 12 - index, index));
            try {
                SliceFunctions.compareFailing(bodies, 7);
            } catch (RuntimeException failure) {
                text.append(failure.getClass().getSimpleName()).append(' ');
            }
            for (int index = 0; index < 12; index++) text.append(bodies.get(index).id()).append(' ');
            text.append('\n');
        }
        try (SharedArray<Body> bodies = SharedArray.of(Body.class, 12)) {
            for (int index = 0; index < 12; index++) bodies.set(index, new Body(new Position(0, 0, 0), 12 - index, index));
            try {
                SliceFunctions.sortFailing(bodies, 7);
            } catch (RuntimeException failure) {
                text.append(failure.getClass().getSimpleName()).append(' ');
            }
            SliceFunctions.sortFailing(bodies, -1);
            for (int index = 0; index < 12; index++) text.append(bodies.get(index).id()).append(' ');
            text.append('\n');
        }
        try (SharedArray<Integer> values = SharedArray.of(int.class, 5); SharedArray<Integer> other = SharedArray.of(int.class, 4)) {
            for (int index = 0; index < 5; index++) values.set(index, index * 10);
            int[][] cases = {{0, 5}, {0, -1}, {1, 6}, {2, -2}, {3, 6}, {4, 5}, {0, 4}, {1, 5}, {4, 4}};
            for (int[] failing : cases) {
                try {
                    SliceFunctions.fail(values, failing[0], failing[1]);
                    text.append("ok ");
                } catch (RuntimeException failure) {
                    text.append(failure.getClass().getSimpleName()).append(' ');
                }
                text.append(text(values)).append('\n');
            }
            try {
                SliceFunctions.mismatch(values, other);
            } catch (RuntimeException failure) {
                text.append(failure.getClass().getSimpleName()).append('\n');
            }
        }
        System.out.print(text);
    }
}
