package dev.rjc.runtime.support.hash;

import java.util.AbstractCollection;
import java.util.AbstractMap;
import java.util.AbstractSet;
import java.util.Collection;
import java.util.Iterator;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.LongFunction;
import java.util.function.UnaryOperator;

/** A map from one integer type, without objects for its keys. The methods that take a primitive key are the fast ones. */
public final class IntegerMap<K, V> extends AbstractMap<K, V> {
    private final KeyTable table;
    private final LongFunction<K> boxed;

    /** {@code boxed} makes the key of its value. */
    public IntegerMap(LongFunction<K> boxed) {
        this(boxed, new KeyTable(true));
    }

    private IntegerMap(LongFunction<K> boxed, KeyTable table) {
        this.boxed = boxed;
        this.table = table;
    }

    /** An empty map of the same type. */
    public IntegerMap<K, V> fresh() {
        return new IntegerMap<>(boxed);
    }

    /** A map of its own with the same keys; {@code copied} makes its values. */
    public IntegerMap<K, V> copy(UnaryOperator<V> copied) {
        var copy = new IntegerMap<K, V>(boxed, new KeyTable(table));
        Object[] values = copy.table.values;
        for (int place = 0; place < values.length; place++) {
            if (values[place] != null) values[place] = copied.apply(copy.value(place));
        }
        return copy;
    }

    @SuppressWarnings("unchecked")
    private V value(int place) {
        return (V) table.values[place];
    }

    public V get(long key) {
        int place = table.find(key);
        return place < 0 ? null : value(place);
    }

    public boolean containsKey(long key) {
        return table.find(key) >= 0;
    }

    public V put(long key, V value) {
        int place = table.add(key);
        if (place < 0) place = -1 - place;
        V old = value(place);
        table.values[place] = value;
        return old;
    }

    public V remove(long key) {
        int place = table.find(key);
        if (place < 0) return null;
        V old = value(place);
        table.removeAt(place);
        return old;
    }

    @Override public V get(Object key) {
        return KeyTable.isKey(key) ? get(KeyTable.number(key)) : null;
    }

    @Override public boolean containsKey(Object key) {
        return KeyTable.isKey(key) && containsKey(KeyTable.number(key));
    }

    @Override public V put(K key, V value) {
        return put(KeyTable.number(key), value);
    }

    @Override public V remove(Object key) {
        return KeyTable.isKey(key) ? remove(KeyTable.number(key)) : null;
    }

    @Override public int size() {
        return table.size;
    }

    @Override public void clear() {
        table.clear();
    }

    /** Stays with its key when the table moves it, and keeps the last value when the key is removed. */
    private final class Held implements Map.Entry<K, V> {
        private final long key;
        private final int first;
        private V last;

        Held(int place) {
            key = table.keys[place];
            first = place;
            last = value(place);
        }

        /** Mostly the first place. Not for the key 0, whose old place may be a free one of a larger table. */
        private int place() {
            long[] keys = table.keys;
            return key != 0 && first < keys.length && keys[first] == key ? first : table.find(key);
        }

        @Override public K getKey() {
            return boxed.apply(key);
        }

        @Override public V getValue() {
            int place = place();
            return place < 0 ? last : value(place);
        }

        @Override public V setValue(V value) {
            V old = getValue();
            int place = place();
            if (place >= 0) table.values[place] = value;
            last = value;
            return old;
        }

        @Override public boolean equals(Object other) {
            return other instanceof Map.Entry && getKey().equals(((Map.Entry<?, ?>) other).getKey())
                    && Objects.equals(getValue(), ((Map.Entry<?, ?>) other).getValue());
        }

        @Override public int hashCode() {
            return getKey().hashCode() ^ Objects.hashCode(getValue());
        }

        @Override public String toString() {
            return getKey() + "=" + getValue();
        }
    }

    @Override public Set<Map.Entry<K, V>> entrySet() {
        return new AbstractSet<Map.Entry<K, V>>() {
            @Override public int size() {
                return table.size;
            }

            @Override public Iterator<Map.Entry<K, V>> iterator() {
                return table.new Walk<Map.Entry<K, V>>() {
                    @Override Map.Entry<K, V> at(int place) {
                        return new Held(place);
                    }
                };
            }
        };
    }

    @Override public Set<K> keySet() {
        return new AbstractSet<K>() {
            @Override public int size() {
                return table.size;
            }

            @Override public boolean contains(Object key) {
                return containsKey(key);
            }

            @Override public Iterator<K> iterator() {
                return table.new Walk<K>() {
                    @Override K at(int place) {
                        return boxed.apply(table.keys[place]);
                    }
                };
            }
        };
    }

    @Override public Collection<V> values() {
        return new AbstractCollection<V>() {
            @Override public int size() {
                return table.size;
            }

            @Override public Iterator<V> iterator() {
                return table.new Walk<V>() {
                    @Override V at(int place) {
                        return value(place);
                    }
                };
            }
        };
    }
}
