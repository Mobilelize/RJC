package dev.rjc.runtime;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a class of the RJC scope whose objects are the elements of a {@code SharedColumns},
 * {@code SharedArray} or {@code SharedStore}. It has private fields that change and methods that
 * change them, where a record would be replaced as a whole:
 *
 * <pre>{@code
 * @Columnar
 * public final class Motion {
 *     private double x, vx;
 *     public Motion(double x, double vx) { this.x = x; this.vx = vx; }
 *     public void advance(double dt) { x += vx * dt; }
 *     public double x() { return x; }
 * }
 *
 * public static void advanceAll(SharedColumns<Motion> all, double dt) {    // native
 *     all.each(m -> m.advance(dt));
 * }
 * }</pre>
 *
 * <p>The fields are primitives and records of primitives. A method sees the fields of its own object
 * and its arguments, and nothing else: it reaches no element that it was not given. An argument is a primitive,
 * a record or another object of such a class, which the method may change: {@code a.bounce(b)}. For two
 * elements there is {@code all.pair(i, j, (a, b) -> a.bounce(b))}.
 *
 * <p>An element is a value. {@code get} gives a copy, and a change to the copy reaches the elements with
 * {@code set}; {@code each} does both. In native code an object stays in the one local that received it:
 * the build refuses a second name for it, passing it to a static method or twice to one call,
 * keeping it and comparing it with {@code ==}.
 *
 * <p>Native code runs the methods as Rust. Code on the JVM has Java objects and runs them as Java, unless
 * a method is marked {@link NativeOnly}.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
public @interface Columnar {}
