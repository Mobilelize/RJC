package dev.rjc.runtime.task;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.rjc.runtime.bridge.SharedArray;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

/** Values that tasks compute. Also run on Java 8, 11 and 17 (OldJvmCases). */
class LaterTest {
    enum Kind { STONE, WATER }

    /** An entity whose look is computed later; the rest is there at once. */
    record Entity(int number, Kind kind, String name, Later<Look> look) {}

    record Look(int color, double size) {}

    record Mutable(int[] numbers) {}

    record Open(List<Integer> numbers) {}

    static final class Counter {
        int count;
    }

    record Holder(Counter counter) {}

    record Chain(int number, Chain next) {}

    private static void finish(Awaitable... all) {
        long end = System.nanoTime() + 20_000_000_000L;
        for (Awaitable one : all) {
            while (!one.finished()) {
                if (System.nanoTime() > end) throw new AssertionError("never finished");
                Thread.yield();
            }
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
    void aRecordIsCompleteButForOnePart() {
        try (var tasks = new Tasks(2, 8)) {
            var open = new CountDownLatch(1);
            Later<Look> look = tasks.compute(1, () -> {
                await(open);
                return new Look(0xFF0000, 1.5);
            });
            var entity = new Entity(7, Kind.STONE, "stone", look);
            // Everything else is there and used meanwhile.
            assertEquals("stone", entity.name());
            assertFalse(entity.look().ready());
            assertThrows(IllegalStateException.class, () -> entity.look().get());
            // A task that needs the look comes after it, and gets it.
            Later<String> shown = tasks.after(entity.look()).compute(2, () -> entity.name() + " " + entity.look().get().color());
            assertFalse(shown.finished());
            open.countDown();
            finish(shown);
            assertTrue(look.ready());
            assertEquals(new Look(0xFF0000, 1.5), look.get());
            assertEquals("stone " + 0xFF0000, shown.get());
            // A place that was filled from the start.
            var known = new Entity(8, Kind.WATER, "water", Later.of(new Look(1, 2)));
            assertTrue(known.look().ready());
            var color = tasks.after(known.look()).compute(3, () -> known.look().get().color());
            finish(color);
            assertEquals(1, color.get());
        }
    }

    @Test
    void aTaskReadsOnlyValuesItComesAfter() {
        try (var tasks = new Tasks(2, 8)) {
            var first = tasks.compute(1, () -> 5);
            finish(first);
            // There already, but the order was not stated: the result would depend on timing.
            var unordered = tasks.compute(2, () -> first.get() + 1);
            finish(unordered);
            assertTrue(assertThrows(CompletionException.class, unordered::get).getCause() instanceof IllegalStateException);
            var ordered = tasks.after(first).compute(3, () -> first.get() + 1);
            finish(ordered);
            assertEquals(6, ordered.get());
        }
    }

    @Test
    void onlyValuesThatCannotChangeLeaveATask() {
        try (var tasks = new Tasks(1, 8)) {
            List<Object> good = Arrays.asList(null, 1, "text", Kind.WATER, new Look(1, 2), new Entity(1, Kind.STONE, "a", Later.of(null)),
                    new Chain(1, new Chain(2, null)), new java.math.BigInteger("12345678901234567890"));
            for (Object value : good) {
                var later = tasks.compute(1, () -> value);
                finish(later);
                assertSame(value, later.get());
            }
            List<Object> bad = Arrays.asList(new int[1], new Mutable(new int[1]), new Open(new ArrayList<>()), new Counter(), new Holder(new Counter()),
                    new ArrayList<Integer>(), new StringBuilder());
            for (Object value : bad) {
                var later = tasks.compute(1, () -> value);
                finish(later);
                assertEquals(Task.State.FAILED, later.state());
                assertTrue(assertThrows(CompletionException.class, later::get).getCause() instanceof IllegalArgumentException, value.toString());
            }
            assertThrows(IllegalArgumentException.class, () -> Later.of(new Counter()));
        }
    }

    @Test
    void failuresReachWhatComesAfter() {
        try (var tasks = new Tasks(1, 8); var output = SharedArray.of(int.class, 1)) {
            var failure = new IllegalArgumentException("no");
            Later<Integer> fails = tasks.compute(1, () -> {
                throw failure;
            });
            var after = tasks.after(fails).compute(2, () -> 1);
            var memory = tasks.after(after).offer(3, output, array -> array.set(0, 1));
            finish(memory);
            assertSame(failure, assertThrows(CompletionException.class, fails::get).getCause());
            assertSame(failure, assertThrows(CancellationException.class, after::get).getCause());
            assertSame(failure, assertThrows(CancellationException.class, memory::take).getCause());
            assertEquals(0, output.get(0));
        }
    }

    /** Each task starts two more, down to the leaves, which tell the main thread their number through onFinished. */
    @Test
    void tasksStartTasks() {
        try (var tasks = new Tasks(3, 200)) {
            var leaves = new ArrayList<Integer>();
            Later<Integer> root = tasks.compute(0, () -> grow(tasks, 1, 4, leaves));
            long end = System.nanoTime() + 20_000_000_000L;
            while (leaves.size() < 16) {
                assertTrue(System.nanoTime() < end, "leaves " + leaves);
                tasks.runFinished();
                Thread.yield();
            }
            java.util.Collections.sort(leaves);
            for (int index = 0; index < 16; index++) assertEquals(16 + index, leaves.get(index));
            assertEquals(1, root.get());
        }
    }

    /** Runs in a task: starts the two below this node. The list belongs to the main thread, which alone runs the work named here. */
    private static int grow(Tasks tasks, int node, int depth, List<Integer> leaves) {
        if (depth == 0) return node;
        for (int child : new int[] {2 * node, 2 * node + 1}) {
            Later<Integer> below = tasks.compute(child, () -> grow(tasks, child, depth - 1, leaves));
            if (depth == 1) below.onFinished(later -> leaves.add(later.get()));
        }
        return node;
    }

    @Test
    void aTaskCannotLendMemory() {
        try (var tasks = new Tasks(1, 4); var output = SharedArray.of(int.class, 1)) {
            var tries = tasks.compute(1, () -> tasks.offer(2, output, array -> {}));
            finish(tries);
            assertTrue(assertThrows(CompletionException.class, tries::get).getCause() instanceof IllegalStateException);
            output.set(0, 1);
        }
    }

    @Test
    void theLenderRunsWhatWaitsForTheEnd() throws Exception {
        try (var tasks = new Tasks(2, 8); var output = SharedArray.of(int.class, 1)) {
            var seen = new ArrayList<String>();
            var threads = new ArrayList<Thread>();
            var open = new CountDownLatch(1);
            Later<Integer> slow = tasks.compute(1, () -> {
                await(open);
                return 2;
            });
            slow.onFinished(later -> {
                seen.add("slow " + later.get());
                threads.add(Thread.currentThread());
            });
            var memory = tasks.after(slow).offer(2, output, array -> array.set(0, 3));
            memory.onFinished(task -> seen.add("memory " + task.take().get(0)));
            Later<Integer> fails = tasks.compute(3, () -> {
                throw new IllegalArgumentException();
            });
            fails.onFinished(later -> seen.add("fails " + later.ready()));
            assertTrue(seen.isEmpty());
            open.countDown();
            finish(slow, memory, fails);
            // Another thread runs none of it.
            var other = new Thread(() -> assertEquals(0, tasks.runFinished()));
            other.start();
            other.join();
            assertTrue(seen.isEmpty());
            assertEquals(3, tasks.runFinished());
            assertTrue(seen.contains("slow 2") && seen.contains("memory 3") && seen.contains("fails false"));
            assertTrue(seen.indexOf("slow 2") < seen.indexOf("memory 3"));
            assertEquals(Thread.currentThread(), threads.get(0));
            assertEquals(3, output.get(0));
            // Named after the end: it comes at the next call.
            var late = new AtomicInteger();
            slow.onFinished(later -> late.incrementAndGet());
            assertEquals(1, tasks.runFinished());
            assertEquals(1, late.get());
            assertEquals(0, tasks.runFinished());
        }
    }

    @Test
    void aValueFromMemoryThatTasksRead() {
        try (var tasks = new Tasks(2, 8); var data = SharedArray.of(int.class, 3)) {
            data.set(0, 1);
            data.set(1, 2);
            data.set(2, 3);
            Later<Integer> sum = tasks.reading(data).compute(1, views -> {
                var view = views.of(data);
                return view.get(0) + view.get(1) + view.get(2);
            });
            Later<Integer> first = tasks.reading(data).compute(2, views -> views.of(data).get(0));
            finish(sum, first);
            assertThrows(RuntimeException.class, () -> data.get(0));
            assertEquals(6, sum.get());
            assertThrows(RuntimeException.class, () -> data.get(0));
            // The first look at the last one gives the memory back.
            assertEquals(1, first.get());
            data.set(0, 4);
        }
    }

    @Test
    void manyChainsOfValues() {
        try (var tasks = new Tasks(4, 2000)) {
            var all = new ArrayList<Later<Integer>>();
            for (int chain = 0; chain < 50; chain++) {
                Later<Integer> last = Later.of(chain);
                for (int step = 0; step < 20; step++) {
                    Later<Integer> before = last;
                    last = tasks.after(before).compute(step, () -> before.get() + 1);
                }
                all.add(last);
            }
            finish(all.toArray(new Awaitable[0]));
            for (int chain = 0; chain < 50; chain++) assertEquals(chain + 20, all.get(chain).get());
        }
    }
}
