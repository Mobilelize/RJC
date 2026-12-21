package dev.rjc.runtime.task;

import dev.rjc.runtime.bridge.Lendable;
import java.util.ArrayList;
import java.util.List;

/**
 * Memory that several tasks only read, from the first of them until a task that writes it comes after them, or all of them were
 * taken. The first task to begin opens one view for all, and the last one to end closes it.
 */
final class Readers {
    final Lendable memory;
    final Thread lender = Thread.currentThread();
    /** The task that had the memory before, and wrote what these read; null if it came from the lender. */
    final Task<?> source;
    /** The tasks that were not taken yet. Guarded by the lock of the tasks. */
    final List<Task<?>> tasks = new ArrayList<>(4);
    /** Whether a task that writes got the memory: it gives it back, not the last reader. Only the lender uses it. */
    boolean lentOn;

    // Guarded by this object.
    private AutoCloseable view;
    private Thread maker;
    private int reading;

    Readers(Lendable memory, Task<?> source) {
        this.memory = memory;
        this.source = source;
    }

    /** Whether a task that comes after these ones sees what these readers see, by an order that was stated or is settled. */
    boolean follows(Task<?>[] before) {
        if (source == null || source.taken() || Task.named(source, before)) return true;
        for (Task<?> earlier : before) if (tasks.contains(earlier)) return true;
        return false;
    }

    /** One more task reads. Gives back what it reads. */
    synchronized AutoCloseable begin() {
        // It is still open if closing it failed, because something the task before left running read it.
        if (view == null) {
            memory.claim();
            try {
                view = memory.view();
            } catch (RuntimeException | Error failure) {
                memory.release();
                throw failure;
            }
            maker = Thread.currentThread();
        }
        reading++;
        return view;
    }

    synchronized void end() {
        if (--reading > 0) return;
        try {
            view.close();
        } catch (RuntimeException | Error failure) {
            throw failure;
        } catch (Exception failure) {
            throw new IllegalStateException(failure);
        }
        view = null;
        // A view gives the memory to its maker, and is released if another thread closes it.
        if (Thread.currentThread() == maker) memory.release();
        maker = null;
    }
}
