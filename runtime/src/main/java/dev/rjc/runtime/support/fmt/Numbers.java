package dev.rjc.runtime.support.fmt;

import dev.rjc.rust.core.fmt.Alignment;
import dev.rjc.rust.core.fmt.DebugAsHex;
import dev.rjc.rust.core.fmt.FmtError;
import dev.rjc.rust.core.fmt.Formatter;
import dev.rjc.rust.core.option.Option;
import dev.rjc.rust.core.result.Result;
import dev.rjc.rust.primitive.F32;
import dev.rjc.rust.primitive.F64;
import dev.rjc.rust.primitive.Tuple0;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.Locale;

/** How Rust prints a number (core/src/fmt/num.rs and float.rs). Not a Rust item. */
final class Numbers {
    private Numbers() {}

    /** An integer of Java with the bits of its Rust type; a Java {@code char} is a u16. Null for anything else. */
    static Whole whole(Object value) {
        if (value instanceof Byte number) return new Whole(BigInteger.valueOf(number), 8);
        if (value instanceof Short number) return new Whole(BigInteger.valueOf(number), 16);
        if (value instanceof Character number) return new Whole(BigInteger.valueOf(number), 16);
        if (value instanceof Integer number) return new Whole(BigInteger.valueOf(number), 32);
        if (value instanceof Long number) return new Whole(BigInteger.valueOf(number), 64);
        return null;
    }

    /** {@code bits}: those of the type, or 0 where they are not known. */
    record Whole(BigInteger value, int bits) {
        Result<Tuple0, FmtError> decimal(Formatter f) {
            return f.padIntegral(value.signum() >= 0, "", value.bitLength() < 64 ? Long.toString(value.longValue()).substring(value.signum() < 0 ? 1 : 0) : value.abs().toString());
        }

        Result<Tuple0, FmtError> debug(Formatter f) {
            Option<DebugAsHex> hex = f.options().getDebugAsHex();
            return hex.isNone() ? decimal(f) : radix(f, 16, hex.unwrap() == DebugAsHex.Upper);
        }

        /** In base 2, 8 or 16: the bits of a negative number, as Rust shows them. */
        Result<Tuple0, FmtError> radix(Formatter f, int radix, boolean upper) {
            if (value.signum() < 0 && bits == 0) throw Shown.noForm("the bits of a negative number in this value of the library");
            String digits = (value.signum() < 0 ? value.add(BigInteger.ONE.shiftLeft(bits)) : value).toString(radix);
            return f.padIntegral(true, radix == 16 ? "0x" : radix == 8 ? "0o" : "0b", upper ? digits.toUpperCase(Locale.ROOT) : digits);
        }

        Result<Tuple0, FmtError> exponent(Formatter f, boolean upper) {
            BigDecimal exact = new BigDecimal(value.abs());
            return parts(f, value.signum() < 0 ? "-" : f.signPlus() ? "+" : "", scientific(exact, exact, f.precision(), upper));
        }
    }

    private static int given(Option<Long> count) {
        return count.isSome() ? (int) (long) count.unwrap() : 0;
    }

    /** A float. {@code single}: an f32, whose shortest digits are fewer. */
    static Result<Tuple0, FmtError> floating(Formatter f, double value, boolean single, boolean debug) {
        double abs = Math.abs(value);
        String digits;
        if (Double.isNaN(value)) digits = "NaN";
        else if (Double.isInfinite(value)) digits = "inf";
        else if (f.precision().isSome()) digits = fixed(abs, given(f.precision()));
        else if (debug) digits = single ? F32.debug((float) abs) : F64.debug(abs);
        else digits = shortest(abs, single).toPlainString();
        return parts(f, sign(f, value), digits);
    }

    static Result<Tuple0, FmtError> exponent(Formatter f, double value, boolean single, boolean upper) {
        double abs = Math.abs(value);
        String digits = Double.isNaN(value) ? "NaN" : Double.isInfinite(value) ? "inf"
                : scientific(new BigDecimal(abs), shortest(abs, single), f.precision(), upper);
        return parts(f, sign(f, value), digits);
    }

    /** The exact value rounded to a number of decimals, half to even. */
    static String fixed(double abs, int decimals) {
        int fractionBits = abs == 0 ? 1 : 52 - Math.getExponent(abs);
        if (decimals > 17 || fractionBits < 1 || fractionBits > 59) return new BigDecimal(abs).setScale(decimals, RoundingMode.HALF_EVEN).toPlainString();
        // The value is bits / 2^fractionBits exactly. What is left stays below 2^59, so ten times as much fits in a long.
        long bits = abs == 0 ? 0 : Double.doubleToRawLongBits(abs) & (1L << 52) - 1 | 1L << 52, mask = (1L << fractionBits) - 1;
        long whole = bits >>> fractionBits, left = bits & mask, fraction = 0, scale = 1;
        for (int count = 0; count < decimals; count++) {
            left *= 10;
            fraction = fraction * 10 + (left >>> fractionBits);
            left &= mask;
            scale *= 10;
        }
        long half = 1L << fractionBits - 1;
        if (left > half || left == half && ((decimals == 0 ? whole : fraction) & 1) != 0) {
            if (decimals == 0 || ++fraction == scale) {
                whole++;
                fraction = 0;
            }
        }
        if (decimals == 0) return Long.toString(whole);
        // The scale before the fraction keeps its zeros at the front; its own 1 becomes the point.
        var text = new StringBuilder(24).append(whole);
        int point = text.length();
        text.append(scale + fraction).setCharAt(point, '.');
        return text.toString();
    }

    private static BigDecimal shortest(double abs, boolean single) {
        if (abs == 0) return BigDecimal.ZERO;
        BigDecimal digits = new BigDecimal(single ? F32.debug((float) abs) : F64.debug(abs)).stripTrailingZeros();
        return digits.scale() < 0 ? digits.setScale(0) : digits;
    }

    private static String sign(Formatter f, double value) {
        if (Double.isNaN(value)) return "";
        return Double.doubleToRawLongBits(value) < 0 ? "-" : f.signPlus() ? "+" : "";
    }

    /** {@code 1.5e3}: the shortest digits, or the exact value rounded to a precision. */
    private static String scientific(BigDecimal exact, BigDecimal shortest, Option<Long> precision, boolean upper) {
        BigDecimal value = (precision.isNone() ? shortest : exact.round(new MathContext(given(precision) + 1, RoundingMode.HALF_EVEN))).stripTrailingZeros();
        var text = new StringBuilder(value.signum() == 0 ? "0" : value.unscaledValue().toString());
        int exponent = value.signum() == 0 ? 0 : text.length() - 1 - value.scale();
        while (text.length() <= given(precision)) text.append('0');
        if (text.length() > 1) text.insert(1, '.');
        return text.append(upper ? 'E' : 'e').append(exponent).toString();
    }

    /** {@code Formatter::pad_formatted_parts}. */
    private static Result<Tuple0, FmtError> parts(Formatter f, String sign, String digits) {
        int width = given(f.width());
        if (width == 0 || !f.signAwareZeroPad()) return padded(f, sign + digits, Alignment.Right);
        var text = new StringBuilder(sign);
        for (int missing = width - sign.length() - digits.length(); missing > 0; missing--) text.append('0');
        return f.writeStr(text.append(digits).toString());
    }

    /** A text with the fill around it that the width asks for ({@code Formatter::padding}). */
    static Result<Tuple0, FmtError> padded(Formatter f, String text, Alignment otherwise) {
        int missing = Math.max(0, given(f.width()) - text.codePointCount(0, text.length()));
        if (missing == 0) return f.writeStr(text);
        Alignment align = f.align().unwrapOr(otherwise);
        int before = align == Alignment.Left ? 0 : align == Alignment.Right ? missing : missing / 2;
        var all = new StringBuilder();
        for (int index = 0; index < before; index++) all.appendCodePoint(f.fill());
        all.append(text);
        for (int index = before; index < missing; index++) all.appendCodePoint(f.fill());
        return f.writeStr(all.toString());
    }
}
