package dev.rjc.runtime.bridge;

import java.util.Objects;

/**
 * {@link SharedColumns} that any number of threads read at the same time and nobody writes; a native method sees a
 * Rust {@code &[F]} for each field. Made by {@link SharedColumns#view}, with the rules of {@link SharedView}. Each
 * thread can then read all elements and write its own:
 *
 * <pre>{@code
 * try (var before = now.view()) {
 *     next.parallel(8, part -> Physics.step(before, part, part.start()));
 * }
 * }</pre>
 */
public final class SharedColumnsView<T> implements AutoCloseable {
    private final SharedView<T> rows;

    SharedColumnsView(SharedView<T> rows) {
        this.rows = rows;
    }

    public int length() {
        return rows.length();
    }

    /** A copy of the element at the index. */
    public T get(int index) {
        return rows.get(index);
    }

    /** Ends the reading: {@link SharedView#close}. */
    @Override
    public void close() {
        rows.close();
    }

    /** For generated code: what is lent, by {@link SharedView#lend(SharedView, Class, int, int)}. */
    public static SharedView<?> rows(SharedColumnsView<?> columns) {
        return Objects.requireNonNull(columns, "shared columns argument").rows;
    }

    /** For generated code: the address of a further column of columns that are lent. */
    public static long column(SharedColumnsView<?> columns, int index, int bytesBefore, int fieldBytes) {
        return columns.rows.elements().columnAddress(index, bytesBefore, fieldBytes);
    }
}
