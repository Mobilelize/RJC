package demo.nativejar.sparks;

import dev.rjc.runtime.bridge.SharedArray;
import dev.rjc.runtime.bridge.SharedColumns;
import dev.rjc.runtime.bridge.SharedStore;
import dev.rjc.runtime.task.Report;
import dev.rjc.runtime.task.Task;
import dev.rjc.runtime.task.Tasks;
import java.util.Arrays;
import java.util.Locale;
import java.util.Random;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletionException;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.LockSupport;

/**
 * Step 5 of docs/TASK-GRAPH-PLAN.md: the sparks drawn in the background, and a frame that never waits. A frame takes a finished
 * picture if there is one, moves the sparks and offers the next drawing if the last one is back, and shows the newest picture.
 * Four ways take turns in blocks of 20 frames, 60 frames a second: all on the frame's thread, with a plain executor, with
 * {@link Tasks}. {@code <frames of each way> <count...>}, then the same at 100,000 sparks with a slow drawing now and then, and with
 * other work that fills the one thread and its queue (two pieces of 60 ms in each block), and at 1,000,000 sparks with a view of half the
 * width (ZOOM) and of a quarter at the side (CLOSE), with {@code views <frames>}: there the fifth way copies only the sparks in the
 * view; else it is {@link Newest}, which withdraws a waiting drawing for one of the newest frame.
 */
public final class Frames {
    private static final int WIDTH = 1000;
    private static final int HEIGHT = 600;
    private static final long FRAME = 16_666_667;
    private static final String[] WAYS = {"here", "executor", "Tasks", "Tasks copy", "Tasks newest"};

    private Frames() {}

    /** What can go wrong besides. */
    /** What can go wrong besides, or ZOOM: the view shows only the middle half of the world's width, as a game camera shows a part. */
    enum Trouble { NONE, SLOW, FULL, ZOOM, CLOSE }

    private static void waitUntil(long time) {
        long left;
        while ((left = time - System.nanoTime()) > 0) {
            if (left > 2_000_000) LockSupport.parkNanos(left - 2_000_000);
            else Thread.onSpinWait();
        }
    }

    private static void spin(long nanos) {
        long end = System.nanoTime() + nanos;
        while (System.nanoTime() < end) Thread.onSpinWait();
    }

    private static double at(long[] values, int count, double part) {
        long[] sorted = Arrays.copyOf(values, count);
        Arrays.sort(sorted);
        return sorted[(int) ((count - 1) * part)] / 1000.0;
    }

    /** The sparks, two pictures and what the frames saw. */
    private static final class Scene {
        final SharedStore<Spark, SharedColumns<Spark>> sparks;
        final SharedArray<Integer> rows;
        SharedArray<Integer> front = SharedArray.of(int.class, WIDTH * HEIGHT);
        SharedArray<Integer> back = SharedArray.of(int.class, WIDTH * HEIGHT);
        final Random random = new Random(42);
        final Trouble trouble;
        long frame;
        /** The frame whose sparks the front picture shows. */
        long shown;
        int skipped, notDrawn, refused, loads, withdrawn;
        long withdrawnAll;
        long shownSum;

        /** The view: a square of the world from (left, bottom), size units wide. */
        final float left, bottom, size;
        long seen, seenOf;

        Scene(int count, Trouble trouble) {
            this.trouble = trouble;
            // CLOSE: a quarter of the width, at the side of the fountain.
            size = trouble == Trouble.ZOOM ? 10 : trouble == Trouble.CLOSE ? 5 : 20;
            left = trouble == Trouble.ZOOM ? 5 : trouble == Trouble.CLOSE ? 12 : 0;
            bottom = 0;
            sparks = SharedStore.columns(Spark.class, count);
            rows = SharedArray.of(int.class, count);
            while (sparks.size() < count) sparks.spawn(Fountain.spark(random));
        }

        void step() {
            sparks.scan(all -> DrawKernels.step(all, 1 / 60f));
            int[] out = new int[1];
            sparks.scan(all -> out[0] = DrawKernels.out(all, rows));
            sparks.destroyRows(rows, out[0]);
            for (int i = 0; i < out[0]; i++) sparks.spawn(Fountain.spark(random));
        }

        /** The work of a drawing on another thread, which now and then is slow when it should be. */
        void draw(SharedArray<Integer> pixels, long of) {
            sparks.scan(all -> DrawKernels.drawView(all, pixels, WIDTH, HEIGHT, left, bottom, size));
            if (trouble == Trouble.SLOW && of % 10 == 0) spin(25_000_000);
        }

        /** The same of a copy, which the sparks do not wait for. */
        void drawSeen(SharedColumns<Dot> dots, int count, SharedArray<Integer> pixels, long of) {
            DrawKernels.drawDotsView(dots, count, pixels, WIDTH, HEIGHT, left, bottom, size);
            if (trouble == Trouble.SLOW && of % 10 == 0) spin(25_000_000);
        }

        void drawCopy(SharedColumns<Dot> dots, SharedArray<Integer> pixels, long of) {
            DrawKernels.drawDotsView(dots, dots.length(), pixels, WIDTH, HEIGHT, left, bottom, size);
            if (trouble == Trouble.SLOW && of % 10 == 0) spin(25_000_000);
        }

        void swap(long of) {
            var picture = back;
            back = front;
            front = picture;
            shown = of;
        }

        void close() {
            sparks.close();
            rows.close();
            front.close();
            back.close();
        }
    }

    private interface Way {
        void frame(Scene scene);

        /** Waits for what is out, between blocks: not measured. */
        void drain(Scene scene);
    }

    private static final class Here implements Way {
        @Override
        public void frame(Scene scene) {
            scene.step();
            scene.sparks.scan(all -> DrawKernels.drawView(all, scene.back, WIDTH, HEIGHT, scene.left, scene.bottom, scene.size));
            scene.swap(scene.frame);
        }

        @Override
        public void drain(Scene scene) {}
    }

    /** What a program writes with a plain executor: the same rules by hand. */
    private static final class Executor implements Way {
        final ThreadPoolExecutor threads = new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS, new ArrayBlockingQueue<>(1));
        final AtomicReference<SharedArray<Integer>> done = new AtomicReference<>();
        boolean out;
        long offered;

        Executor() {
            threads.prestartAllCoreThreads();
        }

        @Override
        public void frame(Scene scene) {
            collect(scene);
            if (out) {
                scene.skipped++;
                scene.notDrawn++;
                return;
            }
            scene.step();
            var pixels = scene.back;
            long of = scene.frame;
            pixels.release();
            scene.sparks.release();
            try {
                threads.execute(() -> {
                    pixels.claim();
                    scene.sparks.claim();
                    try {
                        scene.draw(pixels, of);
                    } finally {
                        scene.sparks.release();
                        pixels.release();
                        done.set(pixels);
                    }
                });
                out = true;
                offered = of;
            } catch (RejectedExecutionException full) {
                pixels.claim();
                scene.sparks.claim();
                scene.refused++;
            }
        }

        /** Takes the picture back if it is done. */
        void collect(Scene scene) {
            if (!out || done.get() == null) return;
            done.set(null);
            scene.back.claim();
            scene.sparks.claim();
            scene.swap(offered);
            out = false;
        }

        @Override
        public void drain(Scene scene) {
            while (out && done.get() == null) Thread.onSpinWait();
            collect(scene);
        }
    }

    private static class WithTasks implements Way {
        final Tasks tasks;

        WithTasks() {
            this(new Tasks(1, 1));
        }

        WithTasks(Tasks tasks) {
            this.tasks = tasks;
        }
        Task<SharedArray<Integer>> drawing;
        /** The drawing that took longest from its offer to its end, to explain it. */
        Report slowest;

        @Override
        public void frame(Scene scene) {
            collect(scene);
            if (drawing != null) {
                scene.skipped++;
                scene.notDrawn++;
                return;
            }
            scene.step();
            long of = scene.frame;
            drawing = tasks.offer(of, scene.back, pixels -> scene.draw(pixels, of), scene.sparks);
            if (drawing.refused()) {
                drawing = null;
                scene.refused++;
            }
        }

        void collect(Scene scene) {
            if (drawing == null || !drawing.finished()) return;
            Report report = drawing.report();
            if (slowest == null || report.waited() + report.queued() + report.ran() > slowest.waited() + slowest.queued() + slowest.ran()) slowest = report;
            try {
                drawing.take();
                scene.swap(drawing.version());
            } catch (CompletionException | CancellationException failed) {
                // The last picture stays.
            }
            drawing = null;
        }

        @Override
        public void drain(Scene scene) {
            while (drawing != null && !drawing.finished()) Thread.onSpinWait();
            collect(scene);
        }
    }

    /**
     * The sparks move every frame; a drawing gets a copy of what it needs of them (x, y, color), made on the frame's thread. When the
     * last drawing is still out, this frame is not drawn: a picture may be left out, a move may not.
     */
    private static class CopyTasks extends WithTasks {
        final SharedColumns<Dot> dots;

        CopyTasks(int count) {
            // One drawing may wait; the other place is kept for work that must happen.
            super(new Tasks(1, 2, 1));
            dots = SharedColumns.of(Dot.class, count);
        }

        @Override
        public void frame(Scene scene) {
            collect(scene);
            scene.step();
            if (drawing != null) {
                scene.notDrawn++;
                return;
            }
            long of = scene.frame;
            // Lending the sparks to a skippable drawing would fail here: they are live.
            if (!tasks.isLive(scene.sparks)) tasks.live(scene.sparks);
            drawing = offer(scene, of);
            if (drawing.refused()) {
                drawing = null;
                scene.refused++;
                scene.notDrawn++;
            }
        }

        Task<SharedArray<Integer>> offer(Scene scene, long of) {
            scene.sparks.scan(all -> DrawKernels.copy(all, dots));
            return tasks.skippable().offer(of, scene.back, pixels -> scene.drawCopy(dots, pixels, of), dots);
        }
    }

    /**
     * As the copy, but a drawing that still waits for the thread is withdrawn, and one of this frame offered in its place: when the
     * thread is free it draws the newest sparks. One that runs stays.
     */
    private static final class Newest extends CopyTasks {
        Newest(int count) {
            super(count);
        }

        @Override
        public void frame(Scene scene) {
            collect(scene);
            scene.step();
            if (drawing != null) {
                if (!drawing.withdraw()) {
                    scene.notDrawn++;
                    return;
                }
                // The older picture is left out, this one takes its place.
                drawing = null;
                scene.withdrawn++;
                scene.withdrawnAll++;
                scene.notDrawn++;
            }
            if (!tasks.isLive(scene.sparks)) tasks.live(scene.sparks);
            drawing = offer(scene, scene.frame);
            if (drawing.refused()) {
                drawing = null;
                scene.refused++;
                scene.notDrawn++;
            }
        }
    }

    /** The same, but only the sparks in the view are copied. */
    private static final class CopySeen extends CopyTasks {
        CopySeen(int count) {
            super(count);
        }

        @Override
        Task<SharedArray<Integer>> offer(Scene scene, long of) {
            int[] count = new int[1];
            scene.sparks.scan(all -> count[0] = DrawKernels.copySeen(all, dots, WIDTH, HEIGHT, scene.left, scene.bottom, scene.size));
            int seen = count[0];
            scene.seen += seen;
            scene.seenOf += scene.sparks.size();
            return tasks.skippable().offer(of, scene.back, pixels -> scene.drawSeen(dots, seen, pixels, of), dots);
        }
    }

    /** Both copies give the same picture, pixel for pixel. */
    private static void sameAsFull(Scene scene, SharedColumns<Dot> dots) {
        try (var full = SharedArray.of(int.class, WIDTH * HEIGHT); var part = SharedArray.of(int.class, WIDTH * HEIGHT)) {
            int[] count = new int[1];
            scene.sparks.scan(all -> {
                DrawKernels.copy(all, dots);
                DrawKernels.drawDotsView(dots, dots.length(), full, WIDTH, HEIGHT, scene.left, scene.bottom, scene.size);
                count[0] = DrawKernels.copySeen(all, dots, WIDTH, HEIGHT, scene.left, scene.bottom, scene.size);
            });
            DrawKernels.drawDotsView(dots, count[0], part, WIDTH, HEIGHT, scene.left, scene.bottom, scene.size);
            for (int i = 0; i < WIDTH * HEIGHT; i++) {
                if (!full.get(i).equals(part.get(i))) throw new AssertionError("the pictures differ at " + i);
            }
        }
    }

    /** Other work of 60 ms each, twice, at the sixth frame of each block: it fills the one thread and its queue. */
    private static void other(Way way, Scene scene, SharedArray<Integer>[] loads, int frameOfBlock) {
        if (scene.trouble != Trouble.FULL || frameOfBlock != 5) return;
        for (var load : loads) {
            if (way instanceof Executor) {
                try {
                    ((Executor) way).threads.execute(() -> spin(60_000_000));
                    scene.loads++;
                } catch (RejectedExecutionException full) {
                    // As the drawing: then not.
                }
            } else if (way instanceof WithTasks) {
                var tasks = ((WithTasks) way).tasks;
                // Memory of their own, given back at the next turn.
                var task = tasks.offer(scene.frame, load, array -> spin(60_000_000));
                if (!task.refused()) {
                    task.onFinished(Task::take);
                    scene.loads++;
                }
            }
        }
    }

    private static void run(int count, int frames, Trouble trouble) {
        var scene = new Scene(count, trouble);
        boolean views = trouble == Trouble.ZOOM || trouble == Trouble.CLOSE;
        // The fifth way: only the visible sparks (D-2026-12-21-16) for the views, else the newest picture.
        Way[] ways = {new Here(), new Executor(), new WithTasks(), new CopyTasks(count), views ? new CopySeen(count) : new Newest(count)};
        String[] names = WAYS.clone();
        if (views) names[4] = "Tasks seen";
        try (var check = SharedColumns.of(Dot.class, count)) {
            sameAsFull(scene, check);
        }
        int n = ways.length;
        @SuppressWarnings("unchecked")
        SharedArray<Integer>[] loads = new SharedArray[] {SharedArray.of(int.class, 1), SharedArray.of(int.class, 1)};
        // Warm up without pauses.
        long end = System.nanoTime() + 1_500_000_000L;
        while (System.nanoTime() < end) {
            for (Way way : ways) {
                scene.frame++;
                way.frame(scene);
                way.drain(scene);
            }
        }
        long[][] busy = new long[n][frames];
        long[][] age = new long[n][frames];
        int[] skipped = new int[n], notDrawn = new int[n], refused = new int[n], accepted = new int[n];
        long next = System.nanoTime();
        for (int block = 0; block < frames / 20 * n; block++) {
            int kind = block % n;
            Way way = ways[kind];
            scene.skipped = 0;
            scene.notDrawn = 0;
            scene.refused = 0;
            scene.loads = 0;
            for (int i = 0; i < 20; i++) {
                next = Math.max(next + FRAME, System.nanoTime() + FRAME / 2);
                waitUntil(next);
                for (int w = 2; w < n; w++) ((WithTasks) ways[w]).tasks.runFinished();
                long t0 = System.nanoTime();
                scene.frame++;
                other(way, scene, loads, i);
                way.frame(scene);
                scene.shownSum += DrawKernels.show(scene.front);
                long t1 = System.nanoTime();
                int at = block / n * 20 + i;
                busy[kind][at] = t1 - t0;
                age[kind][at] = scene.frame - scene.shown;
            }
            skipped[kind] += scene.skipped;
            notDrawn[kind] += scene.notDrawn;
            refused[kind] += scene.refused;
            accepted[kind] += scene.loads;
            way.drain(scene);
        }
        for (int kind = 0; kind < n; kind++) {
            long sum = 0, most = 0;
            for (long one : age[kind]) {
                sum += one;
                most = Math.max(most, one);
            }
            System.out.printf(Locale.ROOT, "%s %d %s: frame %.1f p95 %.1f p99 %.1f max %.1f us | picture age mean %.2f max %d frames | moves skipped %d, pictures not drawn %d, refused %d, other work accepted %d%n",
                    trouble.name().toLowerCase(Locale.ROOT), count, names[kind], at(busy[kind], frames, .5), at(busy[kind], frames, .95),
                    at(busy[kind], frames, .99), at(busy[kind], frames, 1), (double) sum / frames, most, skipped[kind], notDrawn[kind], refused[kind], accepted[kind]);
        }
        for (int kind = 2; kind < n; kind++) {
            var withTasks = (WithTasks) ways[kind];
            System.out.println("  " + names[kind] + " " + withTasks.tasks.totals());
            System.out.println("  slowest drawing: " + withTasks.slowest);
        }
        ((Executor) ways[1]).threads.shutdown();
        for (int kind = 2; kind < n; kind++) {
            ((WithTasks) ways[kind]).tasks.close();
            ((WithTasks) ways[kind]).tasks.runFinished();
        }
        if (views) System.out.printf(Locale.ROOT, "  in view: %.1f%% of the sparks%n", 100.0 * scene.seen / Math.max(1, scene.seenOf));
        else System.out.println("  newest: withdrawn " + scene.withdrawnAll);
        ((CopyTasks) ways[3]).dots.close();
        ((CopyTasks) ways[4]).dots.close();
        for (var load : loads) load.close();
        scene.close();
    }

    /** The two copies alone, on this thread, 1,000,000 sparks: median microseconds of 100 each, for each view. */
    private static void kernels() {
        var scene = new Scene(1_000_000, Trouble.NONE);
        // Spread over the screen, as in a frame.
        for (int i = 0; i < 120; i++) scene.step();
        try (var dots = SharedColumns.of(Dot.class, 1_000_000)) {
            float[][] views = {{0, 20}, {5, 10}, {12, 5}};
            for (int round = 0; round < 2; round++) {
                for (float[] view : views) {
                    long[] full = new long[100], seen = new long[100], flat = new long[100];
                    int[] count = new int[1], flatCount = new int[1];
                    for (int i = 0; i < 100; i++) {
                        long t0 = System.nanoTime();
                        scene.sparks.scan(all -> DrawKernels.copy(all, dots));
                        long t1 = System.nanoTime();
                        scene.sparks.scan(all -> count[0] = DrawKernels.copySeen(all, dots, WIDTH, HEIGHT, view[0], 0, view[1]));
                        long t2 = System.nanoTime();
                        scene.sparks.scan(all -> flatCount[0] = DrawKernels.copySeenFlat(all, dots, WIDTH, HEIGHT, view[0], 0, view[1]));
                        long t3 = System.nanoTime();
                        full[i] = t1 - t0;
                        seen[i] = t2 - t1;
                        flat[i] = t3 - t2;
                    }
                    if (count[0] != flatCount[0]) throw new AssertionError(count[0] + " in view, flat " + flatCount[0]);
                    if (round == 1) {
                        System.out.printf(Locale.ROOT, "view %.0f wide: copy all %.0f us, copy seen %.0f us, flat %.0f us, %d in view%n", view[1],
                                at(full, 100, .5), at(seen, 100, .5), at(flat, 100, .5), count[0]);
                    }
                }
            }
        }
        scene.close();
    }

    public static void main(String[] args) {
        if (args[0].equals("kernels")) {
            kernels();
            return;
        }
        // "views <frames>": only the two views, with the copy of the visible sparks as the fifth way.
        boolean views = args[0].equals("views");
        int frames = Integer.parseInt(args[views ? 1 : 0]);
        if (views) {
            run(1_000_000, frames, Trouble.ZOOM);
            run(1_000_000, frames, Trouble.CLOSE);
            return;
        }
        for (int i = 1; i < args.length; i++) run(Integer.parseInt(args[i]), frames, Trouble.NONE);
        run(100_000, frames, Trouble.SLOW);
        run(100_000, frames, Trouble.FULL);
    }
}
