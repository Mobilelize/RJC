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
 * it as {@code &} ({@link RustIntrinsic#shares}). A name in the braces has no form, as on the JVM. A width or a precision
 * from a value ({@code 1$}, {@code .*}) is a Java integer, which the function turns into Rust's usize first: a value below 0
 * or above u16::MAX panics, as Rust's own check of the usize does (core/src/fmt/rt.rs, from_usize).
 */
final class FormatTexts {
    /** The prefix of the functions; the compiler lends every value given to one of them. */
    static final String FORMAT = "__rjc_format_", WRITE = "__rjc_writefmt_";

    private static final Map<String, String> SOURCES = new ConcurrentHashMap<>();

    private FormatTexts() {}

    /** The function for this text and number of values, or an IllegalArgumentException that says why there is none. */
    static String function(String text, int values, boolean writer) {
        var counts = new java.util.TreeSet<Integer>();
        var traits = traits(text, values, counts);
        var name = (writer ? WRITE : FORMAT) + Integer.toHexString(text.hashCode()) + "_" + values + "_" + Integer.toHexString(text.length());
        var generics = new ArrayList<String>();
        var parameters = new ArrayList<String>();
        var arguments = new ArrayList<String>();
        if (writer) parameters.add("a0: &mut std::fmt::Formatter<'_>");
        for (int index = 0; index < values; index++) {
            int position = index + (writer ? 1 : 0);
            var bounds = new ArrayList<>(traits.get(index));
            if (counts.contains(index)) bounds.add("__RjcCount");
            generics.add("V" + index + ": " + String.join(" + ", bounds));
            parameters.add("a" + position + ": V" + index);
            arguments.add(counts.contains(index) ? ", __rjc_count(&a" + position + ")" : ", a" + position);
        }
        String result = writer ? "core::result::Result<(), std::fmt::Error>" : "String";
        String call = (writer ? "write!(a0, " : "format!(") + literal(text) + String.join("", arguments) + ")";
        String source = (counts.isEmpty() ? "" : COUNT) + "#[inline]\nfn " + name + (generics.isEmpty() ? "" : "<" + String.join(", ", generics) + ">") + "(" + String.join(", ", parameters)
                + ") -> Result<" + result + ", JavaFault> {\n    __rjc_catch(move || " + call + ")\n}\n";
        String before = SOURCES.putIfAbsent(name, source);
        if (before != null && !before.equals(source)) throw new IllegalArgumentException("two format texts have one name; change one of them a little");
        return name;
    }

    /** The functions that the generated code calls; the count trait once, before the first that needs it. */
    static void write(StringBuilder generated, Set<String> called) {
        boolean[] counted = new boolean[1];
        SOURCES.keySet().stream().sorted().filter(called::contains).forEach(name -> {
            String source = SOURCES.get(name);
            if (source.startsWith(COUNT)) {
                if (counted[0]) source = source.substring(COUNT.length());
                counted[0] = true;
            }
            generated.append(source);
        });
    }

    /** A Java integer given as a width or precision: Rust's usize, or the panic of Rust's check. */
    private static final String COUNT = """
            trait __RjcCount { fn count(&self) -> i64; }
            impl __RjcCount for i8 { fn count(&self) -> i64 { i64::from(*self) } }
            impl __RjcCount for i16 { fn count(&self) -> i64 { i64::from(*self) } }
            impl __RjcCount for i32 { fn count(&self) -> i64 { i64::from(*self) } }
            impl __RjcCount for i64 { fn count(&self) -> i64 { *self } }
            impl<T: __RjcCount + ?Sized> __RjcCount for &T { fn count(&self) -> i64 { (**self).count() } }
            #[inline]
            fn __rjc_count<T: __RjcCount>(value: &T) -> usize {
                match usize::try_from(value.count()) {
                    Ok(count) if count <= u16::MAX as usize => count,
                    _ => panic!("Formatting argument out of range"),
                }
            }
            """;

    /** Whether a function of this class only reads its argument. */
    static boolean reads(String rustName, int argument) {
        return rustName.startsWith(FORMAT) || rustName.startsWith(WRITE) && argument > 0;
    }

    /** The traits that each value must have, from Rust's grammar of a format text (alloc/src/fmt.rs). */
    private static List<Set<String>> traits(String text, int values, Set<Integer> counts) {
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
            // A precision from the next value (.*) takes it before the value it formats, in Rust's grammar.
            int precision = options.contains(".*") ? next++ : -1;
            int index;
            if (position.isEmpty()) {
                index = next++;
            } else if (position.chars().allMatch(Character::isDigit)) {
                index = Integer.parseInt(position);
            } else {
                throw new IllegalArgumentException("a name in the braces has no form: Java gives its values no names");
            }
            var counted = java.util.regex.Pattern.compile("(\\d+)\\$").matcher(options);
            var named = new ArrayList<Integer>();
            while (counted.find()) named.add(Integer.parseInt(counted.group(1)));
            if (precision >= 0) named.add(precision);
            if (options.replaceAll("\\d+\\$", "").contains("$")) throw new IllegalArgumentException("a name in the braces has no form: Java gives its values no names");
            for (int count : named) {
                if (count >= values) throw new IllegalArgumentException("there is no value " + count);
                counts.add(count);
                traits.get(count).add("std::fmt::Display");
            }
            if (index >= values) throw new IllegalArgumentException("there is no value " + index);
            traits.get(index).add(trait(options.replaceAll("\\d+\\$", "").replace(".*", ".0")));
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
