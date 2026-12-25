package dev.rjc.runtime.support;

import dev.rjc.runtime.bridge.NativeText;
import dev.rjc.rust.Panic;
import dev.rjc.rust.core.ops.Bound;
import dev.rjc.rust.primitive.Char;
import java.util.Objects;
import java.util.function.Predicate;

/**
 * What the JVM bodies of Rust's {@code str} share: byte positions in a Java String, the search for a
 * pattern (core/src/str/pattern.rs) and the split at its matches ({@code SplitInternal} in
 * core/src/str/iter.rs). Not a Rust item.
 *
 * <p>Rust counts the bytes of UTF-8 and a Java String has UTF-16 units. The functions of {@code Str} take
 * and return Rust's byte positions; inside these classes a position is an index into the String.
 */
public final class RustText {
    private RustText() {}

    /** The text, after a check that it is a Rust {@code str}. */
    public static String checked(String text) {
        return NativeText.scalarValues(text, "a str");
    }

    /** The number of UTF-8 bytes of a range that cuts no surrogate pair. */
    public static long bytes(String text, int from, int to) {
        if (to - from > 3 && NativeText.allUnits(text, from, to) < 0x80) return to - from;
        long bytes = 0;
        for (int index = from; index < to; index++) bytes += width(text.charAt(index));
        return bytes;
    }

    /** The number of UTF-8 bytes of a text, after the check of {@link #checked}. */
    public static long length(String text) {
        Objects.requireNonNull(text, "a str");
        return NativeText.allUnits(text, 0, text.length()) < 0x80 ? text.length() : bytes(checked(text), 0, text.length());
    }

    /** The UTF-8 bytes a UTF-16 unit stands for: a surrogate is half of a char of four. */
    private static int width(char unit) {
        return unit < 0x80 ? 1 : unit < 0x800 || Character.isSurrogate(unit) ? 2 : 3;
    }

    /** The index of a byte position, or -1 where Rust's is_char_boundary is false. */
    public static int index(String text, long position) {
        long bytes = 0;
        int index = 0;
        while (index < text.length() && bytes < position) {
            int next = index + Character.charCount(text.codePointAt(index));
            bytes += bytes(text, index, next);
            index = next;
        }
        return bytes == position ? index : -1;
    }

    /** The char boundary at or next to a byte position: the one before it, or the one after it. */
    public static long boundary(String text, long position, boolean after) {
        long before = 0;
        for (int index = 0; index < text.length(); ) {
            if (before == position) return position;
            int next = index + Character.charCount(text.codePointAt(index));
            long end = before + bytes(text, index, next);
            if (Long.compareUnsigned(position, end) < 0) return after ? end : before;
            before = end;
            index = next;
        }
        return before;
    }

    /** The part a range of byte positions names, or null where Rust's {@code get} is None. */
    public static String range(String text, Bound<Long> from, Bound<Long> to) {
        long start = 0, end;
        if (!(from instanceof Bound.Unbounded)) {
            start = Bound.endpoint(from);
            if (from instanceof Bound.Excluded && ++start == 0) return null;
        }
        if (to instanceof Bound.Unbounded) {
            end = bytes(text, 0, text.length());
        } else {
            end = Bound.endpoint(to);
            if (to instanceof Bound.Included && ++end == 0) return null;
        }
        if (Long.compareUnsigned(start, end) > 0) return null;
        int first = index(text, start), last = index(text, end);
        return first < 0 || last < 0 ? null : text.substring(first, last);
    }

    /** The text without the repeated {@code pattern} at its start. An empty pattern removes nothing. */
    public static String trimStart(String text, String pattern) {
        checked(text);
        checked(pattern);
        int at = 0;
        while (!pattern.isEmpty() && text.startsWith(pattern, at)) at += pattern.length();
        return text.substring(at);
    }

    /** The text without the repeated {@code pattern} at its end. */
    public static String trimEnd(String text, String pattern) {
        checked(text);
        checked(pattern);
        int at = text.length();
        while (!pattern.isEmpty() && text.startsWith(pattern, at - pattern.length())) at -= pattern.length();
        return text.substring(0, at);
    }

    /**
     * The matches of a pattern from either end. A match is the range {@link #start} to {@link #end}. A
     * pattern that is a text is searched from one end only, as in Rust, whose searcher for it is not
     * double-ended.
     */
    public static final class Searcher implements Cloneable {
        /** The same position again, for a clone of the iterator. */
        @Override public Searcher clone() {
            try {
                Searcher copy = (Searcher) super.clone();
                return copy;
            } catch (CloneNotSupportedException impossible) {
                throw new AssertionError(impossible);
            }
        }

        public final String text;
        private final String needle;                  // null for a pattern of one char
        private final Predicate<Integer> matches;     // null for a text and for a char
        private final int symbol;                     // the char, WHITESPACE, or NONE for a text and a function
        private int front;
        private int back;
        private boolean finished;                     // an empty text matched at the last position
        private int direction;                        // of a text's search: 1 from the start, -1 from the end
        private int placed;                           // the index whose byte position is known
        private long position;
        public int start;
        public int end;

        private static final int NONE = -1, WHITESPACE = -2;

        private Searcher(String text, String needle, Predicate<Integer> matches, int symbol) {
            this.text = checked(text);
            this.needle = needle;
            this.matches = matches;
            this.symbol = symbol;
            this.back = text.length();
        }

        public Searcher(String text, String pattern) {
            this(text, checked(pattern), null, NONE);
        }

        public Searcher(String text, int pattern) {
            this(text, null, null, pattern);
            if (pattern < 0 || pattern > 0x10FFFF || pattern >= 0xD800 && pattern <= 0xDFFF) {
                throw new Panic("the int is not a Unicode scalar value");
            }
        }

        public Searcher(String text, Predicate<Integer> pattern) {
            this(text, null, Objects.requireNonNull(pattern, "pattern"), NONE);
        }

        /** For Rust's {@code char::is_whitespace}, without a call and an Integer for each char. */
        public static Searcher whitespace(String text) {
            return new Searcher(text, null, null, WHITESPACE);
        }

        private boolean matches(int held) {
            if (symbol >= 0) return held == symbol;
            if (symbol == NONE) return matches.test(held);
            return held < 0x80 ? held == ' ' || held >= '\t' && held <= '\r' : Char.isWhitespace(held);
        }

        /** The match a search found, at its place in the text. */
        private boolean found(int from, int to) {
            start = from;
            end = to;
            return true;
        }

        private void towards(int wanted) {
            if (direction == -wanted) throw new Panic("Rust does not search for a &str from both ends");
            direction = wanted;
        }

        /** Rust's {@code next_match}. */
        public boolean next() {
            if (symbol >= 0) {
                int at = text.indexOf(symbol, front);
                if (at < 0 || at >= back) {
                    front = back;
                    return false;
                }
                front = at + Character.charCount(symbol);
                return found(at, front);
            }
            if (needle == null) return step(true);
            towards(1);
            if (needle.isEmpty()) {
                if (finished) return false;
                int at = front;
                if (at == text.length()) finished = true;
                else front += Character.charCount(text.codePointAt(at));
                return found(at, at);
            }
            int at = text.indexOf(needle, front);
            if (at < 0) {
                front = text.length();
                return false;
            }
            front = at + needle.length();
            return found(at, front);
        }

        /** Rust's {@code next_match_back}. */
        public boolean nextBack() {
            if (needle == null) return stepBack(true);
            towards(-1);
            if (needle.isEmpty()) {
                if (finished) return false;
                int at = back;
                if (at == 0) finished = true;
                else back -= Character.charCount(text.codePointBefore(at));
                return found(at, at);
            }
            int at = back < needle.length() ? -1 : text.lastIndexOf(needle, back - needle.length());
            if (at < 0) {
                back = 0;
                return false;
            }
            back = at;
            return found(at, at + needle.length());
        }

        /** The next char from the start that matches, or that does not. */
        private boolean step(boolean wanted) {
            while (front < back) {
                int at = front, held = text.codePointAt(at);
                front += Character.charCount(held);
                if (matches(held) == wanted) return found(at, front);
            }
            return false;
        }

        private boolean stepBack(boolean wanted) {
            while (front < back) {
                int at = back, held = text.codePointBefore(at);
                back -= Character.charCount(held);
                if (matches(held) == wanted) return found(back, at);
            }
            return false;
        }

        /** Where a match at the start of the text ends, or -1. */
        public int prefix() {
            if (needle != null) return text.startsWith(needle) ? needle.length() : -1;
            if (text.isEmpty()) return -1;
            int held = text.codePointAt(0);
            return matches(held) ? Character.charCount(held) : -1;
        }

        /** Where a match at the end of the text starts, or -1. */
        public int suffix() {
            if (needle != null) return text.endsWith(needle) ? text.length() - needle.length() : -1;
            if (text.isEmpty()) return -1;
            int held = text.codePointBefore(text.length());
            return matches(held) ? text.length() - Character.charCount(held) : -1;
        }

        /** Rust's {@code trim_matches}: the chars that match are removed from both ends. */
        public String trim() {
            int from = 0, to = 0;
            if (step(false)) {
                from = start;
                to = end;
            }
            if (stepBack(false)) to = end;
            return text.substring(from, to);
        }

        public String trimStart() {
            return step(false) ? text.substring(start) : "";
        }

        public String trimEnd() {
            return stepBack(false) ? text.substring(0, end) : "";
        }

        /** The text of the match. */
        public String part() {
            return text.substring(start, end);
        }

        /** The byte position of the match, counted from that of the match before it. */
        public long position() {
            position += start >= placed ? bytes(text, placed, start) : -bytes(text, start, placed);
            placed = start;
            return position;
        }
    }

    /** Rust's private {@code SplitInternal}: the parts of a text between the matches, from either end. */
    public static final class Split implements Cloneable {
        /** The same position again, for a clone of the iterator. */
        @Override public Split clone() {
            try {
                Split copy = (Split) super.clone();
                copy.searcher = searcher.clone();
                return copy;
            } catch (CloneNotSupportedException impossible) {
                throw new AssertionError(impossible);
            }
        }

        private Searcher searcher;
        private final String text;
        private final boolean inclusive;
        private boolean trailing;          // whether an empty part at the end counts
        private boolean finished;
        private int start;
        private int end;

        public Split(Searcher searcher, boolean trailing, boolean inclusive) {
            this.searcher = searcher;
            this.text = searcher.text;
            this.trailing = trailing;
            this.inclusive = inclusive;
            this.end = text.length();
        }

        /** What is left, once; null for none. */
        public String rest() {
            if (finished) return null;
            finished = true;
            return trailing || end > start ? text.substring(start, end) : null;
        }

        /** The next part, or null. */
        public String next() {
            if (finished) return null;
            if (!searcher.next()) return rest();
            String part = text.substring(start, inclusive ? searcher.end : searcher.start);
            start = searcher.end;
            return part;
        }

        /** The last part, or null. */
        public String nextBack() {
            if (finished) return null;
            if (!trailing) {
                trailing = true;
                String part = nextBack();
                if (part != null && !part.isEmpty()) return part;
                if (finished) return null;
            }
            if (!searcher.nextBack()) {
                finished = true;
                return text.substring(start, end);
            }
            String part = text.substring(searcher.end, end);
            end = inclusive ? searcher.end : searcher.start;
            return part;
        }
    }
}
