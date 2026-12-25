package dev.rjc.runtime.support.fmt;

import dev.rjc.rust.Panic;
import dev.rjc.rust.core.fmt.Alignment;
import dev.rjc.rust.core.fmt.DebugAsHex;
import dev.rjc.rust.core.fmt.FmtError;
import dev.rjc.rust.core.fmt.FmtWrite;
import dev.rjc.rust.core.fmt.Formatter;
import dev.rjc.rust.core.fmt.FormattingOptions;
import dev.rjc.rust.core.fmt.Sign;
import dev.rjc.rust.core.option.Option;
import dev.rjc.rust.core.result.Result;
import dev.rjc.rust.primitive.Tuple0;

/**
 * Rust's {@code format_args!} at run time: {@code {}}, {@code {:?}}, {@code {1:>+8.2}} and so on (the grammar in
 * alloc/src/fmt.rs). Rust checks the text when it compiles; here a wrong one is an IllegalArgumentException. A name
 * in the braces has no form, as a Java call has no names for its arguments.
 */
public final class Template {
    private final String text;
    private final Object[] values;
    private final boolean[] used;
    private int at, next;

    private Template(String text, Object[] values) {
        this.text = text;
        this.values = values;
        used = new boolean[values.length];
    }

    /** A writer that appends to {@code text} and never fails. */
    public static FmtWrite into(StringBuilder text) {
        return part -> {
            text.append(part);
            return Result.ok(Tuple0.UNIT);
        };
    }

    /** What {@code format!} and {@code to_string} do with the result: an error of a value's own is a Panic. */
    public static void done(Result<Tuple0, FmtError> result) {
        if (result.isErr()) throw new Panic("a formatting trait implementation returned an error when the underlying stream did not: Error");
    }

    public static Result<Tuple0, FmtError> write(FmtWrite out, String template, Object... values) {
        return new Template(template, values).write(out);
    }

    private IllegalArgumentException wrong(String why) {
        return new IllegalArgumentException("the format text \"" + text + "\": " + why);
    }

    private Result<Tuple0, FmtError> write(FmtWrite out) {
        var literal = new StringBuilder();
        while (at < text.length()) {
            char letter = text.charAt(at++);
            if ((letter == '{' || letter == '}') && at < text.length() && text.charAt(at) == letter) {
                at++;
            } else if (letter == '}') {
                throw wrong("a } that closes nothing is written }}");
            } else if (letter == '{') {
                if (literal.length() > 0) {
                    var written = out.writeStr(literal.toString());
                    if (written.isErr()) return written;
                    literal.setLength(0);
                }
                var shown = argument(out);
                if (shown.isErr()) return shown;
                continue;
            }
            literal.append(letter);
        }
        for (int index = 0; index < used.length; index++) if (!used[index]) throw wrong("it does not use argument " + index);
        return literal.length() > 0 ? out.writeStr(literal.toString()) : Result.ok(Tuple0.UNIT);
    }

    private boolean next(char letter) {
        if (at >= text.length() || text.charAt(at) != letter) return false;
        at++;
        return true;
    }

    /** A number in the text, or -1. */
    private int number() {
        int from = at, number = 0;
        for (; at < text.length() && text.charAt(at) >= '0' && text.charAt(at) <= '9'; at++) {
            if (at - from < 5) number = number * 10 + text.charAt(at) - '0';
        }
        if (from == at) return -1;
        if (at - from > 5 || number > 65535) throw wrong("a number in it is larger than 65535");
        return number;
    }

    private Object value(int index) {
        if (index >= values.length) throw wrong("there is no argument " + index);
        used[index] = true;
        return values[index];
    }

    /**
     * A width or precision from a value. Rust's is a usize and panics above u16::MAX (core/src/fmt/rt.rs, from_usize); a Java
     * number below 0 has no usize and panics the same way, as native code does. A value that is no integer is the text's error.
     */
    private int count(int index) {
        Object value = value(index);
        if (!(value instanceof Byte || value instanceof Short || value instanceof Integer || value instanceof Long)) {
            throw wrong("argument " + index + " is no width or precision");
        }
        long count = ((Number) value).longValue();
        if (count < 0 || count > 65535) throw new dev.rjc.rust.Panic("Formatting argument out of range");
        return (int) count;
    }

    private static Alignment alignment(int letter) {
        return letter == '<' ? Alignment.Left : letter == '^' ? Alignment.Center : letter == '>' ? Alignment.Right : null;
    }

    private Result<Tuple0, FmtError> argument(FmtWrite out) {
        int index = number();
        var options = new FormattingOptions();
        char type = next(':') ? options(options) : ' ';
        while (next(' ')) { }
        if (!next('}')) throw wrong("what stands at " + at + " is not understood");
        Object value = value(index >= 0 ? index : next++);
        var f = new Formatter(out, options);
        return type == '?' ? Shown.debug(value, f) : type == ' ' ? Shown.display(value, f) : Shown.number(value, type, f);
    }

    /** What follows the colon; returns the kind, a space for Display. */
    private char options(FormattingOptions options) {
        if (at < text.length()) {
            int fill = text.codePointAt(at), after = at + Character.charCount(fill);
            if (after < text.length() && alignment(text.charAt(after)) != null) {
                options.fill(fill);
                at = after;
            }
            Alignment align = at < text.length() ? alignment(text.charAt(at)) : null;
            if (align != null) {
                options.align(Option.some(align));
                at++;
            }
        }
        if (next('+')) options.sign(Option.some(Sign.Plus));
        else if (next('-')) options.sign(Option.some(Sign.Minus));
        if (next('#')) options.alternate(true);
        if (text.startsWith("0", at) && !text.startsWith("0$", at)) {
            at++;
            options.signAwareZeroPad(true);
        }
        int width = number();
        if (width >= 0) options.width(Option.some(next('$') ? count(width) : width));
        if (next('.')) {
            if (next('*')) {
                options.precision(Option.some(count(next++)));
            } else {
                int precision = number();
                if (precision < 0) throw wrong("a precision is missing");
                options.precision(Option.some(next('$') ? count(precision) : precision));
            }
        }
        char type = at < text.length() && "xXobeE".indexOf(text.charAt(at)) >= 0 ? text.charAt(at++) : ' ';
        if (!next('?')) return type;
        if (type == 'x' || type == 'X') options.debugAsHex(Option.some(type == 'x' ? DebugAsHex.Lower : DebugAsHex.Upper));
        else if (type != ' ') throw wrong("it has an unknown kind");
        return '?';
    }
}
