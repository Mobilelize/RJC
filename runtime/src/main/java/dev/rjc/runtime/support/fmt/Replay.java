package dev.rjc.runtime.support.fmt;

import dev.rjc.rust.core.fmt.FmtError;
import dev.rjc.rust.core.fmt.Formatter;
import dev.rjc.rust.core.result.Result;
import dev.rjc.rust.primitive.Tuple0;
import java.math.BigInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Prints the plain Debug text of a library value again with the options of a formatter: over several lines, or with
 * a width for each number. The text is that of Rust's builders, whose shape is fixed, so it can be read back.
 */
final class Replay {
    private static final Pattern ELEMENT = Pattern.compile("([IUF])(8|16|32|64|128|Size)$");
    private static final Pattern WHOLE = Pattern.compile("-?\\d+"), FLOAT = Pattern.compile("-?(?:\\d+(?:\\.\\d+)?(?:e-?\\d+)?|inf)|NaN");

    private final String text;
    private final char kind;        // of the elements: I, U, F, or 0 where the class does not tell
    private final int bits;
    private int at;
    private boolean stopped;        // the writer failed, so that the text is not read to its end

    private Replay(String text, Class<?> type) {
        this.text = text;
        Matcher element = ELEMENT.matcher(type.getSimpleName());
        boolean known = element.find();
        kind = known ? element.group(1).charAt(0) : 0;
        bits = !known ? 0 : element.group(2).equals("Size") ? 64 : Integer.parseInt(element.group(2));
    }

    static Result<Tuple0, FmtError> write(String text, Class<?> type, Formatter f) {
        return Shown.plain(f) ? f.writeStr(text) : new Replay(text, type).value(f);
    }

    private boolean next(String part) {
        if (!text.startsWith(part, at)) return false;
        at += part.length();
        return true;
    }

    /** One value of the text. The builders do not call this any more once the writer has failed. */
    private Result<Tuple0, FmtError> value(Formatter f) {
        Result<Tuple0, FmtError> result = read(f);
        stopped |= result.isErr();
        return result;
    }

    /** Whether a builder has read nothing since {@code before}, as its writer failed. */
    private boolean failed(int before) {
        return stopped |= at == before;
    }

    private Result<Tuple0, FmtError> read(Formatter f) {
        if (text.startsWith("\"", at) || text.startsWith("'", at) || text.startsWith("b\"", at)) return quoted(f);
        if (next("()")) return f.pad("()");
        if (next("[")) {
            var list = f.debugList();
            while (!next("]")) {
                int before = at;
                list.entryWith(this::value);
                if (failed(before)) return list.finish();
                next(", ");
            }
            return list.finish();
        }
        if (text.startsWith("{", at)) return map() ? map(f) : set(f);
        int from = at;
        while (at < text.length() && ",()[]{}: ".indexOf(text.charAt(at)) < 0) at++;
        String name = text.substring(from, at);
        if (next("(")) {
            var tuple = f.debugTuple(name);
            while (!next(")")) {
                if (next("..)")) return tuple.finishNonExhaustive();
                int before = at;
                tuple.fieldWith(this::value);
                if (failed(before)) return tuple.finish();
                if (!next(", ")) next(",");
            }
            return tuple.finish();
        }
        if (next(" { ")) {
            var struct = f.debugStruct(name);
            while (!next(" }")) {
                if (next(".. }")) return struct.finishNonExhaustive();
                int colon = text.indexOf(": ", at), before = colon + 2;
                String field = text.substring(at, colon);
                at = before;
                struct.fieldWith(field, this::value);
                if (failed(before)) return struct.finish();
                next(", ");
            }
            return struct.finish();
        }
        return word(name, f);
    }

    private Result<Tuple0, FmtError> quoted(Formatter f) {
        int from = at;
        if (text.charAt(at) == 'b') at++;
        char quote = text.charAt(at++);
        while (text.charAt(at) != quote) at += text.charAt(at) == '\\' ? 2 : 1;
        return f.writeStr(text.substring(from, ++at));
    }

    private Result<Tuple0, FmtError> set(Formatter f) {
        at++;
        var set = f.debugSet();
        while (!next("}")) {
            int before = at;
            set.entryWith(this::value);
            if (failed(before)) return set.finish();
            next(", ");
        }
        return set.finish();
    }

    private Result<Tuple0, FmtError> map(Formatter f) {
        at++;
        var map = f.debugMap();
        while (!next("}")) {
            int before = at;
            map.keyWith(this::value);
            if (failed(before)) return map.finish();
            next(": ");
            before = at;
            map.valueWith(this::value);
            if (failed(before)) return map.finish();
            next(", ");
        }
        return map.finish();
    }

    /** Whether the first entry after the brace has a key. */
    private boolean map() {
        int depth = 0;
        for (int index = at + 1; index < text.length(); index++) {
            char letter = text.charAt(index);
            if (letter == '"' || letter == '\'') {
                while (text.charAt(++index) != letter) if (text.charAt(index) == '\\') index++;
            } else if ("([{".indexOf(letter) >= 0) {
                depth++;
            } else if (")]}".indexOf(letter) >= 0) {
                if (depth-- == 0) return false;
            } else if (depth == 0 && letter == ',') {
                return false;
            } else if (depth == 0 && text.startsWith(": ", index)) {
                return true;
            }
        }
        return false;
    }

    private Result<Tuple0, FmtError> word(String word, Formatter f) {
        int range = word.indexOf("..");
        if (range >= 0) {
            int end = range + (word.startsWith("..=", range) ? 3 : 2);
            if (range > 0) {
                var start = word(word.substring(0, range), f);
                if (start.isErr()) return start;
            }
            var dots = f.writeStr(word.substring(range, end));
            return dots.isErr() || end == word.length() ? dots : word(word.substring(end), f);
        }
        if (word.equals("true") || word.equals("false")) return f.pad(word);
        if (kind != 'F' && WHOLE.matcher(word).matches()) return new Numbers.Whole(new BigInteger(word), bits).debug(f);
        if (FLOAT.matcher(word).matches()) {
            if (f.precision().isSome() && kind == 0) throw Shown.noForm("with a precision a float in this value of the library");
            String java = word.replace("inf", "Infinity");
            return bits == 32 ? Numbers.floating(f, Float.parseFloat(java), true, true) : Numbers.floating(f, Double.parseDouble(java), false, true);
        }
        return f.writeStr(word);
    }
}
