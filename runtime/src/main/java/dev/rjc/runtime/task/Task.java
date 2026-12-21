package dev.rjc.runtime.task;

import dev.rjc.runtime.bridge.Lendable;
import dev.rjc.runtime.support.Java8;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletionException;
import java.util.function.Consumer;

/**
 * One piece of work that {@link Tasks#offer} gave to another thread. Its lender, the thread that offered it, asks
 * {@link #finished} and then calls {@link #take} once; neither ever waits. {@code take} gives the lender everything back that it
 * lent, whether the work succeeded or not, but for what it lent on to a later task ({@link Tasks#after}): that one gives it back.
 */
public final class Task<O extends Lendable> {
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
    final Thread lender = Thread.currentThread();
    private final long version;
    private final O output;
    /** Everything lent, the output first. */
    private final Lendable[] lent;
    private final Consumer<? super O> work;

    // Changed under the lock of the tasks. The state is written last, and makes the rest visible to the lender.
    volatile State state = State.WAITING;
    /** How many tasks before this one are not finished. */
    int open;
    /** The tasks that wait for this one; null once it is finished. */
    List<Task<?>> later = new ArrayList<>(2);
    /** Why it will not run, or null. */
    String stopped;
    /** What the work threw, or that of the task before it that failed. */
    Throwable failure;

    // Only the lender uses these.
    /** Which of the memory was lent on to a later task. */
    private final boolean[] lentOn;
    private boolean taken;

    Task(Tasks tasks, long version, O output, Consumer<? super O> work, Lendable[] lent) {
        this.tasks = tasks;
        this.version = version;
        this.output = output;
        this.work = work;
        this.lent = lent;
        lentOn = new boolean[lent.length];
    }

    /** The number the task was offered with, for example of the frame whose data it saw. */
    public long version() {
        return version;
    }

    public State state() {
        return state;
    }

    /** Whether the task was refused for lack of room. */
    public boolean refused() {
        return state == State.REFUSED;
    }

    /** Whether nothing more will happen to the task. Any thread may ask. */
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
     */
    public O take() {
        requireLender();
        State now = state;
        if (now == State.REFUSED) throw new IllegalStateException("the task was refused: nothing was lent");
        if (now == State.WAITING || now == State.RUNNING) throw new IllegalStateException("the task is not finished: ask finished() first");
        if (taken) throw new IllegalStateException("the task has given everything back already");
        taken = true;
        Throwable trouble = null;
        for (int index = 0; index < lent.length; index++) {
            if (lentOn[index]) continue;
            try {
                lent[index].claim();
            } catch (RuntimeException | Error thrown) {
                trouble = joined(trouble, thrown);
            }
        }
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
     * Calls the task off, and with it those that come after it. Gives back false if it is too late: then the task runs to its
     * end. A task that was called off is finished at once, or, if it waits for others, when they are; {@link #take}
     * then gives the memory back.
     */
    public boolean cancel() {
        requireLender();
        return tasks.cancel(this);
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
     * with neither, nothing changes, and this fails. Nothing changes either if there is no room.
     */
    void lend(Task<?>[] before, boolean room) {
        var from = new Task<?>[lent.length];
        var places = new int[lent.length];
        int count = 0;
        IllegalStateException failed = null;
        try {
            for (; count < lent.length; count++) {
                for (Task<?> earlier : before) {
                    int place = earlier.place(lent[count]);
                    if (place < 0) continue;
                    from[count] = earlier;
                    places[count] = place;
                    earlier.lentOn[place] = true;
                    break;
                }
                if (from[count] == null) lent[count].release();
            }
        } catch (RuntimeException | Error thrown) {
            failed = new IllegalStateException("this thread does not hold the memory it lends: name the task that has it, "
                    + "the last one it was lent to, in after(...), or take that task first", thrown);
        }
        if (failed == null && room) return;
        while (count > 0) {
            count--;
            if (from[count] == null) lent[count].claim();
            else from[count].lentOn[places[count]] = false;
        }
        if (failed != null) throw failed;
    }

    /** Claims the memory, works and releases it. Gives back what went wrong, or null. */
    Throwable work() {
        int held = 0;
        Throwable thrown = null;
        try {
            for (; held < lent.length; held++) lent[held].claim();
            work.accept(output);
        } catch (Throwable any) {
            thrown = any;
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
