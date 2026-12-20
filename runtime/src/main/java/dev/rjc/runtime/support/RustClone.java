package dev.rjc.runtime.support;

/**
 * An iterator class whose Rust type is {@code Clone}: the copy goes on from the same place, and neither sees the other move.
 * Not a Rust item.
 *
 * @param <S> the class itself
 */
public interface RustClone<S> extends Cloneable {
    /** Rust's {@code clone}. */
    S clone();

    /**
     * A copy of an iterator for an adapter that is copied or starts again ({@code cycle}). Rust asks for Clone when it
     * compiles; the JVM refuses here an iterator without one (a Drain, an IterMut). Null stays null.
     */
    @SuppressWarnings("unchecked")
    static <I> I of(I iterator) {
        if (iterator == null) return null;
        if (iterator instanceof RustClone) return (I) ((RustClone<?>) iterator).clone();
        throw new IllegalArgumentException("the iterator " + iterator.getClass().getSimpleName() + " has no clone: Rust needs Clone for this");
    }

    /** A copy of a value that an iterator holds: Rust's clone where the library has one, else the value itself, which Java shares. */
    @SuppressWarnings("unchecked")
    static <T> T value(T value) {
        if (value == null) return null;
        String name = value.getClass().getName();
        if (!name.startsWith("dev.rjc.rust.")) return value;
        try {
            return (T) Counted.copy(value);
        } catch (dev.rjc.rust.Panic none) {
            return value;
        }
    }
}
