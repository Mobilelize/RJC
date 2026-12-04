package dev.rjc.runtime;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;

/** Native integer payload with explicit scope and bounds checks from FFM. */
public final class RjcBuffer implements AutoCloseable {
    private final Arena arena;
    private final MemorySegment segment;
    private boolean closed;

    public RjcBuffer(long byteSize) {
        if (byteSize < Integer.BYTES || byteSize % Integer.BYTES != 0) {
            throw new IllegalArgumentException("size must be a positive multiple of 4");
        }
        this.arena = Arena.ofConfined();
        this.segment = arena.allocate(byteSize, Integer.BYTES);
        this.segment.fill((byte) 0);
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
        return new View(segment, mutable);
    }

    public boolean isClosed() {
        return closed;
    }

    private void ensureOpen() {
        if (closed) {
            throw new IllegalStateException("buffer is closed");
        }
    }

    @Override
    public void close() {
        if (!closed) {
            closed = true;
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
            if (closed) {
                throw new IllegalStateException("borrow is closed");
            }
        }

        @Override
        public void close() {
            closed = true;
        }
    }
}
