package dev.rjc.runtime.bridge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Random;
import org.junit.jupiter.api.Test;

/** Ids and their elements on Java objects. The StoreBodies example does the same in shared memory, with both layouts. */
class SharedStoreTest {
    record Thing(int number, double at) {}

    @Test
    void anIdFindsItsElementWhereverItMoves() {
        try (var store = SharedStore.rows(Thing.class, 3)) {
            var a = store.spawn(new Thing(1, 1));
            var b = store.spawn(new Thing(2, 2));
            var c = store.spawn(new Thing(3, 3));
            assertThrows(IllegalStateException.class, () -> store.spawn(new Thing(4, 4)));
            assertEquals(a, store.idAt(0));
            store.destroy(a);
            // c moved into the gap.
            assertEquals(c, store.idAt(0));
            assertEquals(new Thing(3, 3), store.get(c));
            var d = store.spawn(new Thing(4, 4));
            // d has a's slot, and a still finds nothing.
            assertEquals(a.slot, d.slot);
            assertNotEquals(a, d);
            assertFalse(store.contains(a));
            assertThrows(NoSuchElementException.class, () -> store.get(a));
            assertThrows(NoSuchElementException.class, () -> store.set(a, new Thing(0, 0)));
            assertThrows(NoSuchElementException.class, () -> store.destroy(a));
            store.set(b, new Thing(5, 5));
            assertEquals(List.of(new Thing(5, 5), new Thing(3, 3), new Thing(4, 4)), List.of(store.get(b), store.get(c), store.get(d)));
            // A refused value changes nothing.
            store.destroy(b);
            assertThrows(NullPointerException.class, () -> store.spawn(null));
            assertEquals(2, store.size());
            assertThrows(ArrayIndexOutOfBoundsException.class, () -> store.idAt(2));
        }
    }

    @Test
    void anIdOfAnotherStoreIsRefused() {
        try (var store = SharedStore.rows(Thing.class, 1); var other = SharedStore.rows(Thing.class, 1)) {
            var mine = store.spawn(new Thing(1, 1));
            var foreign = other.spawn(new Thing(2, 2));
            assertEquals(mine.toString(), foreign.toString());
            assertNotEquals(mine, foreign);
            assertThrows(IllegalArgumentException.class, () -> store.get(foreign));
            assertThrows(IllegalArgumentException.class, () -> store.contains(foreign));
            assertThrows(IllegalArgumentException.class, () -> store.destroy(foreign));
            assertEquals(1, store.size());
        }
    }

    /** The number of uses is unsigned: -2 is the last but one. */
    @Test
    void aSlotThatIsUsedUpNeverComesBack() {
        try (var store = new SharedStore<Thing, SharedArray<Thing>>(SharedArray.of(Thing.class, 3), all -> all, -2)) {
            var ids = new ArrayList<Id<Thing>>();
            for (int use = 0; use < 6; use++) {
                ids.add(store.spawn(new Thing(use, use)));
                store.destroy(ids.get(use));
            }
            assertEquals(0, store.capacity());
            assertThrows(IllegalStateException.class, () -> store.spawn(new Thing(9, 9)));
            for (var id : ids) assertFalse(store.contains(id));
            assertEquals(6, ids.stream().distinct().count());
        }
        // With others alive and free around it.
        try (var store = new SharedStore<Thing, SharedArray<Thing>>(SharedArray.of(Thing.class, 4), all -> all, -1)) {
            var a = store.spawn(new Thing(1, 1));
            var b = store.spawn(new Thing(2, 2));
            store.destroy(a);
            assertEquals(3, store.capacity());
            var c = store.spawn(new Thing(3, 3));
            var d = store.spawn(new Thing(4, 4));
            assertThrows(IllegalStateException.class, () -> store.spawn(new Thing(5, 5)));
            assertEquals(List.of(2, 3, 4), List.of(store.get(b).number(), store.get(c).number(), store.get(d).number()));
            assertFalse(store.contains(a));
        }
    }

    @Test
    void aScanHoldsTheStore() {
        var store = SharedStore.columns(Thing.class, 4);
        var id = store.spawn(new Thing(1, 1));
        store.spawn(new Thing(2, 2));
        var kept = new ArrayList<SharedColumns<Thing>>();
        store.scan(all -> {
            assertEquals(2, all.length());
            all.set(0, new Thing(7, 7));
            assertThrows(IllegalStateException.class, () -> store.get(id));
            assertThrows(IllegalStateException.class, () -> store.destroy(id));
            assertThrows(IllegalStateException.class, () -> store.spawn(new Thing(3, 3)));
            assertThrows(IllegalStateException.class, store::size);
            assertThrows(IllegalStateException.class, () -> store.scan(again -> {}));
            assertThrows(IllegalStateException.class, store::close);
            kept.add(all);
        });
        assertThrows(IllegalStateException.class, () -> kept.get(0).get(0));
        assertEquals(new Thing(7, 7), store.get(id));
        var failure = assertThrows(ArithmeticException.class, () -> store.scan(all -> { throw new ArithmeticException("stop"); }));
        assertEquals(0, failure.getSuppressed().length);
        // The store is usable after a scan that failed.
        store.parallel(3, part -> part.set(0, new Thing(part.start(), 0)));
        assertEquals(new Thing(0, 0), store.get(id));
        // Parts that the work leaves open keep the store refused, until they are closed.
        assertThrows(IllegalStateException.class, () -> store.scan(all -> all.split(2)));
        assertThrows(IllegalStateException.class, () -> store.get(id));
    }

    @Test
    void oneThreadAtATimeHoldsAStore() throws Exception {
        var store = SharedStore.rows(Thing.class, 2);
        var id = store.spawn(new Thing(1, 1));
        var seen = new ArrayList<String>();
        Runnable read = () -> {
            try {
                seen.add(store.get(id).toString());
            } catch (RuntimeException refused) {
                seen.add("refused");
            }
        };
        var first = new Thread(read);
        first.start();
        first.join();
        store.release();
        assertThrows(RuntimeException.class, () -> store.get(id));
        var second = new Thread(() -> {
            store.claim();
            read.run();
            store.destroy(id);
            store.release();
        });
        second.start();
        second.join();
        store.claim();
        assertEquals(List.of("refused", new Thing(1, 1).toString()), seen);
        assertFalse(store.contains(id));
        store.close();
        store.close();
        assertThrows(IllegalStateException.class, () -> store.contains(id));
        assertThrows(IllegalStateException.class, store::size);
    }

    @Test
    void manyRandomStepsAgreeWithAMap() {
        for (int firstGeneration : new int[] {1, -40}) {
            var random = new Random(1618);
            var living = new ArrayList<Id<Thing>>();
            var dead = new ArrayList<Id<Thing>>();
            var expected = new HashMap<Id<Thing>, Thing>();
            try (var store = new SharedStore<Thing, SharedArray<Thing>>(SharedArray.of(Thing.class, 60), all -> all, firstGeneration)) {
                for (int step = 0; step < 20_000; step++) {
                    int action = random.nextInt(4);
                    if (action < 2 && living.size() < store.capacity()) {
                        var thing = new Thing(step, random.nextInt(100));
                        var id = store.spawn(thing);
                        living.add(id);
                        assertEquals(null, expected.put(id, thing));
                    } else if (action == 2 && !living.isEmpty()) {
                        var id = living.remove(random.nextInt(living.size()));
                        store.destroy(id);
                        expected.remove(id);
                        dead.add(id);
                    } else {
                        store.scan(all -> {
                            for (int row = 0; row < all.length(); row++) all.set(row, new Thing(all.get(row).number(), all.get(row).at() + 1));
                        });
                        expected.replaceAll((id, thing) -> new Thing(thing.number(), thing.at() + 1));
                    }
                    assertEquals(living.size(), store.size());
                    for (var id : living) assertEquals(expected.get(id), store.get(id));
                    for (int row = 0; row < store.size(); row++) assertTrue(expected.containsKey(store.idAt(row)));
                    for (int tries = 0; tries < 3 && !dead.isEmpty(); tries++) assertFalse(store.contains(dead.get(random.nextInt(dead.size()))));
                }
                assertEquals(firstGeneration == 1 ? 60 : 0, store.capacity(), "after " + dead.size() + " ends");
            }
        }
    }
}
