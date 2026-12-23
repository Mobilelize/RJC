package dev.rjc.runtime.bridge;

import java.util.Objects;
import java.util.function.IntConsumer;

/**
 * The rows of a {@link Selection} in groups by a key, so that a native method can do the work of one key for all its rows at
 * once: the key is the same in the loop, and the branches on it are taken once per group, not once per row.
 *
 * <pre>{@code
 * sparks.scan(all -> Sparks.kinds(all, keys));                       // native: keys.set(row, kind of the spark)
 * try (var seen = Selection.all(sparks); var kinds = Groups.byKey(seen, keys, 4)) {
 *     sparks.scan(all -> Sparks.stepGroups(all, kinds.rows(), kinds.starts(), time));
 * }
 * // native: for (int key = 0; key < 4; key++) for (int k = starts.get(key); k < starts.get(key + 1); k++) { rows.get(k) ... }
 * }</pre>
 *
 * <p>The keys are one per row of the store, from 0 up to {@code keyCount}, as a native method writes them; they are read once,
 * when the groups are made, and checked. Within a group the rows ascend, as in the selection, so results written by row are in the
 * order the store has, whatever the grouping. Groups are good as long as their selection: adding or removing an element makes
 * them stale, and every use is refused. Made on the JVM by a counting sort, in two passes over the selected rows; they hold two
 * arrays, which {@link #close} frees. One thread uses them, the one that holds the store.
 */
public final class Groups<T> implements AutoCloseable {
    private static final int BATCH = 1024;

    private final SharedStore<T, ?> store;
    private final long shape;
    private final int keyCount;
    private final int count;
    private final int[] starts;
    private final SharedArray<Integer> rowArray;
    private final SharedArray<Integer> startArray;
    private final SharedView<Integer> rows;
    private final SharedView<Integer> startView;
    private boolean closed;

    private Groups(SharedStore<T, ?> store, long shape, int keyCount, int count, int[] starts, SharedArray<Integer> rowArray,
                   SharedArray<Integer> startArray) {
        this.store = store;
        this.shape = shape;
        this.keyCount = keyCount;
        this.count = count;
        this.starts = starts;
        this.rowArray = rowArray;
        this.startArray = startArray;
        this.rows = rowArray.view();
        this.startView = startArray.view();
    }

    /**
     * The selected rows in groups by their keys: {@code keys} has an element for each living row of the store, from 0 up to
     * {@code keyCount}. Throws, and makes nothing, if a key is out of range or the selection is stale.
     */
    public static <T> Groups<T> byKey(Selection<T> selection, SharedArray<Integer> keys, int keyCount) {
        Objects.requireNonNull(selection, "selection");
        Objects.requireNonNull(keys, "keys");
        if (keyCount < 1) throw new IllegalArgumentException(keyCount + " keys");
        int count = selection.count();
        SharedStore<T, ?> store = selection.store();
        int size = store.living();
        if (keys.length() < size) throw new IllegalArgumentException(keys.length() + " keys for " + size + " rows");
        // The keys of all rows, in one bulk copy; a selection of rows reads them where they are.
        int[] keyOfRow = new int[size];
        keys.copyInts(0, keyOfRow, 0, size);
        int[] starts = new int[keyCount + 1];
        int[] wrong = {-1};
        selection.forEachRow(row -> {
            int key = keyOfRow[row];
            if (key < 0 || key >= keyCount) {
                if (wrong[0] < 0) wrong[0] = row;
                return;
            }
            starts[key + 1]++;
        });
        if (wrong[0] >= 0) throw new IllegalArgumentException("key " + keyOfRow[wrong[0]] + " of row " + wrong[0] + " is not below " + keyCount);
        for (int key = 0; key < keyCount; key++) starts[key + 1] += starts[key];
        int[] grouped = new int[count];
        int[] next = java.util.Arrays.copyOf(starts, keyCount);
        selection.forEachRow(row -> grouped[next[keyOfRow[row]]++] = row);
        SharedArray<Integer> rowArray = SharedArray.of(int.class, Math.max(count, 1));
        SharedArray<Integer> startArray = SharedArray.of(int.class, keyCount + 1);
        try {
            for (int done = 0; done < count; done += BATCH) rowArray.putInts(done, grouped, done, Math.min(BATCH, count - done));
            startArray.putInts(0, starts, 0, keyCount + 1);
            return new Groups<>(store, store.shape(), keyCount, count, starts, rowArray, startArray);
        } catch (RuntimeException | Error failure) {
            rowArray.close();
            startArray.close();
            throw failure;
        }
    }

    private void requireCurrent() {
        if (closed) throw new IllegalStateException("the groups are closed");
        if (store.closed()) throw new IllegalStateException("the store of the groups is closed");
        if (store.shape() != shape) throw new IllegalStateException("the groups are stale: elements were added or removed since");
    }

    /** Whether they can be used: not closed, and no element was added or removed since they were made. */
    public boolean isCurrent() {
        return !closed && !store.closed() && store.shape() == shape;
    }

    /** How many rows, in all groups. */
    public int count() {
        requireCurrent();
        return count;
    }

    public int keyCount() {
        requireCurrent();
        return keyCount;
    }

    /** Where the rows of the key start in {@link #rows}. */
    public int start(int key) {
        requireCurrent();
        if (key < 0 || key > keyCount) throw JvmFaults.index(key, keyCount + 1);
        return starts[key];
    }

    /** How many rows have the key. */
    public int size(int key) {
        requireCurrent();
        if (key < 0 || key >= keyCount) throw JvmFaults.index(key, keyCount);
        return starts[key + 1] - starts[key];
    }

    /** The rows, group after group, ascending in each, for a native method. */
    public SharedView<Integer> rows() {
        requireCurrent();
        return rows;
    }

    /** {@code keyCount + 1} elements: the rows of key k are from {@code starts[k]} up to {@code starts[k + 1]}. */
    public SharedView<Integer> starts() {
        requireCurrent();
        return startView;
    }

    /** Gives the rows of the key to the work, in ascending order. */
    public void forEachRow(int key, IntConsumer work) {
        if (key < 0 || key >= keyCount) throw JvmFaults.index(key, keyCount);
        int from = start(key);
        int to = starts[key + 1];
        int[] batch = new int[Math.min(BATCH, Math.max(to - from, 1))];
        for (int done = from; done < to; done += batch.length) {
            int many = Math.min(batch.length, to - done);
            rows.elements().copyInts(done, batch, 0, many);
            for (int index = 0; index < many; index++) work.accept(batch[index]);
        }
    }

    /** Closes the views and frees the arrays. */
    @Override
    public void close() {
        if (closed) return;
        closed = true;
        rows.close();
        startView.close();
        rowArray.close();
        startArray.close();
    }
}
