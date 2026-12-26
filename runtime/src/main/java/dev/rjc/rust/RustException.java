package dev.rjc.rust;

import java.io.Serial;

/** A function of a Rust file gave {@code Err}: the message is the text of the error ({@code Display}). A panic is a {@link Panic}. */
public final class RustException extends RuntimeException {
    @Serial private static final long serialVersionUID = 1L;

    public RustException(String message) {
        super(message);
    }
}
