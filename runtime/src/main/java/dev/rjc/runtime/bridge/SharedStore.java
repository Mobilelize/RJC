package dev.rjc.runtime.bridge;

import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * Records that come and go, in memory that Java and native code share. {@link #spawn} gives an
 * {@link Id} that finds its element until {@link #destroy}. The living elements always lie side by
 * side, so a native loop over all of them meets no gaps and looks nothing up.
 *
 * <pre>{@code
 * try (var bodies = SharedStore.columns(Body.class, 10_000)) {
 *     Id<Body> a = bodies.spawn(new Body(1, 2, 3));
 *     bodies.scan(all -> Physics.step(all, 0.1f));     // native: takes SharedColumns<Body>
 *     float x = bodies.get(a).x();
 *     bodies.destroy(a);
 * }
 * }</pre>
 *
 * <p>{@link #columns} keeps each field in a column, for loops that use a few fields of all elements;
 * {@link #rows} keeps each element in one piece, for programs that mostly use whole elements by id. The
 * second type argument is what {@link #scan} hands out: {@code SharedColumns<T>} or {@code SharedArray<T>}.
 *
 * <p>{@code destroy} moves the last element into the gap. The order of the elements therefore changes,
 * and a row number is only good until the next {@code destroy}; an id stays good.
 *
 * <p>One thread at a time uses a store, as a {@link SharedArray}. During a scan the store itself refuses
 * every use, also by this thread: elements are then reached through what the scan handed out, and what
 * it handed out is refused after the scan. The capacity is fixed, and its memory counts against
 * {@code rjc.native.memoryBudgetBytes}.
 */
public final class SharedStore<T, A> implements AutoCloseable {
    private static final int NONE = -1;

    private final Object token = new Object();
    private final SharedArray<T> elements;
    private final Function<SharedArray<T>, A> handedOut;
    /** The row of a slot's element, or NONE. */
    private final int[] rowOfSlot;
    private final int[] generations;
    /** First the slots of the living elements in the order of their rows, then the free slots, then those that are used up. */
    private final int[] slotOfRow;
    private int size;
    /** How many slots are living or free. */
    private int usable;

    SharedStore(SharedArray<T> elements, Function<SharedArray<T>, A> handedOut, int firstGeneration) {
        this.elements = elements;
        this.handedOut = handedOut;
        int capacity = elements.length();
        rowOfSlot = new int[capacity];
        generations = new int[capacity];
        slotOfRow = new int[capacity];
        for (int slot = 0; slot < capacity; slot++) {
            rowOfSlot[slot] = NONE;
            generations[slot] = firstGeneration;
            slotOfRow[slot] = slot;
        }
        usable = capacity;
    }

    /** A store that keeps each element in one piece; a scan hands out a {@code SharedArray<T>}. */
    public static <T> SharedStore<T, SharedArray<T>> rows(Class<T> type, int capacity) {
        if (type.isPrimitive()) throw new IllegalArgumentException("a store keeps records, not " + type);
        return new SharedStore<>(SharedArray.of(type, capacity), elements -> elements, 1);
    }

    /** A store that keeps each field in a column; a scan hands out {@code SharedColumns<T>}. */
    public static <T> SharedStore<T, SharedColumns<T>> columns(Class<T> type, int capacity) {
        if (type.isPrimitive()) throw new IllegalArgumentException("a store keeps records, not " + type);
        return new SharedStore<>(SharedArray.layout(type, capacity, SharedArray.COLUMNS_SUFFIX), SharedColumns::new, 1);
    }

    /** How many elements live. */
    public int size() {
        elements.requireHeld();
        return size;
    }

    /**
     * How many elements the store can have at the same time: what it was made for, less one for each slot
     * that was used 4,294,967,295 times, because a further use would make an old id valid again.
     */
    public int capacity() {
        elements.requireHeld();
        return usable;
    }

    /** Adds an element. Throws an IllegalStateException if the store is full. */
    public Id<T> spawn(T value) {
        elements.requireHeld();
        Objects.requireNonNull(value, "element");
        if (size == usable) throw new IllegalStateException("the shared store is full: " + size + " elements");
        int slot = slotOfRow[size];
        elements.set(size, value);
        rowOfSlot[slot] = size++;
        return new Id<>(token, slot, generations[slot]);
    }

    /** Whether the element still lives. An id of another store is an error, not an absent element. */
    public boolean contains(Id<T> id) {
        elements.requireHeld();
        return find(id) != NONE;
    }

    /** A copy of the element. Throws a NoSuchElementException if it was destroyed. */
    public T get(Id<T> id) {
        return elements.get(living(id));
    }

    /** Replaces the element, which keeps its id. Throws a NoSuchElementException if it was destroyed. */
    public void set(Id<T> id, T value) {
        elements.set(living(id), value);
    }

    /** Gives a copy of the element to the work and puts it back: {@code store.update(id, m -> m.advance(dt))}. */
    public void update(Id<T> id, Consumer<? super T> work) {
        Objects.requireNonNull(work, "work");
        T element = get(id);
        work.accept(element);
        set(id, element);
    }

    /** Ends the element. Its id finds nothing from now on. Throws a NoSuchElementException if it was destroyed before. */
    public void destroy(Id<T> id) {
        int row = living(id);
        int last = size - 1;
        if (row != last) elements.set(row, elements.get(last));
        size = last;
        int moved = slotOfRow[last];
        slotOfRow[row] = moved;
        rowOfSlot[moved] = row;
        rowOfSlot[id.slot] = NONE;
        if (generations[id.slot] != -1) {
            generations[id.slot]++;
            slotOfRow[last] = id.slot;
        } else {
            // The number of uses is exhausted: the slot goes behind the free ones for good.
            usable--;
            slotOfRow[last] = slotOfRow[usable];
            slotOfRow[usable] = id.slot;
        }
    }

    /** The id of the element in a row, from 0 to {@link #size}: what a scan found at this index, until the next destroy. */
    public Id<T> idAt(int row) {
        elements.requireHeld();
        if (row < 0 || row >= size) throw JvmFaults.index(row, size);
        int slot = slotOfRow[row];
        return new Id<>(token, slot, generations[slot]);
    }

    /**
     * Gives all living elements to the work, side by side, for example to pass them to a native method. Nothing
     * can be added, destroyed or looked up until the work returns. What it was given cannot be used afterwards.
     */
    public void scan(Consumer<? super A> work) {
        Objects.requireNonNull(work, "work");
        scanElements(part -> work.accept(handedOut.apply(part)));
    }

    /** Gives parts of the living elements to the work on several threads: {@link SharedArray#parallel(int, Consumer)}. */
    public void parallel(int parts, Consumer<? super A> work) {
        Objects.requireNonNull(work, "work");
        scanElements(all -> all.parallel(parts, part -> work.accept(handedOut.apply(part))));
    }

    private void scanElements(Consumer<SharedArray<T>> work) {
        var living = elements.front(size);
        Throwable failure = null;
        try {
            work.accept(living);
        } catch (Throwable thrown) {
            failure = thrown;
        }
        try {
            // If the work kept a part or a view of the elements open, this fails, and the store stays refused.
            living.close();
            elements.claim();
        } catch (RuntimeException kept) {
            if (failure == null) failure = kept;
            else if (failure != kept) failure.addSuppressed(kept);
        }
        if (failure instanceof Error) throw (Error) failure;
        if (failure instanceof RuntimeException) throw (RuntimeException) failure;
        if (failure != null) throw new IllegalStateException(failure);
    }

    /** Gives the store up, for another thread to {@link #claim}: {@link SharedArray#release}. */
    public void release() {
        elements.release();
    }

    /** Takes a store that was released: {@link SharedArray#claim}. */
    public void claim() {
        elements.claim();
    }

    /** Frees the memory and ends every element. A second call does nothing. */
    @Override
    public void close() {
        elements.close();
    }

    private int living(Id<T> id) {
        elements.requireHeld();
        int row = find(id);
        if (row == NONE) throw new NoSuchElementException("the element of " + id + " was destroyed");
        return row;
    }

    private int find(Id<T> id) {
        Objects.requireNonNull(id, "id");
        if (id.store != token) throw new IllegalArgumentException(id + " is of another shared store");
        return generations[id.slot] == id.generation ? rowOfSlot[id.slot] : NONE;
    }
}
