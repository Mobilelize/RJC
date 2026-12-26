package dev.rjc.compiler.nativebridge;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * A Rust file of the user whose public functions Java calls. RJC makes a Java class with one native method for each
 * {@code pub fn}; its body is a call to that function, so the boundary, the faults and the texts are those of every native
 * method. Only signatures are read here. The generated call has the types that were read, so rustc refuses a wrong reading.
 */
final class RustFile {
    /** The module of a user's file in the generated library, and the functions that call its functions: with the class name after them. */
    private static final String MODULE = "__rjc_file_";
    private static final String CALL = "__rjc_call_";
    private static final String SLICES = "dev.rjc.rust.primitive.slice.";

    /** A Rust type at the edge: its Java type, the type RJC passes, and the Rust expression between that and the user's type. */
    record Edge(String java, String rust, String convert, String array) {}

    record Parameter(String name, Edge edge) {}

    /**
     * part is null but for an Option, which does not cross the boundary as it is: then it is what crosses, an array of no element or
     * one, or a text with a sign before it. fails: the function gives a Result, whose Err is thrown.
     */
    record Function(String target, String rustName, String javaName, int line, List<Parameter> parameters, Edge result, Edge part, boolean fails) {
        /** The function that gives the part. */
        String partTarget() {
            return target + "_part";
        }

        /** The Java method that takes the part from native code. */
        String partName() {
            return "rjc" + Character.toUpperCase(javaName.charAt(0)) + javaName.substring(1);
        }

        /** Whether native code can have the Option itself. */
        boolean direct() {
            return part != null && !part.java().equals("String");
        }

        /** Whether the function may change the elements of this array parameter. */
        boolean writes(int parameter) {
            return parameters.get(parameter).edge().rust().startsWith("&mut ");
        }
    }

    private record Token(String text, int line) {}

    private static final Map<String, String> SCALARS = Map.of("bool", "boolean", "i8", "byte", "i16", "short", "i32", "int",
            "i64", "long", "f32", "float", "f64", "double");
    private static final Map<String, String> ELEMENTS = Map.of("i8", "I8", "i16", "I16", "i32", "I32", "i64", "I64", "f32", "F32", "f64", "F64");
    /** Words that no Java method or parameter is named, and the methods of Object that a static method cannot hide. */
    private static final Set<String> OBJECT = Set.of("hashCode", "toString", "getClass", "notify", "notifyAll", "wait", "clone", "finalize");

    final Path path;
    private final String digest;
    final String packageName;
    final String className;
    final List<Function> functions;

    private RustFile(Path path, String digest, String packageName, String className, List<Function> functions) {
        this.path = path;
        this.digest = digest;
        this.packageName = packageName;
        this.className = className;
        this.functions = functions;
    }

    static boolean is(Path source) {
        return source.getFileName().toString().endsWith(".rs");
    }

    /** Reads a Rust file. Its Java class is in the package of the Java files beside it. */
    static RustFile read(Path source, List<Path> javaSources) throws IOException {
        Path path = source.toAbsolutePath().normalize();
        String text = Files.readString(path);
        String file = path.getFileName().toString();
        String name = camel(file.substring(0, file.length() - 3), true);
        if (!javaName(name)) throw new UnsupportedJava(path + ": the file name gives the Java class its name, and " + name + " is not one");
        return new RustFile(path, NativeJarPackager.sha256(text.getBytes(StandardCharsets.UTF_8)), packageBeside(path, javaSources), name,
                functions(path, text, CALL + name + "_"));
    }

    private static String packageBeside(Path path, List<Path> javaSources) throws IOException {
        var found = new TreeSet<String>();
        for (Path beside : javaSources) {
            Path file = beside.toAbsolutePath().normalize();
            if (!path.getParent().equals(file.getParent()) || !file.toString().endsWith(".java")) continue;
            var declared = Pattern.compile("(?m)^\\s*package\\s+([\\w.]+)\\s*;").matcher(Files.readString(file));
            found.add(declared.find() ? declared.group(1) : "");
        }
        if (found.size() > 1) throw new UnsupportedJava(path + ": the Java files beside it are in different packages: " + found);
        return found.isEmpty() ? "" : found.first();
    }

    Function function(String javaName) {
        return functions.stream().filter(function -> function.javaName().equals(javaName) || function.part() != null && function.partName().equals(javaName))
                .findFirst().orElseThrow();
    }

    /** The Java class. The bodies of its native methods are replaced as those of every native method. */
    String java() {
        var code = new StringBuilder("// Generated by RJC from " + path.getFileName() + ", SHA-256 " + digest + "\n");
        if (!packageName.isEmpty()) code.append("package ").append(packageName).append(";\n\n");
        code.append("/** The public functions of ").append(path.getFileName()).append(". */\npublic final class ").append(className)
                .append(" {\n    private ").append(className).append("() {}\n");
        for (var function : functions) {
            String declared = function.parameters().stream().map(parameter -> parameter.edge().java() + " " + parameter.name()).collect(Collectors.joining(", "));
            var part = function.part();
            code.append(part == null ? "\n    public static " : "\n    private static ").append(part == null ? function.result().java() : part.java()).append(' ')
                    .append(part == null ? function.javaName() : function.partName()).append('(').append(declared)
                    .append(") {\n        throw new IllegalStateException();\n    }\n");
            if (part != null) {
                code.append("\n    @dev.rjc.runtime.Jvm\n    public static ").append(function.result().java()).append(' ').append(function.javaName()).append('(')
                        .append(declared).append(") {\n        ").append(part.java()).append(" rjcPart = ").append(function.partName()).append('(')
                        .append(function.parameters().stream().map(Parameter::name).collect(Collectors.joining(", "))).append(");\n        return ")
                        .append(function.direct() ? "rjcPart.length == 0 ? " + OPTION + ".none() : " + OPTION + ".some(rjcPart[0])"
                                : "rjcPart.isEmpty() ? " + OPTION + ".none() : " + OPTION + ".some(rjcPart.substring(1))").append(";\n    }\n");
            }
            if (function.parameters().stream().allMatch(parameter -> parameter.edge().array() == null)) continue;
            // The same with Java arrays, which the slices borrow.
            code.append("\n    @dev.rjc.runtime.Jvm\n    public static ").append(function.result().java()).append(' ').append(function.javaName())
                    .append('(').append(function.parameters().stream().map(parameter -> (parameter.edge().array() == null
                            ? parameter.edge().java() : parameter.edge().array()) + " " + parameter.name()).collect(Collectors.joining(", ")))
                    .append(") {\n        ").append(function.result().java().equals("void") ? "" : "return ").append(function.javaName()).append('(')
                    .append(function.parameters().stream().map(parameter -> parameter.edge().array() == null ? parameter.name()
                            : parameter.edge().java() + ".of(" + parameter.name() + ")").collect(Collectors.joining(", ")))
                    .append(");\n    }\n");
        }
        return code.append("}\n").toString();
    }

    /** The user's file as a module, and for each function the call of it. A panic unwinds to the guard of the exported function. */
    String rust() {
        var code = new StringBuilder("\n// SHA-256 ").append(digest).append("\n#[allow(dead_code)]\n#[path = r#\"")
                .append(path.toString().replace('\\', '/')).append("\"#]\nmod ").append(MODULE).append(className).append(";\n");
        for (var function : functions) {
            var parameters = function.parameters();
            String call = MODULE + className + "::" + function.rustName() + "(" + IntStream.range(0, parameters.size())
                    .mapToObj(index -> parameters.get(index).edge().convert().formatted("a" + index)).collect(Collectors.joining(", ")) + ")";
            String declared = IntStream.range(0, parameters.size()).mapToObj(index -> "a" + index + ": " + parameters.get(index).edge().rust())
                    .collect(Collectors.joining(", "));
            called(code, function.target(), declared, function.result(), call, function.fails());
            if (function.part() != null) called(code, function.partTarget(), declared, function.part(), call, function.fails());
        }
        return code.toString();
    }

    private static void called(StringBuilder code, String name, String parameters, Edge result, String call, boolean fails) {
        code.append("#[inline]\nfn ").append(name).append('(').append(parameters).append(") -> Result<").append(result.rust()).append(", JavaFault> {\n    ");
        if (fails) code.append("let value = __rjc_catch(move || ").append(call).append(")?.map_err(__rjc_failed)?;\n    Ok(").append(result.convert().formatted("value"));
        else code.append("__rjc_catch(move || ").append(result.convert().formatted(call));
        code.append(")\n}\n");
    }

    private static List<Function> functions(Path path, String text, String call) {
        var tokens = tokens(path, text);
        var result = new ArrayList<Function>();
        var names = new HashSet<String>();
        int depth = 0;
        for (int index = 0; index < tokens.size(); index++) {
            String token = tokens.get(index).text();
            if (Set.of("(", "[", "{").contains(token)) depth++;
            if (Set.of(")", "]", "}").contains(token)) depth--;
            if (token.equals("mod") && at(tokens, index + 2).equals(";")) {
                throw refused(path, tokens.get(index), "mod " + at(tokens, index + 1) + "; names another file: a Rust file that Java calls is one file so far");
            }
            if (Set.of("include", "include_str", "include_bytes").contains(token) && at(tokens, index + 1).equals("!")) {
                throw refused(path, tokens.get(index), token + "! reads another file: a Rust file that Java calls is one file so far");
            }
            // pub(crate) and other limited functions are not for Java.
            if (depth != 0 || !token.equals("pub") || at(tokens, index + 1).equals("(")) continue;
            int start = index + 1;
            var before = new ArrayList<String>();
            while (Set.of("const", "unsafe", "async", "extern", "safe").contains(at(tokens, start)) || at(tokens, start).startsWith("\"")) {
                before.add(at(tokens, start++));
            }
            if (!at(tokens, start).equals("fn")) continue;
            var place = tokens.get(start);
            String name = at(tokens, start + 1);
            for (String word : before) {
                if (word.equals("unsafe")) throw refused(path, place, "pub unsafe fn " + name + ": Java cannot promise what it asks of its caller. " + PRIVATE);
                if (!word.equals("const")) throw refused(path, place, "pub " + word + " fn " + name + " is not a function that Java can call. " + PRIVATE);
            }
            if (at(tokens, start + 2).equals("<")) throw refused(path, place, name + " is generic: Java needs one type for each parameter. " + PRIVATE);
            String java = camel(name, false);
            if (!javaName(java) || OBJECT.contains(java)) throw refused(path, place, name + " has no Java name: " + java + " is taken in Java. " + PRIVATE);
            if (!names.add(java)) throw refused(path, place, "two functions would have the Java name " + java);
            int position = start + 3;
            var parameters = new ArrayList<Parameter>();
            var used = new HashSet<String>();
            while (!at(tokens, position).equals(")")) {
                while (at(tokens, position).equals("#")) position = group(path, tokens, position + 1) + 1;
                int colon = position;
                while (!at(tokens, colon).equals(":")) {
                    colon = Set.of("(", "[", "{").contains(at(tokens, colon)) ? group(path, tokens, colon) + 1 : colon + 1;
                    if (colon >= tokens.size()) throw refused(path, place, "the parameters of " + name + " could not be read");
                }
                int end = type(path, tokens, colon + 1);
                String type = join(tokens, colon + 1, end);
                String parameter = camel(at(tokens, colon - 1), false);
                if (!javaName(parameter) || !used.add(parameter)) used.add(parameter = "arg" + parameters.size());
                var edge = parameter(type);
                if (edge == null) throw refused(path, tokens.get(colon + 1), "a parameter of " + name + " has the type " + type + ". Java can pass " + PASSED + ". " + PRIVATE);
                parameters.add(new Parameter(parameter, edge));
                position = at(tokens, end).equals(",") ? end + 1 : end;
            }
            Edge returned = new Edge("void", "()", "%s", null);
            Edge part = null;
            boolean fails = false;
            if (at(tokens, position + 1).equals("->")) {
                int end = type(path, tokens, position + 2);
                String type = join(tokens, position + 2, end);
                // Result<T, E>, and an alias of it with the error left out, as std::io::Result<T>.
                if (type.matches("(.*::)?Result<.*>")) {
                    fails = true;
                    int inner = position + 2;
                    while (!at(tokens, inner).equals("<")) inner++;
                    int stop = type(path, tokens, inner + 1);
                    type = join(tokens, inner + 1, stop);
                }
                if (type.startsWith("Option<")) {
                    part = part(type.substring("Option<".length(), type.length() - 1));
                    returned = part == null ? null : option(type.substring("Option<".length(), type.length() - 1));
                } else {
                    returned = result(type);
                }
                if (returned == null) throw refused(path, tokens.get(position + 2), name + " returns " + type + ". Java can receive " + RECEIVED + ". " + PRIVATE);
            }
            result.add(new Function(call + name, name, java, place.line(), List.copyOf(parameters), returned, part, fails));
            // The body, if any, is walked over by the loop, which counts its braces.
        }
        if (result.isEmpty()) throw new UnsupportedJava(path + ": no pub fn that Java could call");
        return List.copyOf(result);
    }

    private static final String PRIVATE = "If Java does not need it, write pub(crate) fn or fn.";
    private static final String PASSED = "bool, i8 to i64, f32, f64, usize, &str, String, and &[T], &mut [T] or Vec<T> of i8 to i64, f32 and f64";
    private static final String RECEIVED = "nothing, bool, i8 to i64, f32, f64, usize, &str, String, &[T] or Vec<T> of i8 to i64, f32 and f64, Option of a number or text, and Result of all these";

    private static Edge parameter(String type) {
        if (SCALARS.containsKey(type)) return new Edge(SCALARS.get(type), type, "%s", null);
        if (type.equals("usize")) return new Edge("long", "i64", "usize::try_from(%s).expect(\"a size is not negative\")", null);
        if (type.equals("&str")) return new Edge("String", "&str", "%s", null);
        if (type.equals("String")) return new Edge("String", "&str", "String::from(%s)", null);
        for (String[] form : new String[][] {{"&[", "]", "&[", "%s"}, {"&mut [", "]", "&mut [", "%s"}, {"Vec<", ">", "&[", "Vec::from(%s)"}}) {
            String element = inside(type, form[0], form[1]);
            if (element != null) {
                String slice = SLICES + (form[2].equals("&[") ? "Slice" : "SliceMut") + ELEMENTS.get(element);
                return new Edge(slice, form[2] + element + "]", form[3], SCALARS.get(element) + "[]");
            }
        }
        return null;
    }

    private static Edge result(String type) {
        if (type.equals("()")) return new Edge("void", "()", "%s", null);
        if (SCALARS.containsKey(type)) return new Edge(SCALARS.get(type), type, "%s", null);
        if (type.equals("usize")) return new Edge("long", "i64", "i64::try_from(%s).expect(\"the size is beyond a Java long\")", null);
        if (type.equals("&str")) return new Edge("String", "String", "String::from(%s)", null);
        if (type.equals("String")) return new Edge("String", "String", "%s", null);
        String element = inside(type, "Vec<", ">");
        if (element != null) return new Edge(SCALARS.get(element) + "[]", "Vec<" + element + ">", "%s", null);
        element = inside(type, "&[", "]");
        return element == null ? null : new Edge(SCALARS.get(element) + "[]", "Vec<" + element + ">", "Vec::from(%s)", null);
    }

    private static final String OPTION = "dev.rjc.rust.core.option.Option";
    private static final Map<String, String> BOXES = Map.of("i8", "Byte", "i16", "Short", "i32", "Integer", "i64", "Long", "f32", "Float", "f64", "Double");

    /** What crosses for an Option of this type, and null when it has no form. */
    private static Edge part(String type) {
        if (type.equals("usize")) return new Edge("long[]", "Vec<i64>", "%s.map(" + SIZE + ").into_iter().collect()", null);
        if (ELEMENTS.containsKey(type)) return new Edge(SCALARS.get(type) + "[]", "Vec<" + type + ">", "%s.into_iter().collect()", null);
        if (type.equals("String") || type.equals("&str")) return new Edge("String", "String", "%s.map_or(String::new(), |text| format!(\"+{text}\"))", null);
        return null;
    }

    private static final String SIZE = "|size| i64::try_from(size).expect(\"the size is beyond a Java long\")";

    private static Edge option(String type) {
        if (type.equals("usize")) return new Edge(OPTION + "<Long>", "Option<i64>", "%s.map(" + SIZE + ")", null);
        if (ELEMENTS.containsKey(type)) return new Edge(OPTION + "<" + BOXES.get(type) + ">", "Option<" + type + ">", "%s", null);
        return new Edge(OPTION + "<String>", "Option<String>", "%s.map(String::from)", null);
    }

    private static String inside(String type, String open, String close) {
        if (!type.startsWith(open) || !type.endsWith(close)) return null;
        String element = type.substring(open.length(), type.length() - close.length());
        return ELEMENTS.containsKey(element) ? element : null;
    }

    /** The place after a type: the comma, parenthesis, brace, where or semicolon that ends it. */
    private static int type(Path path, List<Token> tokens, int start) {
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
    private static int group(Path path, List<Token> tokens, int start) {
        int depth = 0;
        for (int index = start; index < tokens.size(); index++) {
            String token = tokens.get(index).text();
            if (Set.of("(", "[", "{").contains(token)) depth++;
            if (Set.of(")", "]", "}").contains(token) && --depth == 0) return index;
        }
        throw refused(path, tokens.get(Math.min(start, tokens.size() - 1)), "a bracket is not closed");
    }

    private static String at(List<Token> tokens, int index) {
        return index < tokens.size() ? tokens.get(index).text() : "";
    }

    private static String join(List<Token> tokens, int start, int end) {
        return tokens.subList(start, end).stream().map(Token::text).collect(Collectors.joining()).replace("&mut", "&mut ");
    }

    private static UnsupportedJava refused(Path path, Token place, String reason) {
        return new UnsupportedJava(path + ":" + place.line() + ": " + reason);
    }

    /** The words and signs of a Rust source, without comments. A string literal is one token that starts with a quote. */
    private static List<Token> tokens(Path path, String text) {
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
    private static int rawString(String text, int index) {
        if (text.charAt(index) == 'b' || text.charAt(index) == 'c') index++;
        if (index >= text.length() || text.charAt(index) != 'r') return -1;
        index++;
        while (index < text.length() && text.charAt(index) == '#') index++;
        return index < text.length() && text.charAt(index) == '"' ? index : -1;
    }

    private static int quoted(String text, int index) {
        char quote = text.charAt(index++);
        while (index < text.length() && text.charAt(index) != quote) index += text.charAt(index) == '\\' ? 2 : 1;
        return index + 1;
    }

    /** snake_case as Java writes it: kinetic_energy is kineticEnergy, and for a class KineticEnergy. */
    private static String camel(String name, boolean type) {
        String joined = Arrays.stream(name.split("[_-]")).filter(part -> !part.isEmpty())
                .map(part -> Character.toUpperCase(part.charAt(0)) + part.substring(1)).collect(Collectors.joining());
        return type || joined.isEmpty() ? joined : Character.toLowerCase(joined.charAt(0)) + joined.substring(1);
    }

    private static boolean javaName(String name) {
        return name.matches("[A-Za-z][A-Za-z0-9]*") && !javax.lang.model.SourceVersion.isKeyword(name);
    }
}
