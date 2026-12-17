package dev.rjc.runtime.support.process;

import dev.rjc.runtime.support.PathParts;
import dev.rjc.rust.Panic;
import dev.rjc.rust.core.result.Result;
import dev.rjc.rust.primitive.slice.SliceMutU8;
import dev.rjc.rust.primitive.slice.SliceU8;
import dev.rjc.rust.std.io.IoError;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/** This program's end of a pipe to a child. Java's stream for writing has a buffer, which Rust's has not: every write goes out at once. Not a Rust item. */
public final class ChildEnd {
    private static final int PIECE = 1 << 16;

    private final InputStream in;
    private final OutputStream out;
    private volatile boolean closed;

    ChildEnd(InputStream in, OutputStream out) {
        this.in = in;
        this.out = out;
    }

    private void open() {
        if (closed) throw new Panic("this end of a pipe was dropped");
    }

    /** {@code Read::read}; zero is the end. */
    public Result<Long, IoError> read(SliceMutU8 buf) {
        open();
        if (buf.length == 0) return Result.ok(0L);
        try {
            return Result.ok((long) Math.max(in.read(buf.data, buf.offset, Math.min(buf.length, PIECE)), 0));
        } catch (IOException thrown) {
            return Result.err(IoError.other(String.valueOf(thrown.getMessage())));
        }
    }

    /** {@code Write::write}. */
    public Result<Long, IoError> write(SliceU8 buf) {
        open();
        if (buf.length == 0) return Result.ok(0L);
        try {
            out.write(buf.data, buf.offset, buf.length);
            out.flush();
            return Result.ok((long) buf.length);
        } catch (IOException thrown) {
            // The one error of a pipe: nobody reads it any more.
            String text = String.valueOf(thrown.getMessage());
            return Result.err(IoError.fromRawOsError(!PathParts.WINDOWS ? 32 : text.contains("has been ended") ? 109 : 232));
        }
    }

    /** The end of this end: the child reads the end, or fails to write. */
    public void close() {
        if (closed) return;
        closed = true;
        try {
            if (in != null) in.close();
            else out.close();
        } catch (IOException lost) {
            // As in Rust, which has nobody to tell when a pipe is dropped.
        }
    }
}
