package dev.rjc.runtime.support;

import java.util.Comparator;
import java.util.Iterator;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.function.Function;
import java.util.function.IntFunction;
import java.util.function.LongSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * The two ends of a finite sequence that a collection iterator takes items from: the front end for
 * {@code next}, the back end for {@code next_back}. Every iterator class of the generated
 * collections (VecDeque, BinaryHeap, BTreeSet, BTreeMap, HashSet, HashMap) holds one, so the rule
 * for where the ends meet is written once. Not a Rust item.
 *
 * <p>The ends meet in one of two ways. A counted sequence knows how many items are left, which is
 * also what Rust's {@code ExactSizeIterator::len} answers. A sequence of distinct items that does
 * not know its length (a {@code BTreeMap} range) is exhausted when one end reaches the item the
 * other end took last. A sequence without a back end is walked from the front only.
 *
 * <p>An iterator is made while its collection is borrowed in Rust, so the collection does not change
 * while the iterator is in use; the ends read the collection directly.
 *
 * @param <T> the item type
 */
public final class Ends<T> {
    /** What {@link #front} and {@link #back} return when the sequence is exhausted. */
    public static final Object NOTHING = new Object();
    /** An end that has not read its next item yet: items are read only when Rust's next would read them. */
    private static final Object UNREAD = new Object();

    private Iterator<? extends T> front;
    private Iterator<? extends T> back;
    private long remaining;             // -1: not counted
    private LongSupplier size;          // the collection's own count, for a popped sequence
    private Object frontTaken = NOTHING;
    private Object backTaken = NOTHING;
    private boolean done;
    private ItemOrder order = ItemOrder.JAVA;

    /**
     * The same ends, whose collection orders its elements (or keys) by this order: a collection of unsigned integers
     * makes its ends with {@link ItemOrder#UNSIGNED}. The iterator over the ends gives it to the comparing functions.
     */
    public static <T> Ends<T> ordered(ItemOrder order, Ends<T> ends) {
        ends.order = order;
        return ends;
    }

    /**
     * The same items again, for a clone of the iterator. What is left is read into an array that both then walk: the
     * collection does not change while its iterator is in use, so reading ahead is not seen. {@code value} makes the copy's
     * item: the item itself for an iterator that borrows its collection, a clone for one that owns the items.
     */
    @SuppressWarnings("unchecked")
    public Ends<T> copy(Function<T, T> value) {
        var items = new java.util.ArrayList<T>();
        for (Object item = front(); item != NOTHING; item = front()) items.add((T) item);
        var copied = new java.util.ArrayList<T>();
        for (T item : items) copied.add(value.apply(item));
        Ends<T> same = indexed(items::get, 0, items.size());
        front = same.front;
        back = same.back;
        remaining = items.size();
        size = null;
        done = false;
        return ordered(order, indexed(copied::get, 0, copied.size()));
    }

    /** The order of the collection's elements or keys. */
    public ItemOrder order() {
        return order;
    }

    private Ends(Iterator<? extends T> front, Iterator<? extends T> back, long remaining) {
        this.front = front;
        this.back = back;
        this.remaining = remaining;
    }

    /** A sequence of {@code count} items; {@code back} may be null for a sequence walked from the front only. */
    public static <T> Ends<T> counted(Iterator<? extends T> front, Iterator<? extends T> back, long count) {
        return new Ends<>(front, back, count);
    }

    /**
     * The items of a collection that each end takes out of it (Rust's vec_deque::IntoIter pops its
     * deque): the collection's own count says how many are left, so the collection can be taken
     * back, or emptied, while the sequence is in use.
     */
    public static <T> Ends<T> popping(Supplier<? extends T> front, Supplier<? extends T> back, LongSupplier size) {
        var ends = new Ends<T>(supplied(front), supplied(back), 0);
        ends.size = size;
        return ends;
    }

    private static <T> Iterator<T> supplied(Supplier<? extends T> next) {
        return new Iterator<T>() {
            @Override public boolean hasNext() {
                return true;
            }

            @Override public T next() {
                return next.get();
            }
        };
    }

    /** A sequence of distinct items whose ends meet where one reaches the last item the other took. */
    public static <T> Ends<T> meeting(Iterator<? extends T> front, Iterator<? extends T> back) {
        return new Ends<>(front, back, -1);
    }

    /**
     * A meeting sequence whose items are compared before {@code f} turns them into what the
     * iterator gives: the map entries of a range, given out as places that are never equal.
     */
    public static <F, T> Ends<T> meeting(Iterator<? extends F> front, Iterator<? extends F> back, Function<? super F, ? extends T> f) {
        Ends<F> raw = meeting(front, back);
        return new Ends<>(new Iterator<T>() {
            private Object next = UNREAD;

            @Override public boolean hasNext() {
                if (next == UNREAD) next = raw.front();
                return next != NOTHING;
            }

            @SuppressWarnings("unchecked")
            @Override public T next() {
                if (!hasNext()) throw new java.util.NoSuchElementException();
                T item = f.apply((F) next);
                next = UNREAD;
                return item;
            }
        }, new Iterator<T>() {
            private Object next = UNREAD;

            @Override public boolean hasNext() {
                if (next == UNREAD) next = raw.back();
                return next != NOTHING;
            }

            @SuppressWarnings("unchecked")
            @Override public T next() {
                if (!hasNext()) throw new java.util.NoSuchElementException();
                T item = f.apply((F) next);
                next = UNREAD;
                return item;
            }
        }, -1);
    }

    /** A sequence walked from the front only, of unknown length. */
    public static <T> Ends<T> forward(Iterator<? extends T> front) {
        return new Ends<>(front, null, -1);
    }

    /** The items {@code at(from)}, ..., {@code at(to - 1)}. */
    public static <T> Ends<T> indexed(IntFunction<? extends T> at, int from, int to) {
        return counted(new Iterator<T>() {
            private int next = from;

            @Override public boolean hasNext() {
                return next < to;
            }

            @Override public T next() {
                return at.apply(next++);
            }
        }, new Iterator<T>() {
            private int next = to;

            @Override public boolean hasNext() {
                return next > from;
            }

            @Override public T next() {
                return at.apply(--next);
            }
        }, to - from);
    }

    /** The items of an array, which the caller no longer changes. */
    public static <T> Ends<T> of(T[] items) {
        return indexed(index -> items[index], 0, items.length);
    }

    /** Every item of {@code items} passed through {@code f}. */
    public static <F, T> Iterator<T> mapped(Iterator<F> items, Function<? super F, ? extends T> f) {
        return new Iterator<T>() {
            @Override public boolean hasNext() {
                return items.hasNext();
            }

            @Override public T next() {
                return f.apply(items.next());
            }
        };
    }

    /**
     * The items of a collection that {@code pick} accepts, removed from the collection as they are
     * reached: the walk of Rust's {@code extract_if} on BTreeSet, BTreeMap, HashSet and HashMap. It
     * is lazy as Rust's is. An item is tested only when the next item is asked for, and items not
     * reached stay in the collection. Rust's {@code ExtractIf} of those collections has no
     * {@code Drop}, so an iterator dropped early leaves the same collection. The walk ends at the
     * first item {@code stop} accepts, which stays. {@code item} gives what the iterator returns
     * and runs before the removal. {@code removed} runs after each removal.
     */
    public static <F, T> Iterator<T> extracting(Iterator<? extends F> items, Predicate<? super F> stop, Predicate<? super F> pick,
                                                Function<? super F, ? extends T> item, Runnable removed) {
        return new Iterator<T>() {
            private Object found = NOTHING;
            private boolean stopped;

            @Override public boolean hasNext() {
                while (found == NOTHING && !stopped && items.hasNext()) {
                    F next = items.next();
                    if (stop.test(next)) {
                        stopped = true;
                    } else if (pick.test(next)) {
                        found = item.apply(next);
                        items.remove();
                        removed.run();
                    }
                }
                return found != NOTHING;
            }

            @SuppressWarnings("unchecked")
            @Override public T next() {
                if (!hasNext()) throw new NoSuchElementException();
                Object taken = found;
                found = NOTHING;
                return (T) taken;
            }
        };
    }

    /**
     * Two ascending sequences of distinct items merged in ascending order. An item only in
     * {@code a}, only in {@code b}, or in both is kept when the matching flag says so: union keeps
     * all three, intersection only the shared ones, difference those only in {@code a}, symmetric
     * difference those in one of the two. A shared item is taken from {@code a}.
     */
    public static <T> Iterator<T> merged(Iterator<? extends T> a, Iterator<? extends T> b, Comparator<? super T> order,
                                         boolean onlyA, boolean onlyB, boolean both) {
        return new Iterator<T>() {
            private Object left = take(a);
            private Object right = take(b);
            private Object next = advance();

            private Object take(Iterator<? extends T> items) {
                return items.hasNext() ? items.next() : NOTHING;
            }

            @SuppressWarnings("unchecked")
            private Object advance() {
                while (left != NOTHING || right != NOTHING) {
                    int c = left == NOTHING ? 1 : right == NOTHING ? -1 : order.compare((T) left, (T) right);
                    Object item;
                    boolean keep;
                    if (c < 0) {
                        item = left;
                        keep = onlyA;
                        left = take(a);
                    } else if (c > 0) {
                        item = right;
                        keep = onlyB;
                        right = take(b);
                    } else {
                        item = left;
                        keep = both;
                        left = take(a);
                        right = take(b);
                    }
                    if (keep) return item;
                    if (!onlyB && left == NOTHING) break;   // only items of a are kept, and a is done
                }
                return NOTHING;
            }

            @Override public boolean hasNext() {
                return next != NOTHING;
            }

            @SuppressWarnings("unchecked")
            @Override public T next() {
                if (next == NOTHING) throw new NoSuchElementException();
                Object item = next;
                next = advance();
                return (T) item;
            }
        };
    }

    /** The next item from the front, or {@link #NOTHING}. */
    public Object front() {
        return take(front, true);
    }

    /**
     * Gives the items from the front to the step until it answers false; true if they ended. An item is taken before the step sees it,
     * as with {@link #front}.
     */
    @SuppressWarnings("unchecked")
    public boolean each(Predicate<? super T> step) {
        if (size == null && remaining >= 0) {
            Iterator<? extends T> items = front;
            while (remaining > 0) {
                remaining--;
                if (!step.test(items.next())) return false;
            }
            return true;
        }
        for (Object item = front(); item != NOTHING; item = front()) {
            if (!step.test((T) item)) return false;
        }
        return true;
    }

    /** The next item from the back, or {@link #NOTHING}. */
    public Object back() {
        if (back == null) throw new IllegalStateException("this sequence has no back end");
        return take(back, false);
    }

    private Object take(Iterator<? extends T> end, boolean fromFront) {
        if (size != null) return size.getAsLong() == 0 ? NOTHING : end.next();
        if (remaining >= 0) {
            if (remaining == 0) return NOTHING;
            remaining--;
            return end.next();
        }
        if (done || !end.hasNext()) {
            done = true;
            return NOTHING;
        }
        T item = end.next();
        if (back != null && Objects.equals(item, fromFront ? backTaken : frontTaken)) {
            done = true;
            return NOTHING;
        }
        if (fromFront) frontTaken = item;
        else backTaken = item;
        return item;
    }

    /** How many items are left: Rust's {@code ExactSizeIterator::len}. Only a counted sequence knows. */
    public long remaining() {
        if (size != null) return size.getAsLong();
        if (remaining < 0) throw new IllegalStateException("this sequence is not counted");
        return remaining;
    }
}
