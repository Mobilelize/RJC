package dev.rjc.runtime.bridge;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * A {@link SharedArray} of records that keeps each field in a column of its own: all x, then all y,
 * and so on, in one block of memory. The same record and the same source work with both; the type
 * of the parameter chooses the layout.
 *
 * <pre>{@code
 * public static void step(SharedColumns<Body> bodies, float time) {
 *     for (int i = 0; i < bodies.length(); i++) {
 *         Body b = bodies.get(i);
 *         bodies.set(i, new Body(b.x() + b.speed() * time, b.y(), b.speed()));
 *     }
 * }
 * }</pre>
 *
 * <p>Choose columns when loops go over all elements and use a few of their fields: only the columns
 * of these fields are loaded. Choose a {@link SharedArray} when the program uses whole elements, one
 * here and one there: a whole element then lies in one place, and in columns in as many as it has
 * fields.
 *
 * <p>Owner, parts and memory follow the rules of {@link SharedArray}: one thread at a time uses the
 * columns, {@link #split} and {@link #parallel} give each thread its own elements, and one native
 * call takes the same columns once.
 *
 * <p>For a record outside the native scope, and on a plain JVM, the elements are Java objects with
 * the same behavior.
 */
public final class SharedColumns<T> implements Lendable {
    private final SharedArray<T> rows;

    SharedColumns(SharedArray<T> rows) {
        this.rows = rows;
    }

    /** Columns for this many elements, which hold zeros. The type is a record. */
    public static <T> SharedColumns<T> of(Class<T> type, int length) {
        if (type.isPrimitive()) throw new IllegalArgumentException("a " + type + " has no fields: use SharedArray");
        return new SharedColumns<>(SharedArray.layout(type, length, SharedArray.COLUMNS_SUFFIX));
    }

    public int length() {
        return rows.length();
    }

    /** A copy of the element at the index. */
    public T get(int index) {
        return rows.get(index);
    }

    /** Replaces the element at the index. */
    public void set(int index, T value) {
        rows.set(index, value);
    }

    /** Gives a copy of each element to the work, in order, and puts it back: {@link SharedArray#each}. */
    public void each(Consumer<? super T> work) {
        rows.each(work);
    }

    /** Gives copies of two different elements to the work and puts both back: {@link SharedArray#pair}. */
    public void pair(int first, int second, java.util.function.BiConsumer<? super T, ? super T> work) {
        rows.pair(first, second, work);
    }

    /** Where this part begins in the whole: {@link SharedArray#start}. */
    public int start() {
        return rows.start();
    }

    /** {@link SharedArray#split}. */
    public List<SharedColumns<T>> split(int parts) {
        var views = new ArrayList<SharedColumns<T>>();
        for (var part : rows.split(parts)) views.add(new SharedColumns<>(part));
        return views;
    }

    /** {@link #parallel(int, Consumer)} with a part for each processor. */
    public void parallel(Consumer<? super SharedColumns<T>> work) {
        parallel(Runtime.getRuntime().availableProcessors(), work);
    }

    /** {@link SharedArray#parallel(int, Consumer)}. */
    public void parallel(int parts, Consumer<? super SharedColumns<T>> work) {
        Objects.requireNonNull(work, "work");
        rows.parallel(parts, part -> work.accept(new SharedColumns<>(part)));
    }

    /** Lets any number of threads read the columns at the same time, until the view is closed: {@link SharedArray#view}. */
    @Override
    public SharedColumnsView<T> view() {
        return new SharedColumnsView<>(rows.view());
    }

    /** {@link SharedArray#release}. */
    @Override
    public void release() {
        rows.release();
    }

    /** {@link SharedArray#claim}. */
    @Override
    public void claim() {
        rows.claim();
    }

    /** Frees the memory; for a part, gives the elements back. A second call does nothing. */
    @Override
    public void close() {
        rows.close();
    }

    /**
     * For generated code: lends the columns to one native call and returns the address of the first one,
     * whose field has fieldBytes. {@link #returned} follows.
     */
    public static long lend(SharedColumns<?> columns, Class<?> type, int elementBytes, int fieldBytes) {
        Objects.requireNonNull(columns, "shared columns argument");
        SharedArray.lend(columns.rows, type, elementBytes);
        return columns.rows.columnAddress(0, 0, fieldBytes);
    }

    /** {@link #lend} for a call that may run Java code: {@link SharedArray#lendAlone}. */
    public static long lendAlone(SharedColumns<?> columns, Class<?> type, int elementBytes, int fieldBytes) {
        Objects.requireNonNull(columns, "shared columns argument");
        SharedArray.lendAlone(columns.rows, type, elementBytes);
        return columns.rows.columnAddress(0, 0, fieldBytes);
    }

    /** For generated code: a native call that had the columns alone is over. */
    public static void returnedAlone(SharedColumns<?> columns) {
        SharedArray.returnedAlone(columns.rows);
    }

    /** For generated code: the address of a further column of columns that are lent. */
    public static long column(SharedColumns<?> columns, int index, int bytesBefore, int fieldBytes) {
        return columns.rows.columnAddress(index, bytesBefore, fieldBytes);
    }

    /** For generated code: the native call is over. */
    public static void returned(SharedColumns<?> columns) {
        if (columns != null) SharedArray.returned(columns.rows);
    }
}
