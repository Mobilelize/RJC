package dev.rjc.runtime.bridge;

/**
 * The text this JVM itself gives the exceptions that native code reports. It changed between Java
 * versions: a bad array index is "-1" on Java 8 and "Index -1 out of bounds for length 0" on Java
 * 11 and later; a negative array size has no message on Java 8 and "-1" later. Native code must
 * throw what the same Java operation throws on the JVM it runs on, so the forms are found once by
 * doing both operations here, not by reading the version.
 */
public final class JvmFaults {
    /** A bad index is reported as the index alone. */
    private static final boolean INDEX_ALONE = indexAlone();
    /** A negative array size is reported without a message. */
    private static final boolean SIZE_UNSAID = sizeUnsaid();

    private JvmFaults() {}

    private static boolean indexAlone() {
        int[] none = new int[zero()];
        try {
            return none[zero() - 1] == 0;
        } catch (ArrayIndexOutOfBoundsException own) {
            return "-1".equals(own.getMessage());
        }
    }

    private static boolean sizeUnsaid() {
        try {
            return new int[zero() - 1].length == 0;
        } catch (NegativeArraySizeException own) {
            return own.getMessage() == null;
        }
    }

    /** Zero that the compiler does not fold into the expressions above. */
    private static int zero() {
        return Integer.numberOfLeadingZeros(-1);
    }

    /** The forms as bits for the native library: 1 for a bare index, 2 for a size without a message. */
    public static long style() {
        return (INDEX_ALONE ? 1L : 0L) | (SIZE_UNSAID ? 2L : 0L);
    }

    public static ArrayIndexOutOfBoundsException index(int index, int length) {
        return new ArrayIndexOutOfBoundsException(INDEX_ALONE ? Integer.toString(index)
                : "Index " + index + " out of bounds for length " + length);
    }

    public static NegativeArraySizeException negativeSize(long size) {
        return SIZE_UNSAID ? new NegativeArraySizeException() : new NegativeArraySizeException(Long.toString(size));
    }
}
