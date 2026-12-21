package dev.rjc.runtime.bridge;

import dev.rjc.runtime.support.Ends;
import dev.rjc.runtime.support.Java8;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicIntegerFieldUpdater;

/**
 * A {@link SharedArray} that any number of threads read at the same time and nobody writes; a
 * native method sees a Rust {@code &[T]}. Made by {@link SharedArray#view}.
 *
 * <pre>{@code
 * try (var all = bodies.view()) {
 *     next.parallel(8, part -> Physics.step(all, part, part.start()));
 * }
 * }</pre>
 *
 * <p>The array itself cannot be used while its view is open. {@link #close} ends the reading: the
 * thread that made the view then holds the array again, and if another thread closes the view, a
 * thread takes the array with {@link SharedArray#claim}. Closing fails while a native call still
 * reads. One call may take the same view several times.
 *
 * <p>Close a view after the threads that read it are done. A thread that calls {@link #get} at the
 * moment another one closes the view gets the exception or a value, which a new writer may be
 * changing; it never reads memory that was freed.
 */
public final class SharedView<T> implements AutoCloseable {
    private static final int CLOSED = -1;
    private static final AtomicIntegerFieldUpdater<SharedView> READERS = AtomicIntegerFieldUpdater.newUpdater(SharedView.class, "readers");

    private final SharedArray<T> array;
    private final SharedArray<T> elements;
    private final Thread maker = Thread.currentThread();
    /** How many parameters of running native calls hold the view, or CLOSED. */
    private volatile int readers;

    SharedView(SharedArray<T> array, SharedArray<T> elements) {
        this.array = array;
        this.elements = elements;
    }

    public int length() {
        return elements.length();
    }

    /** A copy of the element at the index. */
    public T get(int index) {
        return elements.get(index);
    }

    // Rust's functions of &[T]: those of SharedArray, on the viewed elements.

    /** Whether an element is == the value: {@link SharedArray#contains}. */
    @dev.rjc.upstream.Rust(value = "slice::contains", part = "&[T] of a view", adapted = "a method of SharedView<T>: SharedArray.contains on the viewed elements")
    public boolean contains(T value) {
        return elements.contains(value);
    }

    /** {@link SharedArray#binarySearch}. */
    @dev.rjc.upstream.Rust(value = "slice::binary_search", part = "&[T] of a view", adapted = "a method of SharedView<T>: SharedArray.binarySearch on the viewed elements")
    public int binarySearch(T value) {
        return elements.binarySearch(value);
    }

    /** {@link SharedArray#binarySearchByKey}. */
    @dev.rjc.upstream.Rust(value = "slice::binary_search_by_key", part = "&[T] of a view",
            adapted = "a method of SharedView<T>: SharedArray.binarySearchByKey on the viewed elements")
    public <K extends Comparable<? super K>> int binarySearchByKey(K key, java.util.function.Function<? super T, ? extends K> by) {
        return elements.binarySearchByKey(key, by);
    }

    /** {@link SharedArray#isSorted}. */
    @dev.rjc.upstream.Rust(value = "slice::is_sorted", part = "&[T] of a view", adapted = "a method of SharedView<T>: SharedArray.isSorted on the viewed elements")
    public boolean isSorted() {
        return elements.isSorted();
    }

    /** {@link SharedArray#startsWith(SharedView)}. */
    @dev.rjc.upstream.Rust(value = "slice::starts_with", part = "&[T] of a view, from a view", adapted = "a method of SharedView<T>: SharedArray.startsWith on the viewed elements")
    public boolean startsWith(SharedView<T> prefix) {
        return elements.startsWith(prefix);
    }

    /** {@link SharedArray#endsWith(SharedView)}. */
    @dev.rjc.upstream.Rust(value = "slice::ends_with", part = "&[T] of a view, from a view", adapted = "a method of SharedView<T>: SharedArray.endsWith on the viewed elements")
    public boolean endsWith(SharedView<T> suffix) {
        return elements.endsWith(suffix);
    }

    /** {@link SharedArray#partitionPoint}. */
    @dev.rjc.upstream.Rust(value = "slice::partition_point", part = "&[T] of a view", adapted = "a method of SharedView<T>: SharedArray.partitionPoint on the viewed elements")
    public int partitionPoint(java.util.function.Predicate<? super T> before) {
        return elements.partitionPoint(before);
    }

    SharedArray<T> elements() {
        return elements;
    }

    /** Ends the reading. A second call does nothing. */
    @Override
    public void close() {
        if (readers == CLOSED) return;
        if (!READERS.compareAndSet(this, 0, CLOSED)) {
            if (readers == CLOSED) return;
            throw new IllegalStateException("a native call still reads the shared view");
        }
        elements.endReading();
        array.viewed(maker);
    }

    private static IllegalStateException closed() {
        return new IllegalStateException("the shared view is closed");
    }

    /** For generated code: the address for one parameter of a native call. If it returns, {@link #returned} follows. */
    public static long lend(SharedView<?> view, Class<?> type, int elementBytes) {
        Objects.requireNonNull(view, "shared view argument");
        long address = view.elements.address(type, elementBytes);
        while (true) {
            int now = view.readers;
            if (now == CLOSED) throw closed();
            if (READERS.compareAndSet(view, now, now + 1)) return address;
        }
    }

    /** For generated code: {@link #lend(SharedView, Class, int)} for columns, with the address of the first one, whose field has fieldBytes. */
    public static long lend(SharedView<?> view, Class<?> type, int elementBytes, int fieldBytes) {
        lend(view, type, elementBytes);
        return view.elements.columnAddress(0, 0, fieldBytes);
    }

    /** For generated code: the native call is over. */
    public static void returned(SharedView<?> view) {
        READERS.decrementAndGet(view);
        Java8.keep(view);
    }
}
