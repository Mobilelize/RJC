package dev.rjc.runtime.support.process;

import dev.rjc.rust.core.result.Result;
import dev.rjc.rust.std.io.ErrorKind;
import dev.rjc.rust.std.io.IoError;
import java.util.ArrayList;
import java.util.List;

/**
 * The arguments of a program of Windows, which gets one text. Java puts quotes around some arguments and does not escape those inside;
 * here each argument is written as Rust does it (std/src/sys/args/windows.rs), in a form that Java then passes on as it is. Not a Rust item.
 */
final class CommandLine {
    private static final String PLAIN = "#$*+-./:?@\\_";

    private CommandLine() {}

    /** Whether the user told Java to escape arguments by itself, which then refuses what is escaped already. */
    private static boolean strict() {
        return "false".equalsIgnoreCase(System.getProperty("jdk.lang.Process.allowAmbiguousCommands"));
    }

    private static void repeat(StringBuilder to, int count) {
        for (int index = 0; index < count; index++) to.append('\\');
    }

    /** {@code append_arg}. Java itself quotes an argument that is empty or has any space, so that this one quotes those too. */
    static String encode(String argument) {
        boolean quote = argument.isEmpty();
        for (int index = 0; index < argument.length(); index++) quote |= Character.isWhitespace(argument.charAt(index)) || Character.isSpaceChar(argument.charAt(index));
        var text = new StringBuilder(quote ? "\"" : "");
        int slashes = 0;
        for (int index = 0; index < argument.length(); index++) {
            char unit = argument.charAt(index);
            if (unit == '"') repeat(text, slashes + 1);
            slashes = unit == '\\' ? slashes + 1 : 0;
            text.append(unit);
        }
        if (quote && slashes > 0) {
            // Java takes a text that ends with \" for one without quotes: the last backslashes stand behind the quotes, before an empty pair.
            text.setLength(text.length() - slashes);
            text.append('"');
            repeat(text, 2 * slashes);
            text.append("\"\"");
        } else if (quote) {
            text.append('"');
        }
        return text.toString();
    }

    /** {@code append_bat_arg}. */
    private static void batch(StringBuilder to, String argument) {
        boolean quote = argument.isEmpty() || argument.endsWith("\\");
        for (int index = 0; index < argument.length(); index++) {
            char unit = argument.charAt(index);
            boolean letter = unit >= '0' && unit <= '9' || unit >= 'a' && unit <= 'z' || unit >= 'A' && unit <= 'Z';
            quote |= unit < 0x80 && !letter && PLAIN.indexOf(unit) < 0 || Character.isISOControl(unit);
        }
        if (quote) to.append('"');
        int slashes = 0;
        for (int index = 0; index < argument.length(); index++) {
            char unit = argument.charAt(index);
            if (unit == '"') {
                repeat(to, slashes);
                to.append('"');
            } else if (unit == '%' || unit == '\r') {
                to.append("%%cd:~,");
            }
            slashes = unit == '\\' ? slashes + 1 : 0;
            to.append(unit);
        }
        if (quote) {
            repeat(to, slashes);
            to.append('"');
        }
    }

    /** The program and its arguments as Java's ProcessBuilder takes them on Windows. */
    static Result<List<String>, IoError> windows(String program, List<String> arguments) {
        var all = new ArrayList<String>();
        String end = program.substring(Math.max(0, program.length() - 4));
        if (!end.equalsIgnoreCase(".bat") && !end.equalsIgnoreCase(".cmd")) {
            all.add(program);
            for (String argument : arguments) {
                if (strict() && argument.indexOf('"') >= 0) return refused();
                all.add(strict() ? argument : encode(argument));
            }
            return Result.ok(all);
        }
        // A batch file is run by the command prompt, which reads its arguments by other rules: make_bat_command_line.
        if (strict()) return refused();
        var line = new StringBuilder("\"\"").append(program).append('"');
        for (String argument : arguments) {
            if (argument.indexOf('\r') >= 0 || argument.indexOf('\n') >= 0) return Result.err(IoError.simple(ErrorKind.InvalidInput, "batch file arguments are invalid"));
            batch(line.append(' '), argument);
        }
        all.add(Programs.system() + "\\cmd.exe");
        for (String option : new String[] {"/e:ON", "/v:OFF", "/d", "/c"}) all.add(option);
        all.add(line.append('"').toString());
        return Result.ok(all);
    }

    private static <T> Result<T, IoError> refused() {
        return Result.err(IoError.simple(ErrorKind.Unsupported, "Java passes on no quotes while jdk.lang.Process.allowAmbiguousCommands is false"));
    }
}
