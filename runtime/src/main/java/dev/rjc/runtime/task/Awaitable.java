package dev.rjc.runtime.task;

/** What other tasks can be offered {@link Tasks#after}: a {@link Task} or a {@link Later}. */
public interface Awaitable {
    /** Whether nothing more will happen to it. Any thread may ask. */
    boolean finished();
}
