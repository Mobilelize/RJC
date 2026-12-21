package dev.rjc.runtime.task;

import dev.rjc.runtime.bridge.Lendable;
import dev.rjc.runtime.support.Java8;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletionException;
import java.util.concurrent.atomic.AtomicReferenceFieldUpdater;
import java.util.function.Consumer;

/**
 * One piece of work that {@link Tasks#offer} gave to another thread. Its lender, the thread that offered it, asks
 * {@link #finished} and then calls {@link #take} once; neither ever waits. {@code take} gives the lender everything back that it
 * lent, whether the work succeeded or not.
 */
public final class Task<O extends Lendable> {
    /** What became of a task. */
    public enum State {
        /** There was no room. Nothing was lent. */
        REFUSED,
        /** No thread has begun with it. */
        WAITING,
        RUNNING,
        DONE,
        /** The work threw something, or did not give back what it borrowed. */
        FAILED,
        /** It never began: {@link Task#cancel} or {@link Tasks#close}. */
        CANCELLED
    }

    private static final AtomicReferenceFieldUpdater<Task, State> STATE = AtomicReferenceFieldUpdater.newUpdater(Task.class, State.class, "state");

    /** Its place in the queue. */
    final Tasks.Entry entry = new Tasks.Entry(this);
    private final Tasks tasks;
    private final Thread lender = Thread.currentThread();
    private final long version;
    private final O output;
    /** Everything lent, the output first. */
    private final Lendable[] lent;
    private final Consumer<? super O> work;
    /** Written before the state, which makes it visible to the lender. */
    private Throwable failure;
    private volatile State state = State.WAITING;
    /** Only the lender uses it. */
    private boolean taken;

    Task(Tasks tasks, long version, O output, Consumer<? super O> work, Lendable[] lent) {
        this.tasks = tasks;
        this.version = version;
        this.output = output;
        this.work = work;
        this.lent = lent;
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
     * that {@link Tasks#close} cancelled a {@link CancellationException}. Also then the lender holds its memory again; what a
     * failed task wrote to it stays.
     */
    public O take() {
        requireLender();
        State now = state;
        if (now == State.REFUSED) throw new IllegalStateException("the task was refused: nothing was lent");
        if (now == State.WAITING || now == State.RUNNING) throw new IllegalStateException("the task is not finished: ask finished() first");
        if (taken) throw new IllegalStateException("the task has given everything back already");
        Throwable trouble = takeBack();
        if (now == State.DONE) {
            if (trouble != null) throw notBack(trouble);
            return output;
        }
        RuntimeException result = now == State.FAILED ? new CompletionException(failure)
                : new CancellationException("the tasks were closed before this one began");
        if (trouble != null) result.addSuppressed(trouble);
        throw result;
    }

    /**
     * Calls the task off if no thread has begun with it. The lender then holds its memory again without {@link #take}, and
     * there is room for another task. Gives back false if it is too late: then the task runs to its end.
     */
    public boolean cancel() {
        requireLender();
        if (!STATE.compareAndSet(this, State.WAITING, State.CANCELLED)) return false;
        tasks.forget(this);
        Throwable trouble = takeBack();
        if (trouble != null) throw notBack(trouble);
        return true;
    }

    private void requireLender() {
        if (Thread.currentThread() != lender) throw Java8.wrongThread("only the thread that offered a task takes it back");
    }

    private static IllegalStateException notBack(Throwable trouble) {
        return new IllegalStateException("memory lent to a task cannot be taken back", trouble);
    }

    /** Claims all that can be claimed. Gives back the first failure, or null. */
    private Throwable takeBack() {
        taken = true;
        Throwable trouble = null;
        for (Lendable one : lent) {
            try {
                one.claim();
            } catch (RuntimeException | Error thrown) {
                trouble = joined(trouble, thrown);
            }
        }
        return trouble;
    }

    private static Throwable joined(Throwable first, Throwable next) {
        if (first == null) return next;
        if (first != next) first.addSuppressed(next);
        return first;
    }

    /** Releases everything, or nothing if this thread does not hold all of it. */
    void lend() {
        int released = 0;
        try {
            for (; released < lent.length; released++) lent[released].release();
        } catch (RuntimeException | Error thrown) {
            while (released > 0) lent[--released].claim();
            throw thrown;
        }
    }

    /** There was no room: the lender holds everything again, as if it had not offered the task. */
    void refuse() {
        state = State.REFUSED;
        for (Lendable one : lent) one.claim();
    }

    /** The tasks are closed. What was lent stays released, for take or for the close of the memory itself. */
    void end() {
        STATE.compareAndSet(this, State.WAITING, State.CANCELLED);
    }

    void run() {
        if (!STATE.compareAndSet(this, State.WAITING, State.RUNNING)) return;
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
        failure = thrown;
        state = thrown == null ? State.DONE : State.FAILED;
    }
}
