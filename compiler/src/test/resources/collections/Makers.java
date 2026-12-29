package shapes;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Records that write their constructors, and values that may be null in methods. */
public final class Makers {
    private Makers() {}

    enum Kind { RED, BLUE }

    record Name(String text, int size) {
        Name {
            Objects.requireNonNull(text, "text");
            text = text.trim();
            if (size < 0) throw new IllegalArgumentException("size " + size + " of " + text);
            if (size > 3) size = 3;
        }

        Name(String text) { this(text, text.length()); }

        Name(int size) { this("n" + size, size); }

        Name longer(int by) { return new Name(text + by, size + by); }
    }

    record Doubled(String text, int value) {
        Doubled(String text, int value) {
            int twice = value * 2;
            this.text = text + "!";
            this.value = this.text.length() + twice;
        }
    }

    record Sorted(int low, int high) {
        Sorted {
            if (low > high) {
                int kept = low;
                low = high;
                high = kept;
            }
        }
    }

    record Outer(Name name, Kind kind, Sorted range) {
        Outer {
            Objects.requireNonNull(kind);
            if (kind == Kind.BLUE && name.size() == 0) throw new IllegalStateException("empty " + kind);
        }

        Outer(Kind kind, int from) { this(new Name(from), kind, new Sorted(from, 1)); }
    }

    public static String names(int x) { return "" + new Name(" a ", x) + new Name("four") + new Name(Math.abs(x)).longer(x); }

    public static String doubled(int x) { return new Doubled("d", x) + "" + new Sorted(x, 2) + new Sorted(2, x).equals(new Sorted(x, 2)); }

    public static String outer(int x) {
        List<Outer> all = new ArrayList<>();
        all.add(new Outer(Kind.values()[x & 1], x & 1));
        all.add(new Outer(new Name("", x / 2), Kind.BLUE, new Sorted(x, -x)));
        Outer last = all.get(1);
        return all.get(0).name() + "" + all.get(0).kind() + last.name() + last.range();
    }

    public static String required(int x) {
        Map<Integer, String> texts = new HashMap<>();
        texts.put(1, "one");
        texts.put(2, "two2");
        Map<Integer, Name> names = new HashMap<>();
        names.put(2, new Name("q"));
        String text = texts.get(x);
        Objects.requireNonNull(text);
        return length(text) + Objects.requireNonNull(names.get(x)).text() + Objects.requireNonNull(texts.get(x));
    }

    private static int length(String text) { return text == null ? -1 : text.length(); }

    private static String or(String text, String other) {
        if (text == null) return other;
        return text + other;
    }

    private static Name next(Name name) { return name == null ? null : name.size() > 1 ? null : new Name(name.text() + "+", name.size() + 1); }

    private static String pick(String text, int rounds) {
        String kept = text;
        for (int i = 0; i < rounds; i++) {
            if (kept == null) kept = "k";
            else if (kept.length() > 2) kept = null;
            else kept = kept + i;
        }
        text = kept;
        return text;
    }

    public static String nulls(int x) {
        Map<Integer, String> texts = new HashMap<>();
        texts.put(1, "one");
        String text = texts.get(x);
        StringBuilder out = new StringBuilder();
        for (Name name = new Name("a", Math.abs(x) % 3); name != null; name = next(name)) out.append(name.text());
        return out.toString() + length(text) + length("four") + length(texts.get(1)) + or(text, "z") + or(null, "n") + pick(null, x) + pick("q", x + 1) + next(null) + text;
    }
}
