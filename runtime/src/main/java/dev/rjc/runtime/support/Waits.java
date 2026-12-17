package dev.rjc.runtime.support;

import dev.rjc.rust.core.time.Duration;

/** What the classes that make a thread wait share. Not a Rust item. */
public final class Waits {
    private Waits() {}

    /** The nanoseconds of a duration, at most the 292 years that a long holds. */
    public static long nanos(Duration duration) {
        long seconds = duration.asSecs();
        return Long.compareUnsigned(seconds, 9_000_000_000L) > 0 ? Long.MAX_VALUE : seconds * 1_000_000_000L + duration.subsecNanos();
    }
}
