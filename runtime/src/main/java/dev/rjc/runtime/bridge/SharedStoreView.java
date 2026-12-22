package dev.rjc.runtime.bridge;

import java.util.NoSuchElementException;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * A {@link SharedStore} that any number of threads read at the same time and nobody changes: no element is written, added or
 * destroyed until {@link #close}. Made by {@link SharedStore#view}, with the rules of {@link SharedView}. A native method takes
 * {@link #columns} or {@link #rows}, after the layout of the store.
 */
public final class SharedStoreView<T> implements AutoCloseable {
    private final SharedStore<T, ?> store;
    /** The living elements, which the view reads. */
    private final SharedArray<T> living;
    private final SharedView<T> elements;
    private final boolean inColumns;
    private final Thread maker = Thread.currentThread();
    private final AtomicBoolean ended = new AtomicBoolean();

    SharedStoreView(SharedStore<T, ?> store, SharedArray<T> living, boolean inColumns) {
        this.store = store;
        this.living = living;
        this.inColumns = inColumns;
        elements = living.view();
    }

    /** A copy of the element in a row, in either layout. */
    T element(int row) {
        requireOpen();
        return elements.get(row);
    }

    /** The store this view reads. */
    SharedStore<T, ?> store() {
        return store;
    }

    /** How many elements live. */
    public int size() {
        requireOpen();
        return elements.length();
    }

    /** {@link SharedStore#contains}. */
    public boolean contains(Id<T> id) {
        requireOpen();
        return store.find(id) >= 0;
    }

    /** {@link SharedStore#get}. */
    public T get(Id<T> id) {
        requireOpen();
        int row = store.find(id);
        if (row < 0) throw new NoSuchElementException("the element of " + id + " was destroyed");
        return elements.get(row);
    }

    /** The elements of a store made with {@link SharedStore#rows}, side by side. It ends with this view and is not closed itself. */
    public SharedView<T> rows() {
        if (inColumns) throw new IllegalStateException("the store keeps its elements in columns: use columns()");
        return elements;
    }

    /** The elements of a store made with {@link SharedStore#columns}. They end with this view and are not closed themselves. */
    public SharedColumnsView<T> columns() {
        if (!inColumns) throw new IllegalStateException("the store keeps its elements in rows: use rows()");
        return new SharedColumnsView<>(elements);
    }

    private void requireOpen() {
        if (ended.get()) throw new IllegalStateException("the shared view is closed");
    }

    /**
     * Ends the reading: {@link SharedView#close}. The thread that made the view then holds the store again; if another thread
     * closes the view, a thread takes the store with {@link SharedStore#claim}. A second call does nothing.
     */
    @Override
    public void close() {
        elements.close();
        if (ended.compareAndSet(false, true)) store.viewed(living, maker);
    }
}
