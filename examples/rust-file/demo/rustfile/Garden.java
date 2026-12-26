package demo.rustfile;

import dev.rjc.rust.primitive.I32;
import dev.rjc.rust.primitive.Str;
import dev.rjc.rust.primitive.slice.SliceF64;

/** A native Java class that calls the functions of physics.rs directly: both are in one library. */
public final class Garden {
    private Garden() {}

    /** A slice goes on as it is; many small calls cost no crossing. */
    public static double energies(SliceF64 speeds, int rounds) {
        double sum = 0;
        for (int round = 1; round <= rounds; round++) sum += Physics.kineticEnergy(round, speeds);
        return sum;
    }

    /** An array of native code is lent, also to a function that writes it. */
    public static float scaled(int count) {
        float[] values = new float[count];
        for (int index = 0; index < count; index++) values[index] = index;
        Physics.scale(values, 0.5f);
        float sum = 0;
        for (float value : values) sum += value;
        return sum;
    }

    /** An array that Rust makes. */
    public static double stepped(int count) {
        double[] steps = Physics.steps(count, 0.25);
        double sum = 0;
        for (double step : steps) sum += step;
        return sum + steps.length;
    }

    public static String tag(String line) {
        return Physics.greeting(Physics.name(line), Physics.letters(line) > 5);
    }

    /** An Option of the file is one here too, and an Err leaves this method. */
    public static double roots(String line) {
        double sum = 0;
        long from = Physics.find(line, ",").unwrapOr(0L);
        sum += Physics.root(from).unwrapOr(-1.0) + Physics.root(-1).unwrapOr(100.0);
        String loud = Physics.greeting(line, true);
        return sum + Physics.parse(Str.trim(line)) + Str.len(loud);
    }

    /** A panic of the Rust file leaves this method too. */
    public static int halves(int value) {
        return Physics.half(value) + I32.max(Physics.half(value), 3);
    }
}
