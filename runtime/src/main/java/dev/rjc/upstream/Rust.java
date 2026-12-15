package dev.rjc.upstream;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * The Rust item or items that this class, method, constructor or field provides in Java.
 *
 * <p>Each value is an item id exactly as in the snapshot under {@code definitions/rust-snapshot}:
 * the public path of the item, for example {@code "alloc::vec::Vec"} on a class and
 * {@code "alloc::vec::Vec::push"} on a method. Inside a class that carries this annotation a
 * member may write {@code "#push"}: the text after {@code #} is appended to the first value of
 * the nearest enclosing annotated class. A member that covers several Rust items lists them all.
 * A class lists its Rust type first and then the trait implementations of that type it provides,
 * by their snapshot ids, for example
 * {@code "impl core::iter::Iterator for core::option::Iter<'a, A>"}; the generators take these ids
 * from the snapshot and fail when the class provides a trait that Rust does not implement.
 *
 * <p>The annotation is the only record of the correspondence. {@code python tools/rjc_dev.py ports}
 * reads every annotation, compares it with the snapshot, and lists what is provided, what is
 * adapted, what is to be revisited and what Rust has that Java does not yet. An id that the
 * snapshot does not contain is reported and does not fail the build.
 *
 * <p>The annotation records where an API comes from. It is not evidence that the Java code is
 * correct or safe; tests and the compiler's verification are.
 */
@Documented
@Retention(RetentionPolicy.SOURCE)
@Target({ElementType.TYPE, ElementType.METHOD, ElementType.CONSTRUCTOR, ElementType.FIELD})
public @interface Rust {
    /** Snapshot item ids, or {@code "#<member>"} relative to the enclosing annotated class. */
    String[] value();

    /**
     * One Rust item that needs several Java members, for example one generic function with a Java
     * member per primitive type. An id may be tagged once for each part.
     */
    String part() default "";

    /**
     * The concrete Rust form when the item is generic and this Java declaration stands for one
     * instantiation. On a class it is the type, for example {@code "Vec<i32>"}; a member of that
     * class then stands for {@code <Vec<i32>>::name}. On a member it is what the member itself
     * fixes: {@code "::<usize>"} for the function's own type parameters, as in
     * {@code <[i32]>::get::<usize>}, or the trait with its arguments, {@code "Index<usize>"}, as in
     * {@code <[i32] as Index<usize>>::index}. The structure check derives the types that follow
     * (the {@code Output} of the index) from the snapshot's implementation rows.
     */
    String instance() default "";

    /** Where the Java differs from Rust for good: a language, platform or JVM reason. Empty means the same behavior. */
    String adapted() default "";

    /** A difference that is to be resolved: what is missing or wrong for now. A to-do, never a final answer. */
    String revisit() default "";

    /**
     * On a class: Rust items of this type that have no Java member yet for a known reason, each
     * written {@code "<id>: <what it waits for>"}, the id as in {@link #value} ({@code "#name"} is
     * relative to the class). The ports tool lists them as waiting with that reason. A to-do,
     * never a final answer; an entry for an item that is provided is reported as stale.
     */
    String[] missing() default {};
}
