package dev.rjc.runtime.task;

import dev.rjc.runtime.bridge.Lendable;
import dev.rjc.runtime.support.Java8;
import java.io.Serial;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletionException;
import java.util.Objects;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * One piece of work that {@link Tasks#offer} gave to another thread. Its lender, the thread that offered it, asks
 * {@link #finished} and then calls {@link #take} once; neither ever waits. {@code take} gives the lender everything back that it
 * lent, whether the work succeeded or not, but for what it lent on to a later task ({@link Tasks#after}): that one gives it back.
 */
public final class Task<O extends Lendable> implements Awaitable {
    /** What became of a task. */
    public enum State {
        /** There was no room for it, or for one it comes after. Nothing was lent. */
        REFUSED,
        /** It has not begun: no thread is free, or a task before it is not finished. */
        WAITING,
        RUNNING,
        DONE,
        /** The work threw something, or did not give back what it borrowed. */
        FAILED,
        /** It never began: {@link Task#cancel}, {@link Tasks#close}, or a task before it that is not {@link #DONE}. */
        CANCELLED
    }

    /** Its place in the queue. */
    final Tasks.Entry entry = new Tasks.Entry(this);
    final Tasks tasks;
    /** The thread that offered it; for a task that a task offered, the lender of that one. */
    final Thread lender = Tasks.actingLender();
    private final long version;
    private final O output;
    /** Everything lent, the output first. */
    private final Lendable[] lent;
    /** What it only reads. */
    private final Lendable[] toRead;
    private final BiConsumer<? super O, Views> work;

    // Changed under the lock of the tasks. The state is written last, and makes the rest visible to the lender.
    volatile State state = State.WAITING;
    /** How many tasks before this one are not finished. */
    int open;
    /** The tasks that wait for this one; null once it is finished. */
    List<Task<?>> later = new ArrayList<>(2);
    /** The tasks it was offered after; null once it is finished. */
    Task<?>[] before;
    /** Work for the lender when it is finished: null once it is finished. */
    List<Runnable> whenFinished;
    /** Why it will not run, or null. */
    String stopped;
    /** What the work threw, or that of the task before it that failed. */
    Throwable failure;
    /** For the {@link #report}: times of System.nanoTime, -1 until they happen. */
    final long offeredAt = System.nanoTime();
    long readyAt = -1, beganAt = -1, endedAt = -1;
    /** Written by the lender, read by the report on any thread. */
    volatile long takenAt = -1;
    /** The task before it that finished last, and why it came after that one. */
    Task<?> waitedFor;
    Report.Why why;
    /** Why it came after each of before, where memory says more than the order; null else. */
    private Report.Why[] whys;
    String thread;
    /** Offered as {@link Tasks#skippable}. Written before the task is shared. */
    boolean skippable;

    // Only the lender uses these.
    /** Which of the memory was lent on to a later task. */
    private final boolean[] lentOn;
    private boolean taken;
    /** With whom it reads. Written before the task can begin. */
    private Readers[] reads;

    Task(Tasks tasks, long version, O output, BiConsumer<? super O, Views> work, Lendable[] lent, Lendable[] toRead) {
        this.tasks = tasks;
        this.version = version;
        this.output = output;
        this.work = work;
        this.lent = lent;
        this.toRead = toRead;
        reads = new Readers[toRead.length];
        lentOn = new boolean[lent.length];
    }

    /** The number the task was offered with, for example of the frame whose data it saw. */
    public long version() {
        return version;
    }

    public State state() {
        return state;
    }

    /** Whether it was offered as work that may be left out: {@link Tasks#skippable}. */
    public boolean skippable() {
        return skippable;
    }

    /** Whether the task was refused for lack of room. */
    public boolean refused() {
        return state == State.REFUSED;
    }

    /** Whether nothing more will happen to the task. Any thread may ask. */
    @Override
    public boolean finished() {
        State now = state;
        return now != State.WAITING && now != State.RUNNING;
    }

    /**
     * Takes back what was lent and gives the output of a task that is done. It fails for one that is not {@link #finished}, and
     * the task then goes on. For a task that failed it throws a {@link CompletionException} with the cause, and for one
     * that was cancelled a {@link CancellationException}, whose cause is the failure of a task before it, if there was one.
     * Also then the lender holds its memory again; what a failed task wrote to it stays.
     *
     * <p>Memory that was lent on comes back with the later task. That can be the output: it is usable when that task was taken.
     * Memory that several tasks read comes back with the last of them that is taken.
     */
    public O take() {
        requireLender();
        State now = state;
        if (now == State.REFUSED) throw new IllegalStateException("the task was refused: nothing was lent");
        if (now == State.WAITING || now == State.RUNNING) throw new IllegalStateException("the task is not finished: ask finished() first");
        if (taken) throw new IllegalStateException("the task has given everything back already");
        taken = true;
        takenAt = System.nanoTime();
        Throwable trouble = null;
        for (int index = 0; index < lent.length; index++) {
            if (lentOn[index]) continue;
            try {
                lent[index].claim();
            } catch (RuntimeException | Error thrown) {
                trouble = joined(trouble, thrown);
            }
        }
        for (Readers readers : reads) {
            if (!tasks.lastReader(readers, this)) continue;
            try {
                readers.memory.claim();
            } catch (RuntimeException | Error thrown) {
                trouble = joined(trouble, thrown);
            }
        }
        // Else a long row of tasks, each of which reads what the one before wrote, would stay in memory.
        reads = new Readers[0];
        if (now == State.DONE) {
            if (trouble != null) throw new IllegalStateException("memory lent to a task cannot be taken back", trouble);
            return output;
        }
        RuntimeException result;
        if (now == State.FAILED) {
            result = new CompletionException(failure);
        } else {
            result = new CancellationException(stopped);
            if (failure != null) result.initCause(failure);
        }
        if (trouble != null) result.addSuppressed(trouble);
        throw result;
    }

    /**
     * Names work for the lender, which runs it in {@link Tasks#runFinished} once the task is finished, in whatever way: the work
     * calls {@link #take}. Then the lender need not ask each task.
     */
    public void onFinished(Consumer<? super Task<O>> work) {
        Objects.requireNonNull(work, "work");
        tasks.whenFinished(this, () -> work.accept(this));
    }

    /**
     * Calls the task off, and with it those that come after it. Gives back false if it is too late: then the task runs to its
     * end. A task that was called off is finished at once, or, if it waits for others, when they are; {@link #take}
     * then gives the memory back.
     */
    public boolean cancel() {
        requireLender();
        return tasks.cancel(this);
    }

    /**
     * Takes back {@link Tasks#skippable} work that waits for a thread, so that a newer one can be offered with the same memory: a
     * picture of this frame in place of one of the last. The task is cancelled ("withdrawn for a newer one") and everything lent
     * is back at once. Gives back false, and nothing changes, if a thread began it, it ended, it waits for tasks before it, or
     * others come after it. Work that must happen is never withdrawn: it fails.
     */
    public boolean withdraw() {
        requireLender();
        if (!skippable) throw new IllegalStateException("only work that may be left out is withdrawn: work that must happen runs");
        if (!tasks.withdraw(this)) return false;
        try {
            take();
        } catch (CancellationException withdrawn) {
            // As it should be: the memory is back.
        }
        return true;
    }

    void requireLender() {
        if (Thread.currentThread() != lender) throw Java8.wrongThread("only the thread that offered a task takes it back or orders others after it");
    }

    static Throwable joined(Throwable first, Throwable next) {
        if (first == null) return next;
        if (first != next) first.addSuppressed(next);
        return first;
    }

    /** Where this task has the memory, or -1 if it does not have it, or not any more. */
    private int place(Lendable memory) {
        if (taken || state == State.REFUSED) return -1;
        for (int index = 0; index < lent.length; index++) {
            if (lent[index] == memory && !lentOn[index]) return index;
        }
        return -1;
    }

    /**
     * Lends everything to this task: what a task before it has is lent on, and the lender releases the rest. If something is
     * with neither, or read by a task that is not before this one, nothing changes, and this fails. Nothing changes either if there
     * is no room.
     */
    void lend(Task<?>[] before, boolean room) {
        var undo = new ArrayDeque<Runnable>();
        whys = new Report.Why[before.length];
        IllegalStateException failed = null;
        try {
            for (Lendable memory : lent) toWrite(memory, before, undo);
            for (int index = 0; index < reads.length; index++) reads[index] = toRead(toRead[index], before, undo);
        } catch (Order missing) {
            failed = missing;
        } catch (RuntimeException | Error thrown) {
            failed = new IllegalStateException("this thread does not hold the memory it lends: name the task that has it, "
                    + "the last one it was lent to, in after(...), or take that task first", thrown);
        }
        if (failed == null && room) return;
        while (!undo.isEmpty()) undo.pop().run();
        if (failed != null) throw failed;
    }

    /** An order between two tasks that use the same memory was not stated. */
    private static final class Order extends IllegalStateException {
        @Serial
        private static final long serialVersionUID = 1L;

        Order(String message) {
            super(message);
        }
    }

    private void toWrite(Lendable memory, Task<?>[] before, ArrayDeque<Runnable> undo) {
        Readers readers = tasks.readers.get(memory);
        if (readers == null) {
            because(fromOne(memory, before, undo), before, Report.Why.WROTE);
            return;
        }
        for (Task<?> reader : readers.tasks) {
            if (!named(reader, before)) throw new Order("a task reads the memory that this one is to write: name every such task in after(...), or take it first");
            because(reader, before, Report.Why.READ);
        }
        tasks.readers.remove(memory);
        readers.lentOn = true;
        undo.push(() -> {
            readers.lentOn = false;
            tasks.readers.put(memory, readers);
        });
    }

    private Readers toRead(Lendable memory, Task<?>[] before, ArrayDeque<Runnable> undo) {
        Readers known = tasks.readers.get(memory);
        if (known == null) {
            var made = new Readers(memory, fromOne(memory, before, undo));
            because(made.source, before, Report.Why.WRITER);
            made.tasks.add(this);
            tasks.readers.put(memory, made);
            undo.push(() -> tasks.readers.remove(memory));
            return made;
        }
        if (known.lender != lender) throw new Order("tasks of another thread read this memory");
        if (!known.follows(before)) throw new Order("the memory was written by a task that is not named in after(...), and others read it now");
        because(known.source, before, Report.Why.WRITER);
        if (!known.tasks.contains(this)) {
            known.tasks.add(this);
            undo.push(() -> known.tasks.remove(this));
        }
        return known;
    }

    /** Takes memory from the task before this one that has it, which is given back, or else from the lender: null. */
    private static Task<?> fromOne(Lendable memory, Task<?>[] before, ArrayDeque<Runnable> undo) {
        for (Task<?> earlier : before) {
            int place = earlier.place(memory);
            if (place < 0) continue;
            earlier.lentOn[place] = true;
            undo.push(() -> earlier.lentOn[place] = false);
            return earlier;
        }
        memory.release();
        undo.push(memory::claim);
        return null;
    }

    /** Notes why this task comes after that one, if it is named: the first reason found stays. */
    private void because(Task<?> earlier, Task<?>[] before, Report.Why reason) {
        if (earlier == null) return;
        for (int index = 0; index < before.length; index++) {
            if (before[index] == earlier && whys[index] == null) whys[index] = reason;
        }
    }

    /** Under the lock, while before is still known: why it came after that task. */
    Report.Why reason(Task<?> earlier) {
        for (int index = 0; index < before.length; index++) {
            if (before[index] == earlier && whys != null && whys[index] != null) return whys[index];
        }
        return earlier.output instanceof Tasks.Unlent ? Report.Why.VALUE : Report.Why.ORDER;
    }

    /**
     * What happened to the task so far, and why: what it waited for and how long, the wait for a thread, the work, and how old
     * its result was when it was taken. Any thread may ask, at any time; it costs a little, so a program asks when something is
     * slow, and logs {@link Tasks#totals} else.
     */
    public Report report() {
        synchronized (tasks.lock) {
            long taken = takenAt;
            String reason = state == State.FAILED ? String.valueOf(failure) : stopped;
            return new Report(version, state, waitedFor == null ? -1 : waitedFor.version, why, readyAt < 0 ? -1 : readyAt - offeredAt,
                    beganAt < 0 ? -1 : beganAt - readyAt, beganAt < 0 || endedAt < 0 ? -1 : endedAt - beganAt,
                    taken < 0 || endedAt < 0 ? -1 : taken - endedAt, thread, reason);
        }
    }

    static boolean named(Task<?> task, Task<?>[] before) {
        for (Task<?> earlier : before) if (earlier == task) return true;
        return false;
    }

    /** Whether it was offered after that task. Only while it runs. */
    boolean comesAfter(Task<?> earlier) {
        Task<?>[] named = before;
        return named != null && named(earlier, named);
    }

    /** Whether it reads memory that comes back with take. */
    boolean reads() {
        return toRead.length > 0;
    }

    /** Whether the lender took this task, which then no longer matters for an order. */
    boolean taken() {
        return taken;
    }

    /** Claims or views the memory, works and gives it up again. Gives back what went wrong, or null. */
    Throwable work() {
        int held = 0;
        int read = 0;
        Throwable thrown = null;
        try {
            for (; held < lent.length; held++) lent[held].claim();
            var views = new AutoCloseable[reads.length];
            for (; read < reads.length; read++) views[read] = reads[read].begin();
            work.accept(output, new Views(reads, views));
        } catch (Throwable any) {
            thrown = any;
        }
        for (int index = 0; index < read; index++) {
            try {
                reads[index].end();
            } catch (RuntimeException | Error kept) {
                thrown = joined(thrown, kept);
            }
        }
        for (int index = 0; index < held; index++) {
            try {
                lent[index].release();
            } catch (RuntimeException | Error kept) {
                thrown = joined(thrown, kept);
            }
        }
        return thrown;
    }
}
