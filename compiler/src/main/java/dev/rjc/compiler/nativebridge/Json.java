package dev.rjc.compiler.nativebridge;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Reads what cargo prints: objects as maps, arrays as lists, texts, numbers as their text, Boolean and null. */
final class Json {
    private final String text;
    private int at;

    private Json(String text) {
        this.text = text;
    }

    static Object read(String text) {
        var json = new Json(text);
        Object value = json.value();
        json.space();
        if (json.at != text.length()) throw json.wrong();
        return value;
    }

    /** The value at a path of names, or null where one is missing. */
    static Object at(Object value, String... names) {
        for (String name : names) value = value instanceof Map<?, ?> map ? map.get(name) : null;
        return value;
    }

    static List<?> list(Object value, String... names) {
        return at(value, names) instanceof List<?> list ? list : List.of();
    }

    private IllegalArgumentException wrong() {
        return new IllegalArgumentException("no JSON at character " + at);
    }

    private void space() {
        while (at < text.length() && text.charAt(at) <= ' ') at++;
    }

    private char next() {
        if (at == text.length()) throw wrong();
        return text.charAt(at++);
    }

    /** Whether the next character is this one, which is then read. */
    private boolean is(char wanted) {
        space();
        if (at == text.length() || text.charAt(at) != wanted) return false;
        at++;
        return true;
    }

    private void need(char wanted) {
        if (!is(wanted)) throw wrong();
    }

    private Object value() {
        if (is('{')) {
            var map = new LinkedHashMap<String, Object>();
            if (is('}')) return map;
            do {
                need('"');
                String name = string();
                need(':');
                map.put(name, value());
            } while (is(','));
            need('}');
            return map;
        }
        if (is('[')) {
            var list = new ArrayList<Object>();
            if (is(']')) return list;
            do list.add(value()); while (is(','));
            need(']');
            return list;
        }
        if (is('"')) return string();
        int start = at;
        while (at < text.length() && "+-.".indexOf(text.charAt(at)) >= 0 || at < text.length() && Character.isLetterOrDigit(text.charAt(at))) at++;
        String word = text.substring(start, at);
        return switch (word) {
            case "" -> throw wrong();
            case "null" -> null;
            case "true", "false" -> Boolean.valueOf(word);
            default -> word;
        };
    }

    private String string() {
        var read = new StringBuilder();
        for (char c = next(); c != '"'; c = next()) {
            if (c != '\\') {
                read.append(c);
                continue;
            }
            char escaped = next();
            switch (escaped) {
                case 'n' -> read.append('\n');
                case 't' -> read.append('\t');
                case 'r' -> read.append('\r');
                case 'b' -> read.append('\b');
                case 'f' -> read.append('\f');
                case 'u' -> {
                    if (at + 4 > text.length()) throw wrong();
                    read.append((char) Integer.parseInt(text.substring(at, at += 4), 16));
                }
                default -> read.append(escaped);
            }
        }
        return read.toString();
    }
}
