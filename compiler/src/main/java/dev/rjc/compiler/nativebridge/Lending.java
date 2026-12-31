package dev.rjc.compiler.nativebridge;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Lends the objects and collections of Java code to the methods that only look at them, as Rust code does: {@code &RjcRef} and not another
 * counted one. A method keeps its own counted reference when it does anything else with the parameter than to read through it or to copy it,
 * for example when it assigns it. It works on the Rust that RustKernelEmitter wrote, whose forms it knows; a form that it does not know stays
 * as it is, and rustc checks every borrow.
 */
final class Lending {
    private Lending() {}

    private static final Pattern HEAD = Pattern.compile("(?m)^fn (__rjc_helper_\\d+|rjc_\\w+)\\(([^\\n]*)\\) -> [^\\n]*\\{\\n");
    private static final Pattern COUNTED = Pattern.compile("(arg\\d+): (Rjc(?:Ref|Shared)<.*>)"), BOX = Pattern.compile("(arg\\d+): &mut RjcBox<(Rjc(?:Ref|Shared)<.*>)>");
    private static final Pattern CALL = Pattern.compile("\\b(?:__rjc_helper_\\d+|rjc_\\w+)\\b"), NAME = Pattern.compile("[a-z]\\w*");
    private static final Pattern COPY = Pattern.compile("([a-z]\\w*)\\.clone\\(\\)"), COPIED = Pattern.compile("\\{ __rjc_copied\\(&mut ([a-z]\\w*)\\) }");

    private enum Way { REFERENCE, BOX }

    /** Changes the functions of the program; nothing where no function qualifies. */
    static void apply(StringBuilder generated) {
        String text = generated.toString();
        Map<String, Map<Integer, Way>> lent = new HashMap<>();
        for (var head = HEAD.matcher(text); head.find(); ) {
            int end = text.indexOf("\n}\n", head.end() - 1);
            if (end < 0) continue;
            String body = text.substring(head.end(), end + 1);
            var parameters = split(head.group(2));
            for (int index = 0; index < parameters.size(); index++) {
                var counted = COUNTED.matcher(parameters.get(index));
                var box = BOX.matcher(parameters.get(index));
                if (counted.matches() && only(body, counted.group(1), "%s\\.(?:clone\\(\\)|0\\.)|let part\\d+ = &%s;")) lent.computeIfAbsent(head.group(1), key -> new HashMap<>()).put(index, Way.REFERENCE);
                else if (box.matches() && only(body.replace(taken(box.group(1)), ""), box.group(1), "__rjc_held\\(&%s\\)|\\{ __rjc_copied\\(&mut %s\\) }")) lent.computeIfAbsent(head.group(1), key -> new HashMap<>()).put(index, Way.BOX);
            }
        }
        // A function that something takes as a value keeps its type.
        for (var use = CALL.matcher(text); use.find(); ) if (use.end() >= text.length() || text.charAt(use.end()) != '(') lent.remove(use.group());
        var out = new StringBuilder(text.length());
        int done = 0;
        for (var head = HEAD.matcher(text); head.find(); ) {
            int end = text.indexOf("\n}\n", head.end() - 1);
            if (end < 0) continue;
            out.append(calls(text.substring(done, head.start()), lent, Set.of(), Set.of()));
            var ways = lent.getOrDefault(head.group(1), Map.of());
            String line = head.group(), body = text.substring(head.end(), end + 1);
            Set<String> references = new HashSet<>(), boxes = new HashSet<>();
            var parameters = split(head.group(2));
            for (var way : ways.entrySet()) {
                String parameter = parameters.get(way.getKey()), name = parameter.substring(0, parameter.indexOf(':'));
                line = line.replace(parameter, way.getValue() == Way.REFERENCE ? parameter.replaceFirst(": ", ": &") : parameter.replace(": &mut RjcBox<", ": RjcBox<&"));
                (way.getValue() == Way.REFERENCE ? references : boxes).add(name);
                if (way.getValue() == Way.BOX) body = body.replace(taken(name), "");
                else body = body.replaceAll("(let part\\d+ = )&" + name + ";", "$1" + name + ";");
            }
            for (String box : boxes) body = body.replace("__rjc_unbox({ __rjc_copied(&mut " + box + ") })?", "__rjc_lent(" + box + ")?.clone()").replace("__rjc_held(&" + box + ")", "__rjc_lent(" + box + ")").replace("{ __rjc_copied(&mut " + box + ") }", box + ".cloned()");
            out.append(line).append(calls(body, lent, references, boxes));
            done = end + 1;
        }
        out.append(calls(text.substring(done), lent, Set.of(), Set.of()));
        generated.setLength(0);
        generated.append(looks(out.toString()));
    }

    /** The line with which a method takes a value that may be null: RustKernelEmitter.taken. */
    private static String taken(String name) {
        return "    #[allow(unused_mut, unused_variables)]\n    let mut " + name + " = " + name + ".take();\n";
    }

    /** Whether each use of the name has one of the forms. */
    private static boolean only(String body, String name, String forms) {
        return !Pattern.compile("\\b" + name + "\\b").matcher(body.replaceAll(forms.replace("%s", name), "")).find();
    }

    private static String calls(String text, Map<String, Map<Integer, Way>> lent, Set<String> references, Set<String> boxes) {
        if (lent.isEmpty()) return text;
        var out = new StringBuilder();
        int done = 0;
        for (var call = CALL.matcher(text); call.find(done); ) {
            var ways = lent.get(call.group());
            if (call.end() < text.length() && text.charAt(call.end()) != '(') {
                out.append(text, done, call.end());
                done = call.end();
                continue;
            }
            int close = close(text, call.end());
            var arguments = split(text.substring(call.end() + 1, close));
            out.append(text, done, call.end() + 1);
            for (int index = 0; index < arguments.size(); index++) {
                String argument = arguments.get(index);
                var rest = arguments.subList(index + 1, arguments.size());
                String given = ways == null || !ways.containsKey(index) ? null : ways.get(index) == Way.REFERENCE ? reference(argument, rest, references) : box(argument, rest, references);
                out.append(index == 0 ? "" : ", ").append(calls(given == null ? argument : given, lent, references, boxes));
            }
            out.append(')');
            done = close + 1;
        }
        return out.append(text, done, text.length()).toString();
    }

    /** What lends the value of an argument, which is a counted reference of the caller. */
    private static String reference(String argument, List<String> rest, Set<String> references) {
        var copy = COPY.matcher(argument);
        if (copy.matches() && steady(copy.group(1), rest)) return references.contains(copy.group(1)) ? copy.group(1) : "&" + copy.group(1);
        // A parameter that is lent as a box: __rjc_lent gives what is in it.
        if (argument.matches("__rjc_lent\\(arg\\d+\\)\\?\\.clone\\(\\)")) return argument.substring(0, argument.length() - ".clone()".length());
        return "&" + argument;
    }

    private static String box(String argument, List<String> rest, Set<String> references) {
        String value = argument.startsWith("&mut ") ? argument.substring("&mut ".length()) : null;
        if (value == null) return "(" + argument + ").as_ref()";
        if (value.startsWith("__rjc_box(") && close(value, "__rjc_box".length()) == value.length() - 1) return "Some(" + reference(value.substring("__rjc_box(".length(), value.length() - 1), rest, references) + ")";
        var copied = COPIED.matcher(value);
        if (copied.matches() && steady(copied.group(1), rest)) return copied.group(1) + ".as_ref()";
        if (value.matches("arg\\d+\\.cloned\\(\\)")) return value.substring(0, value.length() - ".cloned()".length());
        return NAME.matcher(value).matches() ? value + ".take().as_ref()" : "(" + value + ").as_ref()";
    }

    /** Whether no later argument changes the variable. */
    private static boolean steady(String name, List<String> rest) {
        var change = Pattern.compile("\\b" + name + " = |&mut " + name + "\\b");
        return rest.stream().noneMatch(argument -> change.matcher(argument).find());
    }

    private static final Pattern NONE = Pattern.compile("__rjc_none_in\\(&mut \\{ <RjcBox<Rjc(?:Ref|Shared)<[\\w<>]*>> as RjcHold>::read\\(");

    /** Whether a field or a variable is null: asked of the place itself, without a copy of what it holds. */
    private static String looks(String text) {
        text = text.replaceAll("__rjc_none_in\\(&mut \\{ __rjc_copied\\(&mut (local\\d+)\\) }\\)", "$1.is_none()");
        var out = new StringBuilder();
        int done = 0;
        for (Matcher none = NONE.matcher(text); none.find(done); ) {
            int open = none.end() - 1, close = close(text, open), end = close(text, none.start() + "__rjc_none_in".length());
            boolean whole = text.startsWith(" })", close + 1) && end == close + 3 && text.startsWith("&", open + 1);
            out.append(text, done, none.start());
            if (whole) out.append(text, open + 2, close).append(".none()");
            else out.append(text, none.start(), end + 1);
            done = end + 1;
        }
        return out.append(text, done, text.length()).toString();
    }

    /** The parts between the commas of the outermost level. */
    private static List<String> split(String text) {
        var parts = new ArrayList<String>();
        int from = 0, angles = 0;
        for (int at = 0; at < text.length(); at = next(text, at)) {
            char one = text.charAt(at);
            if (one == '<' && at > 0 && (Character.isLetterOrDigit(text.charAt(at - 1)) || text.charAt(at - 1) == ':')) angles++;
            else if (one == '>' && angles > 0 && text.charAt(at - 1) != '-' && text.charAt(at - 1) != '=') angles--;
            else if (one == ',' && angles == 0) {
                parts.add(text.substring(from, at).strip());
                from = at + 1;
            }
        }
        if (!text.substring(from).isBlank()) parts.add(text.substring(from).strip());
        return parts;
    }

    /** The bracket that ends what the one at open begins. */
    private static int close(String text, int open) { return next(text, open) - 1; }

    /** The place after a bracket and what is in it, after a text, or after one character. */
    private static int next(String text, int at) {
        char one = text.charAt(at);
        if (one == '"') {
            for (at++; text.charAt(at) != '"'; at++) if (text.charAt(at) == '\\') at++;
            return at + 1;
        }
        if (one == '\'' && at + 2 < text.length() && (text.charAt(at + 1) == '\\' || text.charAt(at + 2) == '\'')) return text.indexOf('\'', at + 2) + 1;
        if (one != '(' && one != '[' && one != '{') return at + 1;
        for (at++; ")]}".indexOf(text.charAt(at)) < 0; ) at = next(text, at);
        return at + 1;
    }
}
