package demo.nativejar.values;

import dev.rjc.runtime.NativeObject;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** A native object that is made with Strings and records, and whose private methods take and give null. */
public final class Desk implements NativeObject {
    public record Pen(String color, int width) {
        public Pen {
            java.util.Objects.requireNonNull(color);
            if (width < 0) throw new IllegalArgumentException("width " + width + " of " + color);
        }

        Pen(String color) { this(color, 1); }
    }

    public record Size(int x, double y) { }

    private final String name;
    private final Pen first;
    private final double y;
    private final List<Pen> pens = new ArrayList<>();
    private final Map<String, Integer> counts = new HashMap<>();
    private int asked;

    public Desk(String name, Pen first, int start, Size size) {
        if (name.isEmpty()) throw new IllegalArgumentException("a desk has a name");
        this.name = name.trim();
        this.first = first;
        this.y = size.y() * size.x();
        asked = start;
        pens.add(new Pen(first.color() + "'", start));
    }

    private int count(String color) { return color == null ? -1 : counts.getOrDefault(color, 0); }

    public int add(String color) {
        asked++;
        pens.add(color.equals("bad") ? new Pen(color, -1) : new Pen(color));
        counts.merge(color, 1, Integer::sum);
        return count(color) * 10 + count(null);
    }

    public Pen last() { return pens.get(pens.size() - 1); }

    public String text() { return name + first + y + asked + pens.size() + shown(asked > 4 ? name : null) + maybe(asked); }

    private String shown(String text) { return text == null ? null : text + "!"; }

    private Pen maybe(int n) { return n > 5 ? null : first; }

    public Pen find(String color) {
        for (Pen pen : pens) if (pen.color().equals(color)) return pen;
        return first;
    }

    public Size size(int[] steps, Size by) { return new Size(steps.length + by.x(), y); }
}
