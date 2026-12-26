package demo.nativejar.calls;

import dev.rjc.runtime.NativeObject;

/** A native object whose methods call Java. */
public final class Counter implements NativeObject {
    private long total;

    public Counter(int first) {
        this.total = Game.number(first);
    }

    public long add(int by) {
        total += by;
        long said = Game.counted(total);
        total += said;
        return total;
    }

    public long total() {
        return total;
    }
}
