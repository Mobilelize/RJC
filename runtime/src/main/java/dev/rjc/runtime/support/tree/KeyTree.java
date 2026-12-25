package dev.rjc.runtime.support.tree;

import java.util.Arrays;
import java.util.ConcurrentModificationException;
import java.util.Iterator;
import java.util.NoSuchElementException;

/**
 * The tree of RJC's ordered maps and sets of integers on the JVM: a B+ tree whose keys lie in {@code long[]}, so that neither a key nor a lookup makes
 * an object. The leaves hold the entries and are linked; an inner node holds its children and the smallest key that may lie in each but the first.
 *
 * <p>Keys are in the order of {@code long}. The classes over the tree turn an unsigned key's highest bit, which gives the unsigned order.
 */
final class KeyTree {
    /** The entries of a leaf and the children of an inner node, at most. */
    static final int FULL = 32;
    private static final int FEW = FULL / 4, JOINED = FULL * 3 / 4, FIRST = 8;
    /** So many entries are moved by a loop: the call of arraycopy costs more. */
    private static final int SHORT = 8;

    static final class Node {
        /** In an inner node {@code keys[0]} has no meaning. */
        long[] keys;
        /** The values of a leaf, null for a set; the children of an inner node. */
        Object[] items;
        int size;
        final boolean leaf;
        Node next;
        Node previous;

        Node(boolean leaf, boolean items, int places) {
            this.leaf = leaf;
            keys = new long[places];
            if (items) this.items = new Object[places];
        }

        /** The place of the key in this leaf, or -1 - the place where it belongs. */
        int place(long key) {
            long[] keys = this.keys;
            int low = 0, high = size;
            while (low < high) {
                int middle = low + high >>> 1;
                if (keys[middle] < key) low = middle + 1;
                else high = middle;
            }
            return low < size && keys[low] == key ? low : -1 - low;
        }

        /** The child of this inner node where the key belongs. */
        int child(long key) {
            long[] keys = this.keys;
            int low = 1, high = size;
            while (low < high) {
                int middle = low + high >>> 1;
                if (keys[middle] <= key) low = middle + 1;
                else high = middle;
            }
            return low - 1;
        }

        void open(int place, long key, Object item) {
            if (size == keys.length) room(FULL);
            long[] keys = this.keys;
            Object[] items = this.items;
            if (size - place <= SHORT) {
                for (int at = size; at > place; at--) keys[at] = keys[at - 1];
                if (items != null) for (int at = size; at > place; at--) items[at] = items[at - 1];
            } else {
                System.arraycopy(keys, place, keys, place + 1, size - place);
                if (items != null) System.arraycopy(items, place, items, place + 1, size - place);
            }
            keys[place] = key;
            if (items != null) items[place] = item;
            size++;
        }

        void close(int place) {
            long[] keys = this.keys;
            Object[] items = this.items;
            size--;
            if (size - place <= SHORT) {
                for (int at = place; at < size; at++) keys[at] = keys[at + 1];
                if (items != null) for (int at = place; at < size; at++) items[at] = items[at + 1];
            } else {
                System.arraycopy(keys, place + 1, keys, place, size - place);
                if (items != null) System.arraycopy(items, place + 1, items, place, size - place);
            }
            if (items != null) items[size] = null;
        }

        void room(int places) {
            if (keys.length >= places) return;
            keys = Arrays.copyOf(keys, places);
            if (items != null) items = Arrays.copyOf(items, places);
        }

        /** Moves the entries from {@code from} on to the end of the other node. */
        void move(int from, Node to) {
            int count = size - from;
            to.room(to.size + count);
            System.arraycopy(keys, from, to.keys, to.size, count);
            if (items != null) {
                System.arraycopy(items, from, to.items, to.size, count);
                Arrays.fill(items, from, size, null);
            }
            to.size += count;
            size = from;
        }
    }

    private final boolean valued;
    private Node root;
    Node first;
    Node last;
    int size;
    private int changes;

    KeyTree(boolean valued) {
        this.valued = valued;
        plant();
    }

    private void plant() {
        root = first = last = new Node(true, valued, FIRST);
    }

    /** The leaf where the key is, if it is in the tree. */
    Node leaf(long key) {
        Node node = root;
        while (!node.leaf) node = (Node) node.items[node.child(key)];
        return node;
    }

    boolean contains(long key) {
        return leaf(key).place(key) >= 0;
    }

    /** The value that the key had before; null when it is new, and for a set. */
    Object put(long key, Object value) {
        Node end = last;
        // Keys that come in ascending order need no search.
        Node leaf = end.size > 0 && end.keys[end.size - 1] < key ? end : leaf(key);
        int place = leaf.place(key);
        if (place >= 0) {
            if (!valued) return null;
            Object old = leaf.items[place];
            leaf.items[place] = value;
            return old;
        }
        if (size == Integer.MAX_VALUE) throw new OutOfMemoryError("a tree of more than " + size + " integers");
        if (leaf.size == FULL) {
            leaf = divided(key);
            place = leaf.place(key);
        }
        leaf.open(-1 - place, key, value);
        size++;
        changes++;
        return null;
    }

    /** The leaf for the key after every full node on the way to it is divided. */
    private Node divided(long key) {
        if (root.size == FULL) {
            Node above = new Node(false, true, FIRST);
            above.items[0] = root;
            above.size = 1;
            root = above;
        }
        Node node = root;
        while (!node.leaf) {
            int at = node.child(key);
            Node child = (Node) node.items[at];
            if (child.size == FULL) {
                divide(node, at, child);
                if (key >= node.keys[at + 1]) child = (Node) node.items[at + 1];
            }
            node = child;
        }
        return node;
    }

    private void divide(Node above, int at, Node node) {
        // The last node of its level gives only its end away: keys in ascending order then fill the nodes.
        boolean end = at == above.size - 1 && isLast(node);
        int half = end ? FULL - 1 : FULL / 2;
        Node after = new Node(node.leaf, node.items != null, FULL);
        long smallest = node.keys[half];
        node.move(half, after);
        if (node.leaf) {
            after.next = node.next;
            after.previous = node;
            if (node.next == null) last = after;
            else node.next.previous = after;
            node.next = after;
        }
        above.open(at + 1, smallest, after);
    }

    private boolean isLast(Node node) {
        while (!node.leaf) node = (Node) node.items[node.size - 1];
        return node == last;
    }

    /** Takes the entry out. True if other entries went to another node. */
    boolean removeAt(Node leaf, int place) {
        long key = leaf.keys[place];
        leaf.close(place);
        size--;
        changes++;
        if (leaf.size >= FEW || leaf == root) return false;
        tidy(root, key);
        while (!root.leaf && root.size == 1) root = (Node) root.items[0];
        if (!root.leaf && root.size == 0) plant();
        return true;
    }

    /** On the way to the key, joins a node of few entries with one beside it and takes an empty one out. */
    private void tidy(Node node, long key) {
        int at = node.child(key);
        Node child = (Node) node.items[at];
        if (!child.leaf) tidy(child, key);
        if (child.size >= FEW) return;
        if (node.size > 1) {
            int right = at > 0 ? at : 1;
            Node before = (Node) node.items[right - 1], after = (Node) node.items[right];
            if (before.size + after.size <= JOINED) {
                // The first child of an inner node has no key there; above it has.
                if (!after.leaf) after.keys[0] = node.keys[right];
                after.move(0, before);
                unlink(after);
                node.close(right);
                return;
            }
        }
        if (child.size == 0) {
            unlink(child);
            node.close(at);
        }
    }

    private void unlink(Node node) {
        if (!node.leaf) return;
        if (node.previous == null) first = node.next;
        else node.previous.next = node.next;
        if (node.next == null) last = node.previous;
        else node.next.previous = node.previous;
    }

    void clear() {
        if (size == 0) return;
        // An entry given out before finds nothing in its old leaf.
        for (Node leaf = first; leaf != null; leaf = leaf.next) leaf.size = 0;
        plant();
        size = 0;
        changes++;
    }

    /** The entries whose keys are from {@code low} to {@code high}, both included, in ascending or descending order. */
    abstract class Walk<E> implements Iterator<E> {
        private final boolean descending;
        private final long bound;
        private Node node;
        private int place;
        private Node given;
        private int givenPlace;
        private int expected = changes;

        Walk(long low, long high, boolean descending) {
            this.descending = descending;
            bound = descending ? low : high;
            if (low <= high) from(descending ? high : low);
        }

        /** The entry of the key, or the one after it on the way. */
        private void from(long key) {
            node = leaf(key);
            int found = node.place(key);
            if (descending) {
                place = found >= 0 ? found : -2 - found;
                if (place < 0) back();
            } else {
                place = found >= 0 ? found : -1 - found;
                if (place == node.size) forward();
            }
        }

        private void forward() {
            node = node.next;
            place = 0;
        }

        private void back() {
            node = node.previous;
            if (node != null) place = node.size - 1;
        }

        abstract E at(Node node, int place);

        @Override public boolean hasNext() {
            if (node == null) return false;
            // The first leaf of an empty tree.
            if (place >= node.size) return false;
            return descending ? node.keys[place] >= bound : node.keys[place] <= bound;
        }

        @Override public E next() {
            if (changes != expected) throw new ConcurrentModificationException();
            if (!hasNext()) throw new NoSuchElementException();
            given = node;
            givenPlace = place;
            if (descending) {
                if (--place < 0) back();
            } else if (++place == node.size) {
                forward();
            }
            return at(given, givenPlace);
        }

        @Override public void remove() {
            if (given == null) throw new IllegalStateException();
            if (changes != expected) throw new ConcurrentModificationException();
            boolean more = hasNext();
            long key = more ? node.keys[place] : 0;
            boolean moved = removeAt(given, givenPlace);
            if (!more) node = null;
            else if (moved) from(key);
            else if (!descending && node == given) place--;
            expected = changes;
            given = null;
        }
    }
}
