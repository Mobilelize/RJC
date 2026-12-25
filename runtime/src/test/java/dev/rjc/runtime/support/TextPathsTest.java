package dev.rjc.runtime.support;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.rjc.rust.Panic;
import dev.rjc.rust.alloc.string.RustString;
import dev.rjc.rust.core.fmt.Fmt;
import dev.rjc.rust.core.num.IntErrorKind;
import dev.rjc.rust.core.num.ParseIntError;
import dev.rjc.rust.core.option.Option;
import dev.rjc.rust.core.str.iter.StrSplit;
import dev.rjc.rust.primitive.Char;
import dev.rjc.rust.primitive.Str;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Random;
import org.junit.jupiter.api.Test;

/** The short ways through the text functions on the JVM, against the plain rule for each. */
class TextPathsTest {
    private final Random random = new Random(20);

    /** Rust's from_ascii_radix with numbers of any size: the value or the kind of the error. */
    private static Object parsed(String text, int radix, boolean signed, int bits) {
        if (text.isEmpty()) return IntErrorKind.Empty;
        boolean plus = text.charAt(0) == '+', minus = text.charAt(0) == '-';
        if ((plus || minus) && text.length() == 1) return IntErrorKind.InvalidDigit;
        boolean negative = minus && signed;
        BigInteger low = signed ? BigInteger.ONE.shiftLeft(bits - 1).negate() : BigInteger.ZERO;
        BigInteger high = BigInteger.ONE.shiftLeft(signed ? bits - 1 : bits).subtract(BigInteger.ONE);
        BigInteger value = BigInteger.ZERO;
        for (int index = plus || negative ? 1 : 0; index < text.length(); index++) {
            char held = text.charAt(index);
            int digit = held < 128 ? Character.digit(held, radix) : -1;
            if (digit < 0) return IntErrorKind.InvalidDigit;
            value = value.multiply(BigInteger.valueOf(radix)).add(BigInteger.valueOf(negative ? -digit : digit));
            if (value.compareTo(low) < 0) return IntErrorKind.NegOverflow;
            if (value.compareTo(high) > 0) return IntErrorKind.PosOverflow;
        }
        return value;
    }

    private static void parse(String text, int radix, boolean signed, int bits) {
        Object expected = parsed(text, radix, signed, bits);
        String about = text + " radix " + radix + (signed ? " i" : " u") + bits;
        if (bits == 128) {
            var got = ParseIntError.parseWide(text, radix, signed);
            assertEquals(expected, got.isOk() ? got.unwrap() : got.unwrapErr().kind(), about);
        } else {
            var got = ParseIntError.parse(text, radix, signed, bits);
            assertEquals(expected instanceof BigInteger exact ? (Object) exact.longValue() : expected, got.isOk() ? got.unwrap() : got.unwrapErr().kind(), about);
        }
    }

    @Test
    void integersOfEveryWidth() {
        for (int bits : new int[] {8, 16, 32, 64, 128}) for (boolean signed : new boolean[] {true, false}) for (int radix = 2; radix <= 36; radix++) {
            BigInteger high = BigInteger.ONE.shiftLeft(signed ? bits - 1 : bits);
            for (int off = -radix - 1; off <= radix + 1; off++) {
                for (String sign : new String[] {"", "+", "-", "00", "-0"}) {
                    String digits = high.add(BigInteger.valueOf(off)).toString(radix);
                    parse(sign + digits, radix, signed, bits);
                    parse(sign + digits.toUpperCase(Locale.ROOT) + "0", radix, signed, bits);
                    parse(sign + digits + "~", radix, signed, bits);
                }
            }
            for (int round = 0; round < 500; round++) {
                String digits = new BigInteger(1 + random.nextInt(bits + 3), random).toString(radix);
                parse((random.nextInt(3) == 0 ? "-" : "") + digits, radix, signed, bits);
            }
            for (int held = 0; held < 0x250; held++) {
                parse(String.valueOf((char) held), radix, signed, bits);
                parse("1" + (char) held, radix, signed, bits);
            }
        }
        for (String text : new String[] {"", "+", "-", "+-1", "--1", "\uff11", "1\ud83d\ude00"}) parse(text, 10, true, 32);
        // A text that is no Rust str is refused whatever its error is.
        for (String text : new String[] {"x\ud800", "99999999999\ud800", "\udc00"}) {
            assertThrows(IllegalArgumentException.class, () -> ParseIntError.parse(text, 10, true, 32));
            assertThrows(IllegalArgumentException.class, () -> ParseIntError.parseWide(text, 10, true));
        }
        assertThrows(Panic.class, () -> ParseIntError.parse("1", 37, true, 32));
    }

    private static void fixed(double value, int decimals) {
        String expected = new BigDecimal(Math.abs(value)).setScale(decimals, RoundingMode.HALF_EVEN).toPlainString();
        String sign = Double.doubleToRawLongBits(value) < 0 ? "-" : "";
        assertEquals(sign + expected, Fmt.format("{:.*}", decimals, value).asStr(), value + " with " + decimals);
    }

    @Test
    void floatsWithAPrecision() {
        for (int decimals = 0; decimals < 21; decimals++) {
            for (double value : new double[] {0, -0.0, 0.5, 1.5, 2.5, 0.25, 0.125, 0.375, 9.5, 99.995, 0.999999999, 1e15, 4503599627370497.5, 9007199254740993.0,
                    1e22, 1e300, Double.MAX_VALUE, Double.MIN_VALUE, 0.0078125, 0.0078124, 1 / 3.0, 0.1f, 16777216.5}) {
                fixed(value, decimals);
                fixed(-value, decimals);
            }
            for (int round = 0; round < 3000; round++) {
                fixed(random.nextDouble() * (1L << random.nextInt(54)), decimals);
                fixed(random.nextInt(1 << 20) / 1024.0, decimals);       // many exact halves
                fixed(Math.scalb(1 + random.nextDouble(), random.nextInt(80) - 20), decimals);
            }
        }
    }

    private String text(int most) {
        String[] some = {"a", ",", " ", "\t", "\u0085", "\u00a0", "\u00e9", "\u2003", "\u65e5", "\ud83d\ude00", "\ud83d\ude01", "b"};
        int kinds = 1 + random.nextInt(some.length);
        var text = new StringBuilder();
        for (int left = random.nextInt(most); left > 0; left--) text.append(some[random.nextInt(kinds)]);
        return text.toString();
    }

    /** A char and the white space, against a function that says the same, from both ends in any order. */
    @Test
    void searchesForAChar() {
        int[] wanted = {',', 'a', 0xe9, 0x65e5, 0x1f600, 'z'};
        for (int round = 0; round < 60_000; round++) {
            String text = text(12);
            int symbol = wanted[random.nextInt(wanted.length)];
            StrSplit fast = Str.splitChar(text, symbol), plain = Str.splitBy(text, held -> held == symbol);
            for (int step = 0; step < 14; step++) {
                boolean back = random.nextBoolean();
                assertEquals(back ? plain.nextBack() : plain.next(), back ? fast.nextBack() : fast.next(), text);
            }
            assertEquals(Str.findBy(text, held -> held == symbol), Str.findChar(text, symbol), text);
            assertEquals(Str.rfindBy(text, held -> held == symbol), Str.rfindChar(text, symbol), text);
            assertEquals(Str.trimMatchesBy(text, held -> held == symbol), Str.trimMatchesChar(text, symbol), text);
            assertEquals(Str.startsWithBy(text, held -> held == symbol), Str.startsWithChar(text, symbol), text);
            assertEquals(Str.endsWithBy(text, held -> held == symbol), Str.endsWithChar(text, symbol), text);
            assertEquals(Str.trimMatchesBy(text, Char::isWhitespace), Str.trim(text), text);
        }
        for (int held = 0; held <= 0x10ffff; held++) {
            if (held >= 0xd800 && held <= 0xdfff) continue;
            assertEquals(Char.isWhitespace(held), Str.trim(new String(Character.toChars(held))).isEmpty(), Integer.toHexString(held));
        }
    }

    @Test
    void lengthsAndCases() {
        for (int round = 0; round < 20_000; round++) {
            String text = text(round % 20 == 0 ? 2000 : 80);
            assertEquals(text.getBytes(StandardCharsets.UTF_8).length, Str.len(text), text);
            assertEquals(text.codePointCount(0, text.length()), Str.chars(text).count(), text);
            var chars = Str.chars(text);
            chars.next();
            long left = chars.clone().count();
            long counted = 0;
            while (chars.next().isSome()) counted++;
            assertEquals(counted, left, text);
            RustString owned = Str.toOwned(text);
            assertEquals(text, owned.asStr());
            assertEquals(owned.len(), owned.capacity());
        }
        var ascii = new StringBuilder();
        for (char held = 0; held < 0x80; held++) ascii.append(held);
        for (String text : new String[] {"", "aZ", ascii.toString(), ascii + "\u00e9\u212a", "\u00df\u0130"}) {
            var upper = new StringBuilder();
            var lower = new StringBuilder();
            text.codePoints().forEach(held -> {
                upper.appendCodePoint(held >= 'a' && held <= 'z' ? held - 32 : held);
                lower.appendCodePoint(held >= 'A' && held <= 'Z' ? held + 32 : held);
            });
            assertEquals(upper.toString(), Str.toAsciiUppercase(text).asStr());
            assertEquals(lower.toString(), Str.toAsciiLowercase(text).asStr());
            assertEquals(text.toUpperCase(Locale.ROOT), Str.toUppercase(text).asStr());
            assertEquals(text.toLowerCase(Locale.ROOT), Str.toLowercase(text).asStr());
            assertEquals(text.length(), Str.toUppercase(text).capacity() - (Str.len(text) - text.length()));
        }
        assertThrows(IllegalArgumentException.class, () -> Str.toUppercase("a\ud800"));
        assertThrows(IllegalArgumentException.class, () -> Str.len("a\ud800"));
    }

    @Test
    void everyCharPushedAndPopped() {
        for (int held = 0; held <= 0x10ffff; held++) {
            if (held >= 0xd800 && held <= 0xdfff) continue;
            var text = new RustString();
            text.push('x');
            text.push(held);
            assertEquals(new StringBuilder("x").appendCodePoint(held).toString(), text.asStr());
            assertEquals(Option.some(held), text.pop());
            assertEquals(1, text.len());
        }
        assertThrows(Panic.class, () -> new RustString().push(0xd800));
        assertThrows(Panic.class, () -> new RustString().push(-1));
    }
}
