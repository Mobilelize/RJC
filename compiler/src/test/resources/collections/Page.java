package shapes;

import dev.rjc.runtime.NativeObject;
import java.util.StringJoiner;

/** Builders and arrays of texts as the fields of a native object. */
public final class Page implements NativeObject {
    private final StringBuilder text = new StringBuilder();
    private final StringJoiner names = new StringJoiner(", ", "[", "]");
    private final String[] lines;
    private String title = "none";

    public Page(int size) {
        lines = new String[size];
        text.append(size).append(':');
    }

    public int add(String line, int at) {
        lines[at] = line.trim();
        text.append(line).append(at);
        names.add(line);
        title = title + line.charAt(0);
        return text.length();
    }

    public String line(int at) {
        String line = lines[at];
        return line == null ? "no line" : line;
    }

    public String text() { return text.toString(); }

    public String names() { return names.toString() + names.length(); }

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
