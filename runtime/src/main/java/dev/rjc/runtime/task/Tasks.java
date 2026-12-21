package dev.rjc.runtime.task;

import dev.rjc.runtime.bridge.Lendable;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * A few threads that work beside the one that offers the work, for example the thread of a frame, which never waits for them.
 *
 * <pre>{@code
 * try (var tasks = new Tasks(1, 2)) {                       // one thread, at most two tasks waiting
 *     Task<SharedArray<Integer>> drawing = tasks.offer(frame, picture,
 *             pixels -> sparks.scan(all -> Sparks.draw(all, pixels, width, height)), sparks);
 *     if (drawing.refused()) skipped++;                     // no room: this thread still holds everything
 *     ...                                                   // in a later frame:
 *     if (drawing.finished()) show(drawing.take());         // this thread holds sparks and picture again
 * }
 * }</pre>
 *
 * <p>A task is lent the output it writes and the memory it uses. Until the lender takes it back, only the task can use it:
 * {@link dev.rjc.runtime.bridge.SharedArray} and its relatives refuse every other thread. If the lender needs the data
 * meanwhile, it lends a copy, or lets the task read a {@link dev.rjc.runtime.bridge.SharedArray#view view}, which it closes
 * after the task. A task that uses shared memory it was not lent fails. Ordinary Java objects that the work refers to are
 * not checked.
 *
 * <p>Handing a task over costs its lender 10 to 30 microseconds, so work of less than about 50 is better done at once.
 *
 * <p>{@link #close} is for the end of the program or of a world, not for a frame: it waits for the tasks that run.
 */
public final class Tasks implements AutoCloseable {
    private final ArrayBlockingQueue<Runnable> waiting;
    private final ThreadPoolExecutor threads;

    /** A task in the queue: Task itself has no public run. */
    static final class Entry implements Runnable {
        final Task<?> task;

        Entry(Task<?> task) {
            this.task = task;
        }

        @Override
        public void run() {
            task.run();
        }
    }

    private static final class Worker extends Thread {
        final Tasks tasks;

        Worker(Tasks tasks, Runnable loop) {
            super(loop, "rjc-task");
            this.tasks = tasks;
            // A program that forgets to close its tasks still ends.
            setDaemon(true);
        }
    }

    /** Starts the threads. At most this many tasks wait for one of them; those that run do not count. */
    public Tasks(int threads, int waiting) {
        if (threads < 1 || waiting < 1) throw new IllegalArgumentException(threads + " threads and room for " + waiting + " tasks");
        this.waiting = new ArrayBlockingQueue<>(waiting);
        this.threads = new ThreadPoolExecutor(threads, threads, 0, TimeUnit.SECONDS, this.waiting, loop -> new Worker(this, loop));
        // Else the first offers would start them, on the thread that must not wait.
        this.threads.prestartAllCoreThreads();
    }

    /**
     * Offers work to the threads and returns at once. The task writes the output and may use what else is lent to it. If
     * there is no room it is {@link Task#refused}, and nothing was lent. The offer fails, and lends nothing, if this
     * thread does not hold all of the memory, if one thing is named twice, and if the tasks are closed. A task itself
     * offers no tasks.
     *
     * @param version any number that tells the lender what the result belongs to: {@link Task#version}
     */
    public <O extends Lendable> Task<O> offer(long version, O output, Consumer<? super O> work, Lendable... lent) {
        Objects.requireNonNull(output, "output");
        Objects.requireNonNull(work, "work");
        var all = new Lendable[lent.length + 1];
        all[0] = output;
        for (int index = 0; index < lent.length; index++) all[index + 1] = Objects.requireNonNull(lent[index], "lent");
        if (Thread.currentThread() instanceof Worker) throw new IllegalStateException("a task cannot offer tasks");
        if (threads.isShutdown()) throw closed();
        var task = new Task<O>(this, version, output, work, all);
        task.lend();
        try {
            threads.execute(task.entry);
        } catch (RejectedExecutionException full) {
            task.refuse();
            if (threads.isShutdown()) throw closed();
        }
        return task;
    }

    private static IllegalStateException closed() {
        return new IllegalStateException("the tasks are closed");
    }

    void forget(Task<?> task) {
        waiting.remove(task.entry);
    }

    /**
     * Cancels the tasks that wait, and returns when those that run have ended. The lender can still {@link Task#take} them,
     * or close the memory it lent. A second call does the same.
     */
    @Override
    public void close() {
        Thread now = Thread.currentThread();
        if (now instanceof Worker && ((Worker) now).tasks == this) throw new IllegalStateException("a task cannot close the tasks it is one of");
        threads.shutdown();
        List<Runnable> never = new ArrayList<>();
        waiting.drainTo(never);
        for (Runnable entry : never) ((Entry) entry).task.end();
        boolean interrupted = false;
        while (true) {
            try {
                if (threads.awaitTermination(1, TimeUnit.DAYS)) break;
            } catch (InterruptedException again) {
                interrupted = true;
            }
        }
        if (interrupted) now.interrupt();
    }
}
