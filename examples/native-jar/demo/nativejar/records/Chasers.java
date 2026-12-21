package demo.nativejar.records;

import dev.rjc.runtime.bridge.SharedArray;
import dev.rjc.runtime.bridge.SharedColumns;
import dev.rjc.runtime.bridge.SharedColumnsView;
import dev.rjc.runtime.bridge.SharedIds;

/** Native loops over objects that refer to others. */
public final class Chasers {
    private Chasers() {}

    /** One after the other, so a later one sees where the earlier ones went. */
    public static void step(SharedColumns<Chaser> all, SharedIds<Chaser> ids, float time) {
        for (int i = 0; i < all.length(); i++) {
            Chaser c = all.get(i);
            int target = ids.row(c.target());
            if (target >= 0) {
                c.follow(all.get(target), time);
            } else if (c.target() != 0) {
                c.lose();
            }
            all.set(i, c);
        }
    }

    public static void stepRows(SharedArray<Chaser> all, SharedIds<Chaser> ids, float time) {
        all.each(c -> {
            int target = ids.row(c.target());
            if (target >= 0) {
                c.follow(all.get(target), time);
            } else if (c.target() != 0) {
                c.lose();
            }
        });
    }

    /**
     * A step for a part, on several threads: each chaser follows where its target was before the step, wherever
     * in the store that is. So the result does not depend on the number of threads.
     */
    public static void stepPart(SharedColumnsView<Chaser> before, SharedIds<Chaser> ids, SharedColumns<Chaser> part, int start, float time) {
        for (int i = 0; i < part.length(); i++) {
            Chaser c = before.get(start + i);
            int target = ids.row(c.target());
            if (target >= 0) {
                c.follow(before.get(target), time);
            } else if (c.target() != 0) {
                c.lose();
            }
            part.set(i, c);
        }
    }

    public static void copy(SharedColumns<Chaser> all, SharedColumns<Chaser> to) {
        for (int i = 0; i < all.length(); i++) to.set(i, all.get(i));
    }

    /** Reads one field of all through a record, and the same view twice. */
    public static double spread(Seen seen, SharedColumnsView<Chaser> again) {
        double sum = 0;
        for (int i = 0; i < seen.all().length(); i++) sum += seen.all().get(i).x() - middle(again);
        return sum;
    }

    private static float middle(SharedColumnsView<Chaser> all) {
        return all.get(all.length() / 2).x();
    }

    /** Whoever has no target gets the one after it. */
    public static int aim(Chase chase) {
        int aimed = 0;
        for (int i = 0; i < chase.all().length(); i++) {
            Chaser c = chase.all().get(i);
            if (c.target() != 0) continue;
            c.aim(next(chase.ids(), i, chase.all().length()));
            chase.all().set(i, c);
            aimed++;
        }
        return aimed;
    }

    private static long next(SharedIds<Chaser> ids, int row, int length) {
        return ids.key((row + 1) % length);
    }

    /** Counts for a part, on several threads, whose targets are in this part. */
    public static int near(SharedColumns<Chaser> part, SharedIds<Chaser> ids, int start) {
        int near = 0;
        for (int i = 0; i < part.length(); i++) {
            int target = ids.row(part.get(i).target());
            if (target >= start && target < start + part.length()) near++;
        }
        return near;
    }

    public static int row(SharedIds<Chaser> ids, long key) {
        return ids.row(key);
    }

    public static long key(SharedIds<Chaser> ids, int row) {
        return ids.key(row);
    }
}
