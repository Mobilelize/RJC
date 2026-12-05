package dev.rjc.runtime;

import java.util.Objects;
import java.util.function.Function;

/** A success or recoverable error, with ordinary Java representations at JVM boundaries. */
@RjcMustUse
public sealed interface Result<T, E> permits Result.Ok, Result.Err {
    @RjcMustUse
    record Ok<T, E>(T value) implements Result<T, E> {
        public Ok { Objects.requireNonNull(value, "value"); }
    }

    @RjcMustUse
    record Err<T, E>(E error) implements Result<T, E> {
        public Err { Objects.requireNonNull(error, "error"); }
    }

    static <T, E> Result<T, E> ok(T value) { return new Ok<>(value); }

    static <T, E> Result<T, E> err(E error) { return new Err<>(error); }

    default <U> Result<U, E> map(Function<? super T, ? extends U> mapping) {
        Objects.requireNonNull(mapping, "mapping");
        return switch (this) {
            case Ok(var value) -> ok(mapping.apply(value));
            case Err(var error) -> err(error);
        };
    }

    default <F> Result<T, F> mapError(Function<? super E, ? extends F> mapping) {
        Objects.requireNonNull(mapping, "mapping");
        return switch (this) {
            case Ok(var value) -> ok(value);
            case Err(var error) -> err(mapping.apply(error));
        };
    }
}
