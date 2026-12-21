package dev.rjc.runtime.bridge;

/**
 * Shared memory that one thread at a time holds and hands to another: {@link SharedArray}, {@link SharedColumns} and
 * {@link SharedStore}. A task of {@link dev.rjc.runtime.task.Tasks} borrows it from the thread that offers the task.
 */
public interface Lendable extends AutoCloseable {
    /** Gives the memory up, for another thread to {@link #claim}. Until then no thread can use it. */
    void release();

    /** Takes memory that was released. This thread then sees everything the earlier holders wrote. */
    void claim();

    /**
     * Lets any number of threads read the memory at the same time; nobody writes it until the view is closed. The thread that
     * holds the memory makes the view. If another one closes it, the memory is released.
     */
    AutoCloseable view();

    /** Frees the memory. A second call does nothing. */
    @Override
    void close();
}
