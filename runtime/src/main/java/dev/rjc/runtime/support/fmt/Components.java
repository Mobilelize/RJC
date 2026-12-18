package dev.rjc.runtime.support.fmt;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * The components of a record that was rewritten for Java 8 or 11 as a plain class (ClassDowngrade), in order: {@link Shown}
 * prints it as Rust's {@code #[derive(Debug)]} does, as it prints a record of Java 16 on. Not a Rust item; not for
 * source code. Where this class is not there, the JVM ignores the annotation.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
public @interface Components {
    String[] value();
}
