package dev.rjc.runtime.support.hash;

import dev.rjc.runtime.support.KeyKind;
import java.util.AbstractSet;
import java.util.Iterator;

/** A set of one integer type, without objects for its elements. {@code add}, {@code contains} and {@code remove} of a primitive are the fast ones. */
public final class IntegerSet<K> extends AbstractSet<K> {
    private final KeyTable table;
    private final KeyKind<K> kind;

    public IntegerSet(KeyKind<K> kind) {
        this(kind, new KeyTable(false));
    }

    private IntegerSet(KeyKind<K> kind, KeyTable table) {
        this.kind = kind;
        this.table = table;
    }

    /** An empty set of the same type. */
    public IntegerSet<K> fresh() {
        return new IntegerSet<>(kind);
    }

    /** A set of its own with the same elements. */
    public IntegerSet<K> copy() {
        return new IntegerSet<>(kind, new KeyTable(table));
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
        return add(KeyKind.number(key));
    }

    @Override public boolean contains(Object key) {
        return KeyKind.isKey(key) && contains(KeyKind.number(key));
    }

    @Override public boolean remove(Object key) {
        return KeyKind.isKey(key) && remove(KeyKind.number(key));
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
                return kind.boxed(table.keys[place]);
            }
        };
    }
}
