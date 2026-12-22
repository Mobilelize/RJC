package dev.rjc.runtime;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Requires that the named slice parameters of a native method have the same number of elements:
 *
 * <pre>{@code
 * ​@SameLength({"a", "b"})
 * public static long dot(SliceI32 a, SliceI32 b) {
 *     long sum = 0;
 *     for (long i = 0; i < a.len(); i++) sum += (long) a.index(i) * b.index(i);
 *     return sum;
 * }
 * }</pre>
 *
 * <p>Native code compares the lengths once when the method starts, for every caller, and a call with
 * different lengths fails there as a Rust {@code assert_eq!} does: with {@code dev.rjc.rust.Panic}.
 * After that comparison the compiler knows that an index below one length is below the others, and
 * removes their bounds checks. It is a contract that is checked, not assumed: nothing is unchecked.
 *
 * <p>Count with a {@code long}, as the length is: an {@code int} counter could wrap, so the check on the
 * first slice stays. On the JVM the annotation does nothing. The parameters are slices of primitives; the same array
 * may be passed twice, under the rule that a slice native code writes overlaps no other.
 */
@Retention(RetentionPolicy.CLASS)
@Target(ElementType.METHOD)
public @interface SameLength {
    /** The names of the parameters, at least two. */
    String[] value();
}
