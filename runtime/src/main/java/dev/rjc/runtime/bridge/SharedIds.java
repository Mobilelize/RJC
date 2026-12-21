package dev.rjc.runtime.bridge;

import java.util.Objects;

/**
 * Finds the elements of a {@link SharedStore} during a scan by the keys that other elements keep. A key is an
 * {@link Id} as a {@code long}, so that it can be a field of an element and native code can use it:
 *
 * <pre>{@code
 * public static void chase(SharedColumns<Chaser> all, SharedIds<Chaser> ids, float time) {
 *     for (int i = 0; i < all.length(); i++) {
 *         Chaser c = all.get(i);
 *         int target = ids.row(c.target());          // -1 if the target was destroyed, or was never set
 *         if (target >= 0) c.follow(all.get(target), time);
 *         all.set(i, c);
 *     }
 * }
 *
 * store.scan((all, ids) -> Chasers.chase(all, ids, 0.1f));
 * }</pre>
 *
 * <p>A key never finds another element than its own, whatever the store did in between. 0 is the key of no
 * element. A key is a plain number and does not know its store: keep it in elements of the store it came from,
 * since another store may find an element of its own with it.
 *
 * <p>Any number of threads may use this at the same time. It is refused after the scan.
 */
public final class SharedIds<T> {
    /** For each slot its generation in the upper half and the row of its element plus 1 in the lower; 0 if it has none. */
    private final SharedView<Long> slots;
    /** The keys of the living elements in the order of their rows. */
    private final SharedView<Long> keys;

    SharedIds(SharedView<Long> slots, SharedView<Long> keys) {
        this.slots = slots;
        this.keys = keys;
    }

    /** The row of the element with this key, counted in the whole store, or -1 if there is none. */
    public int row(long key) {
        int slot = (int) key;
        if (slot < 0 || slot >= slots.length()) return -1;
        long entry = slots.get(slot);
        return (entry ^ key) >>> 32 == 0 ? (int) entry - 1 : -1;
    }

    /** The key of the element in a row of the whole store, to keep in an element. */
    public long key(int row) {
        return keys.get(row);
    }

    /** The scan is over. Fails if a native call still reads. */
    void end() {
        slots.close();
        keys.close();
    }

    /** For generated code. */
    public static SharedView<Long> slots(SharedIds<?> ids) {
        return Objects.requireNonNull(ids, "shared ids argument").slots;
    }

    /** For generated code. */
    public static SharedView<Long> keys(SharedIds<?> ids) {
        return Objects.requireNonNull(ids, "shared ids argument").keys;
    }
}
