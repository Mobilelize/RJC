package dev.rjc.runtime;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Designates JVM execution for the annotated method, type or package inside an RJC native scope.
 * Code in the scope without this annotation must compile to native code or the build fails.
 * The nearest annotation wins: a method inherits from its class, and a class from its package.
 * The annotation authorizes a boundary. It does not authorize unsafe memory access or exempt
 * the code from other contracts.
 */
@Retention(RetentionPolicy.CLASS)
@Target({ElementType.PACKAGE, ElementType.TYPE, ElementType.METHOD, ElementType.CONSTRUCTOR})
public @interface Jvm {}
