package dev.rjc.runtime;

import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * A Rust {@code &mut T} to one place of a collection: an element of a VecDeque, the value of a map
 * entry. Java has no reference to an array slot, a primitive or a map value, so the place is read
 * with {@link #get} and written with {@link #set}; {@code *place += 1} in Rust is
 * {@code place.set(place.get() + 1)}. Not a Rust item.
 *
 * <p>Rust's borrow rules keep the collection from changing while the {@code &mut} lives, and so the
 * place stays where it was made. A place used after its collection has changed is outside those
 * rules: what it then reads or writes is not specified.
 *
 * @param <T> the type of the value in the place, boxed
 */
public interface Place<T> {
    /** The value in the place: Rust's {@code *place}. */
    T get();

    /** Writes the place: Rust's {@code *place = value}. */
    void set(T value);

    /**
     * The place of a new variable that starts with the value: Rust's {@code let mut v = value; &mut v}.
     * It gives a value that Java cannot change, such as an {@code Option} or a slice view, to a
     * function that takes it as {@code &mut}.
     */
    static <T> Place<T> holding(T value) {
        return new Place<T>() {
            private T held = value;

            @Override public T get() {
                return held;
            }

            @Override public void set(T written) {
                held = written;
            }
        };
    }

    /** The place read and written by the given functions. */
    static <T> Place<T> of(Supplier<? extends T> get, Consumer<? super T> set) {
        return new Place<T>() {
            @Override public T get() {
                return get.get();
            }

            @Override public void set(T value) {
                set.accept(value);
            }
        };
    }
}
