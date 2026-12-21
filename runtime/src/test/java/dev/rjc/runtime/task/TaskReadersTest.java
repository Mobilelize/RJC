package dev.rjc.runtime.task;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.rjc.runtime.bridge.Lendable;
import dev.rjc.runtime.bridge.SharedArray;
import dev.rjc.runtime.bridge.SharedColumns;
import dev.rjc.runtime.bridge.SharedStore;
import java.util.ArrayList;
import java.util.Random;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;
import java.util.function.BiConsumer;
import org.junit.jupiter.api.Test;

/** Tasks that read the same memory at once. Also run on Java 8, 11 and 17 (OldJvmCases). */
class TaskReadersTest {
    record Thing(int number) {}

    private static SharedArray<Integer> numbers() {
        return SharedArray.of(int.class, 1);
    }

    private static void finish(Task<?>... tasks) {
        long end = System.nanoTime() + 20_000_000_000L;
        for (Task<?> task : tasks) {
            while (!task.finished()) {
                if (System.nanoTime() > end) throw new AssertionError("the task never ended: " + task.state());
                Thread.yield();
            }
        }
    }

    /** Copies the number, once as many tasks as the barrier wants are inside at the same time. */
    private static BiConsumer<SharedArray<Integer>, Views> copy(SharedArray<Integer> from, CyclicBarrier together) {
        return (out, views) -> {
            var view = views.of(from);
            try {
                together.await(20, TimeUnit.SECONDS);
            } catch (Exception alone) {
                throw new AssertionError(alone);
            }
            out.set(0, view.get(0));
        };
    }

    @Test
    void tasksReadAtTheSameTime() {
        try (var tasks = new Tasks(3, 8); var data = numbers(); var a = numbers(); var b = numbers(); var c = numbers()) {
            var together = new CyclicBarrier(3);
            for (int round = 1; round < 50; round++) {
                int number = round;
                var wrote = tasks.offer(round, data, array -> array.set(0, number));
                var one = tasks.after(wrote).reading(data).offer(round, a, copy(data, together));
                var two = tasks.after(wrote).reading(data).offer(round, b, copy(data, together));
                // After another reader is after what it reads.
                var three = tasks.after(wrote).reading(data).offer(round, c, copy(data, together));
                var last = tasks.after(one, two, three).offer(round, data, array -> array.set(0, array.get(0) * 2));
                finish(last);
                wrote.take();
                assertEquals(round, one.take().get(0));
                assertEquals(round, two.take().get(0));
                assertEquals(round, three.take().get(0));
                assertThrows(RuntimeException.class, () -> data.get(0));
                assertEquals(round * 2, last.take().get(0));
            }
        }
    }

    @Test
    void theLastReaderTakenGivesTheMemoryBack() {
        try (var tasks = new Tasks(2, 8); var data = numbers(); var a = numbers(); var b = numbers()) {
            data.set(0, 4);
            var together = new CyclicBarrier(2);
            var one = tasks.reading(data).offer(1, a, copy(data, together));
            var two = tasks.reading(data).offer(2, b, copy(data, together));
            finish(one, two);
            assertThrows(RuntimeException.class, () -> data.get(0));
            two.take();
            assertThrows(RuntimeException.class, () -> data.get(0));
            one.take();
            data.set(0, 5);
            // Again, one after the other: the view is made anew.
            for (int round = 0; round < 3; round++) {
                var again = tasks.reading(data).offer(3, a, (out, views) -> out.set(0, views.of(data).get(0)));
                finish(again);
                assertEquals(5, again.take().get(0));
                data.set(0, 5);
            }
        }
    }

    @Test
    void aMissingOrderIsRefused() {
        try (var tasks = new Tasks(1, 20); var data = numbers(); var a = numbers(); var b = numbers(); var c = numbers()) {
            var wrote = tasks.offer(1, data, array -> array.set(0, 1));
            BiConsumer<SharedArray<Integer>, Views> read = (out, views) -> out.set(0, views.of(data).get(0));
            assertThrows(IllegalStateException.class, () -> tasks.reading(data).offer(2, a, read));
            var one = tasks.after(wrote).reading(data).offer(2, a, read);
            // Others read already, but this one does not say after which writing.
            assertThrows(IllegalStateException.class, () -> tasks.reading(data).offer(3, b, read));
            var two = tasks.after(one).reading(data).offer(3, b, read);
            // One that writes names every reader.
            assertThrows(IllegalStateException.class, () -> tasks.offer(4, data, array -> {}));
            assertThrows(IllegalStateException.class, () -> tasks.after(wrote, two).offer(4, data, array -> {}));
            // Nor does one task read and write the same.
            assertThrows(IllegalStateException.class, () -> tasks.after(one, two).reading(data).offer(4, c, read, data));
            // None of these changed anything.
            c.set(0, 1);
            var three = tasks.after(one).reading(data).offer(5, c, read);
            var next = tasks.after(one, two, three).offer(6, data, array -> array.set(0, 2));
            assertThrows(IllegalStateException.class, () -> tasks.after(one).reading(data).offer(7, numbers(), read));
            finish(next);
            wrote.take();
            for (var task : new Task<?>[] {one, two, three}) task.take();
            assertEquals(1, a.get(0) * b.get(0) * c.get(0));
            assertEquals(2, next.take().get(0));
            // Readers that were taken need not be named.
            var late = tasks.reading(data).offer(8, a, read);
            finish(late);
            late.take();
            var free = tasks.offer(9, data, array -> array.set(0, 3));
            finish(free);
            free.take();
        }
    }

    @Test
    void aReaderCannotWriteAndReadsOnlyWhatItStated() {
        try (var tasks = new Tasks(1, 8); var data = numbers(); var other = numbers(); var a = numbers()) {
            for (var work : new ArrayList<BiConsumer<SharedArray<Integer>, Views>>(java.util.Arrays.asList(
                    (out, views) -> data.set(0, 1),
                    (out, views) -> data.get(0),
                    (out, views) -> views.of(other)))) {
                var task = tasks.reading(data).offer(1, a, work);
                finish(task);
                assertEquals(Task.State.FAILED, task.state());
                assertThrows(CompletionException.class, task::take);
                data.set(0, 0);
                other.set(0, 0);
            }
        }
    }

    @Test
    void failuresAndCancelledReadersKeepTheMemoryInOrder() {
        try (var tasks = new Tasks(1, 8); var data = numbers(); var a = numbers(); var b = numbers()) {
            var fails = tasks.offer(1, data, array -> {
                throw new IllegalArgumentException();
            });
            var reads = tasks.after(fails).reading(data).offer(2, a, (out, views) -> {});
            var also = tasks.after(fails).reading(data).offer(3, b, (out, views) -> {});
            finish(reads, also);
            assertEquals(Task.State.CANCELLED, reads.state());
            assertThrows(CompletionException.class, fails::take);
            assertThrows(CancellationException.class, reads::take);
            assertThrows(CancellationException.class, also::take);
            data.set(0, 1);
            // One reader fails, the other does not mind.
            var bad = tasks.reading(data).offer(4, a, (out, views) -> {
                throw new IllegalArgumentException();
            });
            var good = tasks.reading(data).offer(5, b, (out, views) -> out.set(0, views.of(data).get(0)));
            finish(bad, good);
            assertThrows(CompletionException.class, bad::take);
            assertEquals(1, good.take().get(0));
            data.set(0, 1);
        }
    }

    @Test
    void aRefusedReaderChangesNothing() {
        try (var tasks = new Tasks(1, 1); var data = numbers(); var a = numbers(); var b = numbers(); var c = numbers()) {
            var inside = new CyclicBarrier(2);
            var running = tasks.reading(data).offer(1, a, copy(data, inside));
            while (running.state() != Task.State.RUNNING) Thread.yield();
            var waits = tasks.reading(data).offer(2, b, (out, views) -> {});
            assertTrue(tasks.reading(data).offer(3, c, (out, views) -> {}).refused());
            assertTrue(tasks.after(running, waits).offer(3, data, array -> {}).refused());
            c.set(0, 1);
            try {
                inside.await(20, TimeUnit.SECONDS);
            } catch (Exception alone) {
                throw new AssertionError(alone);
            }
            finish(running, waits);
            running.take();
            waits.take();
            data.set(0, 1);
        }
    }

    @Test
    void aStoreIsReadByIdFromManyThreads() {
        for (boolean columns : new boolean[] {false, true}) {
            try (var tasks = new Tasks(2, 4); var a = numbers(); var b = numbers();
                 var store = columns ? null : SharedStore.rows(Thing.class, 4);
                 var other = columns ? SharedStore.columns(Thing.class, 4) : null) {
                SharedStore<Thing, ?> used = columns ? other : store;
                used.spawn(new Thing(1));
                var id = used.spawn(new Thing(7));
                var gone = used.spawn(new Thing(9));
                used.destroy(gone);
                BiConsumer<SharedArray<Integer>, Views> read = (out, views) -> {
                    var view = views.of(used);
                    int all = 0;
                    if (columns) for (int row = 0; row < view.size(); row++) all += view.columns().get(row).number();
                    else for (int row = 0; row < view.size(); row++) all += view.rows().get(row).number();
                    if (view.contains(gone)) all = -1;
                    out.set(0, all * 100 + view.get(id).number());
                };
                var one = tasks.reading(used).offer(1, a, read);
                var two = tasks.reading(used).offer(2, b, read);
                finish(one, two);
                assertEquals(807, one.take().get(0));
                assertEquals(807, two.take().get(0));
                used.spawn(new Thing(3));
                assertEquals(3, used.size());
                // Its tables for ids go along.
                used.scan((all, ids) -> {});
                var three = tasks.reading(used).offer(3, a, read);
                finish(three);
                assertEquals(1107, three.take().get(0));
                used.scan((all, ids) -> {});
                try (var view = used.view()) {
                    assertThrows(IllegalStateException.class, used::size);
                    assertThrows(IllegalStateException.class, () -> used.spawn(new Thing(1)));
                    assertEquals(new Thing(7), view.get(id));
                    if (columns) assertThrows(IllegalStateException.class, view::rows);
                    else assertThrows(IllegalStateException.class, view::columns);
                    view.close();
                    assertThrows(IllegalStateException.class, () -> view.get(id));
                    assertThrows(IllegalStateException.class, () -> view.contains(id));
                }
                assertEquals(3, used.size());
            }
        }
    }

    @Test
    void columnsAreRead() {
        try (var tasks = new Tasks(1, 1); var data = SharedColumns.of(Thing.class, 2); var a = numbers()) {
            data.set(1, new Thing(6));
            var task = tasks.reading(data).offer(1, a, (out, views) -> out.set(0, views.of(data).get(1).number()));
            finish(task);
            assertEquals(6, task.take().get(0));
            data.set(0, new Thing(1));
        }
    }

    /** Random graphs in which most tasks read: they end as the same work done one after the other. */
    @Test
    void randomGraphsAgreeWithASerialRun() {
        int together = 0;
        for (int seed = 0; seed < 300; seed++) {
            var random = new Random(seed);
            var arrays = new ArrayList<SharedArray<Integer>>();
            for (int index = 0; index < 6; index++) arrays.add(numbers());
            int[] serial = new int[6];
            // For each array the last task that writes it, and those that read it since.
            var writer = new Task<?>[6];
            var reader = new ArrayList<ArrayList<Task<?>>>();
            for (int index = 0; index < 6; index++) reader.add(new ArrayList<>());
            var offered = new ArrayList<Task<SharedArray<Integer>>>();
            var expected = new ArrayList<Task.State>();
            var tasks = new Tasks(1 + random.nextInt(4), 100);
            for (int step = 0; step < 40; step++) {
                int to = random.nextInt(6);
                int one = (to + 1 + random.nextInt(2)) % 6;
                int two = (to + 3 + random.nextInt(3)) % 6;
                var before = new ArrayList<Task<?>>();
                if (writer[to] != null && reader.get(to).isEmpty()) before.add(writer[to]);
                before.addAll(reader.get(to));
                for (int place : new int[] {one, two}) {
                    if (!reader.get(place).isEmpty()) together++;
                    if (writer[place] != null) before.add(writer[place]);
                }
                boolean runs = true;
                for (Task<?> earlier : before) runs &= expected.get(offered.indexOf(earlier)) == Task.State.DONE;
                boolean fails = random.nextInt(25) == 0;
                int number = step;
                var first = arrays.get(one);
                var second = arrays.get(two);
                var task = tasks.after(before.toArray(new Task<?>[0])).reading(new Lendable[] {first, second}).offer(number, arrays.get(to), (out, views) -> {
                    out.set(0, out.get(0) * 31 + views.of(first).get(0) * 7 + views.of(second).get(0) + number);
                    if (fails) throw new IllegalArgumentException();
                });
                assertFalse(task.refused());
                offered.add(task);
                expected.add(!runs ? Task.State.CANCELLED : fails ? Task.State.FAILED : Task.State.DONE);
                writer[to] = task;
                reader.get(to).clear();
                reader.get(one).add(task);
                reader.get(two).add(task);
                if (runs) serial[to] = serial[to] * 31 + serial[one] * 7 + serial[two] + number;
            }
            finish(offered.toArray(new Task<?>[0]));
            var states = new ArrayList<Task.State>();
            for (Task<?> task : offered) states.add(task.state());
            assertEquals(expected, states, "seed " + seed);
            java.util.Collections.shuffle(offered, random);
            for (Task<?> task : offered) {
                try {
                    task.take();
                } catch (CompletionException | CancellationException ended) {
                    assertTrue(task.state() != Task.State.DONE);
                }
            }
            int[] found = new int[6];
            for (int place = 0; place < 6; place++) found[place] = arrays.get(place).get(0);
            assertArrayEquals(serial, found, "seed " + seed);
            assertTrue(tasks.readers.isEmpty());
            tasks.close();
            for (var array : arrays) array.close();
        }
        assertTrue(together > 1000);
    }
}
