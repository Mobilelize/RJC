package demo.nativejar.records;

import dev.rjc.runtime.bridge.Id;
import dev.rjc.runtime.bridge.NativeMemoryBudget;
import dev.rjc.runtime.bridge.SharedColumns;
import dev.rjc.runtime.bridge.SharedColumnsView;
import dev.rjc.runtime.bridge.SharedIds;
import dev.rjc.runtime.bridge.SharedStore;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.atomic.AtomicInteger;

/** Compares chasers in a store with Java objects that refer to each other; the test compares a plain Java run with the native run. */
public final class ChasersApp {
    private ChasersApp() {}

    /** The same as a Java object, with a reference in place of the key. */
    private static final class Runner {
        private float x, y;
        private final float speed;
        private int lost;
        private Runner target;
        private boolean gone;
        private Id<Chaser> id;

        private Runner(float x, float y, float speed, Runner target) {
            this.x = x;
            this.y = y;
            this.speed = speed;
            this.target = target;
        }

        private void step(float time) {
            if (target == null) return;
            if (target.gone) {
                target = null;
                lost++;
                return;
            }
            float otherX = target.x;
            float otherY = target.y;
            x += (otherX - x) * speed * time;
            y += (otherY - y) * speed * time;
        }
    }

    private interface Step<A> {
        void run(A all, SharedIds<Chaser> ids);
    }

    private static <A> void random(String name, SharedStore<Chaser, A> store, Step<A> step) {
        Random random = new Random(11);
        // In the order of the rows, which a destroy changes in the same way.
        List<Runner> runners = new ArrayList<>();
        List<Long> dead = new ArrayList<>();
        int wrong = 0;
        for (int round = 0; round < 5000; round++) {
            int action = random.nextInt(9);
            if (action < 4 && runners.size() < 120) {
                Runner target = runners.isEmpty() || action == 0 ? null : runners.get(random.nextInt(runners.size()));
                Runner runner = new Runner(random.nextInt(100), random.nextInt(100), random.nextFloat(), target);
                runner.id = store.spawn(new Chaser(runner.x, runner.y, runner.speed, target == null ? 0 : store.key(target.id)));
                runners.add(runner);
            } else if (action < 7 && !runners.isEmpty()) {
                int row = random.nextInt(runners.size());
                Runner runner = runners.get(row);
                dead.add(store.key(runner.id));
                store.destroy(runner.id);
                runner.gone = true;
                runners.set(row, runners.get(runners.size() - 1));
                runners.remove(runners.size() - 1);
            } else {
                store.scan((all, ids) -> step.run(all, ids));
                for (Runner runner : runners) runner.step(0.5f);
            }
            for (int row = 0; row < runners.size(); row++) {
                Runner runner = runners.get(row);
                Chaser chaser = store.get(runner.id);
                if (chaser.x() != runner.x || chaser.y() != runner.y || chaser.lost() != runner.lost) wrong++;
                Id<Chaser> target = store.idOf(chaser.target());
                if (target == null ? runner.target != null && !runner.target.gone : !target.equals(runner.target.id)) wrong++;
            }
        }
        int[] found = new int[1];
        store.scan((all, ids) -> {
            for (long key : dead) if (Chasers.row(ids, key) != -1) found[0]++;
            for (int row = 0; row < runners.size(); row++) {
                long key = Chasers.key(ids, row);
                if (Chasers.row(ids, key) != row || ids.row(key) != row || ids.key(row) != key) found[0]++;
            }
        });
        for (int row = 0; row < runners.size(); row++) if (!store.idOf(store.key(store.idAt(row))).equals(runners.get(row).id)) wrong++;
        float sum = 0;
        for (Runner runner : runners) sum += runner.x;
        System.out.println(name + " wrong " + wrong + ", found " + found[0] + ", living " + runners.size() + ", ended " + dead.size() + ", sum " + sum);
    }

    private static String attempt(Runnable work) {
        try {
            work.run();
            return "done";
        } catch (RuntimeException failure) {
            return failure.getClass().getSimpleName() + " " + (failure instanceof IllegalStateException ? failure.getMessage() : "");
        }
    }

    public static void main(String[] args) {
        if (args.length > 0) {
            bench(args[0], Integer.parseInt(args[1]));
            return;
        }
        try (var columns = SharedStore.columns(Chaser.class, 0, 120); var rows = SharedStore.rows(Chaser.class, 120)) {
            random("columns", columns, (all, ids) -> Chasers.step(all, ids, 0.5f));
            random("rows", rows, (all, ids) -> Chasers.stepRows(all, ids, 0.5f));
        }
        try (var store = SharedStore.columns(Chaser.class, 2, 50)) {
            for (int i = 0; i < 40; i++) store.spawn(new Chaser(i, 0, 1, 0));
            int[] aimed = new int[1];
            store.scan((all, ids) -> aimed[0] = Chasers.aim(new Chase(all, ids, 0)));
            AtomicInteger near = new AtomicInteger();
            store.parallel(4, (part, ids) -> near.addAndGet(Chasers.near(part, ids, part.start())));
            System.out.println("aimed " + aimed[0] + ", near " + near.get());
            List<SharedIds<Chaser>> kept = new ArrayList<>();
            store.scan((all, ids) -> {
                kept.add(ids);
                // No element, no slot, a slot that was never used, a wrong use of a slot.
                for (long key : new long[] {0, -1, 1L << 32 | 60, 1L << 32 | 45, 2L << 32 | 3, 1L << 32 | 3, Long.MIN_VALUE, 3}) {
                    System.out.print(Chasers.row(ids, key) + " " + ids.row(key) + ", ");
                }
                System.out.println(attempt(() -> Chasers.key(ids, 40)) + attempt(() -> Chasers.key(ids, -1)) + attempt(() -> Chasers.key(ids, 39)));
            });
            long key = store.key(store.idAt(3));
            System.out.println(attempt(() -> Chasers.row(kept.get(0), key)) + "; " + attempt(() -> kept.get(0).row(key)) + "; "
                    + attempt(() -> Chasers.row(null, key)));
            System.out.println(store.idOf(0) + " " + store.idOf(key) + " " + store.idOf(-1));
        }
        for (int threads : new int[] {1, 3, 8}) together(threads);
        System.out.println("bytes left " + NativeMemoryBudget.snapshot().inUseBytes());
    }

    /** Every chaser moves at the same time, read from a copy; the parts of the store are written by several threads. */
    private static void together(int threads) {
        try (var store = SharedStore.columns(Chaser.class, 5, 1000); var copy = SharedColumns.of(Chaser.class, 2000)) {
            Random random = new Random(3);
            for (int i = 0; i < 1000; i++) {
                long target = i == 0 || i % 9 == 0 ? 0 : store.key(store.idAt(random.nextInt(i)));
                store.spawn(new Chaser(random.nextInt(100), random.nextInt(100), random.nextFloat(), target));
            }
            for (int i = 0; i < 50; i++) store.destroy(store.idAt(random.nextInt(store.size())));
            double[] spread = new double[1];
            for (int step = 0; step < 20; step++) {
                store.scan((all, ids) -> {
                    // The second half, whose columns begin elsewhere.
                    var halves = copy.split(2);
                    halves.get(1).claim();
                    stepTogether(all, ids, halves.get(1), threads);
                    for (var half : halves) half.close();
                    copy.claim();
                });
            }
            float sum = 0;
            int lost = 0;
            for (int row = 0; row < store.size(); row++) {
                sum += store.get(store.idAt(row)).x();
                lost += store.get(store.idAt(row)).lost();
            }
            List<SharedColumnsView<Chaser>> kept = new ArrayList<>();
            store.scan(all -> {
                try (var view = all.view()) {
                    spread[0] = Chasers.spread(new Seen(view), view);
                    kept.add(view);
                    System.out.print(attempt(() -> all.get(0)) + "; " + attempt(() -> view.get(950)) + "; ");
                }
            });
            System.out.println(attempt(() -> Chasers.spread(new Seen(kept.get(0)), kept.get(0))) + "; " + attempt(() -> kept.get(0).get(0)));
            System.out.println("together " + sum + ", lost " + lost + ", spread " + spread[0]);
        }
    }

    private static void stepTogether(SharedColumns<Chaser> all, SharedIds<Chaser> ids, SharedColumns<Chaser> copy, int threads) {
        Chasers.copy(all, copy);
        try (var before = copy.view()) {
            all.parallel(threads, part -> Chasers.stepPart(before, ids, part, part.start(), 0.01f));
        }
    }

    /** {@code <objects|columns|rows|together1|together8> <count>}: nanoseconds for each chaser of a step; targets lie anywhere. */
    private static void bench(String form, int count) {
        Random random = new Random(5);
        Runner[] runners = new Runner[count];
        for (int i = 0; i < count; i++) runners[i] = new Runner(random.nextFloat(), random.nextFloat(), 0.5f, null);
        for (Runner runner : runners) runner.target = runners[random.nextInt(count)];
        double best = Double.MAX_VALUE;
        try (var columns = SharedStore.columns(Chaser.class, count); var rows = SharedStore.rows(Chaser.class, count);
             var copy = SharedColumns.of(Chaser.class, count)) {
            for (int i = 0; i < count; i++) {
                // The first use of slot n gives the key of n.
                runners[i].id = columns.spawn(new Chaser(runners[i].x, runners[i].y, 0.5f, 0));
                rows.spawn(new Chaser(runners[i].x, runners[i].y, 0.5f, 0));
            }
            for (int i = 0; i < count; i++) {
                long key = columns.key(runners[i].target.id);
                columns.update(runners[i].id, c -> c.aim(key));
                rows.update(rows.idAt(i), c -> c.aim(key));
            }
            int calls = Math.max(1, 1_000_000 / count);
            for (int round = 0; round < 40; round++) {
                long start = System.nanoTime();
                for (int call = 0; call < calls; call++) {
                    switch (form) {
                        case "columns" -> columns.scan((all, ids) -> Chasers.step(all, ids, 0.01f));
                        case "together1" -> columns.scan((all, ids) -> stepTogether(all, ids, copy, 1));
                        case "together8" -> columns.scan((all, ids) -> stepTogether(all, ids, copy, 8));
                        case "rows" -> rows.scan((all, ids) -> Chasers.stepRows(all, ids, 0.01f));
                        default -> {
                            for (Runner runner : runners) runner.step(0.01f);
                        }
                    }
                }
                if (round > 9) best = Math.min(best, (System.nanoTime() - start) / (double) calls / count);
            }
        }
        System.out.printf(java.util.Locale.ROOT, "%s %d %.2f%n", form, count, best);
    }
}
