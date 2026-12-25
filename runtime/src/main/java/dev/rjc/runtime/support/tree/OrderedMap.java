package dev.rjc.runtime.support.tree;

import java.util.AbstractCollection;
import java.util.AbstractMap;
import java.util.AbstractSet;
import java.util.Collection;
import java.util.Comparator;
import java.util.Iterator;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.LongFunction;

/**
 * An ordered map from one integer type, without objects for its keys. The methods that take a primitive key are the fast ones. It has the methods of
 * {@code java.util.TreeMap} that RJC's maps use, so that they have the same bodies over either.
 */
public final class OrderedMap<K, V> extends AbstractMap<K, V> {
    private final KeyTree tree = new KeyTree(true);
    private final LongFunction<K> boxed;
    private final long turned;

    /** {@code boxed} makes the key of its value. */
    public OrderedMap(boolean unsigned, LongFunction<K> boxed) {
        this(unsigned ? Long.MIN_VALUE : 0, boxed);
    }

    private OrderedMap(long turned, LongFunction<K> boxed) {
        this.turned = turned;
        this.boxed = boxed;
    }

    /** An empty map of the same type. */
    public OrderedMap<K, V> fresh() {
        return new OrderedMap<>(turned, boxed);
    }

    /** An element of a class with primitive keys: u16 is Java's char, whose class is no Number. */
    static boolean isKey(Object key) {
        return key instanceof Number || key instanceof Character;
    }

    static long number(Object key) {
        return key instanceof Character ? (Character) key : ((Number) key).longValue();
    }

    static <K> Comparator<K> order(long turned) {
        return (a, b) -> Long.compare(number(a) ^ turned, number(b) ^ turned);
    }

    public Comparator<K> comparator() {
        return order(turned);
    }

    private K key(long held) {
        return boxed.apply(held ^ turned);
    }

    @SuppressWarnings("unchecked")
    private static <V> V value(Object item) {
        return (V) item;
    }

    public V get(long key) {
        key ^= turned;
        var leaf = tree.leaf(key);
        int place = leaf.place(key);
        return place < 0 ? null : value(leaf.items[place]);
    }

    public boolean containsKey(long key) {
        return tree.contains(key ^ turned);
    }

    public V put(long key, V value) {
        return value(tree.put(key ^ turned, value));
    }

    public V remove(long key) {
        key ^= turned;
        var leaf = tree.leaf(key);
        int place = leaf.place(key);
        if (place < 0) return null;
        V old = value(leaf.items[place]);
        tree.removeAt(leaf, place);
        return old;
    }

    @Override public V get(Object key) {
        return isKey(key) ? get(number(key)) : null;
    }

    @Override public boolean containsKey(Object key) {
        return isKey(key) && containsKey(number(key));
    }

    @Override public V put(K key, V value) {
        return put(number(key), value);
    }

    @Override public V remove(Object key) {
        return isKey(key) ? remove(number(key)) : null;
    }

    @Override public void putAll(Map<? extends K, ? extends V> other) {
        if (!(other instanceof OrderedMap)) {
            super.putAll(other);
            return;
        }
        var from = (OrderedMap<?, ?>) other;
        for (var leaf = from.tree.first; leaf != null; leaf = leaf.next) {
            for (int place = 0; place < leaf.size; place++) tree.put(leaf.keys[place] ^ from.turned ^ turned, leaf.items[place]);
        }
    }

    @Override public int size() {
        return tree.size;
    }

    @Override public boolean isEmpty() {
        return tree.size == 0;
    }

    @Override public void clear() {
        tree.clear();
    }

    /** Its key and value do not change with the map. */
    public Map.Entry<K, V> firstEntry() {
        return isEmpty() ? null : kept(tree.first, 0);
    }

    public Map.Entry<K, V> lastEntry() {
        return isEmpty() ? null : kept(tree.last, tree.last.size - 1);
    }

    public Map.Entry<K, V> pollFirstEntry() {
        var entry = firstEntry();
        if (entry != null) tree.removeAt(tree.first, 0);
        return entry;
    }

    public Map.Entry<K, V> pollLastEntry() {
        var entry = lastEntry();
        if (entry != null) tree.removeAt(tree.last, tree.last.size - 1);
        return entry;
    }

    private Map.Entry<K, V> kept(KeyTree.Node leaf, int place) {
        return new SimpleImmutableEntry<>(key(leaf.keys[place]), value(leaf.items[place]));
    }

    public K firstKey() {
        if (isEmpty()) throw new NoSuchElementException();
        return key(tree.first.keys[0]);
    }

    public K lastKey() {
        if (isEmpty()) throw new NoSuchElementException();
        return key(tree.last.keys[tree.last.size - 1]);
    }

    /** Stays with its key when the tree moves it, and keeps the last value when the key is removed. */
    private final class Held implements Map.Entry<K, V> {
        private final long held;
        private KeyTree.Node leaf;
        private int place;
        private V last;

        Held(KeyTree.Node leaf, int place) {
            held = leaf.keys[place];
            this.leaf = leaf;
            this.place = place;
            last = value(leaf.items[place]);
        }

        private boolean find() {
            if (place >= 0 && place < leaf.size && leaf.keys[place] == held) return true;
            leaf = tree.leaf(held);
            place = leaf.place(held);
            return place >= 0;
        }

        private OrderedMap<K, V> map() {
            return OrderedMap.this;
        }

        @Override public K getKey() {
            return key(held);
        }

        @Override public V getValue() {
            return find() ? value(leaf.items[place]) : last;
        }

        @Override public V setValue(V value) {
            V old = getValue();
            if (find()) leaf.items[place] = value;
            last = value;
            return old;
        }

        @Override public boolean equals(Object other) {
            if (other instanceof OrderedMap.Held && ((OrderedMap<?, ?>.Held) other).map() == map()) return ((OrderedMap<?, ?>.Held) other).held == held;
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

    /** The entries between two keys, in one of the two orders; to go through and to remove, not to look keys up quickly. */
    public final class Part extends AbstractMap<K, V> {
        private final long low;
        private final long high;
        private final boolean descending;

        private Part(long low, long high, boolean descending) {
            this.low = low;
            this.high = high;
            this.descending = descending;
        }

        public Part descendingMap() {
            return new Part(low, high, !descending);
        }

        private int count() {
            if (low == Long.MIN_VALUE && high == Long.MAX_VALUE) return tree.size;
            int count = 0;
            for (var keys = keys(); keys.hasNext(); keys.next()) count++;
            return count;
        }

        private Iterator<K> keys() {
            return tree.new Walk<K>(low, high, descending) {
                @Override K at(KeyTree.Node leaf, int place) {
                    return key(leaf.keys[place]);
                }
            };
        }

        /** What {@code pair} makes of each key and its value. */
        public <E> Iterator<E> pairs(BiFunction<K, V, E> pair) {
            return tree.new Walk<E>(low, high, descending) {
                @Override E at(KeyTree.Node leaf, int place) {
                    return pair.apply(key(leaf.keys[place]), value(leaf.items[place]));
                }
            };
        }

        @Override public boolean isEmpty() {
            return !keys().hasNext();
        }

        @Override public Set<Map.Entry<K, V>> entrySet() {
            return new AbstractSet<Map.Entry<K, V>>() {
                @Override public int size() {
                    return count();
                }

                @Override public Iterator<Map.Entry<K, V>> iterator() {
                    return tree.new Walk<Map.Entry<K, V>>(low, high, descending) {
                        @Override Map.Entry<K, V> at(KeyTree.Node leaf, int place) {
                            return new Held(leaf, place);
                        }
                    };
                }
            };
        }

        @Override public Set<K> keySet() {
            return new AbstractSet<K>() {
                @Override public int size() {
                    return count();
                }

                @Override public Iterator<K> iterator() {
                    return keys();
                }
            };
        }

        @Override public Collection<V> values() {
            return new AbstractCollection<V>() {
                @Override public int size() {
                    return count();
                }

                @Override public Iterator<V> iterator() {
                    return tree.new Walk<V>(low, high, descending) {
                        @Override V at(KeyTree.Node leaf, int place) {
                            return value(leaf.items[place]);
                        }
                    };
                }
            };
        }
    }

    /** All entries, as a part. */
    public Part whole() {
        return new Part(Long.MIN_VALUE, Long.MAX_VALUE, false);
    }

    /** What {@code pair} makes of each key and its value. */
    public <E> Iterator<E> pairs(BiFunction<K, V, E> pair) {
        return whole().pairs(pair);
    }

    public Part descendingMap() {
        return new Part(Long.MIN_VALUE, Long.MAX_VALUE, true);
    }

    public Part tailMap(K from, boolean included) {
        return part(number(from) ^ turned, included, Long.MAX_VALUE, true);
    }

    public Part headMap(K to, boolean included) {
        return part(Long.MIN_VALUE, true, number(to) ^ turned, included);
    }

    public Part subMap(K from, boolean fromIncluded, K to, boolean toIncluded) {
        return part(number(from) ^ turned, fromIncluded, number(to) ^ turned, toIncluded);
    }

    private Part part(long low, boolean lowIncluded, long high, boolean highIncluded) {
        // Nothing lies beyond the last key of long; any low above its high is an empty part.
        if (!lowIncluded && low == Long.MAX_VALUE || !highIncluded && high == Long.MIN_VALUE) return new Part(1, 0, false);
        return new Part(lowIncluded ? low : low + 1, highIncluded ? high : high - 1, false);
    }

    @Override public Set<Map.Entry<K, V>> entrySet() {
        return whole().entrySet();
    }

    @Override public Set<K> keySet() {
        return whole().keySet();
    }

    public Set<K> descendingKeySet() {
        return descendingMap().keySet();
    }

    @Override public Collection<V> values() {
        return whole().values();
    }
}
