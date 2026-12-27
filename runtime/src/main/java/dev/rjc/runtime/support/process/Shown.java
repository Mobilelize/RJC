package dev.rjc.runtime.support.process;

import dev.rjc.runtime.support.PathParts;
import dev.rjc.rust.alloc.vec.VecU8;
import dev.rjc.rust.core.option.Option;
import dev.rjc.rust.core.str.Utf8Error;
import dev.rjc.rust.primitive.Char;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

/** Rust's Debug texts of a command and of its output. Not a Rust item. */
public final class Shown {
    private Shown() {}

    /** A text in quotes. */
    public static String debug(String text) {
        var shown = new StringBuilder("\"");
        text.codePoints().forEach(point -> {
            if (point == '\'') {
                shown.append('\'');
                return;
            }
            var units = Char.escapeDebug(point);
            for (Option<Integer> unit = units.next(); unit.isSome(); unit = units.next()) shown.appendCodePoint(unit.unwrap());
        });
        return shown.append('"').toString();
    }

    /** A text that Rust keeps as a CString, which Unix wants for a program, its arguments and its directory: ASCII is escaped byte by byte (ByteStr, core/src/bstr/mod.rs). */
    private static String kept(String text) {
        if (PathParts.WINDOWS) return debug(text);
        var shown = new StringBuilder("\"");
        text.codePoints().forEach(point -> {
            if (point > 0 && point < 0x80 && point != '\t' && point != '\n' && point != '\r' && (point < ' ' || point == 0x7f)) {
                shown.append("\\x").append(Character.forDigit(point >> 4, 16)).append(Character.forDigit(point & 15, 16));
                return;
            }
            var units = Char.escapeDebug(point);
            for (Option<Integer> unit = units.next(); unit.isSome(); unit = units.next()) shown.appendCodePoint(unit.unwrap());
        });
        return shown.append('"').toString();
    }

    /** The bytes of an output: a text if they are UTF-8, else numbers. */
    public static String debug(VecU8 bytes) {
        int length = (int) bytes.len();
        return Utf8Error.check(bytes.array(), 0, length) == null ? debug(new String(bytes.array(), 0, length, StandardCharsets.UTF_8)) : bytes.toString();
    }

    /** {@code Debug} of {@code Command}. */
    public static String command(String program, List<String> arguments, Variables variables, String directory) {
        var shown = new StringBuilder();
        if (!PathParts.WINDOWS) {
            if (directory != null) shown.append("cd ").append(kept(directory)).append(" && ");
            if (variables.cleared()) shown.append("env -i ");
            boolean first = !variables.cleared();
            for (Map.Entry<String, String> change : variables.changes().entrySet()) {
                if (change.getValue() != null) continue;
                shown.append(first ? "env " : "").append("-u ").append(change.getKey()).append(' ');
                first = false;
            }
            for (Map.Entry<String, String> change : variables.changes().entrySet()) {
                if (change.getValue() != null) shown.append(change.getKey()).append('=').append(debug(change.getValue())).append(' ');
            }
        }
        shown.append(kept(program));
        for (String argument : arguments) shown.append(' ').append(kept(argument));
        return shown.toString();
    }
}
