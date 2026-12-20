package demo.nativejar.records;

import dev.rjc.runtime.bridge.SharedArray;
import dev.rjc.runtime.bridge.SharedColumns;

/** Prints what Java and native code see of the same columns; the test compares a plain Java run with the native run. */
public final class ColumnBodiesApp {
    private ColumnBodiesApp() {}

    private interface Work {
        Object run();
    }

    private static String attempt(Work work) {
        try {
            return String.valueOf(work.run());
        } catch (RuntimeException | Error failure) {
            return failure.getClass().getSimpleName();
        }
    }

    private static void fill(SharedColumns<Body> bodies) {
        for (int index = 0; index < bodies.length(); index++) {
            bodies.set(index, new Body(new Position(index, index * 0.5f, -index), 1 + index % 3, index));
        }
    }

    private static String sum(SharedColumns<Body> bodies) {
        double sum = 0;
        long ids = 0;
        for (int index = 0; index < bodies.length(); index++) {
            Body body = bodies.get(index);
            sum += body.position().x() + 2 * body.position().y() + 3 * body.position().z() + 5 * body.speed();
            ids = ids * 31 + body.id();
        }
        return sum + "/" + ids;
    }

    private static String text(Mixed value) {
        return value.small() + " " + Double.doubleToLongBits(value.wide()) + " " + value.flag() + " " + (int) value.letter() + " " + value.half()
                + " " + value.big() + " " + Float.floatToIntBits(value.real()) + " " + value.whole();
    }

    public static void main(String[] args) {
        if (args.length == 1 && args[0].equals("twice")) {
            try (var bodies = SharedColumns.of(Body.class, 3)) {
                System.out.println(attempt(() -> ColumnBodies.both(bodies, bodies)));
                System.out.println(attempt(() -> ColumnBodies.swap(bodies, 0, 1)));
            }
            return;
        }
        // Lengths around the steps in which a column grows.
        for (int length : new int[] {0, 1, 7, 127, 128, 129, 1000}) {
            try (var bodies = SharedColumns.of(Body.class, length); var other = SharedColumns.of(Body.class, 5);
                    var rows = SharedArray.of(Body.class, 9); var hits = SharedArray.of(int.class, length)) {
                System.out.println(length + " " + bodies.length() + " " + sum(bodies));
                fill(bodies);
                for (int step = 0; step < 3; step++) ColumnBodies.step(bodies, 0.25f);
                System.out.println(sum(bodies) + " " + ColumnBodies.height(bodies));
                System.out.println(attempt(() -> ColumnBodies.corner(bodies, 3)) + " " + attempt(() -> ColumnBodies.id(bodies, 6))
                        + " " + attempt(() -> ColumnBodies.id(bodies, -1)) + " " + attempt(() -> ColumnBodies.swap(bodies, 0, 6))
                        + " " + attempt(() -> ColumnBodies.swap(bodies, 0, length)) + " " + sum(bodies));
                System.out.println(attempt(() -> bodies.get(length)) + " " + attempt(() -> bodies.get(-1)) + " "
                        + attempt(() -> { ColumnBodies.replace(bodies, length, 1); return ""; }) + " "
                        + attempt(() -> { ColumnBodies.replace(bodies, length, 0); return ""; }) + " " + sum(bodies));
                System.out.println(ColumnBodies.both(bodies, other) + " " + sum(other));
                for (int index = 0; index < rows.length(); index++) rows.set(index, new Body(new Position(index, 1, 2), 3, -index));
                System.out.println(ColumnBodies.copy(rows, bodies) + " " + sum(bodies));
                System.out.println(ColumnBodies.mark(new ColumnWorld(bodies, hits, 2)) + " " + (length > 0 ? hits.get(length - 1) : 0));
                bodies.parallel(4, part -> ColumnBodies.number(part, part.start()));
                System.out.println(sum(bodies));
                // A part of a part, read by Java and changed by native code.
                var parts = bodies.split(2);
                parts.get(1).claim();
                var inner = parts.get(1).split(2);
                inner.get(1).claim();
                ColumnBodies.number(inner.get(1), 7);
                System.out.println(inner.get(1).start() + " " + sum(inner.get(1)) + " " + attempt(() -> bodies.get(0)));
                inner.get(1).close();
                inner.get(0).close();
                parts.get(1).close();
                parts.get(0).close();
                bodies.claim();
                System.out.println(sum(bodies));
            }
        }
        try (var values = SharedColumns.of(Mixed.class, 4)) {
            System.out.println(text(values.get(3)));
            values.set(0, new Mixed(Byte.MIN_VALUE, Double.MIN_VALUE, true, Character.MAX_VALUE, Short.MIN_VALUE, Long.MIN_VALUE, -0.0f, Integer.MAX_VALUE));
            values.set(1, new Mixed((byte) 127, 1.5, false, 'a', (short) 7, -1, Float.NEGATIVE_INFINITY, -5));
            values.set(2, new Mixed((byte) -1, -1e300, true, '\u00e9', (short) -7, 1L << 40, 2.5f, 0));
            for (int turn = 0; turn < 3; turn++) {
                System.out.println(ColumnBodies.turn(values));
                for (int index = 0; index < values.length(); index++) System.out.println(text(values.get(index)));
            }
            System.out.println(attempt(() -> { values.set(0, null); return ""; }));
        }
        var closed = SharedColumns.of(Body.class, 2);
        closed.close();
        closed.close();
        System.out.println(attempt(() -> closed.get(0)) + " " + attempt(() -> ColumnBodies.swap(closed, 0, 1)) + " "
                + attempt(() -> SharedColumns.of(Body.class, -1)) + " " + attempt(() -> ColumnBodies.swap(null, 0, 1)) + " "
                + attempt(() -> SharedColumns.of(int.class, 1)));
    }
}
