package dev.rjc.compiler.nativebridge;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** The documentation comments of a Rust file as Javadoc, so that an IDE shows them where Java calls the function. */
final class RustDocs {
    private RustDocs() {}

    /**
     * The comment lines of the declaration that this token belongs to, without their slashes; empty when it has none, also when other code
     * stands before it on its line: the comment above is that one's.
     */
    static List<String> before(RustModule module, int index) {
        var tokens = module.tokens;
        int line = tokens.get(index).line(), depth = 0;
        for (int at = index - 1; at >= 0 && tokens.get(at).line() == line; at--) {
            String text = tokens.get(at).text();
            if (text.equals(")") || text.equals("]")) depth++;
            else if (depth > 0 && (text.equals("(") || text.equals("["))) depth--;
            else if (depth == 0 && List.of("(", "{", "}", ",", ";").contains(text)) return List.of();
        }
        return before(lines(module.file), line);
    }

    /** As Rust does: empty lines, attributes and other comments may stand between a comment and its declaration. */
    private static List<String> before(List<String> lines, int line) {
        var found = new ArrayList<String>();
        for (int at = Math.min(line, lines.size() + 1) - 2; at >= 0; at--) {
            String text = lines.get(at).strip();
            if (text.isEmpty() || text.startsWith("//") && !text.startsWith("//!") && (!text.startsWith("///") || text.startsWith("////"))) continue;
            if (text.startsWith("///")) {
                found.addFirst(unindented(text.substring(3)));
            } else if (text.endsWith("*/")) {
                int first = at;
                while (first > 0 && !lines.get(first).contains("/*")) first--;
                // Code before it, or the comment of a module.
                if (!lines.get(first).strip().startsWith("/*") || lines.get(first).strip().startsWith("/*!")) break;
                found.addAll(0, block(lines, first, at));
                at = first;
            } else {
                int first = attribute(lines, at);
                if (first < 0) break;
                at = first;
            }
        }
        return found;
    }

    /** The first line of the attribute that ends on this line, or -1 when none does. */
    private static int attribute(List<String> lines, int last) {
        int open = 0;
        for (int at = last; at >= 0; at--) {
            String text = lines.get(at).strip();
            if (at == last && !text.endsWith("]")) return -1;
            for (char next : text.toCharArray()) open += next == ']' ? 1 : next == '[' ? -1 : 0;
            if (open <= 0) return open == 0 && text.startsWith("#[") ? at : -1;
        }
        return -1;
    }

    /** The comment of the file itself, without the part that names its crates. */
    static List<String> of(Path file) {
        var found = new ArrayList<String>();
        boolean manifest = false;
        for (String line : lines(file)) {
            String text = line.strip();
            if (text.isEmpty() && found.isEmpty() || text.startsWith("#!")) continue;
            if (!text.startsWith("//!")) break;
            text = unindented(text.substring(3));
            if (manifest) {
                manifest = !text.strip().equals("```");
            } else if (text.strip().equals("```cargo")) {
                manifest = true;
            } else {
                found.add(text);
            }
        }
        while (!found.isEmpty() && found.getLast().isBlank()) found.removeLast();
        while (!found.isEmpty() && found.getFirst().isBlank()) found.removeFirst();
        return found;
    }

    /** Javadoc with this text; otherwise is used when there is none, and may be empty for no comment at all. */
    static String javadoc(List<String> markdown, String indent, String otherwise) { return javadoc(markdown, indent, otherwise, Map.of()); }

    /** With a text for each component of a record that has one, by its name. */
    static String javadoc(List<String> markdown, String indent, String otherwise, Map<String, List<String>> components) {
        var text = new ArrayList<>(markdown.stream().allMatch(String::isBlank) ? otherwise.isEmpty() ? List.<String>of() : List.of(otherwise) : html(markdown));
        boolean first = !text.isEmpty();
        for (var component : components.entrySet()) {
            if (component.getValue().stream().allMatch(String::isBlank)) continue;
            if (first) text.add("");
            first = false;
            var lines = html(component.getValue());
            text.add("@param " + component.getKey() + " " + lines.getFirst());
            lines.subList(1, lines.size()).forEach(line -> text.add("    " + line));
        }
        if (text.isEmpty()) return "";
        if (text.size() == 1) return indent + "/** " + text.getFirst() + " */\n";
        var result = new StringBuilder(indent).append("/**\n");
        for (String line : text) result.append(indent).append(line.isEmpty() ? " *" : " * " + line).append('\n');
        return result.append(indent).append(" */\n").toString();
    }

    /** The parts of Markdown that such comments use: paragraphs, headings, lists, code blocks and code in a line. */
    private static List<String> html(List<String> markdown) {
        var result = new ArrayList<String>();
        boolean code = false, list = false, gap = false;
        for (String line : markdown) {
            String text = line.strip();
            if (text.startsWith("```")) {
                if (list) result.add("</ul>");
                list = false;
                result.add(code ? "</pre>" : "<pre>");
                code = !code;
                gap = false;
            } else if (code) {
                // rustdoc hides the lines that start with "# ".
                if (!text.equals("#") && !text.startsWith("# ")) result.add(escaped(line));
            } else if (text.isEmpty()) {
                gap = !result.isEmpty();
            } else {
                boolean item = text.startsWith("- ") || text.startsWith("* ");
                if (list && gap && !item) {
                    result.add("</ul>");
                    list = false;
                }
                String start = gap && !item ? "<p>" : "";
                gap = false;
                if (item) {
                    if (!list) result.add("<ul>");
                    list = true;
                    result.add("<li>" + inline(text.substring(2)));
                } else if (text.matches("#{1,6} .*")) {
                    result.add(start + "<b>" + inline(text.replaceFirst("#+ +", "")) + "</b>");
                    gap = true;
                } else {
                    result.add(start + inline(text));
                }
            }
        }
        if (code) result.add("</pre>");
        if (list) result.add("</ul>");
        return result;
    }

    private static String inline(String text) {
        return escaped(text).replaceAll("`([^`]+)`", "<code>$1</code>").replaceAll("\\*\\*([^*]+)\\*\\*", "<b>$1</b>");
    }

    /** No character may end the comment, start a tag, or start one of Java's Unicode escapes. */
    private static String escaped(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("@", "&#64;").replace("\\", "&#92;").replace("*/", "*&#47;").replace("{", "&#123;");
    }

    private static List<String> block(List<String> lines, int first, int last) {
        String text = String.join("\n", lines.subList(first, last + 1)).strip();
        if (!text.startsWith("/**") || text.startsWith("/***") || text.length() < 5) return List.of();
        return text.substring(3, text.length() - 2).lines().map(line -> line.strip().startsWith("*") ? line.strip().substring(1) : line).map(RustDocs::unindented)
                .dropWhile(String::isBlank).toList();
    }

    private static String unindented(String text) { return (text.startsWith(" ") ? text.substring(1) : text).stripTrailing(); }

    private static List<String> lines(Path file) {
        try {
            return Files.readString(file).lines().toList();
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }
}
