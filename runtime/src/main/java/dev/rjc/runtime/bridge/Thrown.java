package dev.rjc.runtime.bridge;

import java.util.function.Function;

/**
 * The exceptions that a {@code throw} in native code can make: the one list of them. A native result names one by its
 * position (NativeSignature.STATUS_THROWN); the compiler writes the same names into the JNI library. All are unchecked,
 * and all can be made with a message or without one.
 */
public enum Thrown {
    RUNTIME(RuntimeException.class, RuntimeException::new),
    ILLEGAL_ARGUMENT(IllegalArgumentException.class, IllegalArgumentException::new),
    ILLEGAL_STATE(IllegalStateException.class, IllegalStateException::new),
    UNSUPPORTED_OPERATION(UnsupportedOperationException.class, UnsupportedOperationException::new),
    INDEX_OUT_OF_BOUNDS(IndexOutOfBoundsException.class, IndexOutOfBoundsException::new),
    ARRAY_INDEX_OUT_OF_BOUNDS(ArrayIndexOutOfBoundsException.class, ArrayIndexOutOfBoundsException::new),
    STRING_INDEX_OUT_OF_BOUNDS(StringIndexOutOfBoundsException.class, StringIndexOutOfBoundsException::new),
    NEGATIVE_ARRAY_SIZE(NegativeArraySizeException.class, NegativeArraySizeException::new),
    ARITHMETIC(ArithmeticException.class, ArithmeticException::new),
    NUMBER_FORMAT(NumberFormatException.class, NumberFormatException::new),
    NULL_POINTER(NullPointerException.class, NullPointerException::new),
    CLASS_CAST(ClassCastException.class, ClassCastException::new),
    NO_SUCH_ELEMENT(java.util.NoSuchElementException.class, java.util.NoSuchElementException::new),
    CONCURRENT_MODIFICATION(java.util.ConcurrentModificationException.class, java.util.ConcurrentModificationException::new),
    ERROR(Error.class, Error::new),
    /** Its public constructor takes an Object, of which null would be the text "null". JNI uses its private one with a String. */
    ASSERTION(AssertionError.class, message -> message == null ? new AssertionError() : new AssertionError(message)),
    /** A panic whose message Rust gave (prelude.rs, RJC_KIND_PANIC). Only Rust makes one: no throw of native Java code. */
    PANIC(dev.rjc.rust.Panic.class, dev.rjc.rust.Panic::new),
    /** The Err of a function of a Rust file (prelude.rs, RJC_KIND_ERR). */
    ERR(dev.rjc.rust.RustException.class, dev.rjc.rust.RustException::new),
    /** Also what a call of native code of an optional JAR ends with when that JAR is missing (NativeApi). New ones stand last: the position is part of the ABI. */
    NO_CLASS_DEF_FOUND(NoClassDefFoundError.class, NoClassDefFoundError::new),
    /** A native method that calls itself too often (stack.rs, RJC_KIND_STACK_OVERFLOW). */
    STACK_OVERFLOW(StackOverflowError.class, StackOverflowError::new),
    /** An exception class of the program: generated Java code makes it from the message. */
    PROGRAM(ProgramError.class, ProgramError::new);

    private final Class<? extends Throwable> type;
    private final Function<String, Throwable> maker;

    Thrown(Class<? extends Throwable> type, Function<String, Throwable> maker) {
        this.type = type;
        this.maker = maker;
    }

    public Class<? extends Throwable> type() {
        return type;
    }

    /** The exception with this message; null is no message. */
    public Throwable create(String message) {
        return maker.apply(message);
    }
}
