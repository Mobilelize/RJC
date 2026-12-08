package dev.rjc.runtime;

import dev.rjc.rust.core.result.Result;
import java.util.Objects;

/** A primitive integer success or a recoverable error. */
@RjcMustUse
public sealed interface IntResult<E> permits IntResult.Ok, IntResult.Err {
    @RjcMustUse
    record Ok<E>(int value) implements IntResult<E> {}

    @RjcMustUse
    record Err<E>(E error) implements IntResult<E> {
        public Err { Objects.requireNonNull(error, "error"); }
    }

    static <E> IntResult<E> ok(int value) { return new Ok<>(value); }

    static <E> IntResult<E> err(E error) { return new Err<>(error); }

    /** Adapts to an existing Java boundary using the generic outcome type. */
    default Result<Integer, E> boxed() {
        // Written without record patterns: this class is compiled for Java 17.
        if (this instanceof Ok<E> ok) return Result.ok(ok.value());
        return Result.err(((Err<E>) this).error());
    }
}
