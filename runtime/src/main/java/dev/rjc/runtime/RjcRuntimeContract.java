package dev.rjc.runtime;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** Compiler-recognized metadata for a narrowly specified runtime implementation contract. */
@Retention(RetentionPolicy.CLASS)
@Target(ElementType.METHOD)
public @interface RjcRuntimeContract {
    String value();
}
