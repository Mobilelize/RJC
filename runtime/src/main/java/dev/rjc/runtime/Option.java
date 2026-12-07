package dev.rjc.runtime;

import dev.rjc.upstream.Rust;
import java.util.Objects;
import java.util.function.Function;

/** An absent or present non-null value. */
@Rust(value = "core::option::Option", adapted = "the payload is a non-null Java reference; there is no niche layout")
@RjcMustUse
public sealed interface Option<T> permits Option.Some, Option.None {
    @Rust("#Some")
    @RjcMustUse
    record Some<T>(T value) implements Option<T> {
        public Some { Objects.requireNonNull(value, "value"); }
    }

    @Rust("#None")
    @RjcMustUse
    record None<T>() implements Option<T> {}

    static <T> Option<T> some(T value) { return new Some<>(value); }

    static <T> Option<T> none() { return new None<>(); }

    static <T> Option<T> fromNullable(T value) {
        return value == null ? none() : some(value);
    }

    @Rust("#map")
    default <U> Option<U> map(Function<? super T, ? extends U> mapping) {
        Objects.requireNonNull(mapping, "mapping");
        return switch (this) {
            case Some(var value) -> some(mapping.apply(value));
            case None() -> none();
        };
    }
}
