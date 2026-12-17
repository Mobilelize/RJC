package dev.rjc.runtime.support.process;

import dev.rjc.runtime.support.Counted;
import dev.rjc.rust.core.result.Result;
import dev.rjc.rust.std.fs.File;
import dev.rjc.rust.std.io.ErrorKind;
import dev.rjc.rust.std.io.IoError;

/**
 * What a child has for one of its three streams: what is behind a {@code Stdio}. Rust gives the child the handle of a file or a pipe. Java can do so
 * by the path of a file alone, where the child would start at its beginning: here a thread carries the bytes ({@link Relay}).
 *
 * <p>A file serves every child of a Command. A pipe goes to the first, so that its end comes with the end of that child. Not a Rust item.
 */
public final class StreamSource {
    public static final StreamSource INHERIT = new StreamSource(null), NULL = new StreamSource(null), PIPED = new StreamSource(null),
            OUT = new StreamSource(null), ERR = new StreamSource(null);

    private final Object value;          // a reader or writer of std::io, or null
    private int uses = 1;
    private boolean given;               // a pipe that a child has

    private StreamSource(Object value) {
        this.value = value;
    }

    /** A file or one end of a pipe. */
    public static StreamSource of(Object value) {
        return new StreamSource(java.util.Objects.requireNonNull(value));
    }

    Object value() {
        return value;
    }

    /** The error of a pipe that a child has already, or null. */
    synchronized Result<?, IoError> refused() {
        return given ? Result.err(IoError.simple(ErrorKind.Unsupported, "the JVM gives a pipe to one child alone")) : null;
    }

    /** A child has it now. */
    synchronized void started() {
        if (value instanceof File) uses++;
        else given = value != null;
    }

    /** The child, or the {@code Stdio}, has it no longer. */
    synchronized void done() {
        if (value != null && --uses == 0) Counted.drop(value);
    }

    /** The end of a {@code Stdio} or of its Command. */
    public synchronized void dropped() {
        if (!given) done();
    }
}
