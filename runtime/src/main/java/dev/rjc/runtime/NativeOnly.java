package dev.rjc.runtime;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Requires native execution without any call into the JVM, including transitive calls.
 * It cannot be combined with {@link Jvm} on the same or an enclosing declaration.
 */
@Retention(RetentionPolicy.CLASS)
@Target({ElementType.PACKAGE, ElementType.TYPE, ElementType.METHOD})
public @interface NativeOnly {}
