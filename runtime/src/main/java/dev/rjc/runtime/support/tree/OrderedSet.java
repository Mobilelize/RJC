package dev.rjc.runtime.support.tree;

import java.util.AbstractSet;
import java.util.Collection;
import java.util.Comparator;
import java.util.Iterator;
import java.util.NoSuchElementException;
import java.util.SortedSet;
import java.util.function.LongFunction;

/**
 * An ordered set of one integer type, without objects for its elements. {@code add}, {@code contains} and {@code remove} of a primitive are the fast
 * ones. It has the methods of {@code java.util.TreeSet} that RJC's sets use.
 */
public final class OrderedSet<K> extends AbstractSet<K> implements SortedSet<K> {
    private final KeyTree tree = new KeyTree(false);
    private final LongFunction<K> boxed;
    private final long turned;

    /** {@code boxed} makes the element of its value. */
    public OrderedSet(boolean unsigned, LongFunction<K> boxed) {
        this(unsigned ? Long.MIN_VALUE : 0, boxed);
    }

    private OrderedSet(long turned, LongFunction<K> boxed) {
        this.turned = turned;
        this.boxed = boxed;
    }

    /** An empty set of the same type. */
    public OrderedSet<K> fresh() {
        return new OrderedSet<>(turned, boxed);
    }

    @Override public Comparator<K> comparator() {
        return OrderedMap.order(turned);
    }

    public boolean add(long key) {
        int before = tree.size;
        tree.put(key ^ turned, null);
        return tree.size != before;
    }

    public boolean contains(long key) {
        return tree.contains(key ^ turned);
    }

    public boolean remove(long key) {
        key ^= turned;
        var leaf = tree.leaf(key);
        int place = leaf.place(key);
        if (place < 0) return false;
        tree.removeAt(leaf, place);
        return true;
    }

    @Override public boolean add(K key) {
        return add(OrderedMap.number(key));
    }

    @Override public boolean contains(Object key) {
        return OrderedMap.isKey(key) && contains(OrderedMap.number(key));
    }

    @Override public boolean remove(Object key) {
        return OrderedMap.isKey(key) && remove(OrderedMap.number(key));
    }

    @Override public boolean addAll(Collection<? extends K> other) {
        if (!(other instanceof OrderedSet)) return super.addAll(other);
        var from = (OrderedSet<?>) other;
        int before = tree.size;
        for (var leaf = from.tree.first; leaf != null; leaf = leaf.next) {
            for (int place = 0; place < leaf.size; place++) tree.put(leaf.keys[place] ^ from.turned ^ turned, null);
        }
        return tree.size != before;
    }

    @Override public boolean containsAll(Collection<?> other) {
        if (!(other instanceof OrderedSet)) return super.containsAll(other);
        var from = (OrderedSet<?>) other;
        for (var leaf = from.tree.first; leaf != null; leaf = leaf.next) {
            for (int place = 0; place < leaf.size; place++) {
                if (!contains(leaf.keys[place] ^ from.turned)) return false;
            }
        }
        return true;
    }

    @Override public int size() {
        return tree.size;
    }

    @Override public void clear() {
        tree.clear();
    }

    @Override public K first() {
        if (tree.size == 0) throw new NoSuchElementException();
        return boxed.apply(tree.first.keys[0] ^ turned);
    }

    @Override public K last() {
        if (tree.size == 0) throw new NoSuchElementException();
        return boxed.apply(tree.last.keys[tree.last.size - 1] ^ turned);
    }

    /** The smallest element, taken out; null when there is none. */
    public K pollFirst() {
        if (tree.size == 0) return null;
        K key = first();
        tree.removeAt(tree.first, 0);
        return key;
    }

    public K pollLast() {
        if (tree.size == 0) return null;
        K key = last();
        tree.removeAt(tree.last, tree.last.size - 1);
        return key;
    }

    /** The elements between two others, to go through and to remove. */
    public final class Part extends AbstractSet<K> {
        private final long low;
        private final long high;

        private Part(long low, long high) {
            this.low = low;
            this.high = high;
        }

        @Override public Iterator<K> iterator() {
            return walk(low, high, false);
        }

        public Iterator<K> descendingIterator() {
            return walk(low, high, true);
        }

        @Override public int size() {
            int count = 0;
            for (var keys = iterator(); keys.hasNext(); keys.next()) count++;
            return count;
        }
    }

    private Iterator<K> walk(long low, long high, boolean descending) {
        return tree.new Walk<K>(low, high, descending) {
            @Override K at(KeyTree.Node leaf, int place) {
                return boxed.apply(leaf.keys[place] ^ turned);
            }
        };
    }

    /** All elements, as a part. */
    public Part whole() {
        return new Part(Long.MIN_VALUE, Long.MAX_VALUE);
    }

    @Override public Iterator<K> iterator() {
        return walk(Long.MIN_VALUE, Long.MAX_VALUE, false);
    }

    public Iterator<K> descendingIterator() {
        return walk(Long.MIN_VALUE, Long.MAX_VALUE, true);
    }

    public Part tailSet(K from, boolean included) {
        return part(OrderedMap.number(from) ^ turned, included, Long.MAX_VALUE, true);
    }

    public Part headSet(K to, boolean included) {
        return part(Long.MIN_VALUE, true, OrderedMap.number(to) ^ turned, included);
    }

    public Part subSet(K from, boolean fromIncluded, K to, boolean toIncluded) {
        return part(OrderedMap.number(from) ^ turned, fromIncluded, OrderedMap.number(to) ^ turned, toIncluded);
    }

    /** The parts here take whether an end is included, and are no sets with functions of their own. */
    @Override public SortedSet<K> subSet(K from, K to) {
        throw new UnsupportedOperationException();
    }

    @Override public SortedSet<K> headSet(K to) {
        throw new UnsupportedOperationException();
    }

    @Override public SortedSet<K> tailSet(K from) {
        throw new UnsupportedOperationException();
    }

    private Part part(long low, boolean lowIncluded, long high, boolean highIncluded) {
        // Nothing lies beyond the last key of long; any low above its high is an empty part.
        if (!lowIncluded && low == Long.MAX_VALUE || !highIncluded && high == Long.MIN_VALUE) return new Part(1, 0);
        return new Part(lowIncluded ? low : low + 1, highIncluded ? high : high - 1);
    }
}
