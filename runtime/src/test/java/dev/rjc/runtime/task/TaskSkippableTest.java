package dev.rjc.runtime.task;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.rjc.runtime.bridge.SharedArray;
import java.util.concurrent.CountDownLatch;
import java.util.function.BiConsumer;
import org.junit.jupiter.api.Test;

/** Work that may be left out never holds what must change. Also run on Java 8, 11 and 17 (OldJvmCases). */
class TaskSkippableTest {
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
    void liveMemoryIsNeverLentOrReadBySkippableWork() {
        try (var tasks = new Tasks(1, 4); var world = SharedArray.of(int.class, 2); var picture = SharedArray.of(int.class, 2)) {
            tasks.live(world);
            assertTrue(tasks.isLive(world));
            assertFalse(tasks.isLive(picture));
            var lent = assertThrows(IllegalStateException.class, () -> tasks.skippable().offer(1, picture, p -> {}, world));
            assertTrue(lent.getMessage().contains("copy"), lent.getMessage());
            assertThrows(IllegalStateException.class, () -> tasks.skippable().offer(1, world, p -> {}));
            BiConsumer<SharedArray<Integer>, Views> look = (p, views) -> {};
            assertThrows(IllegalStateException.class, () -> tasks.skippable().reading(world).offer(1, picture, look));
            assertThrows(IllegalStateException.class, () -> tasks.skippable().reading(world).compute(1, views -> 1));
            // Nothing changed: the owner still holds both, and nothing was counted.
            world.set(0, 1);
            picture.set(0, 1);
            assertEquals(4, tasks.room());
            assertEquals(0, tasks.totals().offered());
            // Work that must happen may have it.
            var step = tasks.offer(2, world, w -> w.set(0, w.get(0) + 1));
            finish(step);
            step.take();
            assertEquals(2, world.get(0));
        }
    }

    @Test
    void workThatMustHappenNeverComesAfterSkippableWork() {
        try (var tasks = new Tasks(1, 8); var a = SharedArray.of(int.class, 1); var b = SharedArray.of(int.class, 1)) {
            var picture = tasks.skippable().offer(1, a, p -> p.set(0, 1));
            assertTrue(picture.skippable());
            assertThrows(IllegalStateException.class, () -> tasks.after(picture).offer(2, b, p -> {}));
            assertThrows(IllegalStateException.class, () -> tasks.after(picture).compute(2, () -> 1));
            Later<Integer> skippableValue = tasks.skippable().compute(3, () -> 4);
            assertThrows(IllegalStateException.class, () -> tasks.after(skippableValue).compute(4, () -> 1));
            // Skippable after skippable, and skippable after what must happen.
            var later = tasks.after(picture, skippableValue).skippable().offer(5, b, p -> p.set(0, skippableValue.get()));
            Later<Integer> must = tasks.compute(6, () -> 7);
            Later<Integer> after = tasks.after(must).skippable().compute(7, () -> must.get() + 1);
            finish(later, after);
            assertEquals(Task.State.DONE, later.state());
            assertEquals(8, after.get());
            later.take();
            picture.take();
            assertEquals(4, b.get(0));
            assertEquals(1, a.get(0));
        }
    }

    @Test
    void skippableWorkLeavesTheReserveToWorkThatMustHappen() {
        assertThrows(IllegalArgumentException.class, () -> new Tasks(1, 2, 2));
        assertThrows(IllegalArgumentException.class, () -> new Tasks(1, 2, -1));
        try (var tasks = new Tasks(1, 3, 1); var a = SharedArray.of(int.class, 1); var b = SharedArray.of(int.class, 1);
             var c = SharedArray.of(int.class, 1); var d = SharedArray.of(int.class, 1); var e = SharedArray.of(int.class, 1);
             var f = SharedArray.of(int.class, 1)) {
            var open = new CountDownLatch(1);
            var started = new CountDownLatch(1);
            // Runs, so it takes no room.
            var blocks = tasks.offer(1, a, x -> {
                started.countDown();
                await(open);
            });
            await(started);
            assertEquals(3, tasks.room());
            assertEquals(2, tasks.roomForSkippable());
            var first = tasks.skippable().offer(2, b, x -> {});
            var second = tasks.skippable().offer(3, c, x -> {});
            var third = tasks.skippable().offer(4, d, x -> {});
            assertFalse(first.refused() || second.refused());
            assertTrue(third.refused());
            assertTrue(third.report().reason().contains("kept for work that must happen"), third.report().reason());
            assertEquals(1, tasks.room());
            assertEquals(0, tasks.roomForSkippable());
            // The reserve takes work that must happen; after that, it too is refused.
            var must = tasks.offer(5, e, x -> x.set(0, 5));
            assertFalse(must.refused());
            var tooMuch = tasks.offer(6, f, x -> {});
            assertTrue(tooMuch.refused());
            assertTrue(tooMuch.report().reason().startsWith("no room:"), tooMuch.report().reason());
            open.countDown();
            finish(blocks, first, second, must);
            for (var task : new Task<?>[] {blocks, first, second, must}) task.take();
            assertEquals(5, e.get(0));
            assertEquals(2, tasks.totals().refused());
            d.set(0, 1);
            f.set(0, 1);
        }
    }

    @Test
    void workThatMustHappenGoesFirstInTheQueue() {
        try (var tasks = new Tasks(1, 8); var a = SharedArray.of(int.class, 1)) {
            var ran = new java.util.concurrent.ConcurrentLinkedQueue<String>();
            var open = new CountDownLatch(1);
            var started = new CountDownLatch(1);
            var blocks = tasks.offer(0, a, x -> {
                started.countDown();
                await(open);
            });
            await(started);
            Later<Integer> picture1 = tasks.skippable().compute(1, () -> ran.add("picture 1") ? 1 : 0);
            Later<Integer> picture2 = tasks.skippable().compute(2, () -> ran.add("picture 2") ? 1 : 0);
            Later<Integer> must1 = tasks.compute(3, () -> ran.add("must 1") ? 1 : 0);
            // Ready only after must 1: still before the pictures that waited longer.
            Later<Integer> must2 = tasks.after(must1).compute(4, () -> ran.add("must 2") ? 1 : 0);
            Later<Integer> must3 = tasks.compute(5, () -> ran.add("must 3") ? 1 : 0);
            open.countDown();
            finish(blocks, picture1, picture2, must1, must2, must3);
            blocks.take();
            assertEquals(java.util.Arrays.asList("must 1", "must 3", "must 2", "picture 1", "picture 2"), new java.util.ArrayList<>(ran));
        }
    }

    /** Runs the check while one task holds the only thread; the thread is let go also when the check fails. */
    private static void whileBusy(Tasks tasks, SharedArray<Integer> memory, java.util.function.Consumer<Task<SharedArray<Integer>>> check) {
        var open = new CountDownLatch(1);
        var started = new CountDownLatch(1);
        var busy = tasks.offer(0, memory, x -> {
            started.countDown();
            await(open);
        });
        await(started);
        try {
            check.accept(busy);
        } finally {
            open.countDown();
        }
    }

    @Test
    void aWaitingPictureIsWithdrawnForANewerOne() {
        try (var tasks = new Tasks(1, 4); var a = SharedArray.of(int.class, 1); var picture = SharedArray.of(int.class, 1);
             var copy = SharedArray.of(int.class, 1)) {
            var newer = new java.util.ArrayList<Task<SharedArray<Integer>>>();
            var busy = new java.util.ArrayList<Task<SharedArray<Integer>>>();
            whileBusy(tasks, a, other -> {
                busy.add(other);
                assertThrows(IllegalStateException.class, other::withdraw);
                copy.set(0, 1);
                var old = tasks.skippable().offer(1, picture, p -> p.set(0, copy.get(0)), copy);
                assertEquals(3, tasks.room());
                assertTrue(old.withdraw());
                assertEquals(Task.State.CANCELLED, old.state());
                assertEquals("withdrawn for a newer one", old.report().reason());
                assertFalse(old.withdraw());
                assertEquals(4, tasks.room());
                // Everything is back at once: the newer copy is written, and the same memory lent again.
                copy.set(0, 2);
                picture.set(0, 0);
                newer.add(tasks.skippable().offer(2, picture, p -> p.set(0, copy.get(0)), copy));
            });
            finish(busy.get(0), newer.get(0));
            assertFalse(newer.get(0).withdraw());
            busy.get(0).take();
            newer.get(0).take();
            assertEquals(2, picture.get(0));
            assertEquals(1, tasks.totals().cancelled());
        }
    }

    @Test
    void aPictureThatOthersWaitForStays() {
        try (var tasks = new Tasks(1, 4); var a = SharedArray.of(int.class, 1); var picture = SharedArray.of(int.class, 1);
             var b = SharedArray.of(int.class, 1)) {
            var all = new java.util.ArrayList<Task<SharedArray<Integer>>>();
            whileBusy(tasks, a, other -> {
                var old = tasks.skippable().offer(1, picture, p -> p.set(0, 1));
                var after = tasks.after(old).skippable().offer(2, b, x -> x.set(0, 2));
                // One comes after it, and the other waits for it.
                assertFalse(old.withdraw());
                assertFalse(after.withdraw());
                all.add(other);
                all.add(old);
                all.add(after);
            });
            finish(all.toArray(new Awaitable[0]));
            for (var task : all) task.take();
            assertEquals(1, picture.get(0));
            assertEquals(2, b.get(0));
        }
    }

    @Test
    void aPictureThatRunsIsNotWithdrawn() {
        try (var tasks = new Tasks(1, 4); var picture = SharedArray.of(int.class, 1)) {
            var open = new CountDownLatch(1);
            var started = new CountDownLatch(1);
            var runs = tasks.skippable().offer(1, picture, p -> {
                started.countDown();
                await(open);
                p.set(0, 1);
            });
            await(started);
            assertFalse(runs.withdraw());
            open.countDown();
            finish(runs);
            runs.take();
            assertEquals(1, picture.get(0));
        }
    }

    /** The pattern of the sparks: the world moves every turn, the picture gets a copy and is left out while one is out. */
    @Test
    void theWorldMovesEveryTurnWhilePicturesAreLeftOut() {
        try (var tasks = new Tasks(1, 1); var world = SharedArray.of(int.class, 1); var copy = SharedArray.of(int.class, 1);
             var picture = SharedArray.of(int.class, 1)) {
            tasks.live(world);
            var open = new CountDownLatch(1);
            var blocked = new java.util.concurrent.atomic.AtomicBoolean();
            Task<SharedArray<Integer>> drawing = null;
            int drawn = 0, notDrawn = 0;
            for (int turn = 1; turn <= 50; turn++) {
                // A turn takes as long as a drawing, but for the one that is late.
                if (drawing != null && (turn <= 10 || turn > 31)) finish(drawing);
                if (drawing != null && drawing.finished()) {
                    drawing.take();
                    drawn++;
                    assertTrue(picture.get(0) < world.get(0) + 1);
                    drawing = null;
                }
                world.set(0, world.get(0) + 1);
                if (turn == 30) open.countDown();
                if (drawing != null) {
                    notDrawn++;
                    continue;
                }
                copy.set(0, world.get(0));
                int turnNow = turn;
                drawing = tasks.skippable().offer(turn, picture, p -> {
                    // The drawing of turn 10 is late until turn 30.
                    if (turnNow == 10 && blocked.compareAndSet(false, true)) await(open);
                    p.set(0, copy.get(0));
                }, copy);
                if (drawing.refused()) {
                    drawing = null;
                    notDrawn++;
                }
            }
            finish(drawing);
            drawing.take();
            assertEquals(50, world.get(0));
            assertTrue(blocked.get());
            assertTrue(notDrawn >= 19 && notDrawn <= 21, "not drawn " + notDrawn);
            assertTrue(drawn > 0);
        }
    }
}
