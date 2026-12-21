package demo.nativejar.records;

import dev.rjc.runtime.bridge.Id;
import dev.rjc.runtime.bridge.NativeMemoryBudget;
import dev.rjc.runtime.bridge.SharedStore;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;
import java.util.function.Consumer;

/** Bodies that come and go between native steps, compared with a map of Java objects; the test compares a plain Java run with the native run. */
public final class StoreBodiesApp {
    private StoreBodiesApp() {}

    private interface Work {
        Object run();
    }

    private static String attempt(Work work) {
        try {
            return String.valueOf(work.run());
        } catch (RuntimeException | Error failure) {
            return failure.getClass().getSimpleName();
        }
    }

    private static <A> void random(String name, SharedStore<Body, A> store, int most, Consumer<A> step) {
        Random random = new Random(7);
        ArrayList<Id<Body>> living = new ArrayList<>();
        ArrayList<Id<Body>> dead = new ArrayList<>();
        Map<Id<Body>, Body> expected = new HashMap<>();
        int wrong = 0;
        for (int round = 0; round < 4000; round++) {
            int action = random.nextInt(8);
            if (action < 4 && living.size() < most) {
                Body body = new Body(new Position(random.nextInt(50), round, -round), random.nextInt(5), round);
                Id<Body> id = store.spawn(body);
                living.add(id);
                expected.put(id, body);
            } else if (action < 7 && !living.isEmpty()) {
                Id<Body> id = living.remove(random.nextInt(living.size()));
                store.destroy(id);
                expected.remove(id);
                dead.add(id);
            } else {
                store.scan(step);
                for (Map.Entry<Id<Body>, Body> entry : expected.entrySet()) {
                    Body body = entry.getValue();
                    Position at = body.position();
                    entry.setValue(new Body(new Position(at.x() + body.speed() * 0.5f, at.y(), at.z()), body.speed(), body.id()));
                }
            }
            if (store.size() != living.size()) wrong++;
            for (Id<Body> id : living) if (!store.get(id).equals(expected.get(id))) wrong++;
            if (!dead.isEmpty() && store.contains(dead.get(random.nextInt(dead.size())))) wrong++;
        }
        float sum = 0;
        for (Id<Body> id : living) sum += store.get(id).position().x();
        System.out.println(name + " wrong " + wrong + ", living " + living.size() + ", ended " + dead.size() + ", sum " + sum);
    }

    public static void main(String[] args) {
        try (var rows = SharedStore.rows(Body.class, 150); var columns = SharedStore.columns(Body.class, 150)) {
            random("rows", rows, 150, all -> StoreBodies.stepRows(all, 0.5f));
            random("columns", columns, 150, all -> StoreBodies.stepColumns(all, 0.5f));
        }
        try (var rows = SharedStore.rows(Body.class, 0, 150); var columns = SharedStore.columns(Body.class, 0, 150)) {
            random("growing rows", rows, 150, all -> StoreBodies.stepRows(all, 0.5f));
            random("growing columns", columns, 150, all -> StoreBodies.stepColumns(all, 0.5f));
            System.out.println(rows.capacity() + " " + columns.capacity());
        }
        System.out.println("bytes left " + NativeMemoryBudget.snapshot().inUseBytes());
        try (var store = SharedStore.columns(Body.class, 5)) {
            store.scan(all -> System.out.println("none " + StoreBodies.farthest(all)));
            var ids = new ArrayList<Id<Body>>();
            for (int index = 0; index < 5; index++) ids.add(store.spawn(new Body(new Position(index * 3 % 5, 0, 0), 1, index)));
            System.out.println(attempt(() -> store.spawn(new Body(new Position(0, 0, 0), 0, 0))));
            store.destroy(ids.get(0));
            int[] row = new int[1];
            store.scan(all -> row[0] = StoreBodies.farthest(all));
            Id<Body> farthest = store.idAt(row[0]);
            System.out.println(ids.indexOf(farthest) + " " + store.get(farthest).position().x());
            System.out.println(attempt(() -> store.get(ids.get(0))) + " " + attempt(() -> {
                store.scan(all -> store.destroy(farthest));
                return "";
            }) + " " + store.contains(farthest));
            store.parallel(2, part -> StoreBodies.stepColumns(part, 2));
            System.out.println(store.get(farthest).position().x() + " " + store.size());
        }
    }
}
