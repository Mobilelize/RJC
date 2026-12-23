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

    /** Grows from nothing, also while slots are used up, and agrees with a map. */
    @Test
    void aStoreGrowsAndItsIdsStayGood() {
        for (int firstGeneration : new int[] {1, -3}) {
            var random = new Random(577);
            var dead = new ArrayList<Id<Thing>>();
            var expected = new HashMap<Id<Thing>, Thing>();
            var living = new ArrayList<Id<Thing>>();
            try (var store = new SharedStore<Thing, SharedArray<Thing>>(SharedArray.of(Thing.class, 0), all -> all, firstGeneration,
                    length -> SharedArray.of(Thing.class, length), 500)) {
                for (int step = 0; step < 4000; step++) {
                    if (random.nextInt(5) < 3) {
                        var thing = new Thing(step, step);
                        int room = store.capacity();
                        try {
                            var id = store.spawn(thing);
                            assertEquals(null, expected.put(id, thing));
                            living.add(id);
                        } catch (IllegalStateException full) {
                            assertEquals(room, living.size());
                            assertEquals(room, store.capacity());
                        }
                    } else if (!living.isEmpty()) {
                        var id = living.remove(random.nextInt(living.size()));
                        store.destroy(id);
                        expected.remove(id);
                        dead.add(id);
                    }
                    assertEquals(living.size(), store.size());
                    if (step % 7 == 0) for (var id : living) assertEquals(expected.get(id), store.get(id));
                    if (step % 7 == 0) for (var id : dead) assertFalse(store.contains(id));
                }
                assertTrue(firstGeneration == 1 ? store.capacity() == 500 : store.capacity() < 500);
            }
        }
    }

    /** The tables of a scan agree with the store after every kind of change, also while slots are used up. */
    @Test
    void keysFindWhatIdsFind() {
        for (int firstGeneration : new int[] {1, -5}) {
            var random = new Random(1414);
            var ids = new ArrayList<Id<Thing>>();
            try (var store = new SharedStore<Thing, SharedArray<Thing>>(SharedArray.of(Thing.class, 1), all -> all, firstGeneration,
                    length -> SharedArray.of(Thing.class, length), 40); var rows = SharedArray.of(int.class, 40)) {
                for (int step = 0; step < 2000; step++) {
                    int action = random.nextInt(9);
                    if (action < 5) {
                        try {
                            ids.add(store.spawn(new Thing(step, step)));
                        } catch (IllegalStateException full) {
                            assertEquals(store.capacity(), store.size());
                        }
                    } else if (action < 7 && store.size() > 0) {
                        store.destroy(store.idAt(random.nextInt(store.size())));
                    } else if (action == 7) {
                        int count = 0;
                        for (int row = 0; row < store.size(); row++) if (random.nextBoolean()) rows.set(count++, row);
                        store.destroyRows(rows, count);
                    } else if (action == 8) {
                        int count = 0;
                        for (int row = 0; row < store.size(); row++) if (random.nextBoolean()) rows.set(count++, row);
                        int made = step;
                        try {
                            store.replaceRows(rows, count, row -> new Thing(made, row));
                        } catch (IllegalStateException full) {
                            assertEquals(store.capacity(), store.size());
                        }
                        for (int row = 0; row < store.size(); row++) ids.add(store.idAt(row));
                    }
                    // Not before some changes were made without the tables.
                    if (step < 50) continue;
                    var some = ids.subList(Math.max(0, ids.size() - 60), ids.size());
                    var expected = new HashMap<Long, Integer>();
                    for (int row = 0; row < store.size(); row++) expected.put(store.key(store.idAt(row)), row);
                    var keys = new ArrayList<Long>();
                    for (var id : some) {
                        long key = store.key(id);
                        keys.add(key);
                        assertNotEquals(0, key);
                        assertEquals(store.contains(id) ? id : null, store.idOf(key));
                    }
                    store.scan((all, lookup) -> {
                        for (long key : keys) assertEquals(expected.getOrDefault(key, -1), lookup.row(key));
                        expected.forEach((key, row) -> assertEquals(key, lookup.key(row)));
                        assertEquals(-1, lookup.row(0));
                        assertThrows(ArrayIndexOutOfBoundsException.class, () -> lookup.key(all.length()));
                    });
                }
            }
        }
    }

    @Test
    void keysGoWithTheStore() throws Exception {
        var store = SharedStore.rows(Thing.class, 2, 10);
        var a = store.spawn(new Thing(1, 1));
        try (var other = SharedStore.rows(Thing.class, 1)) {
            assertThrows(IllegalArgumentException.class, () -> other.key(a));
        }
        var kept = new ArrayList<SharedIds<Thing>>();
        assertThrows(ArithmeticException.class, () -> store.scan((all, ids) -> {
            kept.add(ids);
            throw new ArithmeticException("stop");
        }));
        assertThrows(IllegalStateException.class, () -> kept.get(0).row(store.key(a)));
        store.release();
        assertThrows(RuntimeException.class, () -> store.key(a));
        var failures = new ArrayList<Throwable>();
        var second = new Thread(() -> {
            try {
                store.claim();
                for (int index = 0; index < 5; index++) store.spawn(new Thing(index, 0));
                store.scan((all, ids) -> assertEquals(4, ids.row(ids.key(4))));
                store.release();
            } catch (Throwable failure) {
                failures.add(failure);
            }
        });
        second.start();
        second.join();
        assertEquals(List.of(), failures);
        // Closes what the other thread released.
        store.close();
        store.close();
        assertThrows(IllegalStateException.class, () -> store.scan((all, ids) -> {}));
    }

    @Test
    void growingIsBoundedAndChangesNothingWhenItFails() {
        boolean[] refuse = {false};
        try (var store = new SharedStore<Thing, SharedArray<Thing>>(SharedArray.of(Thing.class, 2), all -> all, 1, length -> {
            if (refuse[0]) throw new OutOfMemoryError("no " + length);
            return SharedArray.of(Thing.class, length);
        }, 11)) {
            var a = store.spawn(new Thing(1, 1));
            store.spawn(new Thing(2, 2));
            refuse[0] = true;
            assertThrows(OutOfMemoryError.class, () -> store.spawn(new Thing(3, 3)));
            assertEquals(2, store.size());
            assertEquals(2, store.capacity());
            assertEquals(new Thing(1, 1), store.get(a));
            refuse[0] = false;
            // Refused before anything grows.
            assertThrows(NullPointerException.class, () -> store.spawn(null));
            assertThrows(IllegalStateException.class, () -> store.reserve(10));
            assertThrows(IllegalStateException.class, () -> store.reserve(Integer.MAX_VALUE));
            assertThrows(IllegalArgumentException.class, () -> store.reserve(-1));
            assertEquals(2, store.capacity());
            store.reserve(1);
            assertEquals(4, store.capacity());
            store.reserve(2);
            assertEquals(4, store.capacity());
            store.reserve(5);
            assertEquals(8, store.capacity());
            var kept = new ArrayList<SharedArray<Thing>>();
            store.scan(all -> {
                kept.add(all);
                assertThrows(IllegalStateException.class, () -> store.reserve(9));
                assertThrows(IllegalStateException.class, () -> store.reserve(0));
            });
            store.reserve(9);
            assertEquals(11, store.capacity());
            assertThrows(IllegalStateException.class, () -> kept.get(0).get(0));
            assertEquals(new Thing(1, 1), store.get(a));
        }
        assertThrows(IllegalArgumentException.class, () -> SharedStore.rows(Thing.class, 3, 2));
        try (var fixed = SharedStore.columns(Thing.class, 1)) {
            fixed.spawn(new Thing(1, 1));
            assertThrows(IllegalStateException.class, () -> fixed.reserve(1));
        }
    }

    /** The second thread uses the store only after it has claimed what the first one grew. */
    @Test
    void aStoreThatGrewGoesToAnotherThread() throws Exception {
        var store = SharedStore.columns(Thing.class, 1, 1000);
        var ids = new ArrayList<Id<Thing>>();
        for (int index = 0; index < 100; index++) ids.add(store.spawn(new Thing(index, 0)));
        store.release();
        var failures = new ArrayList<Throwable>();
        var second = new Thread(() -> {
            try {
                store.claim();
                for (int index = 100; index < 600; index++) ids.add(store.spawn(new Thing(index, 0)));
                store.release();
            } catch (Throwable failure) {
                failures.add(failure);
            }
        });
        second.start();
        second.join();
        assertEquals(List.of(), failures);
        store.claim();
        for (int index = 0; index < 600; index++) assertEquals(index, store.get(ids.get(index)).number());
        store.close();
        assertThrows(IllegalStateException.class, () -> store.spawn(new Thing(0, 0)));
    }

    @Test
    void workOnAPairMayUseTheStore() {
        try (var store = SharedStore.rows(Thing.class, 2, 100)) {
            var a = store.spawn(new Thing(1, 1));
            var b = store.spawn(new Thing(2, 2));
            assertThrows(dev.rjc.rust.Panic.class, () -> store.pair(a, a, (x, y) -> {}));
            // The store grows in the middle.
            store.pair(a, b, (x, y) -> store.spawn(new Thing(3, 3)));
            var c = store.idAt(2);
            // c moves into the row of a, which nothing is put back to.
            assertThrows(NoSuchElementException.class, () -> store.pair(a, b, (x, y) -> store.destroy(a)));
            assertEquals(new Thing(3, 3), store.get(c));
            assertEquals(new Thing(2, 2), store.get(b));
            assertEquals(c, store.idAt(0));
        }
    }

    @Test
    void destroyingRowsTogetherIsDestroyingEach() {
        for (int firstGeneration : new int[] {1, -6}) {
            var random = new Random(2718);
            var ids = new ArrayList<Id<Thing>>();
            var others = new ArrayList<Id<Thing>>();
            try (var store = new SharedStore<Thing, SharedArray<Thing>>(SharedArray.of(Thing.class, 40), all -> all, firstGeneration);
                 var single = new SharedStore<Thing, SharedArray<Thing>>(SharedArray.of(Thing.class, 40), all -> all, firstGeneration);
                 var rows = SharedArray.of(int.class, 40)) {
                for (int step = 0; step < 3000; step++) {
                    while (store.size() < store.capacity() && random.nextInt(12) != 0) {
                        var thing = new Thing(step, random.nextInt(1000));
                        ids.add(store.spawn(thing));
                        others.add(single.spawn(thing));
                    }
                    int count = 0;
                    int often = random.nextInt(5);
                    for (int row = 0; row < store.size(); row++) if (random.nextInt(5) <= often) rows.set(count++, row);
                    store.destroyRows(rows, count);
                    for (int index = count - 1; index >= 0; index--) single.destroy(single.idAt(rows.get(index)));
                    assertEquals(single.size(), store.size());
                    assertEquals(single.capacity(), store.capacity());
                    for (int row = 0; row < store.size(); row++) {
                        assertEquals(single.idAt(row).toString(), store.idAt(row).toString());
                        assertEquals(single.get(single.idAt(row)), store.get(store.idAt(row)));
                    }
                    for (int index = Math.max(0, ids.size() - 100); index < ids.size(); index++) {
                        assertEquals(single.contains(others.get(index)), store.contains(ids.get(index)));
                    }
                }
                assertEquals(firstGeneration == 1 ? 40 : 0, store.capacity());
            }
        }
    }

    @Test
    void aWrongRowEndsNoElement() {
        try (var store = SharedStore.rows(Thing.class, 4); var rows = SharedArray.of(int.class, 4)) {
            var ids = new ArrayList<Id<Thing>>();
            for (int index = 0; index < 3; index++) ids.add(store.spawn(new Thing(index, index)));
            for (int[] wrong : new int[][] {{0, 0}, {1, 0}, {0, 3}, {-1, 0}}) {
                for (int index = 0; index < 2; index++) rows.set(index, wrong[index]);
                assertThrows(RuntimeException.class, () -> store.destroyRows(rows, 2));
                for (var id : ids) assertTrue(store.contains(id));
            }
            assertThrows(IllegalArgumentException.class, () -> store.destroyRows(rows, 5));
            assertThrows(IllegalArgumentException.class, () -> store.destroyRows(rows, -1));
            store.destroyRows(rows, 0);
            store.scan(all -> assertThrows(IllegalStateException.class, () -> store.destroyRows(rows, 0)));
            assertEquals(3, store.size());
            for (int index = 0; index < 3; index++) rows.set(index, index);
            store.destroyRows(rows, 3);
            assertEquals(0, store.size());
        }
    }

    /** Replacing rows is destroying each element and spawning the new one into its row; also while slots are used up. */
    @Test
    void replacingRowsIsDestroyingAndSpawningInPlace() {
        for (int firstGeneration : new int[] {1, -4}) {
            var random = new Random(1618);
            var dead = new ArrayList<Id<Thing>>();
            try (var store = new SharedStore<Thing, SharedArray<Thing>>(SharedArray.of(Thing.class, 8), all -> all, firstGeneration,
                    length -> SharedArray.of(Thing.class, length), 64); var rows = SharedArray.of(int.class, 64)) {
                for (int step = 0; step < 3000; step++) {
                    while (store.size() < 40 && random.nextInt(8) != 0) store.spawn(new Thing(step, -1));
                    var before = new ArrayList<Id<Thing>>();
                    var things = new ArrayList<Thing>();
                    for (int row = 0; row < store.size(); row++) {
                        before.add(store.idAt(row));
                        things.add(store.get(store.idAt(row)));
                    }
                    int count = 0;
                    for (int row = 0; row < store.size(); row++) if (random.nextInt(4) == 0) rows.set(count++, row);
                    int made = step;
                    try {
                        store.replaceRows(rows, count, row -> new Thing(made, row));
                    } catch (IllegalStateException full) {
                        // Generations used up and no room to grow: nothing changed.
                        assertEquals(before.size(), store.size());
                        for (int row = 0; row < store.size(); row++) assertEquals(before.get(row), store.idAt(row));
                        continue;
                    }
                    assertEquals(before.size(), store.size());
                    var replaced = new boolean[store.size()];
                    for (int index = 0; index < count; index++) replaced[rows.get(index)] = true;
                    for (int row = 0; row < store.size(); row++) {
                        var id = store.idAt(row);
                        if (replaced[row]) {
                            assertFalse(store.contains(before.get(row)));
                            assertNotEquals(before.get(row), id);
                            assertEquals(new Thing(step, row), store.get(id));
                            dead.add(before.get(row));
                        } else {
                            assertEquals(before.get(row), id);
                            assertEquals(things.get(row), store.get(id));
                        }
                    }
                    if (step % 50 == 0) for (var id : dead) assertFalse(store.contains(id));
                    if (step % 3 == 0 && store.size() > 0) store.destroy(store.idAt(random.nextInt(store.size())));
                }
                if (firstGeneration == 1) assertEquals(64, store.capacity());
            }
        }
    }

    @Test
    void aFailedReplacementChangesNothing() {
        try (var store = SharedStore.rows(Thing.class, 4); var rows = SharedArray.of(int.class, 4)) {
            var ids = new ArrayList<Id<Thing>>();
            for (int index = 0; index < 3; index++) ids.add(store.spawn(new Thing(index, index)));
            for (int[] wrong : new int[][] {{0, 0}, {1, 0}, {0, 3}, {-1, 0}}) {
                for (int index = 0; index < 2; index++) rows.set(index, wrong[index]);
                assertThrows(RuntimeException.class, () -> store.replaceRows(rows, 2, row -> new Thing(9, row)));
            }
            rows.set(0, 0);
            rows.set(1, 2);
            assertThrows(IllegalArgumentException.class, () -> store.replaceRows(rows, 5, row -> new Thing(9, row)));
            assertThrows(NullPointerException.class, () -> store.replaceRows(rows, 2, row -> row == 2 ? null : new Thing(9, row)));
            assertThrows(ArithmeticException.class, () -> store.replaceRows(rows, 2, row -> new Thing(9, 1 / (row - 2))));
            assertThrows(IllegalStateException.class, () -> store.replaceRows(rows, 2, row -> {
                if (row == 0) store.destroy(ids.get(1));
                return new Thing(9, row);
            }));
            store.scan(all -> assertThrows(IllegalStateException.class, () -> store.replaceRows(rows, 0, row -> null)));
            // Only the destroy inside the last made happened.
            assertTrue(store.contains(ids.get(0)));
            assertFalse(store.contains(ids.get(1)));
            assertTrue(store.contains(ids.get(2)));
            assertEquals(2, store.size());
            store.replaceRows(rows, 1, row -> new Thing(7, row));
            assertFalse(store.contains(ids.get(0)));
            assertEquals(new Thing(7, 0), store.get(store.idAt(0)));
            assertEquals(2, store.size());
        }
    }
}
