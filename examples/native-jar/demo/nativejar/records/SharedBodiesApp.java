package demo.nativejar.records;

import dev.rjc.runtime.bridge.SharedArray;
import dev.rjc.rust.primitive.slice.SliceF32;

/** Prints what Java and native code see of the same memory; the test compares a plain Java run with the native run. */
public final class SharedBodiesApp {
    private SharedBodiesApp() {}

    public static void main(String[] args) throws Exception {
        if (args.length == 1 && args[0].equals("twice")) {
            // On a plain JVM an array may be copied onto itself; Rust allows one exclusive reference.
            try (var bodies = SharedArray.of(Body.class, 3)) {
                System.out.println(attempt(() -> SharedBodies.copy(bodies, bodies, 3)));
                // The array is usable again after the refused call.
                System.out.println(attempt(() -> SharedBodies.swap(bodies, 0, 1)));
            }
            return;
        }
        if (args.length == 1 && args[0].equals("collect")) {
            collect();
            return;
        }
        var text = new StringBuilder();
        for (int length : new int[] {0, 1, 7, 1000}) {
            try (var bodies = SharedArray.of(Body.class, length); var other = SharedArray.of(Body.class, 5)) {
                text.append(length).append(": ").append(bodies.length()).append(' ').append(sum(bodies));
                for (int index = 0; index < length; index++) {
                    bodies.set(index, new Body(new Position(index, index * 0.5f, -index), 1 + index % 3, index));
                }
                for (int step = 0; step < 3; step++) SharedBodies.step(bodies, 0.25f);
                text.append(' ').append(sum(bodies)).append(' ').append(SharedBodies.height(bodies)).append(' ')
                        .append(attempt(() -> SharedBodies.swap(bodies, 0, 6))).append(' ')
                        .append(attempt(() -> SharedBodies.swap(bodies, 0, -1))).append(' ')
                        .append(attempt(() -> SharedBodies.copy(bodies, other, 9))).append(' ')
                        .append(sum(other)).append(' ').append(attempt(() -> bodies.get(length))).append(' ');
                float[] speeds = new float[length];
                for (int index = 0; index < length; index++) speeds[index] = index * 0.5f;
                SharedBodies.speeds(bodies, new SliceF32(speeds, 0, length));
                text.append(sum(bodies)).append('\n');
            }
        }
        try (var values = SharedArray.of(Mixed.class, 4)) {
            text.append(hash(values.get(3))).append('\n');
            values.set(0, new Mixed(Byte.MIN_VALUE, Double.MIN_VALUE, true, Character.MAX_VALUE, Short.MIN_VALUE, Long.MIN_VALUE, -0.0f, Integer.MAX_VALUE));
            values.set(1, new Mixed((byte) 127, Double.NaN, false, 'a', (short) 7, -1, Float.NEGATIVE_INFINITY, -5));
            values.set(2, new Mixed((byte) -1, -1e300, true, '\u00e9', (short) -7, 1L << 40, Float.NaN, 0));
            for (int turn = 0; turn < 3; turn++) {
                text.append(SharedBodies.turn(values)).append('\n');
                for (int index = 0; index < values.length(); index++) text.append(hash(values.get(index))).append(' ');
            }
            text.append(values.get(1).small()).append(' ').append(values.get(1).flag()).append(' ').append(values.get(0).half()).append('\n');
        }
        var closed = SharedArray.of(Body.class, 2);
        closed.close();
        closed.close();
        text.append(attempt(() -> closed.get(0))).append('\n').append(attempt(() -> SharedBodies.swap(closed, 0, 1))).append('\n')
                .append(attempt(() -> SharedArray.of(Body.class, -1)).startsWith("java.lang.NegativeArraySizeException")).append('\n')
                .append(attempt(() -> SharedBodies.swap(null, 0, 1)).startsWith("java.lang.NullPointerException")).append('\n');
        try (var bodies = SharedArray.of(Body.class, 2)) {
            text.append(attempt(() -> { bodies.set(0, null); return 0; }).startsWith("java.lang.NullPointerException")).append('\n');
            var seen = new String[1];
            var other = new Thread(() -> seen[0] = attempt(() -> bodies.get(0)));
            other.start();
            other.join();
            text.append(seen[0]).append('\n');
        }
        System.out.print(text);
    }

    /** Arrays that are never closed: their memory comes back, also while native calls use others. */
    private static void collect() throws Exception {
        long sum = 0;
        for (int round = 0; round < 600; round++) {
            // 1 MB each; without collection the budget of 64 MB would refuse one.
            SharedArray<Body> bodies = null;
            for (int wait = 0; bodies == null; wait++) {
                try {
                    bodies = SharedArray.of(Body.class, 50_000);
                } catch (OutOfMemoryError full) {
                    if (wait == 100) throw full;
                    System.gc();
                    Thread.sleep(20);
                }
            }
            bodies.set(49_999, new Body(new Position(1, 2, 3), 1, round));
            SharedBodies.step(bodies, 1);
            sum += (long) SharedBodies.height(bodies);
        }
        System.out.println("collected " + sum);
    }

    private static String sum(SharedArray<Body> bodies) {
        float x = 0;
        float y = 0;
        long ids = 0;
        for (int index = 0; index < bodies.length(); index++) {
            Body body = bodies.get(index);
            x += body.position().x() * body.speed();
            y += body.position().y() + body.position().z();
            ids = ids * 31 + body.id();
        }
        return Float.floatToIntBits(x) + "/" + Float.floatToIntBits(y) + "/" + ids;
    }

    private static long hash(Mixed value) {
        return value.small() + 31L * Double.doubleToLongBits(value.wide()) + (value.flag() ? 7 : 3) + 17L * value.letter() + value.half()
                + value.big() * 5 + Float.floatToIntBits(value.real()) + value.whole() * 13L;
    }

    private interface Attempt {
        Object run();
    }

    private static String attempt(Attempt attempt) {
        try {
            return String.valueOf(attempt.run());
        } catch (RuntimeException failure) {
            return failure.toString();
        }
    }
}
