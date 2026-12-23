package demo.bench;

import demo.nativejar.records.Mote;
import demo.nativejar.records.MoteGroups;
import dev.rjc.runtime.bridge.Groups;
import dev.rjc.runtime.bridge.SharedArray;
import dev.rjc.runtime.bridge.SharedColumns;
import dev.rjc.runtime.bridge.SharedStore;
import dev.rjc.runtime.bridge.Selection;

/**
 * Grouping by key against a branch per element, with the kernels of the MoteGroups example: {@code <count> <random|runs>
 * [heavy]}; heavy is the work that differs by kind (2 + 3k steps for kind k).
 * Motes of four kinds, at random or in runs of 1024. µs per frame: mixed (a branch on each mote's kind, row order); grouped with
 * the grouping made anew each frame (keys written natively, Groups.byKey on the JVM) and with groups kept from frame to frame,
 * as they are while no mote comes or goes; and the grouping alone. Best of 500 frames after 500, the forms in turns. Both stores
 * must end with the same positions.
 */
public final class GroupKernelsApp {
    private GroupKernelsApp() {}

    private static SharedStore<Mote, SharedColumns<Mote>> motes(int count, boolean runs) {
        var store = SharedStore.columns(Mote.class, count);
        long seed = 3;
        for (int index = 0; index < count; index++) {
            seed = seed * 6364136223846793005L + 1442695040888963407L;
            float x = (seed >>> 40) / (float) (1 << 24) * 10;
            float vx = ((seed >>> 16 & 0xFFFFFF) / (float) (1 << 24) - 0.5f) * 4;
            int kind = runs ? index / 1024 % 4 : (int) (seed >>> 62);
            store.spawn(new Mote(x, 5, vx, 1, kind));
        }
        return store;
    }

    public static void main(String[] args) {
        int count = Integer.parseInt(args[0]);
        boolean runs = args[1].equals("runs");
        boolean heavy = args.length > 2 && args[2].equals("heavy");
        float time = 0.001f;
        try (var mixed = motes(count, runs); var grouped = motes(count, runs); var kept = motes(count, runs);
             SharedArray<Integer> keys = SharedArray.of(int.class, count)) {
            double tMixed = Double.MAX_VALUE, tEach = Double.MAX_VALUE, tKept = Double.MAX_VALUE, tGrouping = Double.MAX_VALUE;
            Groups<Mote> keptGroups;
            try (var view = kept.view()) {
                MoteGroups.kinds(view.columns(), keys);
            }
            var keptAll = Selection.all(kept);
            keptGroups = Groups.byKey(keptAll, keys, 4);
            for (int frame = 0; frame < 1000; frame++) {
                long start = System.nanoTime();
                if (heavy) mixed.scan(all -> MoteGroups.stepMixedHeavy(all, time));
                else mixed.scan(all -> MoteGroups.stepMixed(all, time));
                double a = (System.nanoTime() - start) / 1000.0;

                start = System.nanoTime();
                try (var view = grouped.view()) {
                    MoteGroups.kinds(view.columns(), keys);
                }
                double grouping;
                long made;
                try (var all = Selection.all(grouped); var groups = Groups.byKey(all, keys, 4)) {
                    made = System.nanoTime();
                    grouping = (made - start) / 1000.0;
                    if (heavy) grouped.scan(motes -> MoteGroups.stepGroupsHeavy(motes, groups.rows(), groups.starts(), time));
                    else grouped.scan(motes -> MoteGroups.stepGroups(motes, groups.rows(), groups.starts(), time));
                }
                double b = (System.nanoTime() - start) / 1000.0;

                start = System.nanoTime();
                if (heavy) kept.scan(motes -> MoteGroups.stepGroupsHeavy(motes, keptGroups.rows(), keptGroups.starts(), time));
                else kept.scan(motes -> MoteGroups.stepGroups(motes, keptGroups.rows(), keptGroups.starts(), time));
                double c = (System.nanoTime() - start) / 1000.0;
                if (frame >= 500) {
                    tMixed = Math.min(tMixed, a);
                    tEach = Math.min(tEach, b);
                    tKept = Math.min(tKept, c);
                    tGrouping = Math.min(tGrouping, grouping);
                }
            }
            keptGroups.close();
            keptAll.close();
            double[] totals = new double[3];
            try (var a = mixed.view(); var b = grouped.view(); var c = kept.view()) {
                totals[0] = MoteGroups.total(a.columns());
                totals[1] = MoteGroups.total(b.columns());
                totals[2] = MoteGroups.total(c.columns());
            }
            if (totals[0] != totals[1] || totals[0] != totals[2]) throw new AssertionError(totals[0] + " " + totals[1] + " " + totals[2]);
            System.out.printf("%s, %d motes, %s kinds: mixed %.1f us, grouped each frame %.1f us (grouping %.1f), groups kept %.1f us%n",
                    heavy ? "heavy" : "light", count, runs ? "runs of" : "random", tMixed, tEach, tGrouping, tKept);
        }
    }
}
