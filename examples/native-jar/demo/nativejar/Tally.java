package demo.nativejar;

import dev.rjc.runtime.NativeObject;
import dev.rjc.rust.alloc.vec.VecI32;

/** A second native object class in one JAR, in a helper source. */
public final class Tally implements NativeObject {
    private final VecI32 values;
    private long total;

    public Tally(int first) {
        values = new VecI32();
        values.push(first);
        total = first;
    }

    public void add(int value) {
        values.push(value);
        total = total + value;
    }

    public long total() {
        return total + extra();
    }

    private long extra() {
        return values.len();
    }

    /** Rust panics when the position is past the end. */
    public int at(int position) {
        return values.asSlice().index(position);
    }
}
