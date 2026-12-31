package dev.rjc.runtime.bridge;

/**
 * The fields of an object of a plain Java class, and static fields, in native code. The compiler writes these calls where the source
 * names a field (JavaIdioms), and compiles each to Rust (java_ref.rs); on the JVM none of them runs. An array of a field is one of
 * its elements: at, put, length. fresh makes a new one of a length, fill one with the elements of another array, copy gives them.
 */
public final class Fields {
    private Fields() {}

    private static IllegalStateException inNative() { return new IllegalStateException("only native code calls this"); }

    /** A new object; kind says of which class of its family it is. */
    public static <T> T make(int kind) { throw inNative(); }

    public static int kind(Object object) { throw inNative(); }

    /** The object, which has the class T. */
    public static <T> T as(Object object) { throw inNative(); }

    public static int length(Object object, String field, int... at) { throw inNative(); }

    /** An enum. */
    public static <T> T constant(Object object, String field) { throw inNative(); }

    public static <T> void setConstant(Object object, String field, T value) { throw inNative(); }

    /** synchronized on an object: enter says whether the block begins or ends. */
    public static void lockOf(Object object, boolean enter) { throw inNative(); }

    /** A list that keeps its size. */
    public static <T> java.util.List<T> list(java.util.ArrayList<T> items) { throw inNative(); }

    /** The array of a field gets the elements of one that copy gave. */
    public static <T> void back(Object object, String field, T[] values) { throw inNative(); }

    /** The array of a field gets the elements of one that copy gave. */
    public static void backBoolean(Object object, String field, boolean[] values) { throw inNative(); }

    /** The array of a field gets the elements of one that copy gave. */
    public static void backByte(Object object, String field, byte[] values) { throw inNative(); }

    /** The array of a field gets the elements of one that copy gave. */
    public static void backShort(Object object, String field, short[] values) { throw inNative(); }

    /** The array of a field gets the elements of one that copy gave. */
    public static void backChar(Object object, String field, char[] values) { throw inNative(); }

    /** The array of a field gets the elements of one that copy gave. */
    public static void backInt(Object object, String field, int[] values) { throw inNative(); }

    /** The array of a field gets the elements of one that copy gave. */
    public static void backLong(Object object, String field, long[] values) { throw inNative(); }

    /** The array of a field gets the elements of one that copy gave. */
    public static void backFloat(Object object, String field, float[] values) { throw inNative(); }

    /** The array of a field gets the elements of one that copy gave. */
    public static void backDouble(Object object, String field, double[] values) { throw inNative(); }

    /** Sorts a part of an array, whose ends were checked. */    public static void sort(byte[] values, int from, int to) { throw inNative(); }

    public static void sort(short[] values, int from, int to) { throw inNative(); }

    public static void sort(char[] values, int from, int to) { throw inNative(); }

    public static void sort(int[] values, int from, int to) { throw inNative(); }

    public static void sort(long[] values, int from, int to) { throw inNative(); }

    public static void sort(float[] values, int from, int to) { throw inNative(); }

    public static void sort(double[] values, int from, int to) { throw inNative(); }

    /** A static field that is given its value once. */
    public static <T> T only(T value) { throw inNative(); }

    /** A lock of the program: synchronized on one object, which it stands for. */
    public static void lock(boolean enter) { throw inNative(); }

    public static <T> T get(Object object, String field) { throw inNative(); }

    public static <T> void set(Object object, String field, T value) { throw inNative(); }

    public static <T> T at(Object object, String field, int at) { throw inNative(); }

    public static <T> T at2(Object object, String field, int row, int at) { throw inNative(); }

    public static <T> void put(Object object, String field, int at, T value) { throw inNative(); }

    public static <T> void put2(Object object, String field, int row, int at, T value) { throw inNative(); }

    public static <T> void fresh(Object object, String field, int length) { throw inNative(); }

    public static <T> void fresh2(Object object, String field, int rows, int length) { throw inNative(); }

    public static <T> void fill(Object object, String field, T[] values) { throw inNative(); }
    /** The elements of a row. */
    public static <T> void fill2(Object object, String field, int row, T[] values) { throw inNative(); }

    public static <T> T[] copy(Object object, String field) { throw inNative(); }
    /** The elements of a row. */
    public static <T> T[] copy2(Object object, String field, int row) { throw inNative(); }

    /** A static field: write says whether it gets the value. first: what it has before. */
    public static <T> T shared(boolean write, T value, T first) { throw inNative(); }

    public static boolean getBoolean(Object object, String field) { throw inNative(); }

    public static void setBoolean(Object object, String field, boolean value) { throw inNative(); }

    public static boolean atBoolean(Object object, String field, int at) { throw inNative(); }

    public static boolean atBoolean2(Object object, String field, int row, int at) { throw inNative(); }

    public static void putBoolean(Object object, String field, int at, boolean value) { throw inNative(); }

    public static void putBoolean2(Object object, String field, int row, int at, boolean value) { throw inNative(); }

    public static void freshBoolean(Object object, String field, int length) { throw inNative(); }

    public static void freshBoolean2(Object object, String field, int rows, int length) { throw inNative(); }

    public static void fillBoolean(Object object, String field, boolean[] values) { throw inNative(); }
    /** The elements of a row. */
    public static void fillBoolean2(Object object, String field, int row, boolean[] values) { throw inNative(); }

    public static boolean[] copyBoolean(Object object, String field) { throw inNative(); }
    /** The elements of a row. */
    public static boolean[] copyBoolean2(Object object, String field, int row) { throw inNative(); }

    /** A static field: write says whether it gets the value. first: what it has before. */
    public static boolean sharedBoolean(boolean write, boolean value, boolean first) { throw inNative(); }

    public static byte getByte(Object object, String field) { throw inNative(); }

    public static void setByte(Object object, String field, byte value) { throw inNative(); }

    public static byte atByte(Object object, String field, int at) { throw inNative(); }

    public static byte atByte2(Object object, String field, int row, int at) { throw inNative(); }

    public static void putByte(Object object, String field, int at, byte value) { throw inNative(); }

    public static void putByte2(Object object, String field, int row, int at, byte value) { throw inNative(); }

    public static void freshByte(Object object, String field, int length) { throw inNative(); }

    public static void freshByte2(Object object, String field, int rows, int length) { throw inNative(); }

    public static void fillByte(Object object, String field, byte[] values) { throw inNative(); }
    /** The elements of a row. */
    public static void fillByte2(Object object, String field, int row, byte[] values) { throw inNative(); }

    public static byte[] copyByte(Object object, String field) { throw inNative(); }
    /** The elements of a row. */
    public static byte[] copyByte2(Object object, String field, int row) { throw inNative(); }

    /** A static field: write says whether it gets the value. first: what it has before. */
    public static byte sharedByte(boolean write, byte value, byte first) { throw inNative(); }

    public static short getShort(Object object, String field) { throw inNative(); }

    public static void setShort(Object object, String field, short value) { throw inNative(); }

    public static short atShort(Object object, String field, int at) { throw inNative(); }

    public static short atShort2(Object object, String field, int row, int at) { throw inNative(); }

    public static void putShort(Object object, String field, int at, short value) { throw inNative(); }

    public static void putShort2(Object object, String field, int row, int at, short value) { throw inNative(); }

    public static void freshShort(Object object, String field, int length) { throw inNative(); }

    public static void freshShort2(Object object, String field, int rows, int length) { throw inNative(); }

    public static void fillShort(Object object, String field, short[] values) { throw inNative(); }
    /** The elements of a row. */
    public static void fillShort2(Object object, String field, int row, short[] values) { throw inNative(); }

    public static short[] copyShort(Object object, String field) { throw inNative(); }
    /** The elements of a row. */
    public static short[] copyShort2(Object object, String field, int row) { throw inNative(); }

    /** A static field: write says whether it gets the value. first: what it has before. */
    public static short sharedShort(boolean write, short value, short first) { throw inNative(); }

    public static char getChar(Object object, String field) { throw inNative(); }

    public static void setChar(Object object, String field, char value) { throw inNative(); }

    public static char atChar(Object object, String field, int at) { throw inNative(); }

    public static char atChar2(Object object, String field, int row, int at) { throw inNative(); }

    public static void putChar(Object object, String field, int at, char value) { throw inNative(); }

    public static void putChar2(Object object, String field, int row, int at, char value) { throw inNative(); }

    public static void freshChar(Object object, String field, int length) { throw inNative(); }

    public static void freshChar2(Object object, String field, int rows, int length) { throw inNative(); }

    public static void fillChar(Object object, String field, char[] values) { throw inNative(); }
    /** The elements of a row. */
    public static void fillChar2(Object object, String field, int row, char[] values) { throw inNative(); }

    public static char[] copyChar(Object object, String field) { throw inNative(); }
    /** The elements of a row. */
    public static char[] copyChar2(Object object, String field, int row) { throw inNative(); }

    /** A static field: write says whether it gets the value. first: what it has before. */
    public static char sharedChar(boolean write, char value, char first) { throw inNative(); }

    public static int getInt(Object object, String field) { throw inNative(); }

    public static void setInt(Object object, String field, int value) { throw inNative(); }

    public static int atInt(Object object, String field, int at) { throw inNative(); }

    public static int atInt2(Object object, String field, int row, int at) { throw inNative(); }

    public static void putInt(Object object, String field, int at, int value) { throw inNative(); }

    public static void putInt2(Object object, String field, int row, int at, int value) { throw inNative(); }

    public static void freshInt(Object object, String field, int length) { throw inNative(); }

    public static void freshInt2(Object object, String field, int rows, int length) { throw inNative(); }

    public static void fillInt(Object object, String field, int[] values) { throw inNative(); }
    /** The elements of a row. */
    public static void fillInt2(Object object, String field, int row, int[] values) { throw inNative(); }

    public static int[] copyInt(Object object, String field) { throw inNative(); }
    /** The elements of a row. */
    public static int[] copyInt2(Object object, String field, int row) { throw inNative(); }

    /** A static field: write says whether it gets the value. first: what it has before. */
    public static int sharedInt(boolean write, int value, int first) { throw inNative(); }

    public static long getLong(Object object, String field) { throw inNative(); }

    public static void setLong(Object object, String field, long value) { throw inNative(); }

    public static long atLong(Object object, String field, int at) { throw inNative(); }

    public static long atLong2(Object object, String field, int row, int at) { throw inNative(); }

    public static void putLong(Object object, String field, int at, long value) { throw inNative(); }

    public static void putLong2(Object object, String field, int row, int at, long value) { throw inNative(); }

    public static void freshLong(Object object, String field, int length) { throw inNative(); }

    public static void freshLong2(Object object, String field, int rows, int length) { throw inNative(); }

    public static void fillLong(Object object, String field, long[] values) { throw inNative(); }
    /** The elements of a row. */
    public static void fillLong2(Object object, String field, int row, long[] values) { throw inNative(); }

    public static long[] copyLong(Object object, String field) { throw inNative(); }
    /** The elements of a row. */
    public static long[] copyLong2(Object object, String field, int row) { throw inNative(); }

    /** A static field: write says whether it gets the value. first: what it has before. */
    public static long sharedLong(boolean write, long value, long first) { throw inNative(); }

    public static float getFloat(Object object, String field) { throw inNative(); }

    public static void setFloat(Object object, String field, float value) { throw inNative(); }

    public static float atFloat(Object object, String field, int at) { throw inNative(); }

    public static float atFloat2(Object object, String field, int row, int at) { throw inNative(); }

    public static void putFloat(Object object, String field, int at, float value) { throw inNative(); }

    public static void putFloat2(Object object, String field, int row, int at, float value) { throw inNative(); }

    public static void freshFloat(Object object, String field, int length) { throw inNative(); }

    public static void freshFloat2(Object object, String field, int rows, int length) { throw inNative(); }

    public static void fillFloat(Object object, String field, float[] values) { throw inNative(); }
    /** The elements of a row. */
    public static void fillFloat2(Object object, String field, int row, float[] values) { throw inNative(); }

    public static float[] copyFloat(Object object, String field) { throw inNative(); }
    /** The elements of a row. */
    public static float[] copyFloat2(Object object, String field, int row) { throw inNative(); }

    /** A static field: write says whether it gets the value. first: what it has before. */
    public static float sharedFloat(boolean write, float value, float first) { throw inNative(); }

    public static double getDouble(Object object, String field) { throw inNative(); }

    public static void setDouble(Object object, String field, double value) { throw inNative(); }

    public static double atDouble(Object object, String field, int at) { throw inNative(); }

    public static double atDouble2(Object object, String field, int row, int at) { throw inNative(); }

    public static void putDouble(Object object, String field, int at, double value) { throw inNative(); }

    public static void putDouble2(Object object, String field, int row, int at, double value) { throw inNative(); }

    public static void freshDouble(Object object, String field, int length) { throw inNative(); }

    public static void freshDouble2(Object object, String field, int rows, int length) { throw inNative(); }

    public static void fillDouble(Object object, String field, double[] values) { throw inNative(); }
    /** The elements of a row. */
    public static void fillDouble2(Object object, String field, int row, double[] values) { throw inNative(); }

    public static double[] copyDouble(Object object, String field) { throw inNative(); }
    /** The elements of a row. */
    public static double[] copyDouble2(Object object, String field, int row) { throw inNative(); }

    /** A static field: write says whether it gets the value. first: what it has before. */
    public static double sharedDouble(boolean write, double value, double first) { throw inNative(); }
}
