package demo.bench;

import dev.rjc.runtime.NativeObject;
import dev.rjc.rust.alloc.vec.VecF64;

/** A native object for the benchmark: its data stays in native memory between calls. */
public final class Bodies implements NativeObject {
    private final VecF64 positions;
    private final VecF64 velocities;
    private final Cell cell;

    public Bodies(int count) {
        positions = new VecF64();
        velocities = new VecF64();
        cell = new Cell(count);
        for (int index = 0; index < count; index++) {
            positions.push(index * 0.5);
            velocities.push((index % 7) * 0.25 - 0.75);
        }
    }

    public void step(double dt) {
        for (int index = 0; index < positions.len(); index++) {
            double moved = positions.asSlice().index(index) + velocities.asSlice().index(index) * dt;
            positions.asMutSlice().set(index, moved);
        }
    }

    public double energy() {
        return velocities.asSlice().iter().fold(0.0, (sum, velocity) -> sum + velocity * velocity) * 0.5;
    }

    /** Many calls on the held object inside one native call. */
    public long held(int count) {
        for (int index = 0; index < count; index++) {
            cell.mix(index);
        }
        return cell.value();
    }

    /** The same work through an object that JVM code passes in. */
    public long lent(Cell other, int count) {
        for (int index = 0; index < count; index++) {
            other.mix(index);
        }
        return other.value();
    }

    public double first() {
        return positions.asSlice().first().unwrapOr(0.0);
    }

    public double sum() {
        return positions.asSlice().iter().fold(0.0, (sum, position) -> sum + position);
    }
}
