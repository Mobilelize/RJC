package dev.rjc.compiler.nativebridge;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * {@code Fmt.format(text, values)} and {@code formatter.writeFmt(text, values)} in native code: a constant text becomes
 * Rust's own {@code format!} or {@code write!}, in a function of its own, so that rustc reads the text as Rust does.
 * The JVM reads the same text when it runs (runtime/support/fmt/Template), with the same grammar.
 *
 * <p>Each value is generic, bounded by the traits that its places in the text name, and only read: the compiler lends
 * it as {@code &} ({@link RustIntrinsic#shares}). A name in the braces has no form, as on the JVM, and neither has a
 * width or a precision from a value ({@code 1$}, {@code .*}): Rust takes a usize there, Java an int.
 */
final class FormatTexts {
    /** The prefix of the functions; the compiler lends every value given to one of them. */
    static final String FORMAT = "__rjc_format_", WRITE = "__rjc_writefmt_";

    private static final Map<String, String> SOURCES = new ConcurrentHashMap<>();

    private FormatTexts() {}

    /** The function for this text and number of values, or an IllegalArgumentException that says why there is none. */
    static String function(String text, int values, boolean writer) {
        var traits = traits(text, values);
        var name = (writer ? WRITE : FORMAT) + Integer.toHexString(text.hashCode()) + "_" + values + "_" + Integer.toHexString(text.length());
        var generics = new ArrayList<String>();
        var parameters = new ArrayList<String>();
        var arguments = new ArrayList<String>();
        if (writer) parameters.add("a0: &mut std::fmt::Formatter<'_>");
        for (int index = 0; index < values; index++) {
            int position = index + (writer ? 1 : 0);
            generics.add("V" + index + ": " + String.join(" + ", traits.get(index)));
            parameters.add("a" + position + ": V" + index);
            arguments.add(", a" + position);
        }
        String result = writer ? "core::result::Result<(), std::fmt::Error>" : "String";
        String call = (writer ? "write!(a0, " : "format!(") + literal(text) + String.join("", arguments) + ")";
        String source = "#[inline]\nfn " + name + (generics.isEmpty() ? "" : "<" + String.join(", ", generics) + ">") + "(" + String.join(", ", parameters)
                + ") -> Result<" + result + ", JavaFault> {\n    __rjc_catch(move || " + call + ")\n}\n";
        String before = SOURCES.putIfAbsent(name, source);
        if (before != null && !before.equals(source)) throw new IllegalArgumentException("two format texts have one name; change one of them a little");
        return name;
    }

    /** The functions that the generated code calls. */
    static void write(StringBuilder generated, Set<String> called) {
        SOURCES.keySet().stream().sorted().filter(called::contains).forEach(name -> generated.append(SOURCES.get(name)));
    }

    /** Whether a function of this class only reads its argument. */
    static boolean reads(String rustName, int argument) {
        return rustName.startsWith(FORMAT) || rustName.startsWith(WRITE) && argument > 0;
    }

    /** The traits that each value must have, from Rust's grammar of a format text (alloc/src/fmt.rs). */
    private static List<Set<String>> traits(String text, int values) {
        var traits = new ArrayList<Set<String>>();
        for (int index = 0; index < values; index++) traits.add(new LinkedHashSet<>());
        int next = 0;
        for (int at = 0; at < text.length(); at++) {
            char letter = text.charAt(at);
            if ((letter == '{' || letter == '}') && at + 1 < text.length() && text.charAt(at + 1) == letter) {
                at++;
                continue;
            }
            if (letter == '}') throw new IllegalArgumentException("a } that closes nothing is written }}");
            if (letter != '{') continue;
            int end = text.indexOf('}', at);
            if (end < 0) throw new IllegalArgumentException("a { is not closed");
            String inside = text.substring(at + 1, end).strip();
            at = end;
            int colon = inside.indexOf(':');
            String position = colon < 0 ? inside : inside.substring(0, colon), options = colon < 0 ? "" : inside.substring(colon + 1);
            int index;
            if (position.isEmpty()) {
                index = next++;
            } else if (position.chars().allMatch(Character::isDigit)) {
                index = Integer.parseInt(position);
            } else {
                throw new IllegalArgumentException("a name in the braces has no form: Java gives its values no names");
            }
            if (options.contains("$") || options.contains(".*")) {
                throw new IllegalArgumentException("a width or precision from a value has no native form: Rust takes a usize there");
            }
            if (index >= values) throw new IllegalArgumentException("there is no value " + index);
            traits.get(index).add(trait(options));
        }
        for (int index = 0; index < values; index++) if (traits.get(index).isEmpty()) throw new IllegalArgumentException("the text does not use value " + index);
        return traits;
    }

    private static String trait(String options) {
        if (options.endsWith("?")) return "std::fmt::Debug";
        if (options.isEmpty()) return "std::fmt::Display";
        return switch (options.charAt(options.length() - 1)) {
            case 'x' -> "std::fmt::LowerHex";
            case 'X' -> "std::fmt::UpperHex";
            case 'o' -> "std::fmt::Octal";
            case 'b' -> "std::fmt::Binary";
            case 'e' -> "std::fmt::LowerExp";
            case 'E' -> "std::fmt::UpperExp";
            default -> "std::fmt::Display";
        };
    }

    /** The text as a Rust string literal. */
    private static String literal(String text) {
        var literal = new StringBuilder("\"");
        for (int at = 0; at < text.length(); ) {
            int point = text.codePointAt(at);
            if (Character.isSurrogate((char) point)) throw new IllegalArgumentException("the text has half a UTF-16 pair, which no Rust text has");
            if (point == '"' || point == '\\') literal.append('\\').append((char) point);
            else if (point < 0x20 || point == 0x7f) literal.append(String.format("\\u{%x}", point));
            else literal.appendCodePoint(point);
            at += Character.charCount(point);
        }
        return literal.append('"').toString();
    }
}
