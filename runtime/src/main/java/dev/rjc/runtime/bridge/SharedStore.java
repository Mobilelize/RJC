package dev.rjc.runtime.bridge;

import dev.rjc.rust.Panic;

import java.util.Arrays;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.IntFunction;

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
 * it handed out is refused after the scan. Its memory counts against {@code rjc.native.memoryBudgetBytes}.
 *
 * <p>A store made with one number never grows. With two, {@code SharedStore.columns(Body.class, 1_000, 1_000_000)},
 * it has room for the first and grows when it is full, up to the second: the elements are copied to memory of
 * twice the size, and the old memory is freed. Ids stay good. Nothing can hold the old memory, because the
 * store refuses to add an element during a scan.
 *
 * <p>An element refers to another one by a {@link #key}, a {@code long} field. A scan with two arguments finds such
 * elements, also in native code: {@link SharedIds}.
 *
 * <p>{@link #trackChunks} keeps a version for each chunk of rows, which every change of a row in it raises:
 * {@link ChunkResults} computes again only for the chunks that changed.
 */
public final class SharedStore<T, A> implements Lendable {
    private static final int NONE = -1;

    private final Object token = new Object();
    /** Growing replaces it. A thread that does not hold the store may find the one before, which is closed or not its own either. */
    private SharedArray<T> elements;
    /** The same array, for a thread that takes the store over and has not seen yet what its last owner wrote. */
    private volatile SharedArray<T> latest;
    private final Function<SharedArray<T>, A> handedOut;
    private final IntFunction<SharedArray<T>> larger;
    private final int most;
    private final int firstGeneration;
    /**
     * For each slot its generation in the upper 32 bits and the row of its element, or NONE, in the lower: both in one place, so
     * that finding an id's row and ending an element each read one line of memory, not two (D-2026-12-22-14).
     */
    private long[] slotInfo;
    /** First the slots of the living elements in the order of their rows, then the free slots, then those that are used up. */
    private int[] slotOfRow;
    /** The tables of {@link SharedIds} for native code, kept up to date; null until a scan asks for them. */
    private SharedArray<Long> slotTable;
    private SharedArray<Long> keyTable;
    private int size;
    /** How many slots are living or free. */
    private int usable;
    /** A number no other store of this JVM has: results of a store that was replaced, even by an equal one, are not taken. */
    private final long identity = STORES.incrementAndGet();
    private static final java.util.concurrent.atomic.AtomicLong STORES = new java.util.concurrent.atomic.AtomicLong();
    /**
     * The version of each chunk of rows; null until trackChunks. A write stores the epoch, which moves on whenever the versions
     * are read: a chunk written after a reading has a version that reading did not see, and a write costs no more than a store.
     */
    private long[] chunkVersions;
    /** Raised when elements are added or removed: a {@link Selection} of rows is good for one shape. */
    private long shape;
    private int chunkShift;
    private long epoch;

    SharedStore(SharedArray<T> elements, Function<SharedArray<T>, A> handedOut, int firstGeneration) {
        this(elements, handedOut, firstGeneration, null, elements.length());
    }

    /** larger makes the arrays to grow into, for at most this many elements. */
    SharedStore(SharedArray<T> elements, Function<SharedArray<T>, A> handedOut, int firstGeneration, IntFunction<SharedArray<T>> larger, int most) {
        this.elements = elements;
        latest = elements;
        this.handedOut = handedOut;
        this.larger = larger;
        this.most = most;
        this.firstGeneration = firstGeneration;
        int capacity = elements.length();
        slotInfo = new long[capacity];
        slotOfRow = new int[capacity];
        Arrays.fill(slotInfo, info(firstGeneration, NONE));
        for (int slot = 0; slot < capacity; slot++) slotOfRow[slot] = slot;
        usable = capacity;
    }

    /** A store that keeps each element in one piece; a scan hands out a {@code SharedArray<T>}. It does not grow. */
    public static <T> SharedStore<T, SharedArray<T>> rows(Class<T> type, int capacity) {
        return rows(type, capacity, capacity);
    }

    /** {@link #rows(Class, int)} that has room for this many elements at first and grows up to most. */
    public static <T> SharedStore<T, SharedArray<T>> rows(Class<T> type, int capacity, int most) {
        return made(type, capacity, most, length -> SharedArray.of(type, length), elements -> elements);
    }

    /** A store that keeps each field in a column; a scan hands out {@code SharedColumns<T>}. It does not grow. */
    public static <T> SharedStore<T, SharedColumns<T>> columns(Class<T> type, int capacity) {
        return columns(type, capacity, capacity);
    }

    /** {@link #columns(Class, int)} that has room for this many elements at first and grows up to most. */
    public static <T> SharedStore<T, SharedColumns<T>> columns(Class<T> type, int capacity, int most) {
        return made(type, capacity, most, length -> SharedArray.layout(type, length, SharedArray.COLUMNS_SUFFIX), SharedColumns::new);
    }

    private static <T, A> SharedStore<T, A> made(Class<T> type, int capacity, int most, IntFunction<SharedArray<T>> larger,
                                                 Function<SharedArray<T>, A> handedOut) {
        if (type.isPrimitive()) throw new IllegalArgumentException("a store keeps records, not " + type);
        if (most < capacity) throw new IllegalArgumentException("a store for " + capacity + " elements and at most " + most);
        return new SharedStore<>(larger.apply(capacity), handedOut, 1, larger, most);
    }

    /** How many elements live. */
    public int size() {
        elements.requireHeld();
        return size;
    }

    /**
     * How many elements the store can have at the same time without growing: its room, less one for each slot
     * that was used 4,294,967,295 times, because a further use would make an old id valid again.
     */
    public int capacity() {
        elements.requireHeld();
        return usable;
    }

    /**
     * Makes room for this many elements more, so that adding them does not grow the store: Rust's {@code Vec::reserve}.
     * Throws an IllegalStateException if the store would have more than it may, and an OutOfMemoryError if there
     * is no memory; the store then stays as it was.
     */
    public void reserve(int additional) {
        elements.requireHeld();
        if (additional < 0) throw new IllegalArgumentException(additional + " elements more");
        if (additional > usable - size) grow(additional);
    }

    /** Copies the elements to larger memory, with room for this many more. Both memories exist meanwhile. */
    private void grow(int additional) {
        int before = slotOfRow.length;
        long needed = (long) before + additional - (usable - size);
        if (needed > most) throw new IllegalStateException("the shared store is full: " + size + " elements");
        // As Rust's Vec: at least twice the room, so that many single additions copy each element about once.
        int room = (int) Math.min(most, Math.max(needed, Math.max(4, 2L * before)));
        var target = larger.apply(room);
        long[] infos;
        int[] slots;
        SharedArray<Long> moreSlots = null;
        SharedArray<Long> moreKeys = null;
        try {
            if (slotTable != null) {
                moreSlots = SharedArray.of(long.class, room);
                moreKeys = SharedArray.of(long.class, room);
                slotTable.copyTo(moreSlots, before);
                keyTable.copyTo(moreKeys, size);
            }
            infos = Arrays.copyOf(slotInfo, room);
            slots = new int[room];
            elements.copyTo(target, size);
        } catch (RuntimeException | Error failure) {
            target.close();
            if (moreSlots != null) moreSlots.close();
            if (moreKeys != null) moreKeys.close();
            throw failure;
        }
        Arrays.fill(infos, before, room, info(firstGeneration, NONE));
        // The new slots are free ones: they go before those that are used up.
        int added = room - before;
        System.arraycopy(slotOfRow, 0, slots, 0, usable);
        for (int index = 0; index < added; index++) slots[usable + index] = before + index;
        System.arraycopy(slotOfRow, usable, slots, usable + added, before - usable);
        var old = elements;
        slotInfo = infos;
        slotOfRow = slots;
        usable += added;
        if (chunkVersions != null) {
            // The new chunks have no element yet; a version that was never given out.
            int known = chunkVersions.length;
            chunkVersions = Arrays.copyOf(chunkVersions, chunks(room));
            Arrays.fill(chunkVersions, known, chunkVersions.length, ++epoch);
        }
        elements = target;
        latest = target;
        old.close();
        if (slotTable != null) {
            slotTable.close();
            keyTable.close();
            slotTable = moreSlots;
            keyTable = moreKeys;
        }
    }

    /**
     * Keeps a version for each chunk of this many rows (a power of two), which every change of one of its rows raises: a
     * set, update, pair, spawn or destroy, and a scan, which may write all. A view reads, and changes none. It costs 8 bytes a
     * chunk and a store of the number at each change. Asked twice, the size must be the same.
     */
    public void trackChunks(int rowsPerChunk) {
        elements.requireHeld();
        if (rowsPerChunk <= 0 || Integer.bitCount(rowsPerChunk) != 1) {
            throw new IllegalArgumentException("chunks of " + rowsPerChunk + " rows: a power of two");
        }
        int shift = Integer.numberOfTrailingZeros(rowsPerChunk);
        if (chunkVersions != null) {
            if (shift != chunkShift) throw new IllegalStateException("the store keeps chunks of " + (1 << chunkShift) + " rows");
            return;
        }
        chunkShift = shift;
        chunkVersions = new long[chunks(slotOfRow.length)];
        Arrays.fill(chunkVersions, ++epoch);
    }

    private int chunks(int rows) {
        return (int) (((long) rows + (1 << chunkShift) - 1) >>> chunkShift);
    }

    /** The row changed. */
    private void changed(int row) {
        if (chunkVersions != null) chunkVersions[row >>> chunkShift] = epoch;
    }

    /** Every row from this one to the end changed. */
    private void changedFrom(int row) {
        if (chunkVersions == null) return;
        Arrays.fill(chunkVersions, row >>> chunkShift, chunkVersions.length, epoch);
    }

    /** How many elements live, also while the store is viewed or lent: no element comes or goes then. */
    int living() {
        return size;
    }

    /** How often elements were added or removed: what a {@link Selection} was made for. */
    long shape() {
        return shape;
    }

    /** The store's number: {@link #identity}. */
    long identity() {
        return identity;
    }

    /** The rows of a chunk: a power of two, or 0 if the store keeps no versions. */
    int rowsPerChunk() {
        return chunkVersions == null ? 0 : 1 << chunkShift;
    }

    /** The versions of the chunks that hold the living elements. For a thread that holds the store or reads it in a view. */
    long[] versions() {
        if (chunkVersions == null) throw new IllegalStateException("the store keeps no chunk versions: trackChunks");
        var seen = Arrays.copyOf(chunkVersions, size == 0 ? 0 : chunks(size));
        epoch++;
        return seen;
    }

    /** Whether the store is closed, for results that would be put into it. */
    boolean closed() {
        return latest.isClosed();
    }

    /** Adds an element. If the store is full, it grows, or throws an IllegalStateException if it may not. */
    public Id<T> spawn(T value) {
        elements.requireHeld();
        Objects.requireNonNull(value, "element");
        if (size == usable) grow(1);
        int slot = slotOfRow[size];
        elements.set(size, value);
        changed(size);
        shape++;
        place(slot, size++);
        return new Id<>(token, slot, generation(slot));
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
        int row = living(id);
        elements.set(row, value);
        changed(row);
    }

    /** Gives a copy of the element to the work and puts it back: {@code store.update(id, m -> m.advance(dt))}. */
    public void update(Id<T> id, Consumer<? super T> work) {
        Objects.requireNonNull(work, "work");
        T element = get(id);
        work.accept(element);
        set(id, element);
    }

    /**
     * Gives copies of two different elements to the work and puts both back, as {@link SharedArray#pair}. Fails with a
     * {@link Panic} if both ids name the same element, and with a NoSuchElementException if the work destroyed one of
     * them; then neither is put back.
     */
    public void pair(Id<T> first, Id<T> second, BiConsumer<? super T, ? super T> work) {
        Objects.requireNonNull(work, "work");
        int row = living(first);
        int other = living(second);
        if (row == other) throw new Panic("a pair of elements needs two different indexes");
        T one = elements.get(row);
        T two = elements.get(other);
        work.accept(one, two);
        // The work may have used the store: the elements may lie in other rows now.
        row = living(first);
        other = living(second);
        elements.set(row, one);
        elements.set(other, two);
        changed(row);
        changed(other);
    }

    /** Ends the element. Its id finds nothing from now on. Throws a NoSuchElementException if it was destroyed before. */
    public void destroy(Id<T> id) {
        int row = living(id);
        int last = size - 1;
        if (row != last) elements.set(row, elements.get(last));
        changed(row);
        changed(last);
        shape++;
        size = last;
        int moved = slotOfRow[last];
        slotOfRow[row] = moved;
        place(moved, row);
        slotOfRow[last] = id.slot;
        end(last);
    }

    /**
     * Replaces the elements in the first count of these rows, which are in ascending order, by new ones that {@code made}
     * gives for each row. As {@link #destroy} of each and a {@link #spawn} of the new one, except that the new element takes
     * the row of the old one, so no other element moves: for a world where as many come as go, much less memory to write
     * than {@link #destroyRows} and spawning. An old id finds nothing afterwards; {@link #idAt} gives the new ones.
     *
     * <p>{@code made} runs for every row before anything changes, and may not spawn or destroy elements of this store. If it
     * throws, if it did, or if a row is wrong, this throws and nothing is replaced. If generations of a slot are used up and
     * the store is full, it grows as for a spawn, or throws an IllegalStateException if it may not.
     */
    public void replaceRows(SharedArray<Integer> rows, int count, IntFunction<? extends T> made) {
        elements.requireHeld();
        Objects.requireNonNull(made, "made");
        if (count < 0 || count > rows.length()) throw new IllegalArgumentException(count + " of " + rows.length() + " rows");
        int[] at = new int[count];
        rows.copyInts(0, at, count);
        for (int index = 0, before = -1; index < count; index++) {
            int row = at[index];
            if (row < 0 || row >= size) throw JvmFaults.index(row, size);
            if (row <= before) throw new IllegalArgumentException("row " + row + " after row " + before + ": the rows must ascend");
            before = row;
        }
        long shapeBefore = shape;
        @SuppressWarnings("unchecked")
        T[] values = (T[]) new Object[count];
        for (int index = 0; index < count; index++) values[index] = Objects.requireNonNull(made.apply(at[index]), "element");
        if (shape != shapeBefore) throw new IllegalStateException("made spawned or destroyed elements of the store it fills");
        // A slot whose generations are used up retires; its row then needs a free slot.
        int retiring = 0;
        for (int index = 0; index < count; index++) if (generation(slotOfRow[at[index]]) == -1) retiring++;
        if (retiring > usable - size) grow(retiring);
        for (int index = 0; index < count; index++) {
            int row = at[index];
            int slot = slotOfRow[row];
            int generation = generation(slot);
            if (generation != -1) {
                slotInfo[slot] = info(generation + 1, row);
            } else {
                // The last free slot takes the row; this one goes behind the free ones for good, as in end.
                usable--;
                int fresh = slotOfRow[usable];
                slotOfRow[usable] = slot;
                slotInfo[slot] = info(generation, NONE);
                if (slotTable != null) slotTable.set(slot, 0L);
                slotOfRow[row] = slot = fresh;
            }
            elements.set(row, values[index]);
            changed(row);
            place(slot, row);
        }
        if (count > 0) shape++;
    }

    /**
     * Ends the elements in the first count of these rows, which are in ascending order, as a native method that
     * looks for them writes them down. The result is that of {@link #destroy} for each, from the last row to the
     * first, in much less time for many elements. If a row is wrong, this throws and ends none.
     */
    public void destroyRows(SharedArray<Integer> rows, int count) {
        elements.requireHeld();
        if (count < 0 || count > rows.length()) throw new IllegalArgumentException(count + " of " + rows.length() + " rows");
        int[] to = new int[count];
        rows.copyInts(0, to, count);
        for (int index = 0, before = -1; index < count; index++) {
            int row = to[index];
            if (row < 0 || row >= size) throw JvmFaults.index(row, size);
            if (row <= before) throw new IllegalArgumentException("row " + row + " after row " + before + ": the rows must ascend");
            before = row;
        }
        // Exchange the slots as single calls would. slotInfo still has the rows from before.
        for (int index = count - 1, last = size - 1; index >= 0; index--, last--) {
            int slot = slotOfRow[to[index]];
            slotOfRow[to[index]] = slotOfRow[last];
            slotOfRow[last] = slot;
        }
        int left = size - count;
        int moves = 0;
        int[] from = new int[count];
        // Gaps before the new end get elements from behind it, so no element moves twice.
        while (moves < count && to[moves] < left) {
            from[moves] = (int) slotInfo[slotOfRow[to[moves]]];
            moves++;
        }
        elements.move(from, to, moves);
        if (count > 0) {
            changedFrom(to[0]);
            shape++;
        }
        for (int index = 0; index < moves; index++) place(slotOfRow[to[index]], to[index]);
        for (int place = size - 1; place >= left; place--) end(place);
        size = left;
    }

    private void place(int slot, int row) {
        slotInfo[slot] = slotInfo[slot] & ~0xFFFF_FFFFL | row & 0xFFFF_FFFFL;
        if (slotTable != null) {
            long key = key(slot);
            slotTable.set(slot, key >>> 32 << 32 | row + 1);
            keyTable.set(row, key);
        }
    }

    private long key(int slot) {
        return (long) generation(slot) << 32 | slot;
    }

    /** The slot at this place behind the living ones has lost its element. */
    private void end(int place) {
        int slot = slotOfRow[place];
        int generation = generation(slot);
        if (slotTable != null) slotTable.set(slot, 0L);
        if (generation != -1) {
            slotInfo[slot] = info(generation + 1, NONE);
        } else {
            slotInfo[slot] = info(generation, NONE);
            // The number of uses is exhausted: the slot goes behind the free ones for good.
            usable--;
            slotOfRow[place] = slotOfRow[usable];
            slotOfRow[usable] = slot;
        }
    }

    /** The id of the element in a row, from 0 to {@link #size}: what a scan found at this index, until the next destroy. */
    public Id<T> idAt(int row) {
        elements.requireHeld();
        if (row < 0 || row >= size) throw JvmFaults.index(row, size);
        int slot = slotOfRow[row];
        return new Id<>(token, slot, generation(slot));
    }

    /**
     * The id as a number that an element can keep in a field, to refer to another one of this store: {@link SharedIds}.
     * It is never 0. After the element is destroyed its key finds nothing.
     */
    public long key(Id<T> id) {
        elements.requireHeld();
        find(id);
        return (long) id.generation << 32 | id.slot;
    }

    /** The id of the element with this {@link #key}, or null if it was destroyed or the key is 0. */
    public Id<T> idOf(long key) {
        elements.requireHeld();
        int slot = (int) key;
        int generation = (int) (key >>> 32);
        if (slot < 0 || slot >= slotInfo.length || generation(slot) != generation || (int) slotInfo[slot] == NONE) return null;
        return new Id<>(token, slot, generation);
    }

    /**
     * Gives all living elements to the work, side by side, for example to pass them to a native method. Nothing
     * can be added, destroyed or looked up until the work returns. What it was given cannot be used afterwards.
     */
    public void scan(Consumer<? super A> work) {
        Objects.requireNonNull(work, "work");
        scanElements(false, (part, ids) -> work.accept(handedOut.apply(part)));
    }

    /**
     * {@link #scan(Consumer)} for elements that refer to others: the second argument finds these by their keys. The
     * first such scan makes two tables of 8 bytes for each element that the store has room for.
     */
    public void scan(BiConsumer<? super A, SharedIds<T>> work) {
        Objects.requireNonNull(work, "work");
        scanElements(true, (part, ids) -> work.accept(handedOut.apply(part), ids));
    }

    /** Gives parts of the living elements to the work on several threads: {@link SharedArray#parallel(int, Consumer)}. */
    public void parallel(int parts, Consumer<? super A> work) {
        Objects.requireNonNull(work, "work");
        scanElements(false, (all, ids) -> all.parallel(parts, part -> work.accept(handedOut.apply(part))));
    }

    /** {@link #parallel(int, Consumer)} with the ids, whose rows count from the start of the whole store and not of the part. */
    public void parallel(int parts, BiConsumer<? super A, SharedIds<T>> work) {
        Objects.requireNonNull(work, "work");
        scanElements(true, (all, ids) -> all.parallel(parts, part -> work.accept(handedOut.apply(part), ids)));
    }

    /** Makes the tables, which place and end then keep up to date. */
    private void makeTables() {
        var made = SharedArray.of(long.class, slotOfRow.length);
        try {
            keyTable = SharedArray.of(long.class, slotOfRow.length);
        } catch (RuntimeException | Error failure) {
            made.close();
            throw failure;
        }
        slotTable = made;
        for (int row = 0; row < size; row++) place(slotOfRow[row], row);
    }

    private void scanElements(boolean withIds, BiConsumer<SharedArray<T>, SharedIds<T>> work) {
        elements.requireHeld();
        if (withIds && slotTable == null) makeTables();
        var keys = withIds ? keyTable.front(size) : null;
        var ids = withIds ? new SharedIds<T>(slotTable.view(), keys.view()) : null;
        var living = elements.front(size);
        // The work may write every living element, also when it fails part of the way.
        changedFrom(0);
        Throwable failure = null;
        try {
            work.accept(living, ids);
        } catch (Throwable thrown) {
            failure = thrown;
        }
        try {
            // If the work kept a part or a view of the elements open, or a native call that uses the ids, this fails, and the store stays refused.
            if (withIds) {
                ids.end();
                keys.close();
                keyTable.claim();
            }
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

    /**
     * Lets any number of threads read the store at the same time, also by id. Nothing is copied, and the store refuses every use
     * until the view is closed.
     */
    @Override
    public SharedStoreView<T> view() {
        elements.requireHeld();
        var living = elements.front(size);
        var view = new SharedStoreView<>(this, living, handedOut.apply(living) instanceof SharedColumns);
        if (slotTable != null) {
            slotTable.release();
            keyTable.release();
        }
        return view;
    }

    /** The view was closed: the thread that made it holds the store again, or else the next one to claim it. */
    void viewed(SharedArray<T> living, Thread maker) {
        living.close();
        if (Thread.currentThread() != maker) return;
        elements.claim();
        if (slotTable != null) {
            slotTable.claim();
            keyTable.claim();
        }
    }

    /** Gives the store up, for another thread to {@link #claim}: {@link SharedArray#release}. */
    @Override
    public void release() {
        elements.requireHeld();
        if (slotTable != null) {
            slotTable.release();
            keyTable.release();
        }
        elements.release();
    }

    /** Takes a store that was released: {@link SharedArray#claim}. */
    @Override
    public void claim() {
        latest.claim();
        if (slotTable != null) {
            slotTable.claim();
            keyTable.claim();
        }
    }

    /** Frees the memory and ends every element. A second call does nothing. */
    @Override
    public void close() {
        latest.close();
        if (slotTable != null) {
            slotTable.close();
            keyTable.close();
        }
    }

    private int living(Id<T> id) {
        elements.requireHeld();
        int row = find(id);
        if (row == NONE) throw new NoSuchElementException("the element of " + id + " was destroyed");
        return row;
    }

    int find(Id<T> id) {
        Objects.requireNonNull(id, "id");
        if (id.store != token) throw new IllegalArgumentException(id + " is of another shared store");
        long info = slotInfo[id.slot];
        return (int) (info >>> 32) == id.generation ? (int) info : NONE;
    }

    private int generation(int slot) {
        return (int) (slotInfo[slot] >>> 32);
    }

    private static long info(int generation, int row) {
        return (long) generation << 32 | row & 0xFFFF_FFFFL;
    }
}
