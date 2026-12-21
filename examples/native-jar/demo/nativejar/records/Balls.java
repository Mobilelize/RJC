package demo.nativejar.records;

import dev.rjc.runtime.bridge.SharedArray;
import dev.rjc.runtime.bridge.SharedColumns;

/** Native loops over pairs of objects. */
public final class Balls {
    private Balls() {}

    public static void move(SharedColumns<Ball> all, double time, double size) {
        all.each(ball -> ball.move(time, size));
    }

    /** Every ball against every later one. Gives back how many touched. */
    public static int collide(SharedColumns<Ball> all) {
        int touched = 0;
        for (int i = 0; i < all.length(); i++) {
            Ball a = all.get(i);
            for (int j = i + 1; j < all.length(); j++) {
                if (!a.touches(all.get(j))) continue;
                Ball b = all.get(j);
                a.bounce(b);
                all.set(j, b);
                touched++;
            }
            all.set(i, a);
        }
        return touched;
    }

    /** The same through pair, on elements in one piece. */
    public static void collideRows(SharedArray<Ball> all) {
        for (int i = 0; i < all.length(); i++) {
            for (int j = i + 1; j < all.length(); j++) {
                all.pair(i, j, (a, b) -> {
                    if (!a.touches(b)) return;
                    a.bounce(b);
                });
            }
        }
    }

    /** Fails if the two are one, or if one is not there; then nothing changed. */
    public static void one(SharedColumns<Ball> all, int first, int second) {
        all.pair(first, second, (a, b) -> a.bounce(b));
    }
}
