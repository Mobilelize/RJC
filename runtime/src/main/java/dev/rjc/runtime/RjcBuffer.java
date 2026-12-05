package dev.rjc.runtime;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;

/** Native integer payload with explicit scope and bounds checks from FFM. */
public final class RjcBuffer implements AutoCloseable {
    private final Arena arena;
    private final MemorySegment segment;
    private int sharedBorrows;
    private boolean mutableBorrow;

    public RjcBuffer(long byteSize) {
        if (byteSize < Integer.BYTES || byteSize % Integer.BYTES != 0) {
            throw new IllegalArgumentException("size must be a positive multiple of 4");
        }
        Arena created = Arena.ofConfined();
        MemorySegment allocated;
        try {
            allocated = created.allocate(byteSize, Integer.BYTES);
            allocated.fill((byte) 0);
        } catch (RuntimeException | Error failure) {
            try {
                created.close();
            } catch (RuntimeException | Error closeFailure) {
                failure.addSuppressed(closeFailure);
            }
            throw failure;
        }
        this.arena = created;
        this.segment = allocated;
    }

    public int readInt(long byteOffset) {
        ensureOpen();
        ensureUnborrowed();
        return segment.get(ValueLayout.JAVA_INT, byteOffset);
    }

    public void writeInt(long byteOffset, int value) {
        ensureOpen();
        ensureUnborrowed();
        segment.set(ValueLayout.JAVA_INT, byteOffset, value);
    }

    public View borrow(boolean mutable) {
        ensureOpen();
        ensureAccessible(segment);
        if (mutableBorrow || (mutable && sharedBorrows != 0)) {
            throw new IllegalStateException("borrow conflicts with active borrow");
        }
        if (!mutable && sharedBorrows == Integer.MAX_VALUE) {
            throw new IllegalStateException("too many active borrows");
        }
        View view = new View(this, mutable);
        if (mutable) mutableBorrow = true;
        else sharedBorrows++;
        return view;
    }

    private static void ensureAccessible(MemorySegment segment) {
        if (!segment.isAccessibleBy(Thread.currentThread())) {
            throw new WrongThreadException("buffer is confined to its owner thread");
        }
    }

    public boolean isClosed() {
        return !arena.scope().isAlive();
    }

    private void ensureOpen() {
        if (isClosed()) {
            throw new IllegalStateException("buffer is closed");
        }
    }

    private void ensureUnborrowed() {
        ensureAccessible(segment);
        if (mutableBorrow || sharedBorrows != 0) {
            throw new IllegalStateException("buffer has active borrows");
        }
    }

    @Override
    public void close() {
        if (!isClosed()) {
            ensureUnborrowed();
            arena.close();
        }
    }

    public void closeIfOpen() {
        close();
    }

    /** JVM-managed view wrapper; owner scope controls the payload lifetime. */
    public static final class View implements AutoCloseable {
        private final MemorySegment segment;
        private final RjcBuffer owner;
        private final boolean mutable;
        private final View parent;
        private int sharedChildren;
        private boolean mutableChild;
        private boolean closed;

        private View(RjcBuffer owner, boolean mutable) {
            this(owner, mutable, null);
        }

        private View(RjcBuffer owner, boolean mutable, View parent) {
            this.owner = owner;
            this.segment = owner.segment;
            this.mutable = mutable;
            this.parent = parent;
        }

        /** Creates a nested view; the parent cannot be accessed or closed while children are live. */
        public View borrow(boolean mutable) {
            ensureAccessible(segment);
            if (closed) throw new IllegalStateException("borrow is closed");
            if (mutable && !this.mutable) throw new IllegalStateException("cannot mutably reborrow an immutable view");
            if (mutableChild || (mutable && sharedChildren != 0))
                throw new IllegalStateException("reborrow conflicts with active reborrow");
            if (!mutable && sharedChildren == Integer.MAX_VALUE)
                throw new IllegalStateException("too many active reborrows");
            View child = new View(owner, mutable, this);
            if (mutable) mutableChild = true;
            else sharedChildren++;
            return child;
        }

        public int readInt(long byteOffset) {
            ensureOpen();
            return segment.get(ValueLayout.JAVA_INT, byteOffset);
        }

        public void writeInt(long byteOffset, int value) {
            ensureOpen();
            if (!mutable) {
                throw new IllegalStateException("immutable view");
            }
            segment.set(ValueLayout.JAVA_INT, byteOffset, value);
        }

        private void ensureOpen() {
            ensureAccessible(segment);
            if (closed) {
                throw new IllegalStateException("borrow is closed");
            }
            if (mutableChild || sharedChildren != 0) {
                throw new IllegalStateException("view has active reborrows");
            }
        }

        @Override
        public void close() {
            ensureAccessible(segment);
            if (!closed) {
                if (mutableChild || sharedChildren != 0) {
                    throw new IllegalStateException("view has active reborrows");
                }
                closed = true;
                if (parent != null) {
                    if (mutable) parent.mutableChild = false;
                    else parent.sharedChildren--;
                } else if (mutable) owner.mutableBorrow = false;
                else owner.sharedBorrows--;
            }
        }
    }
}
