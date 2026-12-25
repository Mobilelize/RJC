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

    /** The UTF-8 of {@code text}, the argument {@code name} of a native method. */
    public static Utf8 utf8(String text, String name) {
        byte[] bytes = Objects.requireNonNull(text, name).getBytes(StandardCharsets.UTF_8);
        // As many bytes as chars, and each byte is its char: then no char is a surrogate. The JVM does all three steps with vector
        // code, where a loop over the chars took ten times as long as the encoding (D-2026-12-24-04).
        if (bytes.length != text.length() || !new String(bytes, StandardCharsets.ISO_8859_1).equals(text)) scalarValues(text, name);
        return new Utf8(bytes);
    }

    /**
     * {@code text}, after a check that it is a sequence of Unicode scalar values and so a Rust
     * {@code str}. The JVM bodies of Rust functions that take a {@code &str} check their argument
     * with it, so that the JVM and native code refuse the same strings.
     */
    public static String scalarValues(String text, String name) {
        Objects.requireNonNull(text, name);
        // Every surrogate has this bit; most texts have no char with it.
        int all = 0;
        for (int index = 0, length = text.length(); index < length; index++) all |= text.charAt(index);
        if ((all & 0x8000) == 0) return text;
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
