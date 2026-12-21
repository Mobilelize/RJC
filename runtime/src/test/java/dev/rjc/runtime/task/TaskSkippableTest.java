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
