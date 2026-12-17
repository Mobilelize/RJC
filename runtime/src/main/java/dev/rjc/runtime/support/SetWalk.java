package dev.rjc.runtime.support;

import java.util.Comparator;
import java.util.Iterator;
import java.util.NavigableSet;
import java.util.NoSuchElementException;
import java.util.Set;

/**
 * The set operations of Rust's BTreeSet and HashSet, step by step as Rust takes them, so that the
 * iterators' {@code size_hint} is Rust's after every item. Not a Rust item: the generated iterator
 * classes (BTreeSetUnion, HashSetDifference, ...) read items and the hint from it.
 *
 * <p>BTreeSet (rust-src 1.94.1 alloc/src/collections/btree/set.rs): {@code difference} chooses
 * Iterate, Search or Stitch and {@code intersection} Answer, Search or Stitch at construction
 * (426-540, with ITER_PERFORMANCE_TIPPING_SIZE_DIFF = 16 at 326); their {@code next} and
 * {@code size_hint} are at 1945-1985 and 2050-2082. Union and SymmetricDifference merge the two
 * iterators with one item held back (merge_iter.rs; set.rs 2000-2020, 2090-2110).
 *
 * <p>HashSet (std/src/collections/hash/set.rs): {@code difference} and {@code intersection} filter
 * one set's iterator, the smaller for intersection (651-719), with hint {@code (0, upper)}
 * (1851, 1915); {@code union} chains the larger set and the other's difference with it (742-748),
 * {@code symmetric_difference} the two differences (679-684); a chain adds the two hints.
 *
 * <p>An item is read only when Rust's {@code next} reads it: {@link #hasNext} takes the next item,
 * and the iterator class calls {@link #next} right after it.
 *
 * @param <T> the element type
 */
public final class SetWalk<T> implements Iterator<T> {
    private static final Object UNSET = new Object();

    private enum Kind { ITERATE, SEARCH, STITCH, ANSWER, INTERSECT_STITCH, INTERSECT_SEARCH, UNION, SYMMETRIC, HASH_FILTER, HASH_UNION, HASH_SYMMETRIC }

    /** A set's iterator that counts the items left, with Peekable's one item of look-ahead. */
    private static final class Cursor {
        private final Iterator<?> items;
        private long left;
        private Object peeked = UNSET;

        Cursor(Set<?> set, boolean dropFirst, boolean dropLast) {
            items = set.iterator();
            left = set.size();
            if (dropFirst) {
                items.next();
                left--;
            }
            if (dropLast) left--;
        }

        Object next() {
            if (peeked != UNSET) {
                Object item = peeked;
                peeked = UNSET;
                if (item != Ends.NOTHING) left--;
                return item;
            }
            if (left == 0) return Ends.NOTHING;
            left--;
            return items.next();
        }

        Object peek() {
            if (peeked == UNSET) peeked = left == 0 ? Ends.NOTHING : items.next();
            return peeked;
        }

        /** Rust's ExactSizeIterator::len; for a Peekable, the peeked item counts until taken. */
        long len() {
            return left;
        }
    }

    private final Kind kind;
    private final Comparator<Object> order;
    private final Cursor a;
    private final Cursor b;
    private final Set<?> other;         // Search: the set looked in; HASH_*: the set filtered against
    private final Set<?> second;        // HASH_UNION, HASH_SYMMETRIC: the second part's filter set
    private Object answer;              // ANSWER: the one item, or NOTHING
    private Object heldA = UNSET;       // merge: the item held back from a or b
    private Object heldB = UNSET;
    private Object found = UNSET;

    private SetWalk(Kind kind, Comparator<?> order, Cursor a, Cursor b, Set<?> other, Set<?> second, Object answer) {
        this.kind = kind;
        this.order = comparing(order);
        this.a = a;
        this.b = b;
        this.other = other;
        this.second = second;
        this.answer = answer;
    }

    @SuppressWarnings("unchecked")
    private static Comparator<Object> comparing(Comparator<?> order) {
        if (order != null) return (Comparator<Object>) order;
        return (x, y) -> ((Comparable<Object>) x).compareTo(y);
    }

    private static <T> SetWalk<T> of(Kind kind, Comparator<?> order, Cursor a, Cursor b, Set<?> other, Set<?> second, Object answer) {
        return new SetWalk<>(kind, order, a, b, other, second, answer);
    }

    // ---- BTreeSet -------------------------------------------------------------------------------

    /** BTreeSet::difference (set.rs 426-459). */
    public static <T> SetWalk<T> difference(NavigableSet<T> self, NavigableSet<T> other) {
        Comparator<Object> order = comparing(self.comparator());
        if (self.isEmpty() || other.isEmpty()) return of(Kind.ITERATE, order, new Cursor(self, false, false), null, null, null, null);
        int low = order.compare(self.first(), other.last()), high = order.compare(self.last(), other.first());
        if (low > 0 || high < 0) return of(Kind.ITERATE, order, new Cursor(self, false, false), null, null, null, null);
        if (low == 0) return of(Kind.ITERATE, order, new Cursor(self, true, false), null, null, null, null);
        if (high == 0) return of(Kind.ITERATE, order, new Cursor(self, false, true), null, null, null, null);
        if (self.size() <= other.size() / 16) return of(Kind.SEARCH, order, new Cursor(self, false, false), null, other, null, null);
        return of(Kind.STITCH, order, new Cursor(self, false, false), new Cursor(other, false, false), null, null, null);
    }

    /** BTreeSet::intersection (set.rs 514-540). */
    public static <T> SetWalk<T> intersection(NavigableSet<T> self, NavigableSet<T> other) {
        Comparator<Object> order = comparing(self.comparator());
        if (self.isEmpty() || other.isEmpty()) return of(Kind.ANSWER, order, null, null, null, null, Ends.NOTHING);
        int low = order.compare(self.first(), other.last()), high = order.compare(self.last(), other.first());
        if (low > 0 || high < 0) return of(Kind.ANSWER, order, null, null, null, null, Ends.NOTHING);
        if (low == 0) return of(Kind.ANSWER, order, null, null, null, null, self.first());
        if (high == 0) return of(Kind.ANSWER, order, null, null, null, null, self.last());
        if (self.size() <= other.size() / 16) return of(Kind.INTERSECT_SEARCH, order, new Cursor(self, false, false), null, other, null, null);
        if (other.size() <= self.size() / 16) return of(Kind.INTERSECT_SEARCH, order, new Cursor(other, false, false), null, self, null, null);
        return of(Kind.INTERSECT_STITCH, order, new Cursor(self, false, false), new Cursor(other, false, false), null, null, null);
    }

    /** BTreeSet::union (set.rs 561-566). */
    public static <T> SetWalk<T> union(NavigableSet<T> self, NavigableSet<T> other) {
        return of(Kind.UNION, self.comparator(), new Cursor(self, false, false), new Cursor(other, false, false), null, null, null);
    }

    /** BTreeSet::symmetric_difference (set.rs 483-490). */
    public static <T> SetWalk<T> symmetricDifference(NavigableSet<T> self, NavigableSet<T> other) {
        return of(Kind.SYMMETRIC, self.comparator(), new Cursor(self, false, false), new Cursor(other, false, false), null, null, null);
    }

    // ---- HashSet --------------------------------------------------------------------------------

    /** HashSet::difference (hash/set.rs 651-653): self's items not in other. */
    public static <T> SetWalk<T> hashDifference(Set<T> self, Set<T> other) {
        return of(Kind.HASH_FILTER, null, new Cursor(self, false, false), null, other, null, Boolean.FALSE);
    }

    /** HashSet::intersection (hash/set.rs 713-719): the smaller set's items in the other. */
    public static <T> SetWalk<T> hashIntersection(Set<T> self, Set<T> other) {
        boolean small = self.size() <= other.size();
        return of(Kind.HASH_FILTER, null, new Cursor(small ? self : other, false, false), null, small ? other : self, null, Boolean.TRUE);
    }

    /** HashSet::union (hash/set.rs 742-748): the larger set, then the other's items not in it. */
    public static <T> SetWalk<T> hashUnion(Set<T> self, Set<T> other) {
        boolean large = self.size() >= other.size();
        Set<T> first = large ? self : other, rest = large ? other : self;
        return of(Kind.HASH_UNION, null, new Cursor(first, false, false), new Cursor(rest, false, false), null, first, null);
    }

    /** HashSet::symmetric_difference (hash/set.rs 679-684): self minus other, then other minus self. */
    public static <T> SetWalk<T> hashSymmetricDifference(Set<T> self, Set<T> other) {
        return of(Kind.HASH_SYMMETRIC, null, new Cursor(self, false, false), new Cursor(other, false, false), other, self, null);
    }

    // ---- Rust's next ----------------------------------------------------------------------------

    /** MergeIterInner::nexts (merge_iter.rs): both items, one of them held back when they differ. */
    private Object[] nexts() {
        Object x, y;
        if (heldA != UNSET) {
            x = heldA;
            heldA = UNSET;
            y = b.next();
        } else if (heldB != UNSET) {
            y = heldB;
            heldB = UNSET;
            x = a.next();
        } else {
            x = a.next();
            y = b.next();
        }
        if (x != Ends.NOTHING && y != Ends.NOTHING) {
            int c = order.compare(x, y);
            if (c < 0) {
                heldB = y;
                y = Ends.NOTHING;
            } else if (c > 0) {
                heldA = x;
                x = Ends.NOTHING;
            }
        }
        return new Object[] {x, y};
    }

    private Object step() {
        switch (kind) {
            case ITERATE:
                return a.next();
            case SEARCH:
                for (Object item = a.next(); item != Ends.NOTHING; item = a.next()) {
                    if (!other.contains(item)) return item;
                }
                return Ends.NOTHING;
            case STITCH: {
                Object mine = a.next();
                if (mine == Ends.NOTHING) return Ends.NOTHING;
                while (true) {
                    Object theirs = b.peek();
                    int c = theirs == Ends.NOTHING ? -1 : order.compare(mine, theirs);
                    if (c < 0) return mine;
                    if (c == 0) {
                        mine = a.next();
                        if (mine == Ends.NOTHING) return Ends.NOTHING;
                    }
                    b.next();
                }
            }
            case ANSWER: {
                Object item = answer;
                answer = Ends.NOTHING;
                return item;
            }
            case INTERSECT_STITCH: {
                Object x = a.next();
                if (x == Ends.NOTHING) return Ends.NOTHING;
                Object y = b.next();
                if (y == Ends.NOTHING) return Ends.NOTHING;
                while (true) {
                    int c = order.compare(x, y);
                    if (c == 0) return x;
                    if (c < 0) {
                        x = a.next();
                        if (x == Ends.NOTHING) return Ends.NOTHING;
                    } else {
                        y = b.next();
                        if (y == Ends.NOTHING) return Ends.NOTHING;
                    }
                }
            }
            case INTERSECT_SEARCH:
                for (Object item = a.next(); item != Ends.NOTHING; item = a.next()) {
                    if (other.contains(item)) return item;
                }
                return Ends.NOTHING;
            case UNION: {
                Object[] pair = nexts();
                return pair[0] != Ends.NOTHING ? pair[0] : pair[1];
            }
            case SYMMETRIC:
                while (true) {
                    Object[] pair = nexts();
                    if (pair[0] == Ends.NOTHING || pair[1] == Ends.NOTHING) return pair[0] != Ends.NOTHING ? pair[0] : pair[1];
                }
            case HASH_FILTER: {
                boolean wanted = (Boolean) answer;
                for (Object item = a.next(); item != Ends.NOTHING; item = a.next()) {
                    if (other.contains(item) == wanted) return item;
                }
                return Ends.NOTHING;
            }
            case HASH_UNION: {
                Object item = a.next();
                if (item != Ends.NOTHING) return item;
                for (item = b.next(); item != Ends.NOTHING; item = b.next()) {
                    if (!second.contains(item)) return item;
                }
                return Ends.NOTHING;
            }
            case HASH_SYMMETRIC: {
                for (Object item = a.next(); item != Ends.NOTHING; item = a.next()) {
                    if (!other.contains(item)) return item;
                }
                for (Object item = b.next(); item != Ends.NOTHING; item = b.next()) {
                    if (!second.contains(item)) return item;
                }
                return Ends.NOTHING;
            }
            default:
                throw new AssertionError(kind);
        }
    }

    // ---- Rust's size_hint -----------------------------------------------------------------------

    private long heldLen(Cursor cursor, Object held) {
        return cursor.len() + (held != UNSET && held != Ends.NOTHING ? 1 : 0);
    }

    /** The lower bound of Rust's size_hint now. */
    public long lower() {
        switch (kind) {
            case ITERATE:
                return a.len();
            case SEARCH:
                return Math.max(0, a.len() - other.size());
            case STITCH:
                return Math.max(0, a.len() - b.len());
            case ANSWER:
                return answer == Ends.NOTHING ? 0 : 1;
            case UNION:
                return Math.max(heldLen(a, heldA), heldLen(b, heldB));
            case HASH_UNION:
                return a.len();
            default:
                return 0;
        }
    }

    /** The upper bound of Rust's size_hint now; every set operation has one. */
    public long upper() {
        switch (kind) {
            case ITERATE: case SEARCH: case STITCH: case INTERSECT_SEARCH: case HASH_FILTER:
                return a.len();
            case ANSWER:
                return answer == Ends.NOTHING ? 0 : 1;
            case INTERSECT_STITCH:
                return Math.min(a.len(), b.len());
            case UNION: case SYMMETRIC:
                return heldLen(a, heldA) + heldLen(b, heldB);
            case HASH_UNION: case HASH_SYMMETRIC:
                return a.len() + b.len();
            default:
                throw new AssertionError(kind);
        }
    }

    @Override public boolean hasNext() {
        if (found == UNSET) found = step();
        return found != Ends.NOTHING;
    }

    @SuppressWarnings("unchecked")
    @Override public T next() {
        if (!hasNext()) throw new NoSuchElementException();
        Object item = found;
        found = UNSET;
        return (T) item;
    }
}
