package demo.bench;

import dev.rjc.runtime.NativeObject;

/** A small native object that another native object holds: its methods are called from native code. */
public final class Cell implements NativeObject {
    private long value;
    private long calls;

    public Cell(long first) {
        value = first;
        calls = 0;
    }

    public void mix(long input) {
        value = (value ^ input) * 31 + (value >>> 7);
        calls = calls + 1;
    }

    public long value() {
        return value + calls;
    }
}
