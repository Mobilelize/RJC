package demo.nativejar.sparks;

import dev.rjc.runtime.bridge.SharedArray;
import dev.rjc.runtime.bridge.SharedColumns;
import dev.rjc.runtime.bridge.SharedStore;
import dev.rjc.runtime.task.Later;
import dev.rjc.runtime.task.Task;
import dev.rjc.runtime.task.Tasks;
import java.util.Arrays;
import java.util.Locale;
import java.util.Random;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.LockSupport;

/**
 * What the frame's thread gains when another thread draws the sparks (step 1 of docs/TASK-GRAPH-PLAN.md), with a plain
 * Java executor. {@code <frames of each kind> <count...>}. Three kinds take turns in blocks of 20 frames, 60 frames a second:
 * draw here; copy the sparks and draw the copy there; hand the whole store over until the next frame.
 */
public final class Background {
    private static final int WIDTH = 1000;
    private static final int HEIGHT = 600;
    private static final long FRAME = 16_666_667;
    private static final String[] KINDS = {"here", "copy", "lend"};

    /** A picture and when the work on it began and ended. */
    private static final class Picture {
        final SharedArray<Integer> pixels = SharedArray.of(int.class, WIDTH * HEIGHT);
        long offered, begun, ended;
    }

    private static final ThreadPoolExecutor WORKER = new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS, new ArrayBlockingQueue<>(8));
    private static int shown;

    private static void waitUntil(long time) {
        long left;
        while ((left = time - System.nanoTime()) > 0) {
            if (left > 2_000_000) LockSupport.parkNanos(left - 2_000_000);
            else Thread.onSpinWait();
        }
    }

    private static double micros(long[] values, double part) {
        long[] sorted = values.clone();
        Arrays.sort(sorted);
        return sorted[(int) ((sorted.length - 1) * part)] / 1000.0;
    }

    /** An empty task that takes one array and gives it back: time of execute, until the task begins, and there and back. */
    private static void empty(String name, long pause, int rounds) {
        var array = SharedArray.of(int.class, 16);
        long[] execute = new long[rounds], begin = new long[rounds], whole = new long[rounds];
        long[] begun = new long[1];
        var done = new AtomicReference<SharedArray<Integer>>();
        for (int i = -2000; i < rounds; i++) {
            if (i >= 0 && pause > 0) waitUntil(System.nanoTime() + pause);
            long t0 = System.nanoTime();
            array.release();
            WORKER.execute(() -> {
                begun[0] = System.nanoTime();
                array.claim();
                array.release();
                done.set(array);
            });
            long t1 = System.nanoTime();
            while (done.get() == null) Thread.onSpinWait();
            done.set(null);
            array.claim();
            long t2 = System.nanoTime();
            if (i >= 0) {
                execute[i] = t1 - t0;
                begin[i] = begun[0] - t0;
                whole[i] = t2 - t0;
            }
        }
        array.close();
        System.out.printf(Locale.ROOT, "empty %s: hand over %.1f p99 %.1f, begins after %.1f p99 %.1f, there and back %.1f p99 %.1f us%n", name,
                micros(execute, .5), micros(execute, .99), micros(begin, .5), micros(begin, .99), micros(whole, .5), micros(whole, .99));
    }

    /** The same with {@link Tasks}: without its begin, which the library does not show. */
    private static void emptyTask(String name, long pause, int rounds) {
        var array = SharedArray.of(int.class, 16);
        long[] offer = new long[rounds], whole = new long[rounds];
        try (var tasks = new Tasks(1, 8)) {
            for (int i = -2000; i < rounds; i++) {
                if (i >= 0 && pause > 0) waitUntil(System.nanoTime() + pause);
                long t0 = System.nanoTime();
                Task<SharedArray<Integer>> task = tasks.offer(i, array, mine -> {});
                long t1 = System.nanoTime();
                while (!task.finished()) Thread.onSpinWait();
                task.take();
                long t2 = System.nanoTime();
                if (i >= 0) {
                    offer[i] = t1 - t0;
                    whole[i] = t2 - t0;
                }
            }
        }
        array.close();
        long[] value = new long[rounds];
        try (var tasks = new Tasks(1, 8)) {
            for (int i = -2000; i < rounds; i++) {
                if (i >= 0 && pause > 0) waitUntil(System.nanoTime() + pause);
                long t0 = System.nanoTime();
                int number = i;
                Later<Integer> later = tasks.compute(i, () -> number);
                while (!later.ready()) Thread.onSpinWait();
                later.get();
                if (i >= 0) value[i] = System.nanoTime() - t0;
            }
        }
        System.out.printf(Locale.ROOT, "value %s: there and back %.1f p99 %.1f us%n", name, micros(value, .5), micros(value, .99));
        System.out.printf(Locale.ROOT, "Tasks %s: hand over %.1f p99 %.1f, there and back %.1f p99 %.1f us%n", name,
                micros(offer, .5), micros(offer, .99), micros(whole, .5), micros(whole, .99));
    }

    /** Two empty tasks, the second after the first, both lent the same array: with the executor, the first one submits the second. */
    private static void two(String name, long pause, int rounds) {
        var array = SharedArray.of(int.class, 16);
        long[][] whole = new long[2][rounds];
        long[] offer = new long[rounds];
        var done = new AtomicReference<SharedArray<Integer>>();
        try (var tasks = new Tasks(1, 8)) {
            for (int i = -2000; i < rounds; i++) {
                if (i >= 0 && pause > 0) waitUntil(System.nanoTime() + pause);
                long t0 = System.nanoTime();
                array.release();
                WORKER.execute(() -> {
                    array.claim();
                    array.release();
                    WORKER.execute(() -> {
                        array.claim();
                        array.release();
                        done.set(array);
                    });
                });
                while (done.get() == null) Thread.onSpinWait();
                done.set(null);
                array.claim();
                long t1 = System.nanoTime();
                if (i >= 0 && pause > 0) waitUntil(System.nanoTime() + pause);
                long t2 = System.nanoTime();
                var first = tasks.offer(i, array, mine -> {});
                var second = tasks.after(first).offer(i, array, mine -> {});
                long t3 = System.nanoTime();
                while (!second.finished()) Thread.onSpinWait();
                second.take();
                long t4 = System.nanoTime();
                if (i >= 0) {
                    whole[0][i] = t1 - t0;
                    whole[1][i] = t4 - t2;
                    offer[i] = t3 - t2;
                }
            }
        }
        array.close();
        System.out.printf(Locale.ROOT, "two %s: there and back executor %.1f p99 %.1f, Tasks %.1f p99 %.1f, hand over Tasks %.1f p99 %.1f us%n", name,
                micros(whole[0], .5), micros(whole[0], .99), micros(whole[1], .5), micros(whole[1], .99), micros(offer, .5), micros(offer, .99));
    }

    private static final class Scene {
        final SharedStore<Spark, SharedColumns<Spark>> sparks;
        final SharedArray<Integer> rows;
        final SharedColumns<Dot> dots;
        final Random random = new Random(42);
        final AtomicReference<Picture> done = new AtomicReference<>();
        Picture front = new Picture();
        Picture back = new Picture();

        Scene(int count) {
            sparks = SharedStore.columns(Spark.class, count);
            rows = SharedArray.of(int.class, count);
            dots = SharedColumns.of(Dot.class, count);
            while (sparks.size() < count) sparks.spawn(Fountain.spark(random));
        }

        void step() {
            sparks.scan(all -> DrawKernels.step(all, 1 / 60f));
            int[] out = new int[1];
            sparks.scan(all -> out[0] = DrawKernels.out(all, rows));
            sparks.destroyRows(rows, out[0]);
            for (int i = 0; i < out[0]; i++) sparks.spawn(Fountain.spark(random));
        }

        /** Gives the drawing of the current sparks to the worker. */
        void offer(boolean lend) {
            Picture picture = back;
            back = null;
            if (lend) sparks.release();
            else {
                sparks.scan(all -> DrawKernels.copy(all, dots));
                dots.release();
            }
            picture.pixels.release();
            picture.offered = System.nanoTime();
            WORKER.execute(() -> {
                picture.begun = System.nanoTime();
                picture.pixels.claim();
                if (lend) {
                    sparks.claim();
                    sparks.scan(all -> DrawKernels.draw(all, picture.pixels, WIDTH, HEIGHT));
                    sparks.release();
                } else {
                    dots.claim();
                    DrawKernels.drawDots(dots, picture.pixels, WIDTH, HEIGHT);
                    dots.release();
                }
                picture.pixels.release();
                picture.ended = System.nanoTime();
                done.set(picture);
            });
        }

        /** Takes the finished picture, or gives back null. */
        Picture take(boolean lent) {
            Picture picture = done.getAndSet(null);
            if (picture == null) return null;
            picture.pixels.claim();
            if (lent) sparks.claim();
            else dots.claim();
            back = front;
            front = picture;
            return picture;
        }

        void drawHere() {
            sparks.scan(all -> DrawKernels.draw(all, back.pixels, WIDTH, HEIGHT));
            Picture picture = back;
            back = front;
            front = picture;
        }

        /** Every kind draws the same picture, to the last pixel. */
        void check() {
            step();
            drawHere();
            int[] expected = new int[WIDTH * HEIGHT];
            for (int i = 0; i < expected.length; i++) expected[i] = front.pixels.get(i);
            for (boolean lend : new boolean[] {false, true}) {
                offer(lend);
                while (take(lend) == null) Thread.onSpinWait();
                for (int i = 0; i < expected.length; i++) {
                    if (expected[i] != front.pixels.get(i)) throw new AssertionError("pixel " + i + ", lend " + lend);
                }
            }
        }

        void close() {
            sparks.close();
            rows.close();
            dots.close();
            front.pixels.close();
            back.pixels.close();
        }
    }

    private static void frames(int count, int frames) {
        var scene = new Scene(count);
        scene.check();
        // Warm up without pauses.
        long end = System.nanoTime() + 1_500_000_000L;
        for (int i = 0; System.nanoTime() < end; i++) {
            scene.step();
            if (i % 3 == 0) scene.drawHere();
            else {
                scene.offer(i % 3 == 2);
                while (scene.take(i % 3 == 2) == null) Thread.onSpinWait();
            }
            shown += DrawKernels.show(scene.front.pixels);
        }
        scene.check();
        long[][][] time = new long[3][5][frames];
        int[] late = new int[3];
        long next = System.nanoTime();
        for (int block = 0; block < frames / 20 * 3; block++) {
            int kind = block % 3;
            // The first frame of a block only starts the kind and is not counted.
            for (int i = -1; i < 20; i++) {
                // After a slow frame the next one keeps its distance, so that one delay is counted once.
                next = Math.max(next + FRAME, System.nanoTime() + FRAME / 2);
                waitUntil(next);
                long t0 = System.nanoTime();
                Picture taken = null;
                if (kind != 0 && i >= 0) {
                    taken = scene.take(kind == 2);
                    while (taken == null) {
                        // Only the measurement waits; a program would keep the last picture. Such frames are reported.
                        late[kind]++;
                        while (scene.done.get() == null) Thread.onSpinWait();
                        taken = scene.take(kind == 2);
                    }
                }
                long t1 = System.nanoTime();
                scene.step();
                long t2 = System.nanoTime();
                if (kind == 0) scene.drawHere();
                else scene.offer(kind == 2);
                long t3 = System.nanoTime();
                shown += DrawKernels.show(scene.front.pixels);
                long t4 = System.nanoTime();
                if (i < 0) continue;
                int at = block / 3 * 20 + i;
                time[kind][0][at] = t4 - t0;
                time[kind][1][at] = t2 - t1;
                time[kind][2][at] = t3 - t2 + t1 - t0;
                time[kind][3][at] = t4 - t3;
                time[kind][4][at] = taken == null ? 0 : taken.ended - taken.offered;
            }
            if (kind != 0) {
                while (scene.done.get() == null) Thread.onSpinWait();
                scene.take(kind == 2);
            }
        }
        for (int kind = 0; kind < 3; kind++) {
            long[][] t = time[kind];
            System.out.printf(Locale.ROOT, "%d %s: frame %.1f p95 %.1f p99 %.1f | step %.1f, draw or hand over %.1f, show %.1f | worker done after %.1f p99 %.1f | late %d%n",
                    count, KINDS[kind], micros(t[0], .5), micros(t[0], .95), micros(t[0], .99), micros(t[1], .5), micros(t[2], .5), micros(t[3], .5),
                    micros(t[4], .5), micros(t[4], .99), late[kind]);
        }
        scene.close();
    }

    /** Two drawings of the same sparks: in this thread, as two tasks in order, and as two tasks that read at once. Time until both are done. */
    private static void readers(int count, int rounds) {
        var scene = new Scene(count);
        long[][] time = new long[3][rounds];
        long[] offer = new long[rounds];
        try (var tasks = new Tasks(2, 8)) {
            for (int i = -rounds; i < rounds; i++) {
                scene.step();
                for (int kind = 0; kind < 3; kind++) {
                    long t0 = System.nanoTime();
                    long t1 = t0;
                    if (kind == 0) {
                        scene.sparks.scan(all -> DrawKernels.draw(all, scene.front.pixels, WIDTH, HEIGHT));
                        scene.sparks.scan(all -> DrawKernels.draw(all, scene.back.pixels, WIDTH, HEIGHT));
                    } else {
                        var first = tasks.reading(scene.sparks).offer(i, scene.front.pixels,
                                (pixels, views) -> DrawKernels.drawSeen(views.of(scene.sparks).columns(), pixels, WIDTH, HEIGHT));
                        var order = kind == 1 ? tasks.after(first) : tasks.after();
                        var second = order.reading(scene.sparks).offer(i, scene.back.pixels,
                                (pixels, views) -> DrawKernels.drawSeen(views.of(scene.sparks).columns(), pixels, WIDTH, HEIGHT));
                        t1 = System.nanoTime();
                        while (!first.finished() || !second.finished()) Thread.onSpinWait();
                        first.take();
                        second.take();
                    }
                    if (i < 0) continue;
                    time[kind][i] = System.nanoTime() - t0;
                    if (kind == 2) offer[i] = t1 - t0;
                }
            }
        }
        System.out.printf(Locale.ROOT, "readers %d: here %.1f, in order %.1f, at once %.1f, offering both %.1f us%n", count,
                micros(time[0], .5), micros(time[1], .5), micros(time[2], .5), micros(offer, .5));
        scene.close();
    }

    public static void main(String[] args) {
        if (args[0].equals("readers")) {
            for (int i = 2; i < args.length; i++) readers(Integer.parseInt(args[i]), Integer.parseInt(args[1]));
            WORKER.shutdown();
            return;
        }
        try {
            empty("one after the other", 0, 20_000);
            empty("each 4 ms", 4_000_000, 500);
            emptyTask("one after the other", 0, 20_000);
            emptyTask("each 4 ms", 4_000_000, 500);
            two("one after the other", 0, 20_000);
            two("each 4 ms", 4_000_000, 500);
            for (int i = 1; i < args.length; i++) frames(Integer.parseInt(args[i]), Integer.parseInt(args[0]));
            System.out.println("shown " + shown);
        } finally {
            WORKER.shutdown();
        }
    }
}
