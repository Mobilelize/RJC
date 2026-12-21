package dev.rjc.runtime.task;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.rjc.runtime.bridge.Lendable;
import dev.rjc.runtime.bridge.NativeMemoryBudget;
import dev.rjc.runtime.bridge.SharedArray;
import dev.rjc.runtime.bridge.SharedStore;
import dev.rjc.runtime.bridge.SharedView;
import java.util.ArrayDeque;
import java.util.Random;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

/** Also run on Java 8, 11 and 17 (OldJvmCases). */
class TasksTest {
    record Thing(int number) {}

    private static SharedArray<Integer> numbers() {
        return SharedArray.of(int.class, 4);
    }

    private static void finish(Task<?> task) {
        long end = System.nanoTime() + 20_000_000_000L;
        while (!task.finished()) {
            if (System.nanoTime() > end) throw new AssertionError("the task never ended: " + task.state());
            Thread.yield();
        }
    }

    private static void await(CountDownLatch latch) {
        try {
            latch.await();
        } catch (InterruptedException failure) {
            throw new AssertionError(failure);
        }
    }

    /** One thread, room for one, and a task that runs until the latch opens. */
    private static final class Busy implements AutoCloseable {
        final Tasks tasks = new Tasks(1, 1);
        final CountDownLatch open = new CountDownLatch(1);
        final SharedArray<Integer> own = numbers();
        final Task<SharedArray<Integer>> running;

        Busy() {
            var begun = new CountDownLatch(1);
            running = tasks.offer(0, own, array -> {
                begun.countDown();
                await(open);
                array.set(0, 7);
            });
            await(begun);
        }

        @Override
        public void close() {
            open.countDown();
            tasks.close();
            own.close();
        }
    }

    @Test
    void theLenderGetsTheResultAndItsDataBack() {
        try (var tasks = new Tasks(1, 1); var store = SharedStore.rows(Thing.class, 3); var output = numbers()) {
            var id = store.spawn(new Thing(20));
            var task = tasks.offer(42, output, array -> {
                array.set(0, store.get(id).number() + 1);
                store.set(id, new Thing(5));
            }, store);
            // Lent, whether the task has begun or not.
            assertThrows(RuntimeException.class, () -> output.get(0));
            assertThrows(RuntimeException.class, () -> store.get(id));
            finish(task);
            assertThrows(RuntimeException.class, () -> output.get(0));
            assertSame(output, task.take());
            assertEquals(Task.State.DONE, task.state());
            assertEquals(42, task.version());
            assertEquals(21, output.get(0));
            assertEquals(new Thing(5), store.get(id));
            assertThrows(IllegalStateException.class, task::take);
            assertEquals(21, output.get(0));
        }
    }

    @Test
    void aFullQueueRefusesAndLendsNothing() {
        try (var second = numbers(); var third = numbers(); var data = numbers(); var busy = new Busy()) {
            var waits = busy.tasks.offer(1, second, array -> array.set(0, 1));
            assertFalse(waits.refused());
            third.set(0, 3);
            var refused = busy.tasks.offer(2, third, array -> array.set(0, 99), data);
            assertTrue(refused.refused());
            assertTrue(refused.finished());
            assertEquals(3, third.get(0));
            data.set(0, 4);
            assertThrows(IllegalStateException.class, refused::take);
            assertFalse(refused.cancel());
            assertThrows(IllegalStateException.class, busy.running::take);
            busy.open.countDown();
            finish(waits);
            assertEquals(7, busy.running.take().get(0));
            assertEquals(1, waits.take().get(0));
            assertEquals(3, third.get(0));
        }
    }

    @Test
    void cancellingMakesRoomAndGivesTheDataBack() {
        try (var second = numbers(); var busy = new Busy()) {
            var ran = new AtomicInteger();
            var waits = busy.tasks.offer(1, second, array -> ran.incrementAndGet());
            assertTrue(waits.cancel());
            assertEquals(Task.State.CANCELLED, waits.state());
            assertThrows(CancellationException.class, waits::take);
            second.set(0, 5);
            assertFalse(waits.cancel());
            assertThrows(IllegalStateException.class, waits::take);
            var again = busy.tasks.offer(2, second, array -> array.set(1, array.get(0) + 1));
            assertFalse(again.refused());
            assertFalse(busy.running.cancel());
            busy.open.countDown();
            finish(again);
            assertEquals(6, again.take().get(1));
            assertEquals(0, ran.get());
        }
    }

    @Test
    void aFailureReachesTheLenderAndTheThreadGoesOn() {
        try (var tasks = new Tasks(1, 1); var output = numbers(); var data = numbers()) {
            for (Throwable thrown : new Throwable[] {new IllegalArgumentException("no"), new StackOverflowError()}) {
                var task = tasks.offer(1, output, array -> {
                    array.set(0, 8);
                    TasksTest.<RuntimeException>raise(thrown);
                }, data);
                finish(task);
                assertEquals(Task.State.FAILED, task.state());
                assertSame(thrown, assertThrows(CompletionException.class, task::take).getCause());
                assertEquals(8, output.get(0));
                data.set(0, 1);
            }
            var next = tasks.offer(2, output, array -> array.set(0, 9));
            finish(next);
            assertEquals(9, next.take().get(0));
        }
    }

    @SuppressWarnings("unchecked")
    private static <E extends Throwable> void raise(Throwable thrown) throws E {
        throw (E) thrown;
    }

    @Test
    void memoryThatWasNotLentIsRefused() {
        try (var tasks = new Tasks(1, 1); var output = numbers(); var other = numbers()) {
            var task = tasks.offer(1, output, array -> array.set(0, other.get(0)));
            finish(task);
            assertThrows(CompletionException.class, task::take);
            other.set(0, 1);
            output.set(0, 1);
        }
    }

    @Test
    void aTaskThatKeepsWhatItBorrowedFails() {
        try (var tasks = new Tasks(1, 1)) {
            // A view the task leaves open: the memory cannot go back.
            var viewed = numbers();
            var view = new AtomicReference<SharedView<Integer>>();
            var keeps = tasks.offer(1, viewed, array -> view.set(array.view()));
            finish(keeps);
            assertEquals(Task.State.FAILED, keeps.state());
            assertEquals(1, assertThrows(CompletionException.class, keeps::take).getSuppressed().length);
            view.get().close();
            viewed.claim();
            viewed.close();
            // Memory that the task closed.
            var data = numbers();
            var output = numbers();
            var closes = tasks.offer(1, output, array -> data.close(), data);
            finish(closes);
            assertThrows(CompletionException.class, closes::take);
            assertThrows(RuntimeException.class, () -> data.get(0));
            output.set(0, 1);
            output.close();
        }
    }

    @Test
    void anOfferThatCannotLendEverythingLendsNothing() {
        try (var tasks = new Tasks(1, 1); var output = numbers(); var data = numbers()) {
            var gone = numbers();
            gone.close();
            assertThrows(IllegalStateException.class, () -> tasks.offer(1, output, array -> {}, data, gone));
            assertThrows(RuntimeException.class, () -> tasks.offer(1, output, array -> {}, data, output));
            assertThrows(NullPointerException.class, () -> tasks.offer(1, output, array -> {}, data, null));
            output.set(0, 1);
            data.set(0, 1);
            var task = tasks.offer(1, output, array -> {}, data);
            assertFalse(task.refused());
            finish(task);
            task.take();
        }
        assertThrows(IllegalArgumentException.class, () -> new Tasks(0, 1));
        assertThrows(IllegalArgumentException.class, () -> new Tasks(1, 0));
    }

    @Test
    void onlyTheLenderTakesATask() throws Exception {
        try (var tasks = new Tasks(1, 1); var output = numbers()) {
            var task = tasks.offer(1, output, array -> array.set(0, 2));
            finish(task);
            var seen = new AtomicReference<Throwable>();
            var other = new Thread(() -> {
                try {
                    task.take();
                } catch (RuntimeException refused) {
                    seen.set(refused);
                }
            });
            other.start();
            other.join();
            assertTrue(seen.get().getMessage().contains("the thread that offered"));
            assertEquals(2, task.take().get(0));
        }
    }

    @Test
    void closingCancelsWhatWaitsAndWaitsForWhatRuns() {
        var busy = new Busy();
        var second = numbers();
        var waits = busy.tasks.offer(1, second, array -> array.set(0, 1));
        var opener = new Thread(() -> {
            while (waits.state() != Task.State.CANCELLED) Thread.yield();
            busy.open.countDown();
        });
        opener.start();
        busy.tasks.close();
        busy.tasks.close();
        assertEquals(7, busy.running.take().get(0));
        assertThrows(CancellationException.class, waits::take);
        assertEquals(0, second.get(0));
        assertThrows(IllegalStateException.class, () -> busy.tasks.offer(1, second, array -> {}));
        second.set(0, 1);
        second.close();
        busy.own.close();
    }

    @Test
    void closingKeepsAnInterrupt() {
        var busy = new Busy();
        Thread.currentThread().interrupt();
        busy.close();
        assertTrue(Thread.interrupted());
        assertEquals(Task.State.DONE, busy.running.state());
    }

    /** What nobody took is freed by the close of the memory. A task whose memory was closed finds that out. */
    @Test
    void memoryIsFreedOnce() {
        long before = NativeMemoryBudget.snapshot().inUseBytes();
        var frees = new AtomicInteger();
        class Counted implements Lendable {
            final SharedArray<Integer> array = numbers();
            boolean closed;

            @Override
            public void release() {
                array.release();
            }

            @Override
            public void claim() {
                array.claim();
            }

            @Override
            public AutoCloseable view() {
                return array.view();
            }

            @Override
            public void close() {
                array.close();
                if (!closed) frees.incrementAndGet();
                closed = true;
            }
        }
        var untaken = new Counted();
        var tasks = new Tasks(1, 1);
        finish(tasks.offer(1, untaken, counted -> counted.array.set(0, 1)));
        tasks.close();
        assertEquals(0, frees.get());
        untaken.close();
        untaken.close();
        assertEquals(1, frees.get());

        var busy = new Busy();
        var early = numbers();
        var late = busy.tasks.offer(1, early, array -> array.set(0, 1));
        early.close();
        // A running task holds its memory: nobody can free it.
        assertThrows(RuntimeException.class, busy.own::close);
        busy.open.countDown();
        finish(late);
        assertEquals(Task.State.FAILED, late.state());
        assertThrows(CompletionException.class, late::take);
        busy.close();
        assertEquals(before, NativeMemoryBudget.snapshot().inUseBytes());
    }

    @Test
    void aTaskNeitherOffersNorClosesTasks() {
        try (var tasks = new Tasks(1, 2); var output = numbers(); var data = numbers()) {
            var offers = tasks.offer(1, output, array -> tasks.offer(2, array, more -> {}));
            finish(offers);
            assertTrue(assertThrows(CompletionException.class, offers::take).getCause() instanceof IllegalStateException);
            var closes = tasks.offer(1, data, array -> tasks.close());
            finish(closes);
            assertTrue(assertThrows(CompletionException.class, closes::take).getCause() instanceof IllegalStateException);
        }
    }

    /** The lender and the task read the same elements at once. */
    @Test
    void aTaskReadsAView() {
        try (var tasks = new Tasks(1, 1); var output = numbers(); var data = numbers()) {
            data.set(0, 11);
            try (var view = data.view()) {
                var task = tasks.offer(1, output, array -> array.set(0, view.get(0)));
                assertEquals(11, view.get(0));
                finish(task);
                assertEquals(11, task.take().get(0));
            }
            data.set(0, 12);
        }
    }

    /** Many offers with refusals, cancellations and failures: every array comes back, with what its own task wrote. */
    @Test
    void manyRandomTasksGiveEverythingBack() {
        var random = new Random(7);
        var free = new ArrayDeque<SharedArray<Integer>>();
        for (int index = 0; index < 8; index++) free.add(numbers());
        var offered = new ArrayDeque<Task<SharedArray<Integer>>>();
        var arrays = new ArrayDeque<SharedArray<Integer>>();
        int[] counts = new int[4];
        try (var tasks = new Tasks(3, 2)) {
            for (int step = 0; step < 20_000; step++) {
                if (!free.isEmpty() && random.nextInt(3) > 0) {
                    int number = step;
                    var array = free.remove();
                    array.set(0, -1);
                    var task = tasks.offer(number, array, mine -> {
                        if (number % 5 == 0) throw new IllegalArgumentException();
                        mine.set(0, number);
                    });
                    if (task.refused()) {
                        assertEquals(-1, array.get(0));
                        free.add(array);
                        counts[0]++;
                    } else if (random.nextInt(4) == 0 && task.cancel()) {
                        assertThrows(CancellationException.class, task::take);
                        assertEquals(-1, array.get(0));
                        free.add(array);
                        counts[1]++;
                    } else {
                        offered.add(task);
                        arrays.add(array);
                    }
                } else if (!offered.isEmpty()) {
                    var task = offered.remove();
                    var array = arrays.remove();
                    finish(task);
                    if (task.version() % 5 == 0) {
                        assertThrows(CompletionException.class, task::take);
                        assertEquals(-1, array.get(0));
                        counts[2]++;
                    } else {
                        assertEquals(task.version(), (long) task.take().get(0));
                        counts[3]++;
                    }
                    free.add(array);
                }
            }
        }
        assertTrue(counts[2] > 0 && counts[3] > 0);
        assertEquals(8, free.size() + arrays.size());
        for (var array : free) array.close();
        for (var array : arrays) array.close();
    }
}
