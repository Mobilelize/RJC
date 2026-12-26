package demo.rustfile;

import dev.rjc.rust.Panic;
import dev.rjc.rust.RustException;
import java.util.Arrays;

/** Calls the functions of physics.rs. There is no Java source of Physics. */
public final class PhysicsApp {
    private PhysicsApp() {}

    public static void main(String[] args) {
        System.out.println(Physics.kineticEnergy(2.0, new double[] {1, 2, 3}));
        System.out.println(Physics.kineticEnergy(2.0, new double[0]));
        float[] values = {1, 2, 3};
        Physics.scale(values, 1.5f);
        System.out.println(Arrays.toString(values));
        System.out.println(Arrays.toString(Physics.steps(4, 0.25)));
        System.out.println(Physics.name("stone : grey") + "|" + Physics.name("é😀"));
        System.out.println(Physics.greeting("Ada", true) + " " + Physics.greeting("Zoë", false));
        System.out.println(Physics.at(new int[] {4, 5, 6}, 2) + " " + Physics.half(8) + " " + Physics.letters("'é😀\"x"));
        panics(() -> Physics.at(new int[] {4, 5, 6}, 3));
        panics(() -> Physics.half(7));
        panics(() -> Physics.steps(-1, 1));
        System.out.println(Physics.half(10));
        System.out.println(Physics.parse(" 12 ") + " " + Physics.root(9) + " " + Physics.root(-1) + " " + Physics.find("abc", "c") + " " + Physics.find("abc", "x"));
        System.out.println(Physics.after("a=", "=") + " " + Physics.after("a=\u00e9", "=") + " " + Physics.after("a", "="));
        Physics.check(1);
        fails(() -> Physics.parse("1x"));
        fails(() -> Physics.root(Double.NaN));
        fails(() -> Physics.check(-1));
    }

    private static void panics(Runnable call) {
        try {
            call.run();
            System.out.println("no panic");
        } catch (Panic panic) {
            System.out.println("panic: " + panic.getMessage());
        }
    }

    private static void fails(Runnable call) {
        try {
            call.run();
            System.out.println("no error");
        } catch (RustException error) {
            System.out.println("error: " + error.getMessage());
        }
    }
}
