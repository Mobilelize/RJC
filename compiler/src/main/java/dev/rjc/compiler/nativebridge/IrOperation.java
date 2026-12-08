package dev.rjc.compiler.nativebridge;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Registers one native IR operation where it is declared. {@code python tools/rjc_dev.py} reads
 * these annotations: they are the registry behind {@code status}, {@code inspect} and the
 * operation table in docs/NATIVE-SAFETY.md. There is no separate registry file.
 *
 * <p>A check names a test that exists, as {@code "TestClass#method"} or
 * {@code "path/to/file.rs#function"}. The tool verifies that the test is present. Whether it
 * passed is a result of the build, not of this annotation.
 */
@Retention(RetentionPolicy.SOURCE)
@Target(ElementType.TYPE)
@interface IrOperation {
    /** expression, projection, statement or initialization. */
    String kind();

    /** What the IR and the renderer check for this operation. One line. */
    String invariant();

    /** Tests that exercise the invariant. */
    String[] checks() default {};

    /** verified, implemented-unverified, planned, blocked, unsupported, reused or not-applicable. */
    String status() default "verified";
}
