package demo.nativejar.values;

import dev.rjc.runtime.NativeObject;

/** A native object whose methods give texts, to Java and to each other. */
public final class Tag implements NativeObject {
    private int count;

    public Tag(int count) { this.count = count; }

    private String shown(String name) { return name + count; }

    public String next(int step) {
        count += step;
        String text = shown("t") + "/" + shown("u");
        return text + text.length();
    }

    public String twice() { return next(1) + next(2); }
}
