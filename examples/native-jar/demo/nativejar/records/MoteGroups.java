package demo.nativejar.records;

import dev.rjc.runtime.bridge.SharedArray;
import dev.rjc.runtime.bridge.SharedColumns;
import dev.rjc.runtime.bridge.SharedColumnsView;
import dev.rjc.runtime.bridge.SharedView;

/** Moving motes of four kinds: every mote with a branch on its kind, or group by group with the kind fixed. */
public final class MoteGroups {
    private MoteGroups() {}

    /** Writes the kind of each mote, the key to group by. */
    public static void kinds(SharedColumnsView<Mote> all, SharedArray<Integer> keys) {
        for (int i = 0; i < all.length(); i++) keys.set(i, all.get(i).kind());
    }

    /** Every mote in row order, the kind tested for each. */
    public static void stepMixed(SharedColumns<Mote> all, float time) {
        for (int i = 0; i < all.length(); i++) {
            Mote mote = all.get(i);
            all.set(i, moved(mote, mote.kind(), time));
        }
    }

    /** The rows of each kind together: rows from starts[kind] up to starts[kind + 1]. */
    public static void stepGroups(SharedColumns<Mote> all, SharedView<Integer> rows, SharedView<Integer> starts, float time) {
        for (int kind = 0; kind + 1 < starts.length(); kind++) {
            int to = starts.get(kind + 1);
            for (int k = starts.get(kind); k < to; k++) {
                int row = rows.get(k);
                all.set(row, moved(all.get(row), kind, time));
            }
        }
    }

    private static Mote moved(Mote mote, int kind, float time) {
        float x = mote.x(), y = mote.y(), vx = mote.vx(), vy = mote.vy();
        if (kind == 0) {
            // Falls.
            vy -= 9.8f * time;
        } else if (kind == 1) {
            // Drifts, slowing down.
            vx *= 0.99f;
            vy *= 0.99f;
        } else if (kind == 2) {
            // Turns: the velocity rotates a little.
            float turned = vx * 0.998f - vy * 0.0628f;
            vy = vx * 0.0628f + vy * 0.998f;
            vx = turned;
        }
        x += vx * time;
        y += vy * time;
        if (kind == 3 && y < 0) {
            // Bounces off the floor.
            y = -y;
            vy = -vy * 0.5f;
        }
        return new Mote(x, y, vx, vy, mote.kind());
    }

    /** {@link #stepMixed} with more work, which differs by kind: kind k takes 2 + 3k smaller steps. */
    public static void stepMixedHeavy(SharedColumns<Mote> all, float time) {
        for (int i = 0; i < all.length(); i++) {
            Mote mote = all.get(i);
            all.set(i, movedHeavy(mote, mote.kind(), time));
        }
    }

    /** {@link #stepGroups} with the work of {@link #stepMixedHeavy}. */
    public static void stepGroupsHeavy(SharedColumns<Mote> all, SharedView<Integer> rows, SharedView<Integer> starts, float time) {
        for (int kind = 0; kind + 1 < starts.length(); kind++) {
            int to = starts.get(kind + 1);
            for (int k = starts.get(kind); k < to; k++) {
                int row = rows.get(k);
                all.set(row, movedHeavy(all.get(row), kind, time));
            }
        }
    }

    private static Mote movedHeavy(Mote mote, int kind, float time) {
        int steps = 2 + 3 * kind;
        float part = time / steps;
        Mote moved = mote;
        for (int step = 0; step < steps; step++) moved = moved(moved, kind, part);
        return moved;
    }

    /** A sum of all positions, to compare results. */
    public static double total(SharedColumnsView<Mote> all) {
        double sum = 0;
        for (int i = 0; i < all.length(); i++) {
            Mote mote = all.get(i);
            sum += mote.x() * 3 + mote.y();
        }
        return sum;
    }
}
