package dev.rjc.runtime.task;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.rjc.runtime.bridge.Lendable;
import dev.rjc.runtime.bridge.SharedArray;
import java.util.ArrayList;
import java.util.Random;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;

/** Tasks that come after others. Also run on Java 8, 11 and 17 (OldJvmCases). */
class TaskOrderTest {
    private static final Consumer<SharedArray<Integer>> NOTHING = array -> {};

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

    private static Consumer<SharedArray<Integer>> until(CountDownLatch open) {
        return array -> {
            try {
                open.await();
            } catch (InterruptedException failure) {
                throw new AssertionError(failure);
            }
            array.set(0, array.get(0) + 1);
        };
    }

    @Test
    void aLaterTaskUsesWhatTheEarlierOneWrote() {
        try (var tasks = new Tasks(2, 4); var middle = numbers(); var last = numbers()) {
            var open = new CountDownLatch(1);
            var first = tasks.offer(1, middle, until(open));
            var second = tasks.after(first).offer(2, last, array -> array.set(0, middle.get(0) * 10), middle);
            assertEquals(Task.State.WAITING, second.state());
            open.countDown();
            finish(second);
            assertEquals(Task.State.DONE, first.state());
            // The memory is with the second task, in whatever order they are taken.
            assertSame(middle, first.take());
            assertThrows(RuntimeException.class, () -> middle.get(0));
            assertEquals(10, second.take().get(0));
            assertEquals(1, middle.get(0));
        }
    }

    /** Of two threads one is busy. A task that waited inside the other would keep the free task from running. */
    @Test
    void waitingForAnotherTaskHoldsNoThread() {
        try (var tasks = new Tasks(2, 8); var a = numbers(); var b = numbers(); var c = numbers(); var d = numbers()) {
            var open = new CountDownLatch(1);
            var slow = tasks.offer(1, a, until(open));
            var one = tasks.after(slow).offer(2, b, NOTHING);
            var two = tasks.after(slow).offer(3, c, NOTHING);
            var free = tasks.offer(4, d, NOTHING);
            finish(free);
            assertFalse(one.finished() || two.finished());
            open.countDown();
            finish(one, two);
            for (Task<?> task : new Task<?>[] {slow, one, two, free}) task.take();
        }
    }

    @Test
    void aMissingOrderIsRefused() {
        try (var tasks = new Tasks(1, 8); var data = numbers(); var output = numbers(); var other = numbers()) {
            var first = tasks.offer(1, data, NOTHING);
            assertThrows(IllegalStateException.class, () -> tasks.offer(2, output, NOTHING, data));
            var second = tasks.after(first).offer(2, data, NOTHING);
            // The first one has lent it on: only the last one it was lent to has it.
            assertThrows(IllegalStateException.class, () -> tasks.after(first).offer(3, output, NOTHING, data));
            assertThrows(IllegalStateException.class, () -> tasks.after(second).offer(3, output, NOTHING, data, data));
            assertThrows(IllegalStateException.class, () -> tasks.after(first, second).offer(3, data, NOTHING, output, output));
            // None of these changed anything.
            output.set(0, 1);
            var third = tasks.after(first, second).offer(3, data, array -> array.set(0, 5), output);
            finish(first, second, third);
            first.take();
            second.take();
            assertEquals(5, third.take().get(0));
            // A task that was taken has nothing any more, and still gives the order.
            var fourth = tasks.after(third).offer(4, data, array -> array.set(0, 6));
            finish(fourth);
            fourth.take();
            try (var others = new Tasks(1, 1)) {
                assertThrows(IllegalArgumentException.class, () -> others.after(first));
            }
            assertThrows(NullPointerException.class, () -> tasks.after(first, null));
        }
    }

    @Test
    void anotherThreadCannotOrderAfterATask() throws Exception {
        try (var tasks = new Tasks(1, 1); var data = numbers()) {
            var first = tasks.offer(1, data, NOTHING);
            var seen = new AtomicReference<Throwable>();
            var other = new Thread(() -> {
                try {
                    tasks.after(first);
                } catch (RuntimeException refused) {
                    seen.set(refused);
                }
            });
            other.start();
            other.join();
            assertTrue(seen.get() != null);
            finish(first);
            first.take();
        }
    }

    @Test
    void aFailureCancelsWhatComesAfter() {
        for (boolean early : new boolean[] {true, false}) {
            try (var tasks = new Tasks(1, 8); var a = numbers(); var b = numbers(); var c = numbers(); var d = numbers()) {
                var open = new CountDownLatch(1);
                var ran = new AtomicInteger();
                var failure = new IllegalArgumentException("no");
                if (early) open.countDown();
                var fails = tasks.offer(1, a, until(open).andThen(array -> {
                    throw failure;
                }));
                // Offered before it fails or after: the same happens.
                if (early) finish(fails);
                var second = tasks.after(fails).offer(2, b, array -> ran.incrementAndGet(), a);
                var third = tasks.after(second).offer(3, c, array -> ran.incrementAndGet());
                var beside = tasks.offer(4, d, array -> array.set(0, 9));
                open.countDown();
                finish(fails, second, third, beside);
                assertEquals(Task.State.CANCELLED, second.state());
                assertEquals(0, ran.get());
                assertSame(failure, assertThrows(CompletionException.class, fails::take).getCause());
                assertSame(failure, assertThrows(CancellationException.class, second::take).getCause());
                assertSame(failure, assertThrows(CancellationException.class, third::take).getCause());
                assertEquals(1, a.get(0));
                b.set(0, 1);
                c.set(0, 1);
                assertEquals(9, beside.take().get(0));
            }
        }
    }

    /** The middle task is called off while the first one still uses the memory that goes on to the last. */
    @Test
    void aCancelledTaskEndsAfterThoseBeforeIt() {
        try (var tasks = new Tasks(1, 8); var data = numbers(); var other = numbers()) {
            var open = new CountDownLatch(1);
            var first = tasks.offer(1, data, until(open));
            var second = tasks.after(first).offer(2, data, NOTHING, other);
            var third = tasks.after(second).offer(3, data, NOTHING);
            assertTrue(second.cancel());
            assertFalse(second.finished() || third.finished());
            assertThrows(IllegalStateException.class, second::take);
            open.countDown();
            finish(third);
            assertEquals(Task.State.DONE, first.state());
            assertEquals(Task.State.CANCELLED, third.state());
            first.take();
            assertThrows(CancellationException.class, second::take);
            other.set(0, 1);
            assertThrows(RuntimeException.class, () -> data.get(0));
            assertThrows(CancellationException.class, third::take);
            assertEquals(1, data.get(0));
        }
    }

    @Test
    void waitingForTasksTakesRoom() {
        try (var tasks = new Tasks(1, 2); var a = numbers(); var b = numbers(); var c = numbers(); var d = numbers()) {
            var open = new CountDownLatch(1);
            var first = tasks.offer(1, a, until(open));
            while (first.state() != Task.State.RUNNING) Thread.yield();
            var second = tasks.after(first).offer(2, b, NOTHING);
            var third = tasks.after(second).offer(3, c, NOTHING);
            assertEquals(0, tasks.room());
            var refused = tasks.after(first).offer(4, d, NOTHING, a);
            assertTrue(refused.refused());
            // What comes after a refused task is refused too, and the first task still has its memory.
            assertTrue(tasks.after(refused).offer(5, d, NOTHING).refused());
            d.set(0, 1);
            open.countDown();
            finish(third);
            assertEquals(1, first.take().get(0));
            second.take();
            third.take();
            // All the room is there again.
            assertEquals(2, tasks.room());
            for (int round = 0; round < 5; round++) {
                var again = tasks.offer(6, a, NOTHING);
                var after = tasks.after(again).offer(7, b, NOTHING);
                assertFalse(again.refused() || after.refused());
                finish(after);
                again.take();
                after.take();
            }
        }
    }

    @Test
    void closingEndsWhatWaitsForOtherTasks() {
        var tasks = new Tasks(1, 8);
        var open = new CountDownLatch(1);
        var a = numbers();
        var b = numbers();
        var c = numbers();
        var running = tasks.offer(1, a, until(open));
        while (running.state() != Task.State.RUNNING) Thread.yield();
        var queued = tasks.offer(2, b, NOTHING);
        var afterRunning = tasks.after(running).offer(3, a, NOTHING);
        var afterBoth = tasks.after(queued, afterRunning).offer(4, c, NOTHING);
        var opener = new Thread(() -> {
            while (!queued.finished()) Thread.yield();
            open.countDown();
        });
        opener.start();
        tasks.close();
        assertEquals(Task.State.DONE, running.state());
        for (Task<?> task : new Task<?>[] {queued, afterRunning, afterBoth}) assertEquals(Task.State.CANCELLED, task.state());
        a.close();
        b.close();
        c.close();
    }

    @Test
    void aLongChainEnds() {
        for (boolean fails : new boolean[] {false, true}) {
            try (var tasks = new Tasks(2, 20_000); var data = numbers()) {
                var open = new CountDownLatch(1);
                Task<SharedArray<Integer>> last = tasks.offer(0, data, until(open).andThen(array -> {
                    if (fails) throw new IllegalArgumentException();
                }));
                for (int index = 1; index < 20_000; index++) last = tasks.after(last).offer(index, data, array -> array.set(0, array.get(0) + 1));
                open.countDown();
                finish(last);
                if (fails) assertThrows(CancellationException.class, last::take);
                else last.take();
                assertEquals(fails ? 1 : 20_000, data.get(0));
            }
        }
    }

    /** Random graphs over a few arrays end as a run of the same work one after the other does. */
    @Test
    void randomGraphsAgreeWithASerialRun() {
        for (int seed = 0; seed < 300; seed++) {
            var random = new Random(seed);
            var arrays = new ArrayList<SharedArray<Integer>>();
            for (int index = 0; index < 6; index++) arrays.add(numbers());
            int[] serial = new int[6];
            // For each array the task that has it, or null.
            var holders = new Task<?>[6];
            var offered = new ArrayList<Task<SharedArray<Integer>>>();
            var expected = new ArrayList<Task.State>();
            var tasks = new Tasks(1 + random.nextInt(4), 2 + random.nextInt(30));
            for (int step = 0; step < 40; step++) {
                int to = random.nextInt(6);
                int from = (to + 1 + random.nextInt(5)) % 6;
                var before = new ArrayList<Task<?>>();
                boolean runs = true;
                for (int place : new int[] {to, from}) if (holders[place] != null) before.add(holders[place]);
                if (!offered.isEmpty() && random.nextInt(3) == 0) before.add(offered.get(random.nextInt(offered.size())));
                for (Task<?> earlier : before) runs &= expected.get(offered.indexOf(earlier)) == Task.State.DONE;
                boolean fails = random.nextInt(12) == 0;
                int number = step;
                SharedArray<Integer> source = arrays.get(from);
                Consumer<SharedArray<Integer>> work = array -> {
                    array.set(0, array.get(0) * 31 + source.get(0) + number);
                    source.set(0, source.get(0) + 1);
                    if (fails) throw new IllegalArgumentException();
                };
                if (!before.isEmpty() && holders[to] != null && random.nextInt(4) == 0) {
                    assertThrows(IllegalStateException.class, () -> tasks.offer(number, arrays.get(to), work, source));
                }
                var task = tasks.after(before.toArray(new Task<?>[0])).offer(number, arrays.get(to), work, new Lendable[] {source});
                if (task.refused()) {
                    finish(offered.toArray(new Task<?>[0]));
                    continue;
                }
                offered.add(task);
                expected.add(!runs ? Task.State.CANCELLED : fails ? Task.State.FAILED : Task.State.DONE);
                holders[to] = task;
                holders[from] = task;
                if (runs) {
                    serial[to] = serial[to] * 31 + serial[from] + number;
                    serial[from]++;
                }
                // Now and then the lender takes one back in the middle, with all it still has.
                if (random.nextInt(5) == 0) {
                    var taken = offered.get(random.nextInt(offered.size()));
                    boolean holds = false;
                    for (Task<?> holder : holders) holds |= holder == taken;
                    if (!holds) continue;
                    finish(taken);
                    take(taken);
                    for (int place = 0; place < 6; place++) {
                        if (holders[place] != taken) continue;
                        holders[place] = null;
                        assertEquals(serial[place], arrays.get(place).get(0), "seed " + seed);
                    }
                }
            }

            finish(offered.toArray(new Task<?>[0]));
            var states = new ArrayList<Task.State>();
            for (Task<?> task : offered) states.add(task.state());
            assertEquals(expected, states, "seed " + seed);
            for (Task<?> holder : holders) if (holder != null) take(holder);
            int[] found = new int[6];
            for (int place = 0; place < 6; place++) found[place] = arrays.get(place).get(0);
            assertArrayEquals(serial, found, "seed " + seed);
            tasks.close();
            for (var array : arrays) array.close();
        }
    }

    /** Takes a task that may have failed, been cancelled or been taken already. */
    private static void take(Task<?> task) {
        try {
            task.take();
        } catch (CompletionException | CancellationException ended) {
            assertTrue(task.state() != Task.State.DONE);
        } catch (IllegalStateException already) {
            assertTrue(already.getMessage().contains("already"));
        }
    }
}
