package dev.rjc.runtime;

import dev.rjc.rust.core.ops.ControlFlow;
import dev.rjc.rust.core.option.Option;
import dev.rjc.rust.core.result.Result;

/**
 * What Rust's unstable {@code core::ops::Try} says of {@code Option}, {@code Result} and
 * {@code ControlFlow}: a value that lets a computation go on with an output of type B ({@code Some},
 * {@code Ok}, {@code Continue}) or stops it ({@code None}, {@code Err}, {@code Break}).
 * {@code try_fold} and its relatives take a function that returns one. Only those three types
 * implement it. Not a stable Rust item.
 *
 * @param <B> Rust's {@code Output}
 */
public interface Try<B> {
    /** Rust's {@code Try::branch}: the output to go on with, or None where the value stops the computation. */
    @SuppressWarnings("unchecked")
    static <B> Option<B> output(Try<B> value) {
        if (value instanceof Option) return (Option<B>) value;
        if (value instanceof ControlFlow) return ((ControlFlow<?, B>) value).continueValue();
        return ((Result<B, ?>) value).ok();
    }
}
