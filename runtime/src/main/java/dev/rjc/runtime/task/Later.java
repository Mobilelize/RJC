package dev.rjc.runtime.task;

import java.util.Objects;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletionException;
import java.util.function.Consumer;

/**
 * A value that a task computes ({@link Tasks#compute}) and that the rest of the program can already hold: in a field of a record,
 * for example, which is complete but for this part. Nothing about it waits.
 *
 * <ul>
 *   <li>A task that needs the value is offered {@link Tasks#after after} it and calls {@link #get}. Without that order {@code get}
 *       fails in a task, also if the value happens to be there: else the program would work or fail by chance.
 *   <li>Other code asks {@link #ready} and does something else meanwhile, or names work for {@link #onFinished}.
 * </ul>
 *
 * <p>The value must not change once it is given to other threads, so the task fails if it is not of a class that cannot change:
 * a final class whose fields are final and of such classes, as a record of numbers, strings, enums and {@code Later}s.
 */
public final class Later<T> implements Awaitable {
    /** The task that computes it; null if it was there from the start. Set before anyone else sees this. */
    Task<?> task;
    /** Written before the task is DONE, whose state makes it visible. */
    private T value;

    Later() {}

    /** A value that is there from the start, for a place that other values fill later. */
    public static <T> Later<T> of(T value) {
        var later = new Later<T>();
        later.value = Values.checked(value);
        return later;
    }

    void set(T computed) {
        value = Values.checked(computed);
    }

    /** Whether the value is there. */
    public boolean ready() {
        return task == null || task.state() == Task.State.DONE;
    }

    @Override
    public boolean finished() {
        return task == null || task.finished();
    }

    /** {@link Task#state} of the task that computes it; DONE for a value that was there from the start. */
    public Task.State state() {
        return task == null ? Task.State.DONE : task.state();
    }

    /** Whether there was no room for the task. */
    public boolean refused() {
        return task != null && task.refused();
    }

    /**
     * The value. Fails if it is not {@link #ready}: never waits. In a task it also fails if the task was not offered after this
     * one. For a task that failed it throws a {@link CompletionException}, for one that was cancelled a {@link CancellationException}.
     */
    public T get() {
        if (task == null) return value;
        Task<?> running = Tasks.running();
        if (running != null && running != task && !running.comesAfter(task)) {
            throw new IllegalStateException("a task reads a value only of a task it is offered after(...)");
        }
        giveBack();
        // No switch: on an enum it makes a class of its own, which a native JAR would have to carry too.
        Task.State state = task.state();
        if (state == Task.State.DONE) return value;
        if (state == Task.State.FAILED) throw new CompletionException(task.failure);
        if (state == Task.State.CANCELLED) {
            var cancelled = new CancellationException(task.stopped);
            if (task.failure != null) cancelled.initCause(task.failure);
            throw cancelled;
        }
        if (state == Task.State.REFUSED) throw new IllegalStateException("there was no room for the task that computes the value");
        throw new IllegalStateException("the value is not there yet: ask ready(), or offer what needs it after(...) this");
    }

    /**
     * Names work for the thread that offered the task, which runs it in {@link Tasks#runFinished} once the task is finished, also
     * if it failed: the work asks {@link #ready} or calls {@link #get}.
     */
    public void onFinished(Consumer<? super Later<T>> work) {
        Objects.requireNonNull(work, "work");
        if (task == null) throw new IllegalStateException("the value was there from the start");
        task.tasks.whenFinished(task, () -> {
            giveBack();
            work.accept(this);
        });
    }

    /** The memory that the task only read comes back to its lender with the first look at the finished value. */
    private void giveBack() {
        if (!task.reads() || Thread.currentThread() != task.lender || !task.finished() || task.taken()) return;
        try {
            task.take();
        } catch (CompletionException | CancellationException ended) {
            // get reports it.
        }
    }

    Task<?> task() {
        return task;
    }
}
