package dev.rjc.runtime.task;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.rjc.runtime.bridge.SharedArray;
import java.util.concurrent.CountDownLatch;
import java.util.function.BiConsumer;
import org.junit.jupiter.api.Test;

/** What each task waited for and why. Also run on Java 8, 11 and 17 (OldJvmCases). */
class TaskReportTest {
    private static void finish(Awaitable... all) {
        long end = System.nanoTime() + 20_000_000_000L;
        for (Awaitable one : all) {
            while (!one.finished()) {
                if (System.nanoTime() > end) throw new AssertionError("never finished");
                Thread.yield();
            }
        }
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException failure) {
            throw new AssertionError(failure);
        }
    }

    private static void await(CountDownLatch latch) {
        try {
            latch.await();
        } catch (InterruptedException failure) {
            throw new AssertionError(failure);
        }
    }

    @Test
    void eachTaskSaysWhatItWaitedForAndWhy() {
        try (var tasks = new Tasks(2, 8); var a = SharedArray.of(int.class, 1); var b = SharedArray.of(int.class, 1);
             var c = SharedArray.of(int.class, 1)) {
            var first = tasks.offer(1, a, array -> sleep(30));
            // Gets the memory of the first: it waits for it because of that.
            var writes = tasks.after(first).offer(2, a, array -> array.set(0, 1));
            // Only the order joins these.
            var ordered = tasks.after(first).offer(3, b, array -> {});
            Later<Integer> value = tasks.compute(4, () -> 5);
            finish(value);
            var usesValue = tasks.after(value).offer(5, c, array -> array.set(0, value.get()));
            finish(writes, ordered, usesValue);
            Report report = writes.report();
            assertEquals(1, report.waitedFor());
            assertEquals(Report.Why.WROTE, report.why());
            assertTrue(report.waited() >= 20_000_000, report.toString());
            assertTrue(report.queued() >= 0 && report.ran() >= 0, report.toString());
            assertEquals(-1, report.age());
            assertTrue(report.thread().startsWith("rjc-task-"), report.thread());
            assertEquals(Report.Why.ORDER, ordered.report().why());
            assertEquals(4, usesValue.report().waitedFor());
            assertEquals(Report.Why.VALUE, usesValue.report().why());
            // The first waited for none.
            assertEquals(-1, first.report().waitedFor());
            assertNull(first.report().why());
            sleep(5);
            writes.take();
            first.take();
            assertTrue(writes.report().age() >= 4_000_000, writes.report().toString());
            assertTrue(writes.report().toString().contains("waited") && writes.report().toString().contains("for task 1 (it had the memory this one writes)"),
                    writes.report().toString());
            ordered.take();
            usesValue.take();
        }
    }

    @Test
    void readersAndWriters() {
        try (var tasks = new Tasks(2, 8); var data = SharedArray.of(int.class, 1); var out = SharedArray.of(int.class, 1)) {
            var writes = tasks.offer(1, data, array -> array.set(0, 3));
            BiConsumer<SharedArray<Integer>, Views> reading = (array, views) -> array.set(0, views.of(data).get(0));
            var reads = tasks.after(writes).reading(data).offer(2, out, reading);
            var writesAgain = tasks.after(reads).offer(3, data, array -> array.set(0, 4));
            finish(writesAgain);
            assertEquals(Report.Why.WRITER, reads.report().why());
            assertEquals(Report.Why.READ, writesAgain.report().why());
            writesAgain.take();
            reads.take();
            writes.take();
            assertEquals(3, out.get(0));
        }
    }

    @Test
    void droppedTasksSayWhy() {
        try (var tasks = new Tasks(1, 1); var a = SharedArray.of(int.class, 1); var b = SharedArray.of(int.class, 1);
             var c = SharedArray.of(int.class, 1)) {
            var open = new CountDownLatch(1);
            var started = new CountDownLatch(1);
            var blocks = tasks.offer(1, a, array -> {
                started.countDown();
                await(open);
            });
            await(started);
            try {
                droppedTasks(tasks, blocks, b, c, open);
            } finally {
                // Else a failed check leaves the thread waiting, and close with it.
                open.countDown();
            }
            finish(blocks);
            blocks.take();
        }
    }

    private static void droppedTasks(Tasks tasks, Task<SharedArray<Integer>> blocks, SharedArray<Integer> b, SharedArray<Integer> c,
                                     CountDownLatch open) {
        {
            // Waits for a thread: the room is used.
            var waits = tasks.after(blocks).offer(2, b, array -> {});
            var noRoom = tasks.offer(3, c, array -> {});
            assertTrue(noRoom.refused());
            assertTrue(noRoom.report().reason().startsWith("no room"), noRoom.report().reason());
            var afterRefused = tasks.after(noRoom).offer(4, c, array -> {});
            assertTrue(afterRefused.report().reason().contains("task 3 before it was refused"));
            assertTrue(waits.cancel());
            // It ends when the one before it does.
            open.countDown();
            finish(blocks, waits);
            assertEquals(Task.State.CANCELLED, waits.report().state());
            assertTrue(waits.report().reason().contains("cancelled"), waits.report().reason());
            assertEquals(-1, waits.report().ran());
            Later<Integer> fails = tasks.compute(5, () -> {
                throw new IllegalArgumentException("broken");
            });
            finish(fails);
            assertTrue(fails.task().report().reason().contains("broken"));
            Totals totals = tasks.totals();
            assertEquals(5, totals.offered());
            assertEquals(2, totals.refused());
            assertEquals(1, totals.done());
            assertEquals(1, totals.failed());
            assertEquals(1, totals.cancelled());
            assertTrue(totals.ran() >= totals.mostRan() && totals.mostRan() > 0, totals.toString());
            assertTrue(totals.toString().startsWith("5 tasks: 1 done, 1 failed, 1 cancelled, 2 refused"), totals.toString());
        }
    }
}
