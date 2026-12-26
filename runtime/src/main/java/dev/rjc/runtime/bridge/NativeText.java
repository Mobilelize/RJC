package dev.rjc.runtime.bridge;

import java.nio.charset.StandardCharsets;
import java.util.Objects;

/**
 * A Java String as native code receives it: the UTF-8 bytes of its Unicode scalar values, passed as
 * a read-only slice and read in Rust as a {@code &str}. The same on both boundaries and on Java 8.
 *
 * <p>A Rust {@code str} holds only Unicode scalar values. A Java String may hold an unpaired
 * surrogate, which has none, so such a string is refused before native code runs, as a string
 * constant with one is refused at build time. {@link String#getBytes} would replace it silently.
 */
public final class NativeText {
    private NativeText() {}

    /** The bytes of a slice argument, in the shape the bindings read: data, offset, length. */
    public static final class Utf8 {
        public final byte[] data;
        public final int offset;
        public final int length;

        Utf8(byte[] data) {
            this.data = data;
            this.offset = 0;
            this.length = data.length;
        }
    }

    /**
     * As many bytes as chars: then each char gave one byte, and it is that byte, or it is an unpaired surrogate and gave a '?'. A long text
     * is compared as a whole, which the JVM does with vector code (D-2026-12-24-04); for a short one this is faster.
     */
    private static boolean noQuestion(byte[] bytes) {
        for (byte held : bytes) if (held == '?') return false;
        return true;
    }

    /** The UTF-8 of what the method {@code method} returned to native code. */
    public static byte[] given(String text, String method) {
        if (text == null) throw new NullPointerException(method + " returned null to native code, which has no null");
        return utf8(text, "the result of " + method).data;
    }

    /** The UTF-8 of {@code text}, the argument {@code name} of a native method. */
    public static Utf8 utf8(String text, String name) {
        byte[] bytes = Objects.requireNonNull(text, name).getBytes(StandardCharsets.UTF_8);
        if (bytes.length != text.length() || !(bytes.length < 64 ? noQuestion(bytes) : new String(bytes, StandardCharsets.ISO_8859_1).equals(text))) scalarValues(text, name);
        return new Utf8(bytes);
    }

    /**
     * All UTF-16 units of a range joined with "or": below 0x80 the range is ASCII, without the bit 0x8000 it has no surrogate.
     * The JVM reads an array with vector code, but not the chars of a String, so a long text goes through a small array.
     */
    public static int allUnits(String text, int from, int to) {
        int all = 0;
        if (to - from < 64) {
            for (int index = from; index < to; index++) all |= text.charAt(index);
            return all;
        }
        char[] units = new char[Math.min(to - from, 512)];
        for (int at = from; at < to; ) {
            int count = Math.min(to - at, units.length);
            text.getChars(at, at + count, units, 0);
            for (int index = 0; index < count; index++) all |= units[index];
            at += count;
        }
        return all;
    }

    /**
     * {@code text}, after a check that it is a sequence of Unicode scalar values and so a Rust
     * {@code str}. The JVM bodies of Rust functions that take a {@code &str} check their argument
     * with it, so that the JVM and native code refuse the same strings.
     */
    public static String scalarValues(String text, String name) {
        Objects.requireNonNull(text, name);
        // Every surrogate has this bit; most texts have no char with it.
        if ((allUnits(text, 0, text.length()) & 0x8000) == 0) return text;
        for (int index = 0; index < text.length(); index++) {
            char character = text.charAt(index);
            if (Character.isHighSurrogate(character) && index + 1 < text.length() && Character.isLowSurrogate(text.charAt(index + 1))) {
                index++;
            } else if (Character.isSurrogate(character)) {
                throw new IllegalArgumentException("a string with an unpaired surrogate is not a Rust str: " + name);
            }
        }
        return text;
    }
}
