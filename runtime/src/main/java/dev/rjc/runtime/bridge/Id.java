package dev.rjc.runtime.bridge;

/**
 * Names one element of a {@link SharedStore} for as long as that element exists, wherever the store
 * moves it. After the element is destroyed its id finds nothing, also when the store uses the place
 * again. An id of one store is refused by every other store.
 *
 * <p>Two ids are equal if they name the same element. An id does not keep its store in memory. It
 * means nothing outside this run of the program: save an identifier of your own instead. An element refers to
 * another one by its {@link SharedStore#key}.
 */
public final class Id<T> {
    /** Which store: an object that only this store has. */
    final Object store;
    final int slot;
    /** How often the slot was used before, as an unsigned number. */
    final int generation;

    Id(Object store, int slot, int generation) {
        this.store = store;
        this.slot = slot;
        this.generation = generation;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof Id && ((Id<?>) other).store == store && ((Id<?>) other).slot == slot && ((Id<?>) other).generation == generation;
    }

    @Override
    public int hashCode() {
        return (slot * 31 + generation) * 31 + System.identityHashCode(store);
    }

    @Override
    public String toString() {
        return "Id(" + slot + ", " + Integer.toUnsignedString(generation) + ")";
    }
}
