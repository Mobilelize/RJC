package dev.rjc.compiler.nativebridge;

import java.io.Serial;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * A regular expression that is a constant of the program, read by the compiler into the steps that rust/java_regex.rs runs. The
 * search tries the same ways in the same order as java.util.regex, so it finds the same match. What is not here is refused: no
 * pattern gets another meaning.
 */
final class JavaRegex {
    /** Of a pattern that is refused, with the reason. */
    static final class Refused extends RuntimeException {
        @Serial
        private static final long serialVersionUID = 1L;

        Refused(String reason) { super(reason, null, false, false); }
    }

    private static final int MOST_STEPS = 2000, POINTS = 0x110000;

    private final String pattern;
    private final List<String> steps = new ArrayList<>();
    private int at, groups;

    /** steps: the elements of a Rust array of RjcStep; groups: the number of capturing groups. */
    record Program(List<String> steps, int groups) {
        /** Two places for the whole match and for each group. */
        int slots() { return 2 * (groups + 1); }
        String rust() { return "&[" + String.join(", ", steps) + "]"; }
    }

    private JavaRegex(String pattern) { this.pattern = pattern; }

    /** The text that a pattern without a special character matches, or null. An escaped character stands for itself. */
    static String plain(String pattern) {
        var text = new StringBuilder();
        for (int index = 0; index < pattern.length(); index++) {
            char c = pattern.charAt(index);
            if (c == '\\' && index + 1 < pattern.length() && !Character.isLetterOrDigit(pattern.charAt(index + 1)) && pattern.charAt(index + 1) < 128) {
                text.append(pattern.charAt(++index));
            } else if ("\\[](){}.*+?^$|".indexOf(c) >= 0) {
                return null;
            } else {
                text.append(c);
            }
        }
        return text.toString();
    }

    static Program read(String pattern) {
        try {
            Pattern.compile(pattern);
        } catch (PatternSyntaxException wrong) {
            throw new Refused("the pattern is wrong: " + wrong.getDescription());
        }
        var reader = new JavaRegex(pattern);
        reader.steps.addAll(reader.choice());
        if (reader.at < pattern.length()) throw reader.refused();
        reader.steps.add("RjcStep::Done");
        if (reader.steps.size() > MOST_STEPS) throw new Refused("the pattern has too many steps for native code");
        // Places inside a part are counted from the step itself until here.
        var absolute = new ArrayList<String>();
        for (int index = 0; index < reader.steps.size(); index++) absolute.add(absolute(reader.steps.get(index), index));
        return new Program(absolute, reader.groups);
    }

    private static String absolute(String step, int at) {
        if (!step.startsWith("RjcStep::Try(") && !step.startsWith("RjcStep::Go(")) return step;
        int open = step.indexOf('(');
        var places = new ArrayList<String>();
        for (String place : step.substring(open + 1, step.length() - 1).split(", ")) places.add(String.valueOf(at + Integer.parseInt(place)));
        return step.substring(0, open + 1) + String.join(", ", places) + ")";
    }

    private Refused refused() {
        return new Refused("native code does not read this part of a pattern: " + pattern.substring(Math.min(at, pattern.length())));
    }

    private boolean more() { return at < pattern.length(); }

    private boolean next(String text) {
        if (!pattern.startsWith(text, at)) return false;
        at += text.length();
        return true;
    }

    private List<String> choice() {
        var first = sequence();
        if (!next("|")) return first;
        var second = choice();
        var both = new ArrayList<String>();
        both.add("RjcStep::Try(1, " + (first.size() + 2) + ")");
        both.addAll(first);
        both.add("RjcStep::Go(" + (second.size() + 1) + ")");
        both.addAll(second);
        return both;
    }

    private List<String> sequence() {
        var all = new ArrayList<String>();
        while (more() && pattern.charAt(at) != '|' && pattern.charAt(at) != ')') {
            all.addAll(repeated(part()));
            if (all.size() > MOST_STEPS) throw new Refused("the pattern has too many steps for native code");
        }
        return all;
    }

    private List<String> part() {
        char c = pattern.charAt(at);
        switch (c) {
            case '(' -> {
                at++;
                int group = -1;
                if (!next("?:")) {
                    if (more() && pattern.charAt(at) == '?') throw refused();
                    group = ++groups;
                }
                var inside = choice();
                if (!next(")")) throw refused();
                if (group < 0) return inside;
                var kept = new ArrayList<String>(List.of("RjcStep::Save(" + 2 * group + ")"));
                kept.addAll(inside);
                kept.add("RjcStep::Save(" + (2 * group + 1) + ")");
                return kept;
            }
            case '[' -> {
                at++;
                return List.of(in(set()));
            }
            case '.' -> {
                at++;
                var all = new BitSet(POINTS);
                all.set(0, POINTS);
                for (int line : new int[] {'\n', '\r', 0x85, 0x2028, 0x2029}) all.clear(line);
                return List.of(in(all));
            }
            case '^' -> {
                at++;
                return List.of("RjcStep::Start");
            }
            case '$' -> {
                at++;
                return List.of("RjcStep::LastLine");
            }
            case '\\' -> {
                String place = place();
                if (place != null) return List.of(place);
                var escaped = escaped();
                return escaped.cardinality() == 1 ? List.of(character(escaped.nextSetBit(0))) : List.of(in(escaped));
            }
            case '*', '+', '?', '{', ']', '}' -> throw refused();
            default -> {
                int point = pattern.codePointAt(at);
                at += Character.charCount(point);
                return List.of(character(point));
            }
        }
    }

    /** A place between two characters, or null. */
    private String place() {
        if (next("\\b")) {
            if (more() && pattern.charAt(at) == '{') throw refused();
            return "RjcStep::Word(true)";
        }
        return next("\\B") ? "RjcStep::Word(false)" : next("\\A") ? "RjcStep::Start" : next("\\z") ? "RjcStep::End" : next("\\Z") ? "RjcStep::LastLine" : null;
    }

    private static String character(int point) {
        if (point >= 0xD800 && point < 0xE000) throw new Refused("a pattern with half of a surrogate pair has no form in native code");
        return "RjcStep::Char('\\u{" + Integer.toHexString(point) + "}')";
    }

    private static String in(BitSet points) {
        var ranges = new StringBuilder("RjcStep::In(&[");
        for (int first = points.nextSetBit(0); first >= 0; ) {
            int after = points.nextClearBit(first);
            ranges.append("(").append(first).append(", ").append(after - 1).append("), ");
            first = points.nextSetBit(after);
        }
        return ranges.append("], true)").toString();
    }

    private static BitSet of(String each, boolean inside) {
        var points = new BitSet(POINTS);
        for (int index = 0; index < each.length(); index += 2) points.set(each.charAt(index), each.charAt(index + 1) + 1);
        if (!inside) points.flip(0, POINTS);
        return points;
    }

    private static final String DIGIT = "09", WORD = "azAZ__09", SPACE = "  \t\r";

    /** What an escape stands for: a set of characters, or one. */
    private BitSet escaped() {
        at++;
        if (!more()) throw refused();
        char c = pattern.charAt(at++);
        switch (c) {
            case 'd', 'D' -> { return of(DIGIT, c == 'd'); }
            case 'w', 'W' -> { return of(WORD, c == 'w'); }
            case 's', 'S' -> { return of(SPACE, c == 's'); }
            case 'p', 'P' -> {
                int end = pattern.indexOf('}', at);
                if (more() && pattern.charAt(at) == '{' && end > 0) {
                    String each = switch (pattern.substring(at + 1, end)) {
                        case "Lower" -> "az";
                        case "Upper" -> "AZ";
                        case "Alpha" -> "azAZ";
                        case "Digit" -> DIGIT;
                        case "Alnum" -> "azAZ09";
                        case "Punct" -> "!/:@[`{~";
                        case "Blank" -> "  \t\t";
                        case "Space" -> SPACE;
                        case "XDigit" -> "09afAF";
                        case "ASCII" -> "\0\177";
                        default -> null;
                    };
                    if (each != null) {
                        at = end + 1;
                        return of(each, c == 'p');
                    }
                }
                at -= 2;
                throw refused();
            }
            default -> { }
        }
        int point = switch (c) {
            case 't' -> '\t';
            case 'n' -> '\n';
            case 'r' -> '\r';
            case 'f' -> '\f';
            case 'a' -> 7;
            case 'e' -> 27;
            default -> c;
        };
        if (point == c && (Character.isLetterOrDigit(c) || c > 127)) {
            at -= 2;
            throw refused();
        }
        var one = new BitSet();
        one.set(point);
        return one;
    }

    /** The characters between [ and ]. */
    private BitSet set() {
        boolean not = next("^");
        var all = new BitSet(POINTS);
        for (boolean first = true; ; first = false) {
            if (!more() || pattern.charAt(at) == '[' || pattern.startsWith("&&", at)) throw refused();
            if (!first && next("]")) break;
            if (first && pattern.charAt(at) == ']') throw refused();
            var one = member();
            if (one.cardinality() == 1 && pattern.startsWith("-", at) && at + 1 < pattern.length() && pattern.charAt(at + 1) != ']') {
                at++;
                if (pattern.charAt(at) == '[') throw refused();
                var last = member();
                if (last.cardinality() != 1) throw refused();
                all.set(one.nextSetBit(0), last.nextSetBit(0) + 1);
            } else {
                all.or(one);
            }
        }
        if (not) all.flip(0, POINTS);
        return all;
    }

    private BitSet member() {
        if (pattern.charAt(at) == '\\') return escaped();
        int point = pattern.codePointAt(at);
        at += Character.charCount(point);
        var one = new BitSet();
        one.set(point);
        return one;
    }

    private List<String> repeated(List<String> part) {
        if (!more()) return part;
        int least, most;
        char c = pattern.charAt(at);
        if (c == '{') {
            int end = pattern.indexOf('}', at);
            var counts = pattern.substring(at + 1, end).split(",", -1);
            least = Integer.parseInt(counts[0]);
            most = counts.length == 1 ? least : counts[1].isEmpty() ? -1 : Integer.parseInt(counts[1]);
            at = end + 1;
        } else if (c == '*' || c == '+' || c == '?') {
            least = c == '+' ? 1 : 0;
            most = c == '?' ? 1 : -1;
            at++;
        } else {
            return part;
        }
        boolean lazy = next("?");
        // A possessive one, or a repetition of a repetition.
        if (more() && "+*?{".indexOf(pattern.charAt(at)) >= 0) throw refused();
        if (empty(part, 0, part.size())) throw new Refused("native code does not repeat a part of a pattern that may be empty");
        if ((long) part.size() * Math.max(least, most) > MOST_STEPS) throw new Refused("the pattern has too many steps for native code");
        var all = new ArrayList<String>();
        for (int count = 0; count < least; count++) all.addAll(part);
        if (most < 0) {
            all.add(way(1, part.size() + 2, lazy));
            all.addAll(part);
            all.add("RjcStep::Go(" + -(part.size() + 1) + ")");
        } else {
            for (int count = least; count < most; count++) {
                all.add(way(1, (part.size() + 1) * (most - count), lazy));
                all.addAll(part);
            }
        }
        return all;
    }

    private static String way(int in, int past, boolean lazy) {
        return "RjcStep::Try(" + (lazy ? past + ", " + in : in + ", " + past) + ")";
    }

    /** Whether some way through the steps takes no character. */
    private static boolean empty(List<String> steps, int from, int end) {
        var seen = new BitSet();
        var open = new java.util.ArrayDeque<Integer>(List.of(from));
        while (!open.isEmpty()) {
            int index = open.pop();
            if (index >= end) return true;
            if (seen.get(index)) continue;
            seen.set(index);
            String step = steps.get(index);
            if (step.startsWith("RjcStep::Char(") || step.startsWith("RjcStep::In(")) continue;
            if (step.startsWith("RjcStep::Try(") || step.startsWith("RjcStep::Go(")) {
                for (String place : step.substring(step.indexOf('(') + 1, step.length() - 1).split(", ")) open.add(index + Integer.parseInt(place));
            } else {
                open.add(index + 1);
            }
        }
        return false;
    }
}
