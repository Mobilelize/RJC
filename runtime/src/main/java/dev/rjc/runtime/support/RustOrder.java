package dev.rjc.runtime.support;

import dev.rjc.rust.core.cmp.Ordering;
import dev.rjc.rust.core.option.Option;

/**
 * A generated library class whose Rust type has an order and which is no {@link Comparable}: a collection, a String.
 * {@link RustItems#partialCompare} compares such values through this interface, as Rust's {@code PartialOrd} does for
 * the values in an Option, a tuple or a map. Not a Rust item.
 *
 * @param <T> the class itself
 */
public interface RustOrder<T> {
    /** Rust's {@code partial_cmp} on two values of this class. */
    Option<Ordering> partialCmp(T other);

    /** What {@link ItemOrder#partial} and {@link RustItems#partialCompare} return, as Rust's Option. */
    static Option<Ordering> of(int order) {
        return order == RustItems.UNORDERED ? Option.none() : Option.some(order < 0 ? Ordering.Less : order > 0 ? Ordering.Greater : Ordering.Equal);
    }

    /** The other direction: -1, 0, 1 or {@link RustItems#UNORDERED}. */
    static int code(Option<Ordering> order) {
        if (order.isNone()) return RustItems.UNORDERED;
        return order.unwrap() == Ordering.Less ? -1 : order.unwrap() == Ordering.Greater ? 1 : 0;
    }
}
