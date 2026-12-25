package dev.rjc.runtime.support.hash;

import java.util.Arrays;
import java.util.ConcurrentModificationException;
import java.util.Iterator;
import java.util.NoSuchElementException;
import java.util.concurrent.ThreadLocalRandom;

/**
 * The table of RJC's maps and sets of integers on the JVM: the keys lie in a {@code long[]} and the values beside them, so that neither a key nor a
 * lookup makes an object. Open addressing with linear probing. A removal moves later keys back and leaves no mark.
 *
 * <p>A key's place comes from a multiplication, the same in every process. Keys chosen so that they collide make a run longer than {@link #RUN}; the
 * table then takes a random multiplier. {@code java.util.HashMap} protects itself with trees, Rust with a random hasher.
 */
final class KeyTable {
    private static final long FIRST = 0x9E3779B97F4A7C15L;
    private static final int SMALLEST = 16, LARGEST = 1 << 30, RUN = 128;

    /** As many as the table has places, and one more for the key 0: elsewhere a 0 is a free place. */
    long[] keys = new long[2];
    /** The value of each key; null for a set. */
    Object[] values;
    int size;
    private int mask;
    private boolean zero;
    private long multiplier = FIRST;
    private int run = RUN;
    private int changes;

    KeyTable(boolean valued) {
        if (valued) values = new Object[2];
    }

    KeyTable(KeyTable other) {
        keys = other.keys.clone();
        values = other.values == null ? null : other.values.clone();
        size = other.size;
        mask = other.mask;
        zero = other.zero;
        multiplier = other.multiplier;
        run = other.run;
    }

    /** An element of a class with primitive keys: u16 is Java's char, whose class is no Number. */
    static boolean isKey(Object key) {
        return key instanceof Number || key instanceof Character;
    }

    static long number(Object key) {
        return key instanceof Character ? (Character) key : ((Number) key).longValue();
    }

    /** The low bits, not the high ones: keys read in the order of one table then spread evenly in a smaller one. */
    private int home(long key) {
        long mixed = (key ^ key >>> 32) * multiplier;
        return (int) (mixed ^ mixed >>> 32) & mask;
    }

    /** The place of the key, or -1. */
    int find(long key) {
        if (key == 0) return zero ? mask + 1 : -1;
        long[] keys = this.keys;
        for (int at = home(key);; at = at + 1 & mask) {
            long held = keys[at];
            if (held == key) return at;
            if (held == 0) return -1;
        }
    }

    /** The place of the key, or -1 - place when it is new; its value is then null. */
    int add(long key) {
        if (key == 0) {
            if (zero) return mask + 1;
            zero = true;
            size++;
            changes++;
            return -1 - (mask + 1);
        }
        while (true) {
            int at = home(key), steps = 0;
            for (long held; (held = keys[at]) != 0; at = at + 1 & mask) {
                if (held == key) return at;
                steps++;
            }
            int places = mask + 1;
            if (size >= places / 2) {
                if (places == LARGEST) throw new OutOfMemoryError("a hash table of more than " + size + " integers");
                move(Math.max(SMALLEST, places * 2));
            } else if (steps > run) {
                // Twice the run each time: a table that is only unlucky does not move for ever.
                run *= 2;
                multiplier = ThreadLocalRandom.current().nextLong() | 1;
                move(places);
            } else {
                keys[at] = key;
                size++;
                changes++;
                return -1 - at;
            }
        }
    }

    private void move(int places) {
        long[] oldKeys = keys, newKeys = new long[places + 1];
        Object[] oldValues = values, newValues = oldValues == null ? null : new Object[places + 1];
        int old = mask + 1;
        keys = newKeys;
        values = newValues;
        mask = places - 1;
        for (int from = 0; from < old; from++) {
            long key = oldKeys[from];
            if (key == 0) continue;
            int at = home(key);
            while (newKeys[at] != 0) at = at + 1 & mask;
            newKeys[at] = key;
            if (newValues != null) newValues[at] = oldValues[from];
        }
        if (newValues != null) newValues[places] = oldValues[old];
    }

    void removeAt(int place) {
        size--;
        changes++;
        if (place == mask + 1) {
            zero = false;
            if (values != null) values[place] = null;
            return;
        }
        int gap = place;
        for (int at = gap + 1 & mask;; at = at + 1 & mask) {
            long key = keys[at];
            if (key == 0) break;
            // A key may move back to the gap unless its own place comes after it.
            if ((at - home(key) & mask) < (at - gap & mask)) continue;
            keys[gap] = key;
            if (values != null) values[gap] = values[at];
            gap = at;
        }
        keys[gap] = 0;
        if (values != null) values[gap] = null;
    }

    void clear() {
        if (size == 0) return;
        Arrays.fill(keys, 0);
        if (values != null) Arrays.fill(values, null);
        zero = false;
        size = 0;
        changes++;
    }

    /**
     * Goes through the places from the last of a run to its first, starting before a free place: a removal moves only keys that it has given already.
     */
    abstract class Walk<E> implements Iterator<E> {
        private int next, left, last = -1, expected = changes;
        private final int end;

        Walk() {
            int free = 0;
            while (keys[free] != 0) free++;
            end = free;
            next = free;
            left = size;
            if (zero) next = mask + 1;
            else if (left > 0) step(free);
        }

        private void step(int from) {
            do from = from - 1 & mask; while (keys[from] == 0);
            next = from;
        }

        abstract E at(int place);

        @Override public boolean hasNext() {
            return left > 0;
        }

        @Override public E next() {
            if (changes != expected) throw new ConcurrentModificationException();
            if (left == 0) throw new NoSuchElementException();
            last = next;
            if (--left > 0) step(last == mask + 1 ? end : last);
            return at(last);
        }

        @Override public void remove() {
            if (last < 0) throw new IllegalStateException();
            if (changes != expected) throw new ConcurrentModificationException();
            removeAt(last);
            expected = changes;
            last = -1;
        }
    }
}
