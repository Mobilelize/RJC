package demo.nativejar;

import dev.rjc.runtime.NativeObject;
import dev.rjc.rust.alloc.string.RustString;
import dev.rjc.rust.alloc.vec.VecF64;
import dev.rjc.rust.core.fmt.Fmt;
import dev.rjc.rust.primitive.slice.SliceF64;
import dev.rjc.rust.primitive.slice.SliceMutF64;

/**
 * A native object. Packaged natively its fields are a Rust struct that lives until close(), and
 * JVM code holds a handle; on a plain JVM it is this class as written.
 */
public final class Particles implements NativeObject {
    private final VecF64 positions;
    private final VecF64 velocities;
    private long steps;
    /** A native object held by another: part of this object's Rust value, freed with it. */
    private final Tally tally;

    public Particles(int count, double spread) {
        this.positions = new VecF64();
        this.velocities = new VecF64();
        for (int index = 0; index < count; index++) {
            positions.push(index * spread);
            velocities.push((count - index) * 0.25);
        }
        steps = 0;
        tally = new Tally(count);
    }

    /** Moves every particle; the data stays where it is between calls. */
    public void step(double dt) {
        for (int index = 0; index < positions.len(); index++) {
            double moved = positions.asSlice().index(index) + velocities.asSlice().index(index) * dt;
            positions.asMutSlice().set(index, moved);
        }
        this.steps = this.steps + 1;
    }

    /** Calls on the held object and on one that lives for this call only. */
    public long record(int value) {
        tally.add(value);
        this.tally.add(1);
        Tally scratch = new Tally(value);
        scratch.add(2);
        return tally.total() * 1000 + scratch.total();
    }

    /** Receives an object from JVM code and passes it on to the object this one holds. */
    public long take(Tally from) {
        tally.absorb(from);
        from.add(100);
        return tally.total();
    }

    /** Rust panics when the position is past the end of the held object's data. */
    public int recorded(int position) {
        return tally.at(position);
    }

    /** A method calls other methods of the object, public and private. */
    public long stepTwice(double dt) {
        step(dt);
        this.step(dt);
        return steps + parity(steps);
    }

    private long parity(long value) {
        return value % 2 + count();
    }

    /** Appends the caller's array to the object's data; returns the new count. */
    public long load(SliceF64 source) {
        for (int index = 0; index < source.len(); index++) {
            add(source.index(index), 0.5);
        }
        return count();
    }

    /** Writes positions into the caller's array; Rust panics when the array is longer than the data. */
    public void store(SliceMutF64 target) {
        for (int index = 0; index < target.len(); index++) {
            target.set(index, positions.asSlice().index(index));
        }
    }

    public void add(double position, double velocity) {
        positions.push(position);
        velocities.push(velocity);
    }

    public double energy() {
        return velocities.asSlice().iter().fold(0.0, (sum, velocity) -> sum + velocity * velocity) * 0.5;
    }

    /** Rust panics when the index is outside the vector. */
    public double at(long index) {
        return positions.asSlice().index(index);
    }

    /** Text goes in and out as with a static method. */
    public String describe(String name, int decimals) {
        RustString text = new RustString();
        text.pushStr(name);
        RustString numbers = Fmt.format(": {} particles, {} steps, first {:.*}", positions.len(), steps, decimals, positions.asSlice().index(0));
        text.pushStr(numbers.asStr());
        return text.asStr();
    }

    /** The same without an argument, and with a text that native code does not make. */
    public String state() {
        return steps == 0 ? "still" : "moving \u20ac";
    }

    /** An array that the method made goes to Java. */
    public double[] energies(double factor) {
        double[] made = new double[(int) velocities.len()];
        for (int index = 0; index < made.length; index++) made[index] = velocities.asSlice().index(index) * factor;
        return made;
    }

    public long count() {
        return positions.len();
    }

    public long steps() {
        return steps;
    }
}
