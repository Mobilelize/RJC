package dev.rjc.runtime;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;

/** Native integer payload with explicit scope and bounds checks from FFM. */
public final class RjcBuffer implements AutoCloseable {
    private final Arena arena;
    private final MemorySegment segment;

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
        return segment.get(ValueLayout.JAVA_INT, byteOffset);
    }

    public void writeInt(long byteOffset, int value) {
        ensureOpen();
        segment.set(ValueLayout.JAVA_INT, byteOffset, value);
    }

    public View borrow(boolean mutable) {
        ensureOpen();
        ensureAccessible(segment);
        return new View(segment, mutable);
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

    @Override
    public void close() {
        if (!isClosed()) {
            arena.close();
        }
    }

    public void closeIfOpen() {
        close();
    }

    /** JVM-managed view wrapper; owner scope controls the payload lifetime. */
    public static final class View implements AutoCloseable {
        private final MemorySegment segment;
        private final boolean mutable;
        private boolean closed;

        private View(MemorySegment segment, boolean mutable) {
            this.segment = segment;
            this.mutable = mutable;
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
        }

        @Override
        public void close() {
            ensureAccessible(segment);
            closed = true;
        }
    }
}
