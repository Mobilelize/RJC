package demo.bench;

import dev.rjc.runtime.bridge.Id;
import dev.rjc.runtime.bridge.SharedStore;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Random;

/** What ids cost in Java code: {@code <case> <store> <elements...>}. One case and store per process. */
public final class StoreApp {
    private StoreApp() {}

    private interface Work {
        float run();
    }

    private static volatile float sink;

    private static Entity entity(int i) {
        return new Entity(i, 1, 2, 3, 4, 5, 1, 0, 0, 0, 0, 0, 0, 0, 0, i);
    }

    private static void time(String name, int count, int operations, Work work) {
        int calls = Math.max(1, 1_000_000 / operations);
        double best = Double.MAX_VALUE;
        for (int round = 0; round < 25; round++) {
            long start = System.nanoTime();
            float result = 0;
            for (int call = 0; call < calls; call++) result += work.run();
            double ns = (System.nanoTime() - start) / (double) calls / operations;
            sink = result;
            if (round > 9) best = Math.min(best, ns);
        }
        System.out.printf(java.util.Locale.ROOT, "%s %d %.2f%n", name, count, best);
    }

    private static <A> void store(String work, String name, SharedStore<Entity, A> store, int count, java.util.function.Consumer<A> scan) {
        List<Id<Entity>> order = new ArrayList<>();
        for (int i = 0; i < count; i++) order.add(store.spawn(entity(i)));
        Collections.shuffle(order, new Random(1));
        @SuppressWarnings("unchecked")
        Id<Entity>[] ids = order.toArray(new Id[0]);
        switch (work) {
            case "read" -> time(work + " " + name, count, count, () -> {
                float sum = 0;
                for (Id<Entity> id : ids) sum += store.get(id).x();
                return sum;
            });
            case "write" -> time(work + " " + name, count, count, () -> {
                for (Id<Entity> id : ids) {
                    Entity e = store.get(id);
                    store.set(id, new Entity(e.x() + 1, e.y(), e.z(), e.vx(), e.vy(), e.vz(), e.r(), e.f7(), e.f8(), e.f9(), e.f10(), e.f11(), e.f12(), e.f13(), e.f14(), e.f15()));
                }
                return 0;
            });
            case "replace" -> time(work + " " + name, count, count, () -> {
                for (int i = 0; i < ids.length; i++) {
                    store.destroy(ids[i]);
                    ids[i] = store.spawn(entity(i));
                }
                return 0;
            });
            default -> time(work + " " + name, count, count, () -> {
                store.scan(scan);
                return 0;
            });
        }
        store.close();
    }

    /** A new store or list for each run, filled one by one and freed: room for all at first, or grown from nothing. */
    private static void fill(String form, int count) {
        Entity[] entities = new Entity[count];
        for (int i = 0; i < count; i++) entities[i] = entity(i);
        time("fill " + form, count, count, () -> {
            if (form.equals("list")) {
                var list = new ArrayList<Entity>();
                for (Entity entity : entities) list.add(entity);
                return list.get(count - 1).x();
            }
            int first = form.startsWith("grown") ? 0 : count;
            try (SharedStore<Entity, ?> store = form.endsWith("rows") ? SharedStore.rows(Entity.class, first, count) : SharedStore.columns(Entity.class, first, count)) {
                for (Entity entity : entities) store.spawn(entity);
                return store.size();
            }
        });
    }

    public static void main(String[] args) {
        for (int index = 2; index < args.length; index++) {
            int count = Integer.parseInt(args[index]);
            String work = args[0];
            if (work.equals("fill")) {
                fill(args[1], count);
                continue;
            }
            switch (args[1]) {
                case "rows" -> store(work, "rows", SharedStore.rows(Entity.class, count), count, all -> LayoutKernels.oneRows(all, 0.001f));
                case "columns" -> store(work, "columns", SharedStore.columns(Entity.class, count), count, all -> LayoutKernels.oneStore(all, 0.001f));
                default -> {
                    var map = new HashMap<Integer, Entity>();
                    List<Integer> order = new ArrayList<>();
                    for (int i = 0; i < count; i++) {
                        map.put(i, entity(i));
                        order.add(i);
                    }
                    Collections.shuffle(order, new Random(1));
                    Integer[] keys = order.toArray(new Integer[0]);
                    int[] next = {count};
                    time(work + " map", count, count, switch (work) {
                        case "read" -> () -> {
                            float sum = 0;
                            for (Integer key : keys) sum += map.get(key).x();
                            return sum;
                        };
                        case "write" -> () -> {
                            for (Integer key : keys) {
                                Entity e = map.get(key);
                                map.put(key, new Entity(e.x() + 1, e.y(), e.z(), e.vx(), e.vy(), e.vz(), e.r(), e.f7(), e.f8(), e.f9(), e.f10(), e.f11(), e.f12(), e.f13(), e.f14(), e.f15()));
                            }
                            return 0;
                        };
                        case "replace" -> () -> {
                            for (int i = 0; i < keys.length; i++) {
                                map.remove(keys[i]);
                                keys[i] = next[0]++;
                                map.put(keys[i], entity(i));
                            }
                            return 0;
                        };
                        default -> () -> {
                            map.replaceAll((key, e) -> new Entity(e.x() + e.vx() * 0.001f, e.y(), e.z(), e.vx(), e.vy(), e.vz(), e.r(), e.f7(), e.f8(), e.f9(), e.f10(), e.f11(), e.f12(), e.f13(), e.f14(), e.f15()));
                            return 0;
                        };
                    });
                }
            }
        }
    }
}
