package demo.bench;

import dev.rjc.runtime.bridge.SharedColumns;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Random;

/** {@code <loop> <objects|shuffled|methods|records> <elements...>}: one loop and layout per process. */
public final class ThingApp {
    private ThingApp() {}

    private static Thing thing(int i) { return new Thing(i, 1, 2, 0.5f, 0.25f, 0.125f, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1); }

    private static void objects(String loop, Thing[] all, float time) {
        switch (loop) {
            case "one" -> { for (Thing t : all) t.one(time); }
            case "move" -> { for (Thing t : all) t.move(time); }
            default -> { for (Thing t : all) t.bounce(time); }
        }
    }

    private static void time(String name, int count, Runnable work) {
        int calls = Math.max(1, 4_000_000 / count);
        double best = Double.MAX_VALUE;
        for (int round = 0; round < 30; round++) {
            long start = System.nanoTime();
            for (int call = 0; call < calls; call++) work.run();
            double ns = (System.nanoTime() - start) / (double) calls / count;
            if (round > 9) best = Math.min(best, ns);
        }
        System.out.printf(java.util.Locale.ROOT, "%s %d %.3f%n", name, count, best);
    }

    private static void run(String loop, SharedColumns<Thing> all, float time) {
        switch (loop) {
            case "one" -> ThingKernels.one(all, time);
            case "move" -> ThingKernels.move(all, time);
            default -> ThingKernels.bounce(all, time);
        }
    }

    public static void main(String[] args) {
        float time = 0.001f;
        for (int index = 2; index < args.length; index++) {
            int count = Integer.parseInt(args[index]);
            String loop = args[0], name = loop + " " + args[1];
            try (var columns = SharedColumns.of(Thing.class, count); var records = SharedColumns.of(Entity.class, count)) {
                var list = new ArrayList<Thing>();
                for (int i = 0; i < count; i++) {
                    list.add(thing(i));
                    columns.set(i, thing(i));
                    records.set(i, new Entity(i, 1, 2, 0.5f, 0.25f, 0.125f, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1));
                }
                Thing[] same = list.toArray(new Thing[0]);
                // All forms compute the same.
                for (int step = 0; step < 3; step++) {
                    objects(loop, same, 1);
                    run(loop, columns, 1);
                    if (loop.equals("one")) ThingKernels.oneRecord(records, 1);
                    if (loop.equals("move")) ThingKernels.moveRecord(records, 1);
                }
                for (int i = 0; i < count; i++) {
                    if (same[i].x() != columns.get(i).x() || !loop.equals("bounce") && same[i].x() != records.get(i).x()) throw new AssertionError("differs at " + i);
                }
                switch (args[1]) {
                    case "objects" -> time(name, count, () -> objects(loop, same, time));
                    case "shuffled" -> {
                        // As objects lie in memory after a program has run for a while.
                        Collections.shuffle(list, new Random(1));
                        Thing[] mixed = list.toArray(new Thing[0]);
                        time(name, count, () -> objects(loop, mixed, time));
                    }
                    case "methods" -> time(name, count, () -> run(loop, columns, time));
                    default -> time(name, count, loop.equals("one") ? () -> ThingKernels.oneRecord(records, time) : () -> ThingKernels.moveRecord(records, time));
                }
            }
        }
    }
}
