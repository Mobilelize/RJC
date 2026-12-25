package dev.rjc.runtime.bridge;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.charset.StandardCharsets;
import java.util.Random;
import org.junit.jupiter.api.Test;

/** Which Strings are a Rust str, and their bytes. */
class NativeTextTest {
    /** The rule itself, one char after the other. */
    private static boolean scalar(String text) {
        for (int index = 0; index < text.length(); index++) {
            if (!Character.isSurrogate(text.charAt(index))) continue;
            if (!Character.isHighSurrogate(text.charAt(index)) || index + 1 == text.length()
                    || !Character.isLowSurrogate(text.charAt(index + 1))) return false;
            index++;
        }
        return true;
    }

    private static void check(String text) {
        if (scalar(text)) {
            assertArrayEquals(text.getBytes(StandardCharsets.UTF_8), NativeText.utf8(text, "text").data);
            assertSame(text, NativeText.scalarValues(text, "text"));
        } else {
            String message = "a string with an unpaired surrogate is not a Rust str: text";
            assertEquals(message, assertThrows(IllegalArgumentException.class, () -> NativeText.utf8(text, "text")).getMessage());
            assertEquals(message, assertThrows(IllegalArgumentException.class, () -> NativeText.scalarValues(text, "text")).getMessage());
        }
    }

    @Test
    void everyCharAloneAndBesideAnother() {
        for (int value = 0; value <= 0xFFFF; value++) {
            check(String.valueOf((char) value));
            check("a" + (char) value + "?");
        }
    }

    @Test
    void mixedTexts() {
        // A lone surrogate is encoded as one '?', so such a text can have as many bytes as chars.
        char[] some = {'a', '?', 'z', '\u0000', '\u007f', '\u0080', '\u00e9', '\u00ff', '\u0100', '\u7fff', '\u8000', '\ud7ff', '\ud800', '\udbff', '\udc00', '\udfff', '\ue000', '\uffff'};
        var random = new Random(4);
        for (int round = 0; round < 200_000; round++) {
            var text = new StringBuilder();
            int kinds = 1 + random.nextInt(some.length);
            for (int left = random.nextInt(9); left > 0; left--) text.append(some[random.nextInt(kinds)]);
            check(text.toString());
        }
    }

    @Test
    void nullIsNamed() {
        assertEquals("text", assertThrows(NullPointerException.class, () -> NativeText.utf8(null, "text")).getMessage());
    }
}
