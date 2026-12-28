package shapes;

import dev.rjc.runtime.NativeObject;
import java.util.StringJoiner;

/** Builders and arrays of texts as the fields of a native object. */
public final class Page implements NativeObject {
    record Mark(String text, int count) { }

    private final StringBuilder text = new StringBuilder();
    private final StringJoiner names = new StringJoiner(", ", "[", "]");
    private final String[] lines;
    private String title = "none";
    private Mark mark = new Mark("start", 0);

    public Page(int size) {
        lines = new String[size];
        text.append(size).append(':');
    }

    public int add(String line, int at) {
        lines[at] = line.trim();
        text.append(line).append(at);
        names.add(line);
        String before = this.mark.text();
        this.mark = new Mark(line, mark.count() + 1);
        title = title + line.charAt(0) + before.length();
        return text.length();
    }

    public String line(int at) {
        String line = lines[at];
        return line == null ? "no line" : line;
    }

    public String text() { return text.toString(); }

    public String names() { return names.toString() + names.length() + mark + mark.text(); }

    public String title() { return title.toUpperCase(); }

    public String turned() {
        StringBuilder copy = new StringBuilder(text);
        return copy.reverse().toString();
    }

    public String all() {
        StringBuilder all = new StringBuilder();
        for (String line : lines) all.append(line).append(';');
        return all.append(lines.length).toString();
    }

    public void cut(int length) { text.setLength(length); }
}
