package dev.rjc.runtime.support.hash;

import java.util.AbstractSet;
import java.util.Iterator;
import java.util.function.LongFunction;

/** A set of one integer type, without objects for its elements. {@code add}, {@code contains} and {@code remove} of a primitive are the fast ones. */
public final class IntegerSet<K> extends AbstractSet<K> {
    private final KeyTable table;
    private final LongFunction<K> boxed;

    /** {@code boxed} makes the element of its value. */
    public IntegerSet(LongFunction<K> boxed) {
        this(boxed, new KeyTable(false));
    }

    private IntegerSet(LongFunction<K> boxed, KeyTable table) {
        this.boxed = boxed;
        this.table = table;
    }

    /** An empty set of the same type. */
    public IntegerSet<K> fresh() {
        return new IntegerSet<>(boxed);
    }

    /** A set of its own with the same elements. */
    public IntegerSet<K> copy() {
        return new IntegerSet<>(boxed, new KeyTable(table));
    }

    public boolean add(long key) {
        return table.add(key) < 0;
    }

    public boolean contains(long key) {
        return table.find(key) >= 0;
    }

    public boolean remove(long key) {
        int place = table.find(key);
        if (place < 0) return false;
        table.removeAt(place);
        return true;
    }

    @Override public boolean add(K key) {
        return add(KeyTable.number(key));
    }

    @Override public boolean contains(Object key) {
        return KeyTable.isKey(key) && contains(KeyTable.number(key));
    }

    @Override public boolean remove(Object key) {
        return KeyTable.isKey(key) && remove(KeyTable.number(key));
    }

    @Override public int size() {
        return table.size;
    }

    @Override public void clear() {
        table.clear();
    }

    @Override public Iterator<K> iterator() {
        return table.new Walk<K>() {
            @Override K at(int place) {
                return boxed.apply(table.keys[place]);
            }
        };
    }
}
