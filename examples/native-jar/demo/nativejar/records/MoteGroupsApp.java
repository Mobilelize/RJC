package demo.nativejar.records;

import dev.rjc.runtime.bridge.Groups;
import dev.rjc.runtime.bridge.SharedArray;
import dev.rjc.runtime.bridge.SharedColumns;
import dev.rjc.runtime.bridge.SharedStore;
import dev.rjc.runtime.bridge.Selection;

/** The same motes moved with a branch per mote and group by group: the same positions, bit for bit. */
public final class MoteGroupsApp {
    private MoteGroupsApp() {}

    static SharedStore<Mote, SharedColumns<Mote>> motes(int count, boolean runs) {
        var store = SharedStore.columns(Mote.class, count);
        long seed = 3;
        for (int index = 0; index < count; index++) {
            seed = seed * 6364136223846793005L + 1442695040888963407L;
            float x = (seed >>> 40) / (float) (1 << 24) * 10;
            float vx = ((seed >>> 16 & 0xFFFFFF) / (float) (1 << 24) - 0.5f) * 4;
            // Random kinds, or runs of 1024 of a kind.
            int kind = runs ? index / 1024 % 4 : (int) (seed >>> 62);
            store.spawn(new Mote(x, 5, vx, 1, kind));
        }
        return store;
    }

    public static void main(String[] args) {
        int count = 3000;
        try (var mixed = motes(count, false); var grouped = motes(count, false); SharedArray<Integer> keys = SharedArray.of(int.class, count)) {
            try (var view = grouped.view()) {
                MoteGroups.kinds(view.columns(), keys);
            }
            var text = new StringBuilder();
            try (var all = Selection.all(grouped); var kinds = Groups.byKey(all, keys, 4)) {
                text.append("kinds ").append(kinds.size(0)).append(' ').append(kinds.size(1)).append(' ').append(kinds.size(2))
                        .append(' ').append(kinds.size(3)).append('\n');
                for (int step = 0; step < 50; step++) {
                    mixed.scan(motes -> MoteGroups.stepMixed(motes, 0.02f));
                    grouped.scan(motes -> MoteGroups.stepGroups(motes, kinds.rows(), kinds.starts(), 0.02f));
                }
            }
            double[] totals = new double[2];
            try (var a = mixed.view(); var b = grouped.view()) {
                totals[0] = MoteGroups.total(a.columns());
                totals[1] = MoteGroups.total(b.columns());
            }
            text.append("mixed ").append(totals[0]).append('\n').append("grouped ").append(totals[1]).append('\n');
            text.append("same ").append(totals[0] == totals[1]).append('\n');
            System.out.print(text);
        }
    }
}
