package demo.nativejar.arrays;

import dev.rjc.runtime.NativeObject;

/** A native object whose methods take Java's arrays. */
public final class Ledger implements NativeObject {
    private long total;

    public Ledger() {
        total = 0;
    }

    public void add(int[] values) {
        for (int value : values) total += value;
    }

    public void write(long[] to, int from) {
        for (int i = from; i < to.length; i++) to[i] = total + i;
    }

    public long total() {
        return total;
    }
}
