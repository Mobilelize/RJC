package dev.rjc.compiler.nativebridge;

import java.io.Serial;

/** Attributed Java source that the native frontend recognized and does not accept. Carries a source location. */
final class UnsupportedJava extends IllegalArgumentException {
    @Serial
    private static final long serialVersionUID = 1L;

    UnsupportedJava(String message) { super(message); }
}
