package demo.shop;

import dev.rjc.runtime.NativeObject;

/** An object whose fields are in native memory. */
public final class Stock implements NativeObject {
    private int left;

    public Stock(int start) {
        left = start;
    }

    public boolean take(int count) {
        if (count > left) return false;
        left -= count;
        return true;
    }

    public int left() {
        return left;
    }
}
