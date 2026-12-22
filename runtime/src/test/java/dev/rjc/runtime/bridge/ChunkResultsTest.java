package dev.rjc.runtime.bridge;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.rjc.runtime.task.Tasks;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

/** Chunk versions of a store and the results computed from them, on Java objects. Proven pure work is simulated here. */
class ChunkResultsTest {
    record Thing(int number, double at) {}

    private static SharedStore<Thing, SharedArray<Thing>> store(int count) {
        var store = SharedStore.rows(Thing.class, 16, 1024);
        store.trackChunks(4);
        for (int index = 0; index < count; index++) store.spawn(new Thing(index, 0));
        return store;
    }

    /** The sum of the numbers in a chunk. */
    private static long sum(SharedView<Thing> rows, int from, int to) {
        long sum = 0;
        for (int row = from; row < to; row++) sum += rows.get(row).number();
        return sum;
    }

    private static ChunkResults<Thing, SharedView<Thing>, Long> sums(SharedStore<Thing, SharedArray<Thing>> store, boolean pure) {
        return ChunkResults.rowsTrusted(store, ChunkResultsTest::sum, pure);
    }

    @Test
    void everyChangeRaisesTheVersionOfItsChunk() {
        try (var store = store(10)) {
            long[] start = store.versions();
            assertEquals(3, start.length);
            var id = store.idAt(5);
            store.set(id, new Thing(50, 0));
            long[] set = store.versions();
            assertEquals(start[0], set[0]);
            assertNotEquals(start[1], set[1]);
            assertEquals(start[2], set[2]);
            // destroy moves the last element (row 9, chunk 2) into row 0 (chunk 0).
            store.destroy(store.idAt(0));
            long[] destroyed = store.versions();
            assertNotEquals(set[0], destroyed[0]);
            assertEquals(set[1], destroyed[1]);
            assertNotEquals(set[2], destroyed[2]);
            // A view reads; a scan may write everything.
            try (var view = store.view()) {
                assertEquals(9, view.size());
            }
            assertArrayEquals(destroyed, store.versions());
            store.scan(all -> {});
            long[] scanned = store.versions();
            for (int chunk = 0; chunk < scanned.length; chunk++) assertNotEquals(destroyed[chunk], scanned[chunk]);
            // Growing keeps the versions of the chunks that were there.
            long[] before = store.versions();
            for (int index = 0; index < 60; index++) store.spawn(new Thing(index, 1));
            assertEquals(before[0], store.versions()[0]);
            assertThrows(IllegalStateException.class, () -> store.trackChunks(8));
            assertThrows(IllegalArgumentException.class, () -> SharedStore.rows(Thing.class, 4).trackChunks(3));
        }
    }

    @Test
    void onlyChangedChunksAreComputedAgainForPureWork() {
        try (var store = store(10)) {
            var sums = sums(store, true);
            assertEquals(List.of(6L, 22L, 17L), sums.refresh());
            assertEquals(3, sums.computed());
            assertEquals(List.of(6L, 22L, 17L), sums.refresh());
            assertEquals(3, sums.computed());
            store.set(store.idAt(9), new Thing(100, 0));
            assertEquals(List.of(6L, 22L, 108L), sums.refresh());
            assertEquals(4, sums.computed());
            // A new element in a new chunk.
            store.spawn(new Thing(7, 0));
            store.spawn(new Thing(7, 0));
            store.spawn(new Thing(7, 0));
            assertEquals(List.of(6L, 22L, 122L, 7L), sums.refresh());
            assertEquals(6, sums.computed());
        }
    }

    @Test
    void workThatIsNotProvenPureRunsForEveryChunk() {
        try (var store = store(10)) {
            var sums = sums(store, false);
            assertEquals(sums.refresh(), sums.refresh());
            assertEquals(6, sums.computed());
            // A lambda, or a method without the compiler's proof, is not proven.
            assertFalse(ChunkResults.rows(store, (rows, from, to) -> 0L).reuses());
            assertFalse(ChunkResults.rows(store, ChunkResultsTest::sum).reuses());
            assertThrows(IllegalStateException.class, () -> ChunkResults.rows(SharedStore.rows(Thing.class, 4), ChunkResultsTest::sum));
        }
    }

    @Test
    void resultsOfAChunkThatChangedMeanwhileAreRefused() {
        try (var store = store(10)) {
            var sums = sums(store, true);
            ChunkResults.Pending<Long> pending;
            try (var view = store.view()) {
                pending = sums.compute(view);
            }
            store.set(store.idAt(1), new Thing(1, 1));
            assertFalse(sums.commit(pending));
            try (var view = store.view()) {
                pending = sums.compute(view);
            }
            assertTrue(sums.commit(pending));
        }
    }

    /**
     * The acceptance scenario of the plan (part 2, section 8): a reader is parked on world 1; the next state is published in the
     * other slot; an optional third is refused while both are busy, and does not run here; world 1 is unloaded and reloaded with
     * the same elements and the same chunk versions before the reader ends. Nothing waits, world 1's memory is not given up
     * while it is read, and its late results go into neither world.
     */
    @Test
    void aDelayedReaderCannotCommitIntoAReloadedWorld() throws Exception {
        try (var tasks = new Tasks(1, 2, 1)) {
            var world = store(10);
            var other = store(10);
            var results = sums(world, true);
            var parked = new CountDownLatch(1);
            var reading = new CountDownLatch(1);
            var late = tasks.reading(world).compute(1, views -> {
                reading.countDown();
                try {
                    parked.await();
                } catch (InterruptedException interrupted) {
                    throw new IllegalStateException(interrupted);
                }
                return results.compute(views.of(world));
            });
            assertTrue(reading.await(10, TimeUnit.SECONDS));
            // The next state goes into the other slot, which a second task reads; it waits for the thread.
            other.set(other.idAt(0), new Thing(1000, 0));
            var next = tasks.reading(other).compute(2, views -> sums(other, true).compute(views.of(other)));
            // An optional third state: no room is left but the reserve, so it is refused and nothing runs on this thread.
            var ran = new boolean[1];
            var optional = tasks.skippable().compute(3, () -> ran[0] = true);
            assertTrue(optional.refused());
            assertFalse(ran[0]);
            // The world is read: it can be neither changed nor given up.
            assertThrows(IllegalStateException.class, () -> world.set(world.idAt(0), new Thing(-1, 0)));
            assertThrows(IllegalStateException.class, world::close);
            // Reloaded with the same elements: the same versions, another store.
            var reloaded = store(10);
            assertArrayEquals(world.versions(), reloaded.versions());
            var reloadedResults = sums(reloaded, true);
            assertEquals(List.of(6L, 22L, 17L), reloadedResults.refresh());
            parked.countDown();
            long[] waited = {0};
            while (!late.finished() || !next.finished()) {
                Thread.sleep(1);
                assertTrue(++waited[0] < 10_000, "the tasks did not end");
            }
            var pending = late.get();
            assertEquals(List.of(6L, 22L, 17L), pending.results());
            // Neither into the new world, whose results stay as they were, nor into the old one after it is closed.
            @SuppressWarnings({"unchecked", "rawtypes"})
            boolean intoReloaded = ((ChunkResults) reloadedResults).commit(pending);
            assertFalse(intoReloaded);
            assertEquals(3, reloadedResults.computed());
            next.get();
            world.close();
            assertFalse(results.commit(pending));
            other.close();
            reloaded.close();
        }
    }
}
