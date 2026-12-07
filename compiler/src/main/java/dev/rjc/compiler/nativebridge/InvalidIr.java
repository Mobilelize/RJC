package dev.rjc.compiler.nativebridge;

import java.io.Serial;

/**
 * A native IR operation or its rendering violated an invariant. The frontend must check Java
 * source before it builds an operation, so reaching this from user code is a compiler defect
 * or a missing frontend check. It is never a signal to try another lowering.
 */
final class InvalidIr extends IllegalArgumentException {
    @Serial
    private static final long serialVersionUID = 1L;

    InvalidIr(String message) { super(message); }

    InvalidIr(String message, Throwable cause) { super(message, cause); }
}
