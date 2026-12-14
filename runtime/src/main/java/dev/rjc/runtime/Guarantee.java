package dev.rjc.runtime;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Requires properties of native code. The compiler proves each property for the method and for
 * everything the method calls, or the build fails. An annotation on a class or package applies to
 * every native method in it; annotations accumulate, and an inner one cannot relax an outer one.
 *
 * <p>A {@code package-info.java} beside a native source is read for this. Its guarantee is for the
 * native methods of that package, not for the package's JVM code or for packages below it.
 *
 * <p>The proof covers the body of the native method as rustc compiles it, before optimization. It
 * does not cover the crossing from the JVM: argument conversion, and the copy of a long array.
 * A method that runs on the JVM ({@link Jvm}) cannot carry a guarantee.
 */
@Retention(RetentionPolicy.CLASS)
@Target({ElementType.PACKAGE, ElementType.TYPE, ElementType.METHOD, ElementType.CONSTRUCTOR})
public @interface Guarantee {
    /** The required properties. */
    Property[] value() default {};

    /** Sets of properties required together. */
    Profile[] profile() default {};

    Mode mode() default Mode.STRICT;

    /**
     * A property holds when no path of the code has the operation. A path that ends in an exception
     * counts as such only for {@link #NO_EXCEPTIONS}: making a Java exception allocates, so require
     * that property too when the failing path must also be free of it.
     */
    enum Property {
        /** Nothing is allocated on the native heap. Native code never allocates on the JVM heap. */
        NO_ALLOCATION,
        /** Nothing is freed, including by a value that goes out of scope. */
        NO_FREE,
        /** No call cycle, also inside the Rust library: its sort is recursive. */
        NO_RECURSION,
        /** No exception: no Rust panic, checked division, checked index or failed allocation. */
        NO_EXCEPTIONS,
        /** No atomic operation. */
        NO_ATOMICS,
        /** No lock is taken. An atomic operation leaves this unproven, because a lock is made of them. */
        NO_LOCKING,
        /** Nothing that can wait for another thread or the system. An atomic operation leaves this unproven. */
        NO_BLOCKING,
        /** No input or output, including the system's random numbers and clock. */
        NO_IO,
        /** No call through a pointer. Every target is known. */
        NO_INDIRECT_CALLS,
        /**
         * The number of steps of every loop is known when the loop starts. It may depend on an
         * argument, as in {@code i < length}. {@code i <= last} is refused: it never ends when last
         * is the largest value of its type.
         */
        NO_UNBOUNDED_LOOPS
    }

    /** Named sets of properties. */
    enum Profile {
        /**
         * A short call that may hold off the garbage collector: every property except
         * {@link Property#NO_ATOMICS}, no copy of variable length, and a bounded number of
         * instructions. A method of primitives that fulfils it is called without the JVM's thread
         * transition on the foreign-function boundary.
         */
        NATIVE_CRITICAL,
        /** No allocation, free, recursion, lock, wait, input or output, and no unbounded loop. Not a deadline. */
        REALTIME,
        /** No allocation, recursion, wait or indirect call. */
        HOT_PATH
    }

    /** What a property that is violated or not proven does. */
    enum Mode {
        /** It fails the build. */
        STRICT,
        /** It is reported as a warning. */
        WARN,
        /** Every property is examined and written to the report in the JAR. Nothing fails. */
        INFER
    }
}
