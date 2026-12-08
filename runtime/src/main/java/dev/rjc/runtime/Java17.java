package dev.rjc.runtime;

/**
 * What the runtime needs of the Java library after Java 17, in a form that also runs on Java 17.
 * The runtime classes outside the foreign-function set are compiled for Java 17 and use these in
 * place of the later methods and classes.
 */
public final class Java17 {
    /** The constructor of java.lang.WrongThreadException (Java 19), or of IllegalStateException before it. */
    private static final java.lang.reflect.Constructor<? extends RuntimeException> WRONG_THREAD = wrongThreadConstructor();

    private Java17() {}

    /**
     * The upper 64 bits of the unsigned 128-bit product: Math.unsignedMultiplyHigh of Java 18. The
     * signed upper half counts a factor with the top bit set as that factor minus 2^64, so the
     * other factor is added back once for each such factor (OpenJDK Math.java computes it the same
     * way).
     */
    public static long unsignedMultiplyHigh(long left, long right) {
        return Math.multiplyHigh(left, right) + (right & (left >> 63)) + (left & (right >> 63));
    }

    /**
     * The exception for a use on the wrong thread: WrongThreadException where the JVM has it (Java
     * 19 and later), else IllegalStateException with the same message.
     */
    public static RuntimeException wrongThread(String message) {
        try {
            return WRONG_THREAD.newInstance(message);
        } catch (ReflectiveOperationException failure) {
            return new IllegalStateException(message, failure);
        }
    }

    private static java.lang.reflect.Constructor<? extends RuntimeException> wrongThreadConstructor() {
        try {
            try {
                return Class.forName("java.lang.WrongThreadException").asSubclass(RuntimeException.class)
                        .getConstructor(String.class);
            } catch (ClassNotFoundException before19) {
                return IllegalStateException.class.getConstructor(String.class);
            }
        } catch (NoSuchMethodException failure) {
            throw new IllegalStateException("no exception for a use on the wrong thread", failure);
        }
    }
}
