package dev.rjc.runtime.task;

import dev.rjc.runtime.bridge.Lendable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.PriorityBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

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
 * <p>Tasks have no order among each other unless {@link #after} gives them one. Memory that a task has goes to another one only
 * with such an order, so two tasks never use the same memory at once or in an order that nobody stated:
 *
 * <pre>{@code
 * var moved = tasks.offer(frame, sparks, all -> all.scan(columns -> Sparks.step(columns, time)));
 * var drawn = tasks.after(moved).offer(frame, picture, pixels -> ..., sparks);
 * }</pre>
 *
 * <p>Tasks that only {@link #reading read} the same memory need no order among each other and run at the same time:
 *
 * <pre>{@code
 * var lit = tasks.after(moved).reading(sparks).offer(frame, light, (out, views) -> Light.add(views.of(sparks).columns(), out));
 * var drawn = tasks.after(moved).reading(sparks).offer(frame, picture, (out, views) -> Sparks.show(views.of(sparks).columns(), out));
 * var next = tasks.after(lit, drawn).offer(frame + 1, sparks, all -> all.scan(columns -> Sparks.step(columns, time)));
 * }</pre>
 *
 * <p>Handing a task over costs its lender 10 to 30 microseconds, so work of less than about 50 is better done at once.
 *
 * <p>{@link #close} is for the end of the program or of a world, not for a frame: it waits for the tasks that run.
 */
public final class Tasks implements AutoCloseable {
    private static final Task<?>[] NONE = {};
    private static final Lendable[] NOTHING = {};
    /** The task that runs on this thread. */
    private static final ThreadLocal<Task<?>> RUNNING = new ThreadLocal<>();

    /**
     * The tasks that wait for a thread: work that must happen first, then skippable work, each in the order it became ready. Only
     * {@link Entry} goes in.
     */
    private final PriorityBlockingQueue<Runnable> ready = new PriorityBlockingQueue<>(16, Tasks::first);
    /** Counts the tasks that became ready, for their order in the queue. Under the lock. */
    private long readied;
    private final ThreadPoolExecutor threads;
    /** Guards what follows, and the order between the tasks. No work runs under it. */
    final Object lock = new Object();
    /** How many more tasks may wait. */
    private int room;
    /** Room that only work which must happen may use: {@link #Tasks(int, int, int)}. */
    private final int reserved;
    private boolean closed;
    // The totals, under the lock.
    private long offered, refused, done, failed, cancelled, waited, mostWaited, queued, mostQueued, ran, mostRan;
    private final java.util.concurrent.atomic.AtomicInteger workers = new java.util.concurrent.atomic.AtomicInteger();
    /** The memory that tasks read now, and that no later task writes yet. */
    final Map<Lendable, Readers> readers = new IdentityHashMap<>();
    /** Memory marked {@link #live}. Under the lock. */
    private final Map<Lendable, Boolean> live = new IdentityHashMap<>();
    /** Work for lenders, for finished tasks, in the order they finished. */
    private final ConcurrentLinkedQueue<Finished> finishedWork = new ConcurrentLinkedQueue<>();

    private static final class Finished {
        final Thread lender;
        final Runnable work;

        Finished(Thread lender, Runnable work) {
            this.lender = lender;
            this.work = work;
        }
    }

    /** The output of a task that computes a value: nothing to lend. */
    static final class Unlent implements Lendable {
        @Override
        public void release() {}

        @Override
        public void claim() {}

        @Override
        public AutoCloseable view() {
            return () -> {};
        }

        @Override
        public void close() {}
    }

    /** A task in the queue: Task itself has no public run. */
    static final class Entry implements Runnable {
        final Task<?> task;
        /** Its place among the ready ones; written under the lock before it goes in the queue. */
        long order;

        Entry(Task<?> task) {
            this.task = task;
        }

        @Override
        public void run() {
            task.tasks.run(task);
        }
    }

    private static final class Worker extends Thread {
        final Tasks tasks;

        Worker(Tasks tasks, Runnable loop) {
            super(loop, "rjc-task-" + tasks.workers.incrementAndGet());
            this.tasks = tasks;
            // A program that forgets to close its tasks still ends.
            setDaemon(true);
        }
    }

    /** Tasks that others come after: {@link Tasks#after}. */
    public final class After {
        private final Task<?>[] before;
        private final boolean skippable;

        private After(Task<?>[] before, boolean skippable) {
            this.before = before;
            this.skippable = skippable;
        }

        /** The same for work that may be left out: {@link Tasks#skippable}. */
        public After skippable() {
            return new After(before, true);
        }

        /**
         * {@link Tasks#offer} for a task that begins when all the tasks named are {@link Task.State#DONE}. It may be lent memory
         * that one of them has, and then uses it as that one leaves it. If one of them was refused, this one is too. If one fails or is
         * cancelled, this one is cancelled, whether it was offered before that or later.
         */
        public <O extends Lendable> Task<O> offer(long version, O output, Consumer<? super O> work, Lendable... lent) {
            return offerAfter(before, NOTHING, version, output, writing(work), lent, skippable);
        }

        /** {@link Tasks#compute} for work that comes after these, and may {@link Later#get} what they computed. */
        public <T> Later<T> compute(long version, Supplier<? extends T> work) {
            Objects.requireNonNull(work, "work");
            return computeAfter(before, NOTHING, version, views -> work.get(), skippable);
        }

        /** {@link Tasks#reading} for a task that comes after these. */
        public Reading reading(Lendable... memory) {
            return new Reading(before, memory.clone(), skippable);
        }
    }

    /** Memory that a task only reads: {@link Tasks#reading}. */
    public final class Reading {
        private final Task<?>[] before;
        private final Lendable[] memory;
        private final boolean skippable;

        private Reading(Task<?>[] before, Lendable[] memory, boolean skippable) {
            this.before = before;
            this.memory = memory;
            this.skippable = skippable;
            for (Lendable one : memory) Objects.requireNonNull(one, "memory");
        }

        /**
         * {@link Tasks#offer} for work that gets views of the memory it reads: {@code views.of(sparks)}. It fails, and changes
         * nothing, if a task that is not named before this one writes that memory.
         */
        public <O extends Lendable> Task<O> offer(long version, O output, BiConsumer<? super O, Views> work, Lendable... lent) {
            return offerAfter(before, memory, version, output, work, lent, skippable);
        }

        /** {@link Tasks#compute} for work that reads memory. The memory comes back with the first look at the finished value. */
        public <T> Later<T> compute(long version, Function<Views, ? extends T> work) {
            Objects.requireNonNull(work, "work");
            return computeAfter(before, memory, version, work, skippable);
        }
    }

    /**
     * Offers work that computes a value: {@link Later}. Its place exists at once and can be passed on, for example in a record
     * whose other parts are there already. Tasks may offer such work themselves, and so start more of it; the thread that offered
     * the first one is the lender of all.
     */
    public <T> Later<T> compute(long version, Supplier<? extends T> work) {
        Objects.requireNonNull(work, "work");
        return computeAfter(NONE, NOTHING, version, views -> work.get(), false);
    }

    private <T> Later<T> computeAfter(Task<?>[] before, Lendable[] reads, long version, Function<Views, ? extends T> work, boolean skippable) {
        var later = new Later<T>();
        later.task = offerAfter(before, reads, version, new Unlent(), (nothing, views) -> later.set(work.apply(views)), NOTHING, skippable);
        return later;
    }

    /** How many more tasks may wait now: an offer is refused at 0. Others may change it at once, so it is a hint, not a promise. */
    public int room() {
        synchronized (lock) {
            return room;
        }
    }

    /** How many more {@link #skippable} tasks may wait now: the room without the reserve. A hint, as {@link #room}. */
    public int roomForSkippable() {
        synchronized (lock) {
            return Math.max(0, room - reserved);
        }
    }

    /** The task that runs on this thread, or null. */
    static Task<?> running() {
        return RUNNING.get();
    }

    /** The thread that lends what is offered here: this one, or for a task the lender of that task. */
    static Thread actingLender() {
        Task<?> task = RUNNING.get();
        return task != null ? task.lender : Thread.currentThread();
    }

    /** Under the lock or not: adds work for when the task is finished, or for now if it is. */
    void whenFinished(Task<?> task, Runnable work) {
        if (actingLender() != task.lender) throw new IllegalStateException("only the thread that offered a task names work for its end");
        synchronized (lock) {
            if (task.whenFinished != null && !task.finished()) {
                task.whenFinished.add(work);
                return;
            }
        }
        finishedWork.add(new Finished(task.lender, work));
    }

    /**
     * Runs the work that {@code onFinished} named for tasks of this thread that are finished, in the order they finished, and
     * gives back how many. Call it where the program has time for it, for example once each frame. It never waits. If work
     * throws, the rest stays for the next call.
     */
    public int runFinished() {
        Thread now = Thread.currentThread();
        int ran = 0;
        for (var each = finishedWork.iterator(); each.hasNext(); ) {
            Finished finished = each.next();
            if (finished.lender != now) continue;
            each.remove();
            ran++;
            finished.work.run();
        }
        return ran;
    }

    /**
     * Starts the threads. At most this many tasks wait, for a thread or for the tasks before them; those that run do not
     * count.
     */
    public Tasks(int threads, int waiting) {
        this(threads, waiting, 0);
    }

    /**
     * The same, with room for {@code reserved} of the waiting tasks that {@link #skippable} work cannot use: work that must happen
     * is then refused only when all the room is used by it, never because pictures and the like filled it. Skippable work is
     * refused when no more than the reserve is left.
     */
    public Tasks(int threads, int waiting, int reserved) {
        if (threads < 1 || waiting < 1 || reserved < 0 || reserved >= waiting) {
            throw new IllegalArgumentException(threads + " threads, room for " + waiting + " tasks, " + reserved + " of it reserved");
        }
        room = waiting;
        this.reserved = reserved;
        this.threads = new ThreadPoolExecutor(threads, threads, 0, TimeUnit.SECONDS, ready, loop -> new Worker(this, loop));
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
        return offerAfter(NONE, NOTHING, version, output, writing(work), lent, false);
    }

    private static <O> BiConsumer<O, Views> writing(Consumer<? super O> work) {
        Objects.requireNonNull(work, "work");
        return (output, views) -> work.accept(output);
    }

    /**
     * Memory that the task to offer only reads. Any number of tasks read the same memory at once. One that writes it later is
     * offered {@link #after} all of them that were not taken yet. The memory comes back when the last one is taken; until then
     * this thread cannot use it, but can read a view of its own that it makes before the first offer and that the tasks use.
     */
    public Reading reading(Lendable... memory) {
        return new Reading(NONE, memory.clone(), false);
    }

    /** Whether the task was the last to read, so that its lender holds the memory again. */
    boolean lastReader(Readers of, Task<?> task) {
        synchronized (lock) {
            if (!of.tasks.remove(task) || !of.tasks.isEmpty() || of.lentOn) return false;
            readers.remove(of.memory);
            return true;
        }
    }

    /**
     * An order: what is offered to the result comes after all these tasks, which this thread has offered here. They may be
     * finished or taken already. Since a task can only come after tasks that exist, no order goes in a circle.
     */
    public After after(Awaitable... before) {
        var tasks = new ArrayList<Task<?>>(before.length);
        for (Awaitable earlier : before) {
            Task<?> task = Objects.requireNonNull(earlier, "task") instanceof Later ? ((Later<?>) earlier).task() : (Task<?>) earlier;
            // A value that was there from the start comes after nothing.
            if (task == null) continue;
            if (task.tasks != this) throw new IllegalArgumentException("a task of other Tasks");
            if (actingLender() != task.lender) throw new IllegalStateException("only the thread that offered a task orders others after it");
            tasks.add(task);
        }
        return new After(tasks.toArray(NONE), false);
    }

    /**
     * Work that may be left out, such as a picture that the next one replaces: offer, compute and reading as for any task. It is
     * refused, and nothing changes, if it would be lent or read {@link #live} memory; work that is not skippable cannot come
     * after it, because its refusal or cancellation would stop that work too. So what must happen never waits for what may be
     * left out, and a left-out task leaves out only itself and other skippable work.
     */
    public After skippable() {
        return new After(NONE, true);
    }

    /**
     * Marks memory that the owner changes every turn, such as the state of a world: it is never lent to {@link #skippable} work,
     * which gets a copy of what it needs instead. Marked for the life of these tasks.
     */
    public void live(Lendable... memory) {
        synchronized (lock) {
            for (Lendable one : memory) live.put(Objects.requireNonNull(one, "memory"), Boolean.TRUE);
        }
    }

    /** Whether the memory was marked {@link #live}. */
    public boolean isLive(Lendable memory) {
        synchronized (lock) {
            return live.containsKey(memory);
        }
    }

    private void checkSkippable(Task<?>[] before, Lendable[] reads, Lendable[] all, boolean skippable) {
        if (skippable) {
            for (Lendable one : all) {
                if (live.containsKey(one)) throw new IllegalStateException("live memory is not lent to work that may be left out: give it a copy");
            }
            for (Lendable one : reads) {
                if (live.containsKey(one)) throw new IllegalStateException("live memory is not read by work that may be left out: give it a copy");
            }
        } else {
            for (Task<?> earlier : before) {
                if (earlier.skippable) throw new IllegalStateException("work that must happen does not come after work that may be left out");
            }
        }
    }

    private <O extends Lendable> Task<O> offerAfter(Task<?>[] before, Lendable[] reads, long version, O output,
                                                       BiConsumer<? super O, Views> work, Lendable[] lent, boolean skippable) {
        Objects.requireNonNull(output, "output");
        Objects.requireNonNull(work, "work");
        var all = new Lendable[lent.length + 1];
        all[0] = output;
        for (int index = 0; index < lent.length; index++) all[index + 1] = Objects.requireNonNull(lent[index], "lent");
        if (RUNNING.get() != null && (!(output instanceof Unlent) || lent.length > 0 || reads.length > 0)) {
            throw new IllegalStateException("a task offers only work that computes a value: it cannot lend memory");
        }
        var task = new Task<O>(this, version, output, work, all, reads);
        task.skippable = skippable;
        task.before = before;
        if (before.length == 0) task.before = NONE;
        task.whenFinished = new ArrayList<>(0);
        synchronized (lock) {
            if (closed) throw new IllegalStateException("the tasks are closed");
            checkSkippable(before, reads, all, skippable);
            offered++;
            for (Task<?> earlier : before) {
                if (earlier.state == Task.State.REFUSED) return refuse(task, "task " + earlier.version() + " before it was refused");
            }
            boolean fits = room > (skippable ? reserved : 0);
            task.lend(before, fits);
            if (!fits) {
                return refuse(task, room == 0 ? "no room: as many tasks wait as the Tasks allow"
                        : "no room for work that may be left out: the rest is kept for work that must happen");
            }
            room--;
            for (Task<?> earlier : before) {
                if (earlier.later == null) {
                    if (earlier.state != Task.State.DONE) stop(task, earlier);
                    // Finished already: the report names it, with a wait of almost nothing, unless one that is open comes last.
                    task.waitedFor = earlier;
                    task.why = task.reason(earlier);
                } else {
                    earlier.later.add(task);
                    task.open++;
                }
            }
            if (task.open == 0) goNow(task);
        }
        return task;
    }

    /** Under the lock. */
    private <O extends Lendable> Task<O> refuse(Task<O> task, String reason) {
        refused++;
        task.stopped = reason;
        task.endedAt = System.nanoTime();
        task.state = Task.State.REFUSED;
        task.whenFinished = null;
        return task;
    }

    /** The counts and times of all tasks so far. */
    public Totals totals() {
        synchronized (lock) {
            return new Totals(offered, refused, done, failed, cancelled, waited, mostWaited, queued, mostQueued, ran, mostRan);
        }
    }

    private static int first(Runnable one, Runnable other) {
        Entry a = (Entry) one, b = (Entry) other;
        if (a.task.skippable != b.task.skippable) return a.task.skippable ? 1 : -1;
        return Long.compare(a.order, b.order);
    }

    /** The task will not run, because of one before it. */
    private static void stop(Task<?> task, Task<?> earlier) {
        if (task.stopped != null) return;
        task.failure = earlier.failure;
        task.stopped = earlier.state == Task.State.FAILED ? "a task before this one failed" : earlier.stopped;
    }

    /** Under the lock: nothing before the task is open any more. It gets its turn, or ends here and is added to the finished ones. */
    private void go(Task<?> task, ArrayDeque<Task<?>> finished) {
        if (closed && task.stopped == null) task.stopped = "the tasks were closed before this one began";
        if (task.stopped == null) {
            task.readyAt = System.nanoTime();
            task.entry.order = ++readied;
            threads.execute(task.entry);
        } else {
            room++;
            cancelled++;
            task.endedAt = System.nanoTime();
            task.state = Task.State.CANCELLED;
            finished.add(task);
        }
    }

    private void goNow(Task<?> task) {
        var finished = new ArrayDeque<Task<?>>(4);
        go(task, finished);
        settle(finished);
    }

    /** Under the lock: tells the tasks that come after the finished ones. A list and no recursion, because the chain may be long. */
    private void settle(ArrayDeque<Task<?>> finished) {
        while (!finished.isEmpty()) {
            Task<?> task = finished.remove();
            List<Task<?>> later = task.later;
            task.later = null;
            task.before = null;
            for (Runnable work : task.whenFinished) finishedWork.add(new Finished(task.lender, work));
            task.whenFinished = null;
            for (Task<?> next : later) {
                if (task.state != Task.State.DONE) stop(next, task);
                if (--next.open == 0) {
                    next.waitedFor = task;
                    next.why = next.reason(task);
                    go(next, finished);
                }
            }
        }
    }

    private void run(Task<?> task) {
        synchronized (lock) {
            // Cancelled between the queue and here.
            if (task.state != Task.State.WAITING) return;
            room++;
            task.beganAt = System.nanoTime();
            task.thread = Thread.currentThread().getName();
            task.state = Task.State.RUNNING;
        }
        RUNNING.set(task);
        Throwable thrown;
        try {
            thrown = task.work();
        } finally {
            RUNNING.remove();
        }
        long ended = System.nanoTime();
        synchronized (lock) {
            task.endedAt = ended;
            long wait = task.readyAt - task.offeredAt, queue = task.beganAt - task.readyAt, work = ended - task.beganAt;
            waited += wait;
            mostWaited = Math.max(mostWaited, wait);
            queued += queue;
            mostQueued = Math.max(mostQueued, queue);
            ran += work;
            mostRan = Math.max(mostRan, work);
            if (thrown == null) done++;
            else failed++;
            task.failure = thrown;
            task.state = thrown == null ? Task.State.DONE : Task.State.FAILED;
            var finished = new ArrayDeque<Task<?>>();
            finished.add(task);
            settle(finished);
        }
    }

    /** Under the lock: cancels a task that waits in the queue and nothing else, at once. */
    boolean withdraw(Task<?> task) {
        synchronized (lock) {
            if (task.state != Task.State.WAITING || task.open != 0 || !task.later.isEmpty()) return false;
            // Not in the queue any more: a thread has it, and begins it.
            if (!ready.remove(task.entry)) return false;
            task.stopped = "withdrawn for a newer one";
            goNow(task);
            return true;
        }
    }

    boolean cancel(Task<?> task) {
        synchronized (lock) {
            if (task.state != Task.State.WAITING) return false;
            if (task.stopped == null) task.stopped = "the task or one before it was cancelled";
            if (task.open == 0) {
                ready.remove(task.entry);
                goNow(task);
            }
            return true;
        }
    }

    /**
     * Cancels the tasks that wait, and returns when those that run have ended. The lender can still {@link Task#take} them,
     * or close the memory it lent. A second call does the same.
     */
    @Override
    public void close() {
        Thread now = Thread.currentThread();
        if (now instanceof Worker && ((Worker) now).tasks == this) throw new IllegalStateException("a task cannot close the tasks it is one of");
        synchronized (lock) {
            closed = true;
            threads.shutdown();
            List<Runnable> never = new ArrayList<>();
            ready.drainTo(never);
            // The tasks that come after these, or after those that run, end with them.
            for (Runnable entry : never) goNow(((Entry) entry).task);
        }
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
