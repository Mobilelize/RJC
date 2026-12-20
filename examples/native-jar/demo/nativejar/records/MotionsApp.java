package demo.nativejar.records;

import dev.rjc.runtime.bridge.Id;
import dev.rjc.runtime.bridge.SharedArray;
import dev.rjc.runtime.bridge.SharedColumns;
import dev.rjc.runtime.bridge.SharedStore;

/** Prints what the motions do; the test compares a plain Java run with the native run. */
public final class MotionsApp {
    private MotionsApp() {}

    private static String show(Motion m) {
        return m.at() + " " + m.speed() + " " + m.steps() + " " + m.stopped();
    }

    public static void main(String[] args) {
        try (var columns = SharedColumns.of(Motion.class, 300); var rows = SharedArray.of(Motion.class, 300)) {
            System.out.println("zeros " + show(columns.get(299)) + " / " + show(rows.get(0)));
            for (int i = 0; i < 300; i++) {
                columns.set(i, new Motion(i, i * 0.1));
                rows.set(i, new Motion(i, i * 0.1));
            }
            for (int step = 0; step < 120; step++) {
                float time = step % 7 * 0.2f;
                Motions.advance(columns, time);
                Motions.advanceRows(rows, time);
                if (step % 40 == 0) System.out.println(step + " moved " + Motions.advanceSome(columns, 3, 0.5f));
            }
            for (int i = 0; i < 300; i += 37) System.out.println(i + " " + show(columns.get(i)) + " / " + show(rows.get(i)));
            // A copy on the JVM is a copy too.
            Motion copy = rows.get(5);
            copy.push(new Position(50, 0, 0), 1);
            System.out.println(copy.speed() + " " + rows.get(5).speed());
            rows.set(5, copy);
            copy.push(new Position(50, 0, 0), 1);
            System.out.println(copy.speed() + " " + rows.get(5).speed());
            rows.set(0, new Motion(1, 2.5));
            System.out.println("copies " + Motions.copies(rows) + " " + show(rows.get(1)) + " / " + show(rows.get(2)) + " / " + show(rows.get(3)));
        }
        try (var columns = SharedColumns.of(Motion.class, 6)) {
            for (int i = 0; i < 6; i++) {
                Motion m = new Motion(i, 1);
                for (int step = 0; step < i; step++) m.advance(1);
                columns.set(i, m);
            }
            Motions.push(columns, 10, 9);
            for (int i = 0; i < 6; i++) System.out.print(columns.get(i).speed() + " ");
            System.out.println();
            try {
                Motions.push(columns, 10, 3);
                System.out.println("no failure");
            } catch (ArithmeticException expected) {
                System.out.println("division by zero");
            }
            for (int i = 0; i < 6; i++) System.out.print(columns.get(i).speed() + " ");
            System.out.println();
        }
        try (var store = SharedStore.columns(Motion.class, 10)) {
            Id<Motion> a = store.spawn(new Motion(1, 2));
            Id<Motion> b = store.spawn(new Motion(3, 4));
            store.scan(all -> Motions.advance(all, 0.5f));
            store.update(b, m -> m.advance(1));
            store.destroy(a);
            System.out.println(show(store.get(b)) + " " + store.contains(a));
        }
    }
}
