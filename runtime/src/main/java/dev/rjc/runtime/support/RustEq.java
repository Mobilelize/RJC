package dev.rjc.runtime.support;

/**
 * A generated library class whose Rust type compares by content, where {@link Object#equals} stays
 * identity: a view of a slice. {@link RustItems#equal} compares such values through this interface,
 * as Rust's {@code PartialEq} does for the items of an iterator. It is not {@code equals} because a
 * float slice with a NaN is not equal to itself in Rust, which the contract of {@code equals}
 * forbids. Not a Rust item.
 *
 * @param <T> the class itself
 */
public interface RustEq<T> {
    /** Rust's {@code ==} on two values of this class. */
    boolean eq(T other);
}
