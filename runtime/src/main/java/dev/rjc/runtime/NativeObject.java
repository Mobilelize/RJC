package dev.rjc.runtime;

/**
 * Marks a class of the RJC scope whose objects live in native memory. Its private fields are the
 * fields of a Rust struct and its methods run on that struct; code on the JVM holds a handle.
 *
 * <p>{@link #close()} frees the object. A method called after it fails, and so does a call from a
 * thread other than the one that created the object. An object that is never closed is freed some
 * time after the garbage collector finds it unreachable.
 *
 * <p>On a plain JVM the class is an ordinary Java class and {@code close()} does nothing.
 */
public interface NativeObject extends AutoCloseable {
    @Override
    default void close() {}
}
