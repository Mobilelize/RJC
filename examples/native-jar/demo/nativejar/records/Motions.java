package demo.nativejar.records;

import dev.rjc.runtime.bridge.SharedArray;
import dev.rjc.runtime.bridge.SharedColumns;

/** Native loops that call the methods of a Columnar class. */
public final class Motions {
    private Motions() {}

    public static void advance(SharedColumns<Motion> all, float time) {
        all.each(m -> m.advance(time));
    }

    public static void advanceRows(SharedArray<Motion> all, float time) {
        all.each(m -> m.advance(time));
    }

    /** The same with a loop of one's own; gives back how many moved. */
    public static int advanceSome(SharedColumns<Motion> all, int every, float time) {
        int moved = 0;
        for (int i = 0; i < all.length(); i += every) {
            Motion m = all.get(i);
            if (m.stopped()) continue;
            m.advance(time);
            all.set(i, m);
            moved++;
        }
        return moved;
    }

    /** Fails with parts 0, and with more than 100, in the middle of the work: what came before stays. */
    public static void push(SharedColumns<Motion> all, float by, int first) {
        all.each(m -> {
            int parts = first - m.steps();
            if (m.stopped()) return;
            Position much = new Position(by, 0, 0);
            m.push(much, parts);
        });
    }

    /** A change to a copy stays in the copy; a new object replaces an element. */
    public static double copies(SharedArray<Motion> all) {
        Motion copy = all.get(0);
        copy.advance(1);
        Position still = all.get(0).at();
        double seen = copy.x() - still.x() + all.get(0).steps();
        copy = new Motion(7, seen);
        all.set(1, copy);
        copy.advance(2);
        all.set(2, new Motion(copy.x(), 3));
        all.set(3, all.get(1));
        return seen;
    }
}
