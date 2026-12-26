package demo.rustfile;

import dev.rjc.rust.Panic;
import dev.rjc.rust.RustException;
import dev.rjc.rust.primitive.slice.SliceF64;

/** Calls native Java code that calls Rust, and the same Rust from the JVM. */
public final class GardenApp {
    private GardenApp() {}

    public static void main(String[] args) {
        SliceF64 speeds = SliceF64.of(1, 2, 3);
        System.out.println(Garden.energies(speeds, 3) + " " + Physics.kineticEnergy(6, speeds));
        System.out.println(Garden.scaled(5) + " " + Garden.stepped(4));
        System.out.println(Garden.tag("rose: red") + " " + Garden.tag("oak"));
        System.out.println(Garden.halves(4) + " " + Garden.halves(20));
        try {
            System.out.println(Garden.halves(5));
        } catch (Panic panic) {
            System.out.println("panic: " + panic.getMessage());
        }
        System.out.println(Garden.roots("7"));
        try {
            System.out.println(Garden.roots("7,"));
        } catch (RustException error) {
            System.out.println("error: " + error.getMessage());
        }
    }
}
