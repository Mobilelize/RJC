package dev.rjc.runtime.bridge;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.IntConsumer;
import java.util.function.Predicate;

/**
 * Some rows of a {@link SharedStore}, for work that reads or changes only those: a range, a list of rows in ascending order, or a
 * bitset with a bit for each row. A native method finds them, and other native methods take them instead of looking at every
 * element again:
 *
 * <pre>{@code
 * int[] found = {0};
 * sparks.scan(all -> found[0] = Sparks.onScreen(all, left, right, rows));    // native: writes rows, gives back how many
 * try (var seen = Selection.rows(sparks, rows, found[0])) {
 *     sparks.scan(all -> Sparks.draw(all, seen.rows(), seen.count(), pixels)); // native: SharedView<Integer> rows, int count
 *     sparks.scan(all -> Sparks.glow(all, seen.rows(), seen.count()));
 * }
 * }</pre>
 *
 * <p>A selection lists rows, not ids: it is good while no element is added or removed. Every use after {@code spawn},
 * {@code destroy} or {@code destroyRows} is refused with an IllegalStateException; changing elements ({@code set}, a scan) keeps it
 * good, and it does not follow the changed values: it is what was found, not a question asked again. The rows are checked once,
 * when it is made: in range, ascending, no bit after the last row. A native method that is given rows still checks each index,
 * so rows kept beyond their selection can give wrong elements, never memory that is not the store's.
 *
 * <p>The array given is read through a view until {@link #close}: nobody writes it meanwhile, and afterwards the thread holds it
 * again, for the next frame. It may be made and used while the store is viewed or lent to a scan. Arrays that a selection made itself ({@link #matching}, {@link #toRows}, {@link #toBits}) are freed by
 * {@code close}. One thread uses it, the one that holds the store.
 */
public final class Selection<T> implements AutoCloseable {
    /** How the rows are kept. */
    public enum Kind { RANGE, ROWS, BITS }

    private final SharedStore<T, ?> store;
    private final long shape;
    private final Kind kind;
    private final int from;
    private final int to;
    private final int count;
    private final SharedView<Integer> rows;
    private final SharedView<Long> bits;
    /** An array this selection made, freed by close; null for one that was given. */
    private final SharedArray<?> owned;
    private boolean closed;

    private Selection(SharedStore<T, ?> store, Kind kind, int from, int to, int count, SharedView<Integer> rows, SharedView<Long> bits,
                      SharedArray<?> owned) {
        this.store = store;
        this.shape = store.shape();
        this.kind = kind;
        this.from = from;
        this.to = to;
        this.count = count;
        this.rows = rows;
        this.bits = bits;
        this.owned = owned;
    }

    /** Every living row. */
    public static <T> Selection<T> all(SharedStore<T, ?> store) {
        return range(store, 0, store.living());
    }

    /** The rows from {@code from} up to {@code to}. */
    public static <T> Selection<T> range(SharedStore<T, ?> store, int from, int to) {
        int size = store.living();
        if (from < 0 || from > to || to > size) throw new IndexOutOfBoundsException("rows " + from + " to " + to + " of " + size);
        return new Selection<>(store, Kind.RANGE, from, to, to - from, null, null, null);
    }

    /**
     * The first {@code count} rows of the array, in ascending order, as a native method writes them. The array is read through a
     * view until close. Throws, and keeps nothing, if a row is out of range or not after the one before.
     */
    public static <T> Selection<T> rows(SharedStore<T, ?> store, SharedArray<Integer> rows, int count) {
        Objects.requireNonNull(rows, "rows");
        if (count < 0 || count > rows.length()) throw new IllegalArgumentException(count + " of " + rows.length() + " rows");
        int size = store.living();
        var view = rows.view();
        try {
            checkRows(view, count, size);
        } catch (RuntimeException wrong) {
            view.close();
            throw wrong;
        }
        return new Selection<>(store, Kind.ROWS, 0, size, count, view, null, null);
    }

    /**
     * The rows whose bits are set: row {@code r} is bit {@code r % 64} of element {@code r / 64}. The array has at least one element
     * for each 64 living rows; throws, and keeps nothing, if a bit after the last row is set.
     */
    public static <T> Selection<T> bits(SharedStore<T, ?> store, SharedArray<Long> bits) {
        Objects.requireNonNull(bits, "bits");
        int size = store.living();
        int words = words(size);
        if (bits.length() < words) throw new IllegalArgumentException(bits.length() + " words for " + size + " rows");
        var view = bits.view();
        int count;
        try {
            count = countBits(view, size);
        } catch (RuntimeException wrong) {
            view.close();
            throw wrong;
        }
        return new Selection<>(store, Kind.BITS, 0, size, count, null, view, null);
    }

    /** The rows whose elements match, found on the JVM: one copy of each element. For few elements or none native. */
    public static <T> Selection<T> matching(SharedStore<T, ?> store, Predicate<? super T> test) {
        Objects.requireNonNull(test, "test");
        int[] found = new int[store.size()];
        int count = 0;
        try (var view = store.view()) {
            for (int row = 0; row < found.length; row++) if (test.test(view.element(row))) found[count++] = row;
        }
        return owned(store, found, count);
    }

    private static <T> Selection<T> owned(SharedStore<T, ?> store, int[] found, int count) {
        SharedArray<Integer> rows = SharedArray.of(int.class, Math.max(count, 1));
        for (int index = 0; index < count; index++) rows.set(index, found[index]);
        var view = rows.view();
        return new Selection<>(store, Kind.ROWS, 0, store.living(), count, view, null, rows);
    }

    /** Elements read at a time by the checks: one bulk copy each, into a small buffer. */
    private static final int BATCH = 1024;

    private static void checkRows(SharedView<Integer> rows, int count, int size) {
        int[] batch = new int[Math.min(count, BATCH)];
        int before = -1;
        for (int done = 0; done < count; done += batch.length) {
            int many = Math.min(batch.length, count - done);
            rows.elements().copyInts(done, batch, many);
            for (int index = 0; index < many; index++) {
                int row = batch[index];
                if (row < 0 || row >= size) throw JvmFaults.index(row, size);
                if (row <= before) throw new IllegalArgumentException("row " + row + " after row " + before + ": the rows must ascend");
                before = row;
            }
        }
    }

    private static int countBits(SharedView<Long> bits, int size) {
        int words = words(size);
        long[] batch = new long[Math.min(words, BATCH)];
        int count = 0;
        for (int done = 0; done < words; done += batch.length) {
            int many = Math.min(batch.length, words - done);
            bits.elements().copyLongs(done, batch, many);
            for (int index = 0; index < many; index++) {
                long value = batch[index];
                int word = done + index;
                int past = size - word * 64;
                if (past < 64 && value >>> past != 0) {
                    throw new IllegalArgumentException("a bit is set for row " + (word * 64 + 63 - Long.numberOfLeadingZeros(value)) + " of " + size);
                }
                count += Long.bitCount(value);
            }
        }
        return count;
    }

    private static int words(int rows) {
        return (rows + 63) >>> 6;
    }

    private void requireCurrent() {
        if (closed) throw new IllegalStateException("the selection is closed");
        if (store.closed()) throw new IllegalStateException("the store of the selection is closed");
        if (store.shape() != shape) throw new IllegalStateException("the selection is stale: elements were added or removed since");
    }

    /** The store, for groups made from the selection. */
    SharedStore<T, ?> store() {
        return store;
    }

    /** Whether it can be used: not closed, and no element was added or removed since it was made. */
    public boolean isCurrent() {
        return !closed && !store.closed() && store.shape() == shape;
    }

    public Kind kind() {
        requireCurrent();
        return kind;
    }

    /** How many rows are selected. */
    public int count() {
        requireCurrent();
        return count;
    }

    /** The first row of a range, or 0. */
    public int from() {
        requireCurrent();
        return from;
    }

    /** The end of a range, or the number of living rows. */
    public int to() {
        requireCurrent();
        return to;
    }

    /** The rows, the first {@link #count} of them, for a native method. Only for {@link Kind#ROWS}. */
    public SharedView<Integer> rows() {
        requireCurrent();
        if (kind != Kind.ROWS) throw new IllegalStateException("a selection of " + kind + ", not of rows: toRows");
        return rows;
    }

    /** The bits, for a native method. Only for {@link Kind#BITS}. */
    public SharedView<Long> bits() {
        requireCurrent();
        if (kind != Kind.BITS) throw new IllegalStateException("a selection of " + kind + ", not of bits: toBits");
        return bits;
    }

    /** Gives each selected row to the work, in ascending order. */
    public void forEachRow(IntConsumer work) {
        requireCurrent();
        // Not a switch: one on an enum makes a class of its own.
        if (kind == Kind.RANGE) {
            for (int row = from; row < to; row++) work.accept(row);
        } else if (kind == Kind.ROWS) {
            int[] batch = new int[Math.min(count, BATCH)];
            for (int done = 0; done < count; done += batch.length) {
                int many = Math.min(batch.length, count - done);
                rows.elements().copyInts(done, batch, many);
                for (int index = 0; index < many; index++) work.accept(batch[index]);
            }
        } else {
            int words = words(to);
            long[] batch = new long[Math.min(words, BATCH)];
            for (int done = 0; done < words; done += batch.length) {
                int many = Math.min(batch.length, words - done);
                bits.elements().copyLongs(done, batch, many);
                for (int index = 0; index < many; index++) {
                    int word = done + index;
                    for (long value = batch[index]; value != 0; value &= value - 1) work.accept(word * 64 + Long.numberOfTrailingZeros(value));
                }
            }
        }
    }

    /** The ids of the selected elements, in row order. */
    public List<Id<T>> ids() {
        var ids = new ArrayList<Id<T>>(count());
        forEachRow(row -> ids.add(store.idAt(row)));
        return ids;
    }

    /** The same rows as a list of rows, in a new selection that frees its array when closed. */
    public Selection<T> toRows() {
        int[] found = new int[count()];
        int[] at = {0};
        forEachRow(row -> found[at[0]++] = row);
        return owned(store, found, found.length);
    }

    /** The same rows as a bitset, in a new selection that frees its array when closed. */
    public Selection<T> toBits() {
        requireCurrent();
        int size = store.living();
        long[] words = new long[words(size)];
        forEachRow(row -> words[row >>> 6] |= 1L << row);
        SharedArray<Long> array = SharedArray.of(long.class, Math.max(words.length, 1));
        for (int word = 0; word < words.length; word++) array.set(word, words[word]);
        var view = array.view();
        return new Selection<>(store, Kind.BITS, 0, size, count, null, view, array);
    }

    /** Closes the view of the array, which its thread holds again, and frees an array the selection made. */
    @Override
    public void close() {
        if (closed) return;
        closed = true;
        if (rows != null) rows.close();
        if (bits != null) bits.close();
        if (owned != null) owned.close();
    }
}
