package dev.rjc.runtime;

/** Explicit, thread-confined, dynamically checked ownership of a native buffer. */
public final class RjcOwnedBuffer implements AutoCloseable {
    private final Thread ownerThread;
    private RjcBuffer buffer;
    private int views;

    public RjcOwnedBuffer(long byteSize) {
        ownerThread = Thread.currentThread();
        buffer = new RjcBuffer(byteSize);
    }

    private RjcOwnedBuffer(Thread ownerThread, RjcBuffer buffer) {
        this.ownerThread = ownerThread;
        this.buffer = buffer;
    }

    private void checkThread() {
        if (ownerThread != Thread.currentThread()) throw new WrongThreadException("buffer is confined to its owner thread");
    }

    private RjcBuffer live() {
        checkThread();
        if (buffer == null) throw new IllegalStateException("buffer ownership was moved or closed");
        return buffer;
    }

    /** Transfer ownership to a new handle, invalidating this handle and all its aliases. */
    public RjcOwnedBuffer move() {
        RjcBuffer current = live();
        if (views != 0) throw new IllegalStateException("cannot move with live borrows");
        RjcOwnedBuffer destination = new RjcOwnedBuffer(ownerThread, current);
        buffer = null;
        return destination;
    }

    public int readInt(long byteOffset) { return live().readInt(byteOffset); }
    public void writeInt(long byteOffset, int value) { live().writeInt(byteOffset, value); }

    /**
     * Consume an unborrowed owner on its owning thread, returning its final integer.
     * A read failure still closes the owner. A failed ownership precondition leaves it intact.
     */
    @RjcRuntimeContract("rjc.owned-buffer.read-int-and-close.v1")
    public static int readIntAndClose(RjcOwnedBuffer source, long byteOffset) {
        source.live();
        if (source.views != 0) throw new IllegalStateException("cannot consume with live borrows");
        try (source) {
            return source.readInt(byteOffset);
        }
    }

    /** Create a shared or exclusive view. Close it before moving or closing the owner. */
    public View borrow(boolean mutable) {
        RjcBuffer current = live();
        if (views == Integer.MAX_VALUE) throw new IllegalStateException("too many active borrows");
        return wrap(current.borrow(mutable));
    }

    private View wrap(RjcBuffer.View borrowed) {
        try {
            View view = new View(this, borrowed);
            views++;
            return view;
        } catch (RuntimeException | Error failure) {
            try { borrowed.close(); } catch (RuntimeException | Error closeFailure) { failure.addSuppressed(closeFailure); }
            throw failure;
        }
    }

    @RjcRuntimeContract("rjc.owned-buffer.close.valid.v1")
    @Override public void close() {
        checkThread();
        if (buffer == null) return;
        if (views != 0) throw new IllegalStateException("cannot close with live borrows");
        buffer.close();
        buffer = null;
    }

    public static final class View implements AutoCloseable {
        private final RjcOwnedBuffer owner;
        private final RjcBuffer.View borrowed;
        private boolean closed;

        private View(RjcOwnedBuffer owner, RjcBuffer.View borrowed) {
            this.owner = owner;
            this.borrowed = borrowed;
        }

        public int readInt(long byteOffset) { return borrowed.readInt(byteOffset); }
        public void writeInt(long byteOffset, int value) { borrowed.writeInt(byteOffset, value); }

        /** Reborrow this view; it remains suspended until all child views close. */
        public View borrow(boolean mutable) {
            owner.checkThread();
            if (owner.views == Integer.MAX_VALUE) throw new IllegalStateException("too many active borrows");
            return owner.wrap(borrowed.borrow(mutable));
        }

        @RjcRuntimeContract("rjc.owned-buffer-view.close.valid.v1")
        @Override public void close() {
            owner.checkThread();
            if (closed) return;
            borrowed.close();
            closed = true;
            owner.views--;
        }
    }
}
