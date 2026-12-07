package dev.rjc.runtime;

import dev.rjc.upstream.Rust;
import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.util.NoSuchElementException;

/** A thread-confined growable integer vector with explicitly closed native storage. */
@Rust(value = "alloc::vec::Vec", adapted = "the element type is fixed to i32, lengths are int, the vector is confined to "
        + "its creating thread, and close() releases the storage where Rust drops it",
        revisit = "one class per element type does not scale; replace with a generic or generated family")
public final class RjcIntVector implements AutoCloseable {
    private final Thread owner = Thread.currentThread();
    private Arena arena;
    private MemorySegment data;
    private int size;
    private int capacity;
    private boolean closed;
    private int sharedBorrows;
    private boolean mutableBorrow;

    @Rust("#new")
    public RjcIntVector() { this(0); }

    @Rust(value = "#with_capacity", adapted = "a negative capacity throws IllegalArgumentException; Rust takes usize")
    public RjcIntVector(int initialCapacity) {
        if (initialCapacity < 0) throw new IllegalArgumentException("negative capacity");
        Arena created = Arena.ofConfined();
        try {
            data = initialCapacity == 0 ? null : created.allocate(bytes(initialCapacity), Integer.BYTES);
            arena = created;
            capacity = initialCapacity;
        } catch (RuntimeException | Error failure) {
            closeAfterFailure(created, failure);
            throw failure;
        }
    }

    @Rust("#len")
    public int size() { ensureAvailable(); return size; }
    @Rust("#capacity")
    public int capacity() { ensureAvailable(); return capacity; }

    @Rust(value = "slice::get", part = "RjcIntVector", adapted = "an index out of range throws; Rust returns None")
    public int get(int index) {
        ensureAvailable();
        checkIndex(index);
        return data.getAtIndex(ValueLayout.JAVA_INT, index);
    }

    public void set(int index, int value) {
        ensureAvailable();
        checkIndex(index);
        data.setAtIndex(ValueLayout.JAVA_INT, index, value);
    }

    @Rust("#push")
    public void push(int value) {
        ensureAvailable();
        if (size == capacity) reserve(1);
        data.setAtIndex(ValueLayout.JAVA_INT, size, value);
        size++;
    }

    @Rust(value = "#pop", adapted = "an empty vector throws NoSuchElementException; Rust returns None")
    public int pop() {
        ensureAvailable();
        if (size == 0) throw new NoSuchElementException("vector is empty");
        int index = size - 1;
        int result = data.getAtIndex(ValueLayout.JAVA_INT, index);
        size = index;
        return result;
    }

    @Rust(value = "#insert", adapted = "an index out of range throws IndexOutOfBoundsException; Rust panics")
    public void insert(int index, int value) {
        ensureAvailable();
        if (index < 0 || index > size) throw new IndexOutOfBoundsException("index " + index + ", size " + size);
        if (size == capacity) reserve(1);
        int moved = size - index;
        if (moved != 0) MemorySegment.copy(data, bytes(index), data, bytes(index + 1), bytes(moved));
        data.setAtIndex(ValueLayout.JAVA_INT, index, value);
        size++;
    }

    @Rust(value = "#remove", adapted = "an index out of range throws IndexOutOfBoundsException; Rust panics")
    public int remove(int index) {
        ensureAvailable();
        checkIndex(index);
        int value = data.getAtIndex(ValueLayout.JAVA_INT, index);
        int moved = size - index - 1;
        if (moved != 0) MemorySegment.copy(data, bytes(index + 1), data, bytes(index), bytes(moved));
        size--;
        return value;
    }

    /** Reduces the logical length; requesting a longer length leaves the vector unchanged. */
    @Rust("#truncate")
    public void truncate(int length) {
        ensureAvailable();
        if (length < 0) throw new IllegalArgumentException("negative length");
        if (length < size) size = length;
    }

    @Rust("#clear")
    public void clear() { ensureAvailable(); size = 0; }

    /** Appends a range from a Java array. */
    @Rust(value = "#extend_from_slice", adapted = "the slice is a range of a Java array, copied in")
    public void extendFrom(int[] values, int offset, int length) {
        ensureAvailable();
        java.util.Objects.requireNonNull(values, "values");
        java.util.Objects.checkFromIndexSize(offset, length, values.length);
        if (length == 0) return;
        reserve(length);
        MemorySegment.copy(MemorySegment.ofArray(values), bytes(offset), data, bytes(size), bytes(length));
        size += length;
    }

    /** Copies all initialized elements into a Java array starting at {@code offset}. */
    public void copyInto(int[] destination, int offset) {
        ensureAvailable();
        java.util.Objects.requireNonNull(destination, "destination");
        java.util.Objects.checkFromIndexSize(offset, size, destination.length);
        if (size != 0) MemorySegment.copy(data, 0, MemorySegment.ofArray(destination), bytes(offset), bytes(size));
    }

    /** Reserves room for at least {@code additional} elements beyond the current size. */
    @Rust(value = "#reserve", adapted = "capacity overflow throws IllegalArgumentException; Rust panics")
    public void reserve(int additional) {
        ensureAvailable();
        if (additional < 0) throw new IllegalArgumentException("negative additional capacity");
        long required = (long) size + additional;
        if (required > Integer.MAX_VALUE) throw new IllegalArgumentException("capacity overflow");
        if (required <= capacity) return;
        int next = (int) Math.min(Integer.MAX_VALUE, Math.max(Math.max(4L, (long) capacity * 2), required));
        Arena replacement = Arena.ofConfined();
        MemorySegment replacementData;
        try {
            replacementData = replacement.allocate(bytes(next), Integer.BYTES);
            if (size != 0) MemorySegment.copy(data, 0, replacementData, 0, bytes(size));
            arena.close();
        } catch (RuntimeException | Error failure) {
            closeAfterFailure(replacement, failure);
            throw failure;
        }
        arena = replacement;
        data = replacementData;
        capacity = next;
    }

    /** Borrows the initialized half-open range [from, to); close the slice before using the vector. */
    public Slice borrow(int from, int to, boolean mutable) {
        ensureOpen();
        if (from < 0 || to < from || to > size) throw new IndexOutOfBoundsException("invalid slice range");
        if (mutableBorrow || (mutable && sharedBorrows != 0)) throw new IllegalStateException("borrow conflicts with active borrow");
        if (!mutable && sharedBorrows == Integer.MAX_VALUE) throw new IllegalStateException("too many active borrows");
        var lease = new Lease(this, mutable, 1);
        var slice = new Slice(lease, from, to - from, mutable, null);
        if (mutable) mutableBorrow = true;
        else sharedBorrows++;
        return slice;
    }

    /** Borrows two disjoint mutable ranges; both must close before the vector is usable. */
    @Rust(value = "slice::split_at_mut", adapted = "the two halves are leases that must be closed; Rust ends them by lifetime")
    public Split splitAtMutable(int middle) {
        ensureAvailable();
        if (middle < 0 || middle > size) throw new IndexOutOfBoundsException("invalid split index");
        var lease = new Lease(this, true, 2);
        var left = new Slice(lease, 0, middle, true, null);
        var right = new Slice(lease, middle, size - middle, true, null);
        var split = new Split(lease, left, right);
        mutableBorrow = true;
        return split;
    }

    private static final class Lease {
        final RjcIntVector owner;
        final boolean mutable;
        int remaining;
        Lease(RjcIntVector owner, boolean mutable, int remaining) {
            this.owner = owner; this.mutable = mutable; this.remaining = remaining;
        }
        void release() {
            if (--remaining == 0) {
                if (mutable) owner.mutableBorrow = false;
                else owner.sharedBorrows--;
            }
        }
    }

    public static final class Slice implements AutoCloseable {
        private final Lease lease;
        private final int from;
        private final int length;
        private final boolean mutable;
        private final Slice parent;
        private int sharedChildren;
        private boolean mutableChild;
        private boolean closed;
        private Slice(Lease lease, int from, int length, boolean mutable, Slice parent) {
            this.lease = lease; this.from = from; this.length = length; this.mutable = mutable; this.parent = parent;
        }
        private void checkLive() {
            lease.owner.ensureOpen();
            if (closed) throw new IllegalStateException("slice is closed");
        }
        private void checkOpen() {
            checkLive();
            if (mutableChild || sharedChildren != 0) throw new IllegalStateException("slice has active reborrows");
        }
        private void checkIndex(int index) {
            if (index < 0 || index >= length) throw new IndexOutOfBoundsException("index " + index + ", size " + length);
        }
        public int size() { checkOpen(); return length; }
        /** Borrows a range relative to this slice; the parent is suspended while children are live. */
        public Slice borrow(int from, int to, boolean mutable) {
            checkLive();
            if (from < 0 || to < from || to > length) throw new IndexOutOfBoundsException("invalid slice range");
            if (mutable && !this.mutable) throw new IllegalStateException("cannot mutably reborrow an immutable slice");
            if (mutableChild || (mutable && sharedChildren != 0)) throw new IllegalStateException("reborrow conflicts with active reborrow");
            if (!mutable && sharedChildren == Integer.MAX_VALUE) throw new IllegalStateException("too many active reborrows");
            var child = new Slice(lease, this.from + from, to - from, mutable, this);
            if (mutable) mutableChild = true;
            else sharedChildren++;
            return child;
        }
        public int get(int index) {
            checkOpen(); checkIndex(index);
            return lease.owner.data.getAtIndex(ValueLayout.JAVA_INT, (long) from + index);
        }
        public void set(int index, int value) {
            checkOpen();
            if (!mutable) throw new IllegalStateException("slice is immutable");
            checkIndex(index);
            lease.owner.data.setAtIndex(ValueLayout.JAVA_INT, (long) from + index, value);
        }
        @Override public void close() {
            lease.owner.ensureThread();
            if (!closed) {
                if (mutableChild || sharedChildren != 0) throw new IllegalStateException("slice has active reborrows");
                closed = true;
                if (parent == null) lease.release();
                else if (mutable) parent.mutableChild = false;
                else parent.sharedChildren--;
            }
        }
    }

    public static final class Split implements AutoCloseable {
        private final Lease lease;
        private final Slice left;
        private final Slice right;
        private boolean closed;
        private Split(Lease lease, Slice left, Slice right) { this.lease = lease; this.left = left; this.right = right; }
        public Slice left() { lease.owner.ensureOpen(); if (closed) throw new IllegalStateException("split is closed"); return left; }
        public Slice right() { lease.owner.ensureOpen(); if (closed) throw new IllegalStateException("split is closed"); return right; }
        @Override public void close() {
            lease.owner.ensureThread();
            if (!closed) {
                Throwable failure = null;
                try { right.close(); } catch (RuntimeException | Error e) { failure = e; }
                try { left.close(); } catch (RuntimeException | Error e) {
                    if (failure == null) failure = e;
                    else if (failure != e) failure.addSuppressed(e);
                }
                if (failure instanceof RuntimeException e) throw e;
                if (failure instanceof Error e) throw e;
                closed = true;
            }
        }
    }

    private static long bytes(int count) { return (long) count * Integer.BYTES; }

    private void checkIndex(int index) {
        if (index < 0 || index >= size) throw new IndexOutOfBoundsException("index " + index + ", size " + size);
    }

    private void ensureOpen() {
        ensureThread();
        if (closed) throw new IllegalStateException("vector is closed");
    }

    private void ensureThread() {
        if (Thread.currentThread() != owner) throw new WrongThreadException("vector is confined to its owner thread");
    }

    private void ensureAvailable() {
        ensureOpen();
        if (mutableBorrow || sharedBorrows != 0) throw new IllegalStateException("vector has active borrows");
    }

    private static void closeAfterFailure(Arena arena, Throwable failure) {
        try { arena.close(); }
        catch (RuntimeException | Error closeFailure) {
            if (failure != closeFailure) failure.addSuppressed(closeFailure);
        }
    }

    @Override public void close() {
        ensureThread();
        if (!closed) {
            if (mutableBorrow || sharedBorrows != 0) throw new IllegalStateException("vector has active borrows");
            arena.close();
            closed = true;
        }
    }
}
