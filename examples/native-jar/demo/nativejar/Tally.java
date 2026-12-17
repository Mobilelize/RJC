package demo.nativejar;

import dev.rjc.runtime.NativeObject;
import dev.rjc.rust.alloc.vec.VecI32;
import dev.rjc.rust.core.result.Result;
import dev.rjc.rust.std.io.ErrorKind;
import dev.rjc.rust.std.io.IoError;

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

    /** Another native object as a parameter: lent for the call. */
    public void absorb(Tally other) {
        total = total + other.total();
        values.push(other.at(0));
    }

    public long absorbBoth(Tally first, Tally second, int extra) {
        absorb(first);
        this.absorb(second);
        add(extra);
        return total();
    }

    /** A private method may give back a value of Rust's library: here the element, or an error. */
    private Result<Integer, IoError> find(int position) {
        if (position < 0) return Result.err(IoError.from(ErrorKind.InvalidInput));
        return position < values.len() ? Result.ok(at(position)) : Result.err(new IoError(ErrorKind.NotFound, "no such element"));
    }

    public int findOr(int position, int other) {
        Result<Integer, IoError> found = find(position);
        if (found.isOk()) return found.unwrap();
        return other - found.unwrapErr().kind().variant();
    }

    /** Another native object that the method made belongs to its caller. */
    private Tally next(int step) {
        Tally made = new Tally(at(0));
        made.add(step);
        return made;
    }

    public long nextTotal(int step) {
        Tally made = next(step);
        return made.total() * 10 + values.len();
    }

    /** Rust panics when the position is past the end. */
    public int at(int position) {
        return values.asSlice().index(position);
    }
}
