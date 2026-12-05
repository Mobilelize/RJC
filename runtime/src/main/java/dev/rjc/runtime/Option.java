package dev.rjc.runtime;

import java.util.Objects;
import java.util.function.Function;

/** An absent or present non-null value. */
@RjcMustUse
public sealed interface Option<T> permits Option.Some, Option.None {
    @RjcMustUse
    record Some<T>(T value) implements Option<T> {
        public Some { Objects.requireNonNull(value, "value"); }
    }

    @RjcMustUse
    record None<T>() implements Option<T> {}

    static <T> Option<T> some(T value) { return new Some<>(value); }

    static <T> Option<T> none() { return new None<>(); }

    static <T> Option<T> fromNullable(T value) {
        return value == null ? none() : some(value);
    }

    default <U> Option<U> map(Function<? super T, ? extends U> mapping) {
        Objects.requireNonNull(mapping, "mapping");
        return switch (this) {
            case Some(var value) -> some(mapping.apply(value));
            case None() -> none();
        };
    }
}
