package dev.rjc.runtime.support;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.math.BigDecimal;

/**
 * What the runtime needs of the Java library after Java 8, in a form that also runs on Java 8.
 * The runtime classes outside the foreign-function set use these in place of the later methods
 * and classes.
 *
 * <p>Where the JVM has the later method, the call goes to it through a constant method handle, so
 * the JIT compiles it as the direct call and keeps its intrinsic. Where it does not, the handle
 * names the method of this class that computes the same result.
 */
public final class Java8 {
    private static final MethodHandles.Lookup LOOKUP = MethodHandles.lookup();
    private static final MethodHandle MULTIPLY_HIGH = later(Math.class, "multiplyHigh", "multiplyHighPortable",
            MethodType.methodType(long.class, long.class, long.class));
    private static final MethodHandle UNSIGNED_MULTIPLY_HIGH = later(Math.class, "unsignedMultiplyHigh",
            "unsignedMultiplyHighPortable", MethodType.methodType(long.class, long.class, long.class));
    private static final MethodHandle FMA_DOUBLE = later(Math.class, "fma", "fmaPortable",
            MethodType.methodType(double.class, double.class, double.class, double.class));
    private static final MethodHandle FMA_FLOAT = later(Math.class, "fma", "fmaPortable",
            MethodType.methodType(float.class, float.class, float.class, float.class));
    private static final MethodHandle EQUALS_BYTES = laterEquals(byte[].class);
    private static final MethodHandle EQUALS_SHORTS = laterEquals(short[].class);
    private static final MethodHandle EQUALS_CHARS = laterEquals(char[].class);
    private static final MethodHandle EQUALS_INTS = laterEquals(int[].class);
    private static final MethodHandle EQUALS_LONGS = laterEquals(long[].class);
    private static final MethodHandle KEEP = later(java.lang.ref.Reference.class, "reachabilityFence", "keepPortable",
            MethodType.methodType(void.class, Object.class));
    /** The constructor of java.lang.WrongThreadException (Java 19), or of IllegalStateException before it. */
    private static final java.lang.reflect.Constructor<? extends RuntimeException> WRONG_THREAD = wrongThreadConstructor();

    private Java8() {}

    /** The method of the JDK where this JVM has it, else the method of this class that stands in for it. */
    private static MethodHandle later(Class<?> owner, String name, String portable, MethodType type) {
        try {
            try {
                return MethodHandles.publicLookup().findStatic(owner, name, type);
            } catch (NoSuchMethodException earlier) {
                return LOOKUP.findStatic(Java8.class, portable, type);
            }
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("no form of " + owner.getName() + "." + name + " on this JVM", failure);
        }
    }

    /** Arrays.equals over two ranges (Java 9), else the loop of this class. */
    private static MethodHandle laterEquals(Class<?> array) {
        return later(java.util.Arrays.class, "equals", "equalsPortable",
                MethodType.methodType(boolean.class, array, int.class, int.class, array, int.class, int.class));
    }

    private static IllegalStateException failed(Throwable failure) {
        if (failure instanceof RuntimeException) throw (RuntimeException) failure;
        if (failure instanceof Error) throw (Error) failure;
        return new IllegalStateException(failure);
    }

    /**
     * Keeps the object reachable until here: Reference.reachabilityFence of Java 9. Java 8 has no
     * such method and this does nothing there; a caller must not rely on it on Java 8.
     */
    public static void keep(Object object) {
        try {
            KEEP.invokeExact(object);
        } catch (Throwable failure) {
            throw failed(failure);
        }
    }

    private static void keepPortable(Object object) {}

    /** The upper 64 bits of the signed 128-bit product: Math.multiplyHigh of Java 9. */
    public static long multiplyHigh(long left, long right) {
        try {
            return (long) MULTIPLY_HIGH.invokeExact(left, right);
        } catch (Throwable failure) {
            throw failed(failure);
        }
    }

    /** The upper 64 bits of the unsigned 128-bit product: Math.unsignedMultiplyHigh of Java 18. */
    public static long unsignedMultiplyHigh(long left, long right) {
        try {
            return (long) UNSIGNED_MULTIPLY_HIGH.invokeExact(left, right);
        } catch (Throwable failure) {
            throw failed(failure);
        }
    }

    /** left * right + addend with one rounding: Math.fma of Java 9. */
    public static double fma(double left, double right, double addend) {
        try {
            return (double) FMA_DOUBLE.invokeExact(left, right, addend);
        } catch (Throwable failure) {
            throw failed(failure);
        }
    }

    /** left * right + addend with one rounding: Math.fma of Java 9. */
    public static float fma(float left, float right, float addend) {
        try {
            return (float) FMA_FLOAT.invokeExact(left, right, addend);
        } catch (Throwable failure) {
            throw failed(failure);
        }
    }

    /** Whether the first leftLength elements of left equal the first rightLength elements of right. */
    public static boolean equalPrefix(byte[] left, int leftLength, byte[] right, int rightLength) {
        try {
            return (boolean) EQUALS_BYTES.invokeExact(left, 0, leftLength, right, 0, rightLength);
        } catch (Throwable failure) {
            throw failed(failure);
        }
    }

    public static boolean equalPrefix(short[] left, int leftLength, short[] right, int rightLength) {
        try {
            return (boolean) EQUALS_SHORTS.invokeExact(left, 0, leftLength, right, 0, rightLength);
        } catch (Throwable failure) {
            throw failed(failure);
        }
    }

    public static boolean equalPrefix(char[] left, int leftLength, char[] right, int rightLength) {
        try {
            return (boolean) EQUALS_CHARS.invokeExact(left, 0, leftLength, right, 0, rightLength);
        } catch (Throwable failure) {
            throw failed(failure);
        }
    }

    public static boolean equalPrefix(int[] left, int leftLength, int[] right, int rightLength) {
        try {
            return (boolean) EQUALS_INTS.invokeExact(left, 0, leftLength, right, 0, rightLength);
        } catch (Throwable failure) {
            throw failed(failure);
        }
    }

    public static boolean equalPrefix(long[] left, int leftLength, long[] right, int rightLength) {
        try {
            return (boolean) EQUALS_LONGS.invokeExact(left, 0, leftLength, right, 0, rightLength);
        } catch (Throwable failure) {
            throw failed(failure);
        }
    }

    /**
     * The signed upper half by 32-bit parts (Warren, Hacker's Delight, section 8-2): the four
     * partial products, with the carries of the two middle ones.
     */
    static long multiplyHighPortable(long left, long right) {
        long leftHigh = left >> 32;
        long leftLow = left & 0xFFFFFFFFL;
        long rightHigh = right >> 32;
        long rightLow = right & 0xFFFFFFFFL;
        long low = leftLow * rightLow;
        long middle = leftHigh * rightLow + (low >>> 32);
        long carried = (middle & 0xFFFFFFFFL) + leftLow * rightHigh;
        return leftHigh * rightHigh + (middle >> 32) + (carried >> 32);
    }

    /**
     * The signed upper half counts a factor with the top bit set as that factor minus 2^64, so the
     * other factor is added back once for each such factor.
     */
    static long unsignedMultiplyHighPortable(long left, long right) {
        return multiplyHigh(left, right) + (right & (left >> 63)) + (left & (right >> 63));
    }

    /**
     * Exact product and sum in decimal arithmetic, rounded once. Not a number, infinities and a
     * zero factor need no exact arithmetic: the plain expression rounds nothing that matters there
     * and gives the signs IEEE 754 asks for.
     */
    static double fmaPortable(double left, double right, double addend) {
        if (Double.isNaN(left) || Double.isNaN(right) || Double.isNaN(addend)) return Double.NaN;
        if (Double.isInfinite(left) || Double.isInfinite(right) || left == 0.0 || right == 0.0) return left * right + addend;
        if (Double.isInfinite(addend)) return addend;
        var exact = new BigDecimal(left).multiply(new BigDecimal(right)).add(new BigDecimal(addend));
        // An exact zero from a product and its opposite is positive zero. A product with a zero
        // addend keeps the sign of the product when it rounds to zero.
        if (exact.signum() == 0) return 0.0;
        double rounded = exact.doubleValue();
        return rounded == 0.0 && exact.signum() < 0 ? -0.0 : rounded;
    }

    static float fmaPortable(float left, float right, float addend) {
        if (Float.isNaN(left) || Float.isNaN(right) || Float.isNaN(addend)) return Float.NaN;
        if (Float.isInfinite(left) || Float.isInfinite(right) || left == 0.0f || right == 0.0f) return left * right + addend;
        if (Float.isInfinite(addend)) return addend;
        var exact = new BigDecimal(left).multiply(new BigDecimal(right)).add(new BigDecimal(addend));
        if (exact.signum() == 0) return 0.0f;
        float rounded = exact.floatValue();
        return rounded == 0.0f && exact.signum() < 0 ? -0.0f : rounded;
    }

    static boolean equalsPortable(byte[] left, int leftFrom, int leftTo, byte[] right, int rightFrom, int rightTo) {
        if (leftTo - leftFrom != rightTo - rightFrom) return false;
        for (int index = 0; index < leftTo - leftFrom; index++) if (left[leftFrom + index] != right[rightFrom + index]) return false;
        return true;
    }

    static boolean equalsPortable(short[] left, int leftFrom, int leftTo, short[] right, int rightFrom, int rightTo) {
        if (leftTo - leftFrom != rightTo - rightFrom) return false;
        for (int index = 0; index < leftTo - leftFrom; index++) if (left[leftFrom + index] != right[rightFrom + index]) return false;
        return true;
    }

    static boolean equalsPortable(char[] left, int leftFrom, int leftTo, char[] right, int rightFrom, int rightTo) {
        if (leftTo - leftFrom != rightTo - rightFrom) return false;
        for (int index = 0; index < leftTo - leftFrom; index++) if (left[leftFrom + index] != right[rightFrom + index]) return false;
        return true;
    }

    static boolean equalsPortable(int[] left, int leftFrom, int leftTo, int[] right, int rightFrom, int rightTo) {
        if (leftTo - leftFrom != rightTo - rightFrom) return false;
        for (int index = 0; index < leftTo - leftFrom; index++) if (left[leftFrom + index] != right[rightFrom + index]) return false;
        return true;
    }

    static boolean equalsPortable(long[] left, int leftFrom, int leftTo, long[] right, int rightFrom, int rightTo) {
        if (leftTo - leftFrom != rightTo - rightFrom) return false;
        for (int index = 0; index < leftTo - leftFrom; index++) if (left[leftFrom + index] != right[rightFrom + index]) return false;
        return true;
    }

    /** Lower-case hexadecimal digits of the bytes: HexFormat.of().formatHex of Java 17. */
    public static String hex(byte[] bytes) {
        var text = new StringBuilder(bytes.length * 2);
        for (byte value : bytes) {
            text.append(Character.forDigit((value >> 4) & 0xf, 16)).append(Character.forDigit(value & 0xf, 16));
        }
        return text.toString();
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

    /**
     * Whether Float.toString and Double.toString give the shortest digits that read back as the
     * value. They do from Java 19 on (JDK-4511638); before, some values have a digit too many
     * (9.999999E15f prints as 9.9999992E15). Found by asking the JVM, not by its version.
     */
    private static final boolean SHORTEST_TEXT = Float.toString(9999999e9f).equals("9.999999E15");

    /**
     * The shortest decimal that reads back as the value, which must not be negative, NaN or
     * infinite; of two of that length, the one nearer the value. The JVM's own text where it is
     * the shortest, else found from the exact value, a digit at a time.
     */
    public static BigDecimal shortest(float value) {
        if (SHORTEST_TEXT) return new BigDecimal(Float.toString(value)).stripTrailingZeros();
        BigDecimal exact = new BigDecimal(value);
        for (int digits = 1; digits < 9; digits++) {
            BigDecimal best = null;
            for (int mode = 0; mode < 2; mode++) {
                BigDecimal one = exact.round(new java.math.MathContext(digits, mode == 0 ? java.math.RoundingMode.DOWN : java.math.RoundingMode.UP));
                if (Float.parseFloat(one.toString()) == value
                        && (best == null || one.subtract(exact).abs().compareTo(best.subtract(exact).abs()) < 0)) best = one;
            }
            if (best != null) return best.stripTrailingZeros();
        }
        return exact.round(new java.math.MathContext(9, java.math.RoundingMode.HALF_EVEN)).stripTrailingZeros();
    }

    /** As {@link #shortest(float)}, for a double. */
    public static BigDecimal shortest(double value) {
        if (SHORTEST_TEXT) return new BigDecimal(Double.toString(value)).stripTrailingZeros();
        BigDecimal exact = new BigDecimal(value);
        for (int digits = 1; digits < 17; digits++) {
            BigDecimal best = null;
            for (int mode = 0; mode < 2; mode++) {
                BigDecimal one = exact.round(new java.math.MathContext(digits, mode == 0 ? java.math.RoundingMode.DOWN : java.math.RoundingMode.UP));
                if (Double.parseDouble(one.toString()) == value
                        && (best == null || one.subtract(exact).abs().compareTo(best.subtract(exact).abs()) < 0)) best = one;
            }
            if (best != null) return best.stripTrailingZeros();
        }
        return exact.round(new java.math.MathContext(17, java.math.RoundingMode.HALF_EVEN)).stripTrailingZeros();
    }
}
