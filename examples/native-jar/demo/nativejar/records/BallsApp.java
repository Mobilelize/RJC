package demo.nativejar.records;

import dev.rjc.runtime.bridge.Id;
import dev.rjc.runtime.bridge.SharedArray;
import dev.rjc.runtime.bridge.SharedColumns;
import dev.rjc.runtime.bridge.SharedStore;
import java.util.Random;

/** Prints what the balls do; the test compares a plain Java run with the native run. */
public final class BallsApp {
    private BallsApp() {}

    private static Ball ball(Random random) {
        return new Ball(2 + random.nextInt(96), 2 + random.nextInt(96), random.nextInt(40) - 20, random.nextInt(40) - 20,
                0.5 + random.nextInt(3) * 0.5);
    }

    private static String show(Ball ball) {
        return ball.x() + " " + ball.y() + " " + ball.energy() + " " + ball.hits();
    }

    private static double energy(SharedColumns<Ball> all) {
        double energy = 0;
        for (int i = 0; i < all.length(); i++) energy += all.get(i).energy();
        return energy;
    }

    public static void main(String[] args) {
        if (args.length > 0) {
            bench(args[0], Integer.parseInt(args[1]));
            return;
        }
        try (var columns = SharedColumns.of(Ball.class, 120); var rows = SharedArray.of(Ball.class, 120)) {
            Random random = new Random(3);
            for (int i = 0; i < 120; i++) {
                Ball ball = ball(random);
                columns.set(i, ball);
                rows.set(i, ball);
            }
            System.out.println("energy " + (float) energy(columns));
            Balls.collideRows(rows);
            int touched = Balls.collide(columns);
            int different = 0;
            for (int i = 0; i < 120; i++) if (!show(columns.get(i)).equals(show(rows.get(i)))) different++;
            System.out.println("first " + touched + ", different " + different);
            for (int step = 0; step < 300; step++) {
                Balls.move(columns, 0.02, 100);
                touched += Balls.collide(columns);
            }
            System.out.println("touched " + touched + ", energy " + (float) energy(columns));
            for (int i = 0; i < 120; i += 17) System.out.println(i + " " + show(columns.get(i)));
            for (int[] pair : new int[][] {{4, 4}, {-1, 4}, {4, 120}, {3, 4}}) {
                String before = show(columns.get(4));
                try {
                    Balls.one(columns, pair[0], pair[1]);
                    System.out.println("done");
                } catch (RuntimeException failure) {
                    System.out.println(failure.getClass().getSimpleName() + " " + before.equals(show(columns.get(4))));
                }
            }
        }
        try (var store = SharedStore.rows(Ball.class, 4)) {
            Id<Ball> a = store.spawn(new Ball(0, 0, 1, 0, 1));
            Id<Ball> b = store.spawn(new Ball(1, 0, -1, 0, 1));
            store.pair(a, b, (one, other) -> one.bounce(other));
            System.out.println(show(store.get(a)) + " / " + show(store.get(b)));
            try {
                store.pair(a, a, (one, other) -> one.bounce(other));
            } catch (RuntimeException failure) {
                System.out.println(failure.getClass().getSimpleName());
            }
        }
    }

    /** {@code <objects|columns|rows> <count>}: nanoseconds for each pair of one pass over all pairs. */
    private static void bench(String form, int count) {
        Random random = new Random(3);
        Ball[] objects = new Ball[count];
        // A large table: few balls touch.
        for (int i = 0; i < count; i++) objects[i] = new Ball(random.nextDouble() * 1000, random.nextDouble() * 1000, 1, -1, 0.5);
        double best = Double.MAX_VALUE;
        try (var columns = SharedColumns.of(Ball.class, count); var rows = SharedArray.of(Ball.class, count)) {
            for (int i = 0; i < count; i++) {
                columns.set(i, objects[i]);
                rows.set(i, objects[i]);
            }
            for (int round = 0; round < 40; round++) {
                long start = System.nanoTime();
                switch (form) {
                    case "columns" -> Balls.collide(columns);
                    case "rows" -> Balls.collideRows(rows);
                    default -> {
                        for (int i = 0; i < count; i++) {
                            for (int j = i + 1; j < count; j++) if (objects[i].touches(objects[j])) objects[i].bounce(objects[j]);
                        }
                    }
                }
                if (round > 9) best = Math.min(best, (System.nanoTime() - start) / (count * (count - 1) / 2.0));
            }
        }
        System.out.printf(java.util.Locale.ROOT, "%s %d %.3f%n", form, count, best);
    }
}
