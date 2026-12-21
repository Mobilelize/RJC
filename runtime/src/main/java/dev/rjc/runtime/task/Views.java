package dev.rjc.runtime.task;

import dev.rjc.runtime.bridge.Lendable;
import dev.rjc.runtime.bridge.SharedArray;
import dev.rjc.runtime.bridge.SharedColumns;
import dev.rjc.runtime.bridge.SharedColumnsView;
import dev.rjc.runtime.bridge.SharedStore;
import dev.rjc.runtime.bridge.SharedStoreView;
import dev.rjc.runtime.bridge.SharedView;

/**
 * What a task may read while others read it too: {@link Tasks#reading}. The views are good until the work returns, and the work
 * does not close them.
 */
public final class Views {
    private final Readers[] readers;
    private final AutoCloseable[] views;

    Views(Readers[] readers, AutoCloseable[] views) {
        this.readers = readers;
        this.views = views;
    }

    @SuppressWarnings("unchecked")
    public <T> SharedView<T> of(SharedArray<T> array) {
        return (SharedView<T>) find(array);
    }

    @SuppressWarnings("unchecked")
    public <T> SharedColumnsView<T> of(SharedColumns<T> columns) {
        return (SharedColumnsView<T>) find(columns);
    }

    @SuppressWarnings("unchecked")
    public <T> SharedStoreView<T> of(SharedStore<T, ?> store) {
        return (SharedStoreView<T>) find(store);
    }

    private AutoCloseable find(Lendable memory) {
        for (int index = 0; index < readers.length; index++) {
            if (readers[index].memory == memory) return views[index];
        }
        throw new IllegalArgumentException("the task was not offered with reading(...) for this memory");
    }
}
