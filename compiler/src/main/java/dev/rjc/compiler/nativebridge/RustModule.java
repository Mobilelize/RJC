package dev.rjc.compiler.nativebridge;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * A module of a user's Rust source, as tokens: enough to find where a name is declared. Names are looked up as rustc does for
 * items: declared here, in a named module, or brought in by {@code use}. rustc compiles the generated paths, so a wrong finding fails there.
 */
final class RustModule {
    record Token(String text, int line) {}

    /** A declaration: index is the place of its keyword in the tokens of the module. */
    record Item(RustModule module, int index, String kind, String name) {}

    /** One name of a use declaration; name is * for all of a module. */
    record Import(boolean open, List<String> path, String name) {}

    /** The steps of imports that are followed; use declarations can go in circles. */
    private static final int STEPS = 8;

    final Path file;
    final List<Token> tokens;
    /** From the root of the crate, as {@code shapes::round}; empty for the root. */
    final String path;
    private final RustModule parent;
    /** The folder with the files of the modules in this one. */
    private final Path folder;
    private Map<String, RustModule> modules;
    private List<Import> imports;

    private RustModule(Path file, List<Token> tokens, String path, RustModule parent, Path folder) {
        this.file = file;
        this.tokens = tokens;
        this.path = path;
        this.parent = parent;
        this.folder = folder;
    }

    static RustModule root(Path file, String text) {
        return new RustModule(file, tokens(file, text), "", null, file.getParent());
    }

    private RustModule root() {
        return parent == null ? this : parent.root();
    }

    /** Whether the source is more than one file, or has paths from the root of its crate: then it must be a crate of its own. */
    boolean needsCrate() {
        for (int index = 0; index < tokens.size(); index++) {
            String token = tokens.get(index).text();
            if (token.equals("mod") && at(tokens, index + 2).equals(";") || token.equals("crate") && !at(tokens, index - 1).equals("(")
                    || Set.of("include", "include_str", "include_bytes").contains(token) && at(tokens, index + 1).equals("!")) return true;
        }
        return false;
    }

    /** The places of the tokens that are in no bracket. */
    List<Integer> outer() {
        var result = new ArrayList<Integer>();
        int depth = 0;
        for (int index = 0; index < tokens.size(); index++) {
            String token = tokens.get(index).text();
            if (Set.of(")", "]", "}").contains(token)) depth--;
            if (depth == 0) result.add(index);
            if (Set.of("(", "[", "{").contains(token)) depth++;
        }
        return result;
    }

    /** The modules declared here. One whose file is not in the usual place is left out. */
    private Map<String, RustModule> modules() {
        if (modules != null) return modules;
        modules = new LinkedHashMap<>();
        for (int index : outer()) {
            if (!at(tokens, index).equals("mod")) continue;
            String name = at(tokens, index + 1), inner = path.isEmpty() ? name : path + "::" + name;
            if (at(tokens, index + 2).equals("{")) {
                modules.put(name, new RustModule(file, tokens.subList(index + 3, group(file, tokens, index + 2)), inner, this, folder.resolve(name)));
                continue;
            }
            for (Path place : List.of(folder.resolve(name + ".rs"), folder.resolve(name).resolve("mod.rs"))) {
                if (!Files.isRegularFile(place)) continue;
                try {
                    modules.put(name, new RustModule(place, tokens(place, Files.readString(place)), inner, this, folder.resolve(name)));
                } catch (IOException failure) {
                    throw new UncheckedIOException(failure);
                }
                break;
            }
        }
        return modules;
    }

    List<Import> imports() {
        if (imports != null) return imports;
        imports = new ArrayList<>();
        for (int index : outer()) {
            if (at(tokens, index).equals("use")) imported(index + 1, at(tokens, index - 1).equals("pub"), List.of());
        }
        return imports;
    }

    /** Reads one tree of a use declaration, and gives the place after it. */
    private int imported(int index, boolean open, List<String> before) {
        var names = new ArrayList<>(before);
        while (true) {
            String token = at(tokens, index);
            if (token.equals(":")) {
                index++;
            } else if (token.equals("{")) {
                index++;
                while (!Set.of("}", "").contains(at(tokens, index))) {
                    index = imported(index, open, names);
                    if (at(tokens, index).equals(",")) index++;
                }
                return index + 1;
            } else if (Set.of(",", "}", ";", "").contains(token)) {
                return index;
            } else if (token.equals("*")) {
                imports.add(new Import(open, List.copyOf(names), "*"));
                index++;
            } else {
                names.add(token);
                index++;
                if (at(tokens, index).equals(":")) continue;
                // use shapes::{self} names the module.
                if (token.equals("self") && names.size() > 1) names.removeLast();
                String name = names.getLast();
                if (at(tokens, index).equals("as")) {
                    name = at(tokens, index + 1);
                    index += 2;
                }
                imports.add(new Import(open, List.copyOf(names), name));
            }
        }
    }

    /** The struct, enum, function, type alias or constant that a path names in this module, or null. */
    Item find(List<String> names) {
        return find(names, 0);
    }

    private Item find(List<String> names, int steps) {
        if (names.isEmpty() || steps > STEPS) return null;
        String first = names.getFirst();
        var rest = names.subList(1, names.size());
        if (first.equals("crate")) return root().find(rest, steps + 1);
        if (first.equals("self")) return find(rest, steps + 1);
        if (first.equals("super")) return parent == null ? null : parent.find(rest, steps + 1);
        if (rest.isEmpty()) {
            for (int index : outer()) {
                if (Set.of("struct", "enum", "fn", "type", "const").contains(at(tokens, index)) && at(tokens, index + 1).equals(first)) return new Item(this, index, at(tokens, index), first);
            }
        } else if (modules().containsKey(first)) {
            return modules().get(first).find(rest, steps + 1);
        }
        for (boolean all : new boolean[] {false, true}) {
            for (var use : imports()) {
                if (!use.name().equals(all ? "*" : first)) continue;
                var path = new ArrayList<>(use.path());
                path.addAll(all ? names : rest);
                var found = find(path, steps + 1);
                if (found != null) return found;
            }
        }
        return null;
    }

    /** The path that names mean outside this source, as far as use declarations tell. */
    String outside(List<String> names) {
        for (var use : imports()) {
            if (!use.name().equals(names.getFirst()) || use.path().size() < 2) continue;
            var path = new ArrayList<>(use.path());
            path.addAll(names.subList(1, names.size()));
            return String.join("::", path);
        }
        return String.join("::", names);
    }

    /** The public functions in the impl blocks of a type, wherever in the source they are; those of traits are not among them. */
    List<Item> methods(Item type) {
        var result = new ArrayList<Item>();
        root().methods(type, result);
        return result;
    }

    private void methods(Item type, List<Item> result) {
        for (int index : outer()) {
            if (!at(tokens, index).equals("impl") || conditional(index)) continue;
            int start = index + 1, end = start;
            while (!at(tokens, end).equals("{")) end++;
            if (at(tokens, start).equals("<") || tokens.subList(start, end).stream().anyMatch(token -> Set.of("for", "<").contains(token.text()))) continue;
            var found = find(List.of(join(tokens, start, end).split("::")));
            if (found == null || found.module() != type.module() || found.index() != type.index()) continue;
            int close = group(file, tokens, end);
            for (int place = end + 1; place < close; place++) {
                String token = at(tokens, place);
                if (Set.of("(", "[", "{").contains(token)) place = group(file, tokens, place);
                else if (token.equals("fn") && open(start(place)) && !conditional(start(place))) result.add(new Item(this, place, "fn", at(tokens, place + 1)));
            }
        }
        for (var module : modules().values()) module.methods(type, result);
    }

    /** Whether the declaration is for all: pub, and not pub(crate). */
    boolean open(int start) {
        return at(tokens, start).equals("pub") && !at(tokens, start + 1).equals("(");
    }

    /** Whether an attribute before the declaration leaves it out in some builds. */
    private boolean conditional(int start) {
        int index = start - 1;
        while (at(tokens, index).equals("]")) {
            int depth = 0;
            do {
                String token = at(tokens, index);
                if (token.equals("]")) depth++;
                if (token.equals("[")) depth--;
                if (token.equals("cfg")) return true;
                index--;
            } while (depth > 0 && index >= 0);
            if (!at(tokens, index).equals("#")) return false;
            index--;
        }
        return false;
    }

    /** The functions and types that the module names with {@code pub use}, by the name they have here. */
    Map<String, Item> passedOn() {
        var result = new LinkedHashMap<String, Item>();
        for (var use : imports()) {
            if (!use.open()) continue;
            if (!use.name().equals("*")) {
                var found = find(use.path());
                if (found != null) result.putIfAbsent(use.name(), found);
                continue;
            }
            var module = module(use.path());
            if (module == null) continue;
            for (int index : module.outer()) {
                if (Set.of("struct", "enum", "fn").contains(at(module.tokens, index)) && module.open(module.start(index))) {
                    result.putIfAbsent(at(module.tokens, index + 1), new Item(module, index, at(module.tokens, index), at(module.tokens, index + 1)));
                }
            }
        }
        return result;
    }

    private RustModule module(List<String> names) {
        var module = this;
        for (String name : names) {
            module = name.equals("crate") ? root() : name.equals("self") ? module : name.equals("super") ? module.parent : module.modules().get(name);
            if (module == null) return null;
        }
        return module;
    }

    /** Where the declaration with this fn begins: at its pub, or at the fn. */
    int start(int fn) {
        int index = fn;
        while (Set.of("const", "unsafe", "async", "extern", "safe").contains(at(tokens, index - 1)) || at(tokens, index - 1).startsWith("\"")) index--;
        return at(tokens, index - 1).equals("pub") ? index - 1 : fn;
    }

    /** The place after a type: the comma, parenthesis, brace, where or semicolon that ends it. */
    static int type(Path path, List<Token> tokens, int start) {
        int angle = 0;
        for (int index = start; index < tokens.size(); index++) {
            String token = tokens.get(index).text();
            if (angle == 0 && Set.of(",", ")", "{", "where", ";", ">").contains(token)) return index;
            if (token.equals("<")) angle++;
            else if (token.equals(">")) angle--;
            else if (token.equals("(") || token.equals("[")) index = group(path, tokens, index);
        }
        throw refused(path, tokens.get(Math.min(start, tokens.size() - 1)), "a type has no end");
    }

    /** The place of the bracket that closes the one at start. */
    static int group(Path path, List<Token> tokens, int start) {
        int depth = 0;
        for (int index = start; index < tokens.size(); index++) {
            String token = tokens.get(index).text();
            if (Set.of("(", "[", "{").contains(token)) depth++;
            if (Set.of(")", "]", "}").contains(token) && --depth == 0) return index;
        }
        throw refused(path, tokens.get(Math.min(start, tokens.size() - 1)), "a bracket is not closed");
    }

    static String at(List<Token> tokens, int index) {
        return index >= 0 && index < tokens.size() ? tokens.get(index).text() : "";
    }

    /** A type as one text. Lifetimes are left out: rustc checks them in the generated call. */
    static String join(List<Token> tokens, int start, int end) {
        return tokens.subList(start, end).stream().map(Token::text).filter(text -> !text.startsWith("'")).collect(Collectors.joining()).replace("&mut", "&mut ");
    }

    static UnsupportedJava refused(Path path, Token place, String reason) {
        return new UnsupportedJava(path + ":" + place.line() + ": " + reason);
    }

    /** The words and signs of a Rust source, without comments. A string literal is one token that starts with a quote. */
    static List<Token> tokens(Path path, String text) {
        var result = new ArrayList<Token>();
        int line = 1;
        int index = text.startsWith("\uFEFF") ? 1 : 0;
        while (index < text.length()) {
            char character = text.charAt(index);
            int start = index;
            if (Character.isWhitespace(character)) {
                index++;
            } else if (text.startsWith("//", index)) {
                while (index < text.length() && text.charAt(index) != '\n') index++;
            } else if (text.startsWith("/*", index)) {
                int depth = 0;
                do {
                    if (text.startsWith("/*", index)) {
                        depth++;
                        index += 2;
                    } else if (text.startsWith("*/", index)) {
                        depth--;
                        index += 2;
                    } else {
                        index++;
                    }
                } while (depth > 0 && index < text.length());
            } else if (rawString(text, index) >= 0) {
                int quote = rawString(text, index);
                String close = "\"" + "#".repeat(text.substring(index, quote).replaceAll("[^#]", "").length());
                int end = text.indexOf(close, quote + 1);
                index = end < 0 ? text.length() : end + close.length();
                result.add(new Token("\"raw\"", line));
            } else if (character == '"') {
                index = quoted(text, index);
                result.add(new Token("\"text\"", line));
            } else if (character == '\'') {
                // 'a' and '\n' are characters, 'a without a second quote is a lifetime.
                int letter = index + 1 < text.length() ? Character.charCount(text.codePointAt(index + 1)) : 1;
                if (index + 1 < text.length() && text.charAt(index + 1) == '\\' || text.startsWith("'", index + 1 + letter)) {
                    index = quoted(text, index);
                    result.add(new Token("'c'", line));
                } else {
                    index++;
                    while (index < text.length() && Character.isUnicodeIdentifierPart(text.charAt(index))) index++;
                    result.add(new Token(text.substring(start, index), line));
                }
            } else if (Character.isUnicodeIdentifierStart(character) || character == '_' || Character.isDigit(character)) {
                while (index < text.length() && (Character.isUnicodeIdentifierPart(text.charAt(index)) || text.charAt(index) == '_')) index++;
                result.add(new Token(text.substring(start, index), line));
            } else {
                index += text.startsWith("->", index) || text.startsWith("=>", index) ? 2 : 1;
                result.add(new Token(text.substring(start, index), line));
            }
            index = Math.min(index, text.length());
            for (int seen = start; seen < index; seen++) if (text.charAt(seen) == '\n') line++;
        }
        int depth = 0;
        for (var token : result) {
            if (Set.of("(", "[", "{").contains(token.text())) depth++;
            if (Set.of(")", "]", "}").contains(token.text()) && --depth < 0) throw refused(path, token, "a bracket is closed that was not opened");
        }
        if (depth != 0) throw new UnsupportedJava(path + ": a bracket is not closed");
        return result;
    }

    /** The quote of r"..", r#".."#, br".." or cr"..", which know no escapes; -1 at anything else. */
    static int rawString(String text, int index) {
        if (text.charAt(index) == 'b' || text.charAt(index) == 'c') index++;
        if (index >= text.length() || text.charAt(index) != 'r') return -1;
        index++;
        while (index < text.length() && text.charAt(index) == '#') index++;
        return index < text.length() && text.charAt(index) == '"' ? index : -1;
    }

    static int quoted(String text, int index) {
        char quote = text.charAt(index++);
        while (index < text.length() && text.charAt(index) != quote) index += text.charAt(index) == '\\' ? 2 : 1;
        return index + 1;
    }
}
