package dev.rjc.runtime.support;

import dev.rjc.rust.core.result.Result;
import dev.rjc.rust.primitive.slice.SliceMutU8;
import dev.rjc.rust.primitive.slice.SliceU8;
import dev.rjc.rust.std.io.IoError;

/**
 * What stands between the two ends of a pipe: a queue of bytes in the memory of this process. Rust asks the system for a
 * pipe, which another process may hold too; here both ends belong to this program. Not a Rust item.
 */
public final class PipeBuffer {
    private static final int SIZE = 64 * 1024;      // as a pipe of Linux; the size of one of Windows is the system's choice

    private final byte[] bytes = new byte[SIZE];
    private int start, length, readers = 1, writers = 1;

    /** One more end. */
    public synchronized void cloned(boolean reader) {
        if (reader) readers++;
        else writers++;
    }

    /** One end fewer: without writers a read ends, without readers a write fails. */
    public synchronized void dropped(boolean reader) {
        if (reader) readers--;
        else writers--;
        notifyAll();
    }

    private void await() {
        try {
            wait();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("the thread was interrupted while it waited for a pipe", interrupted);
        }
    }

    /** Waits for bytes; zero is the end. */
    public synchronized Result<Long, IoError> read(SliceMutU8 buf) {
        if (buf.length == 0) return Result.ok(0L);
        while (length == 0 && writers > 0) await();
        int count = Math.min(length, buf.length), first = Math.min(count, SIZE - start);
        System.arraycopy(bytes, start, buf.data, buf.offset, first);
        System.arraycopy(bytes, 0, buf.data, buf.offset + first, count - first);
        start = (start + count) % SIZE;
        length -= count;
        notifyAll();
        return Result.ok((long) count);
    }

    /** Waits until every byte has its place, as a pipe that blocks does. */
    public synchronized Result<Long, IoError> write(SliceU8 buf) {
        int done = 0;
        while (done < buf.length) {
            while (length == SIZE && readers > 0) await();
            if (readers == 0) return Result.err(IoError.fromRawOsError(PathParts.WINDOWS ? 232 : 32));
            int end = (start + length) % SIZE, count = Math.min(Math.min(SIZE - length, buf.length - done), SIZE - end);
            System.arraycopy(buf.data, buf.offset + done, bytes, end, count);
            length += count;
            done += count;
            notifyAll();
        }
        return Result.ok((long) done);
    }
}
