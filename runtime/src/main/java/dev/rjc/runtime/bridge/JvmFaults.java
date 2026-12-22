package dev.rjc.runtime.bridge;

/**
 * The text this JVM itself gives the exceptions that native code reports. It changed between Java
 * versions: a bad array index is "-1" on Java 8 and "Index -1 out of bounds for length 0" on Java
 * 11 and later; a negative array size has no message on Java 8 and "-1" later. Native code must
 * throw what the same Java operation throws on the JVM it runs on, so the forms are found once by
 * doing both operations here, not by reading the version. A bad index of {@code String.charAt} has
 * four forms ({@link #STRING_FORMS}): "String index out of range: 5" on Java 8, and on 11 and 17 for a
 * text of Latin-1 characters (compact strings); "index 5,length 2" on 11 and "index 5, length 2" on 17
 * for other text; "Index 5 out of bounds for length 2" on 21.
 */
public final class JvmFaults {
    /** A bad index is reported as the index alone. */
    private static final boolean INDEX_ALONE = indexAlone();
    /** A negative array size is reported without a message. */
    private static final boolean SIZE_UNSAID = sizeUnsaid();
    /** The forms of a bad String index, with %1$d for the index and %2$d for the length. The native library has the same list. */
    private static final String[] STRING_FORMS = {"Index %1$d out of bounds for length %2$d", "String index out of range: %1$d",
            "index %1$d,length %2$d", "index %1$d, length %2$d"};
    /** The form of a text of Latin-1 characters and of any other text, as positions in STRING_FORMS. */
    private static final int LATIN_FORM = stringForm("ab");
    private static final int WIDE_FORM = stringForm("a\u0100");
    /**
     * The forms of a bad range of {@code substring}, with the begin, the end and the length: "String index out of range: " and one
     * number on Java 8, and on 11 for one argument; "begin 3, end 2, length 4" on 11 and 17; "Range [3, 2) out of bounds for
     * length 4" on 21. The native library has the same list.
     */
    private static final String[] RANGE_FORMS = {"Range [%1$d, %2$d) out of bounds for length %3$d", "String index out of range: %4$d",
            "begin %1$d, end %2$d, length %3$d"};
    /** The form of substring with two arguments and with one, as positions in RANGE_FORMS. */
    private static final int RANGE_FORM = rangeForm(false);
    private static final int TAIL_FORM = rangeForm(true);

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

    /** The form this JVM uses for a text like this one; the first when it is none of them. */
    private static int stringForm(String text) {
        try {
            text.charAt(zero() + 5);
            return 0;
        } catch (StringIndexOutOfBoundsException own) {
            for (int form = 0; form < STRING_FORMS.length; form++) {
                if (String.format(STRING_FORMS[form], 5, 2).equals(own.getMessage())) return form;
            }
            return 0;
        }
    }

    /** The form of a bad range; the first when it is none of them. */
    private static int rangeForm(boolean tail) {
        try {
            if (tail) "abcd".substring(zero() + 5);
            else "abcd".substring(zero() + 3, zero() + 2);
            return 0;
        } catch (StringIndexOutOfBoundsException own) {
            for (int form = 0; form < RANGE_FORMS.length; form++) {
                if (range(form, tail ? 5 : 3, tail ? 4 : 2, 4).equals(own.getMessage())) return form;
            }
            return 0;
        }
    }

    /** The one number of Java 8: the begin when it is negative, else the end when it is past the length, else end - begin. */
    private static String range(int form, int begin, int end, int length) {
        int one = begin < 0 ? begin : end > length ? end : end - begin;
        return String.format(RANGE_FORMS[form], begin, end, length, one);
    }

    /** Zero that the compiler does not fold into the expressions above. */
    private static int zero() {
        return Integer.numberOfLeadingZeros(-1);
    }

    /**
     * The forms as bits for the native library: 1 for a bare index, 2 for a size without a message, bits 2 and 3 for the
     * String form of Latin-1 text and bits 4 and 5 for that of other text, bits 6 and 7 for the range form of substring with two
     * arguments and bits 8 and 9 for that with one.
     */
    public static long style() {
        return (INDEX_ALONE ? 1L : 0L) | (SIZE_UNSAID ? 2L : 0L) | (long) LATIN_FORM << 2 | (long) WIDE_FORM << 4
                | (long) RANGE_FORM << 6 | (long) TAIL_FORM << 8;
    }

    public static ArrayIndexOutOfBoundsException index(int index, int length) {
        return new ArrayIndexOutOfBoundsException(INDEX_ALONE ? Integer.toString(index)
                : "Index " + index + " out of bounds for length " + length);
    }

    /** What {@code String.charAt} throws for this index of a text of this length (UTF-16 units), of Latin-1 characters or not. */
    public static StringIndexOutOfBoundsException stringIndex(int index, int length, boolean latin) {
        return new StringIndexOutOfBoundsException(String.format(STRING_FORMS[latin ? LATIN_FORM : WIDE_FORM], index, length));
    }

    /** What {@code substring} throws for this range of a text of this length (UTF-16 units), called with one argument or two. */
    public static StringIndexOutOfBoundsException stringRange(int begin, int end, int length, boolean tail) {
        return new StringIndexOutOfBoundsException(range(tail ? TAIL_FORM : RANGE_FORM, begin, end, length));
    }

    public static NegativeArraySizeException negativeSize(long size) {
        return SIZE_UNSAID ? new NegativeArraySizeException() : new NegativeArraySizeException(Long.toString(size));
    }
}
