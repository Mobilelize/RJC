package demo.nativejar;

import dev.rjc.rust.Panic;
import dev.rjc.rust.primitive.slice.SliceF64;
import dev.rjc.rust.primitive.slice.SliceMutF64;
import java.util.Arrays;

/** Prints what a Particles object does over several calls; the test compares a plain Java run with the native run. */
public final class ParticlesApp {
    private ParticlesApp() {}

    public static void main(String[] args) throws Exception {
        if (args.length == 1 && args[0].equals("closed")) {
            // On the JVM close() does nothing; natively the object is gone and the call must fail.
            var particles = new Particles(3, 1.0);
            particles.close();
            particles.close();
            System.out.println(particles.count());
            return;
        }
        if (args.length == 1 && args[0].equals("twice")) {
            // On the JVM an object may be its own argument; Rust allows one exclusive reference.
            var tally = new Tally(3);
            tally.absorb(tally);
            System.out.println(tally.total());
            return;
        }
        if (args.length == 1 && args[0].equals("thread")) {
            var particles = new Particles(3, 1.0);
            var failure = new Throwable[1];
            var other = new Thread(() -> {
                try {
                    System.out.println(particles.count());
                } catch (Throwable thrown) {
                    failure[0] = thrown;
                }
            });
            other.start();
            other.join();
            if (failure[0] != null) System.out.println(failure[0]);
            particles.close();
            return;
        }
        var text = new StringBuilder();
        for (int count : new int[] {0, 1, 5, 1000}) {
            try (var particles = new Particles(count, 0.5)) {
                text.append(count).append(": ").append(particles.count()).append(' ').append(particles.energy());
                for (int step = 0; step < 4; step++) particles.step(0.125);
                particles.add(-2.0, 8.0);
                particles.step(1.0);
                text.append(' ').append(particles.steps()).append(' ').append(particles.count()).append(' ')
                        .append(particles.energy()).append(' ').append(guard(particles, 0)).append(' ')
                        .append(guard(particles, count)).append(' ').append(guard(particles, count + 1)).append(' ')
                        .append(guard(particles, -1)).append('\n');
            }
        }
        // Java arrays in and out of the object, short (lent) and long (copied), and methods calling methods.
        for (int size : new int[] {0, 3, 5000}) {
            double[] source = new double[size];
            for (int index = 0; index < size; index++) source[index] = index * 1.5 - 2;
            double[] target = new double[size + 1];
            try (var particles = new Particles(1, 2.0)) {
                text.append(size).append(": ").append(particles.load(new SliceF64(source, 0, size))).append(' ')
                        .append(particles.stepTwice(0.5)).append(' ');
                particles.store(new SliceMutF64(target, 0, size + 1));
                text.append(java.util.Arrays.hashCode(target)).append(' ');
                try {
                    particles.store(new SliceMutF64(new double[size + 2], 0, size + 2));
                    text.append("stored");
                } catch (Panic panic) {
                    text.append("panic");
                }
                text.append(' ').append(particles.steps()).append('\n');
            }
        }
        // A second native object class in the same JAR; both kinds alive at once.
        try (var tally = new Tally(4); var other = new Tally(-1); var particles = new Particles(2, 1.0)) {
            tally.add(6);
            other.add(1);
            text.append(tally.findOr(1, 50)).append(' ').append(tally.findOr(2, 50)).append(' ').append(tally.findOr(-1, 50)).append(' ')
                    .append(tally.nextTotal(5)).append(' ');
            particles.step(1.0);
            text.append(tally.total()).append(' ').append(other.total()).append(' ').append(tally.at(1)).append(' ')
                    .append(particles.steps()).append(' ');
            try {
                text.append(other.at(2));
            } catch (Panic panic) {
                text.append("panic");
            }
            text.append('\n');
        }
        // An object held inside another, and one created and dropped inside a native method.
        try (var particles = new Particles(3, 1.0)) {
            text.append(particles.record(7)).append(' ').append(particles.record(-2)).append(' ')
                    .append(particles.recorded(0)).append(' ').append(particles.recorded(4)).append(' ');
            try {
                text.append(particles.recorded(5));
            } catch (Panic panic) {
                text.append("panic");
            }
            text.append(System.lineSeparator().isEmpty() ? "" : "|");
        }
        // Native objects as arguments, between classes and within one.
        try (var first = new Tally(5); var second = new Tally(-3); var third = new Tally(11); var particles = new Particles(2, 1.0)) {
            first.absorb(second);
            text.append(first.total()).append(' ').append(third.absorbBoth(first, second, 9)).append(' ')
                    .append(particles.take(third)).append(' ').append(third.total()).append(' ').append(particles.take(first)).append('|');
        }
        // Two objects at once keep their own data.
        try (var first = new Particles(2, 1.0); var second = new Particles(4, 3.0)) {
            first.step(2.0);
            text.append(first.at(1)).append(' ').append(second.at(1)).append(' ').append(second.steps()).append('\n');
        }
        // Text and arrays from an object; the euro sign as an escape, whatever the console's charset.
        try (var particles = new Particles(3, 1.5); var empty = new Particles(0, 1.0)) {
            text.append(particles.describe("cloud \u00e9\ud83d\ude00", 2)).append('|').append(particles.state()).append('|');
            particles.step(1.0);
            text.append(particles.state()).append('|').append(particles.describe("", 0)).append('|')
                    .append(Arrays.toString(particles.energies(2.0))).append('|').append(empty.energies(1.0).length).append('|');
            try {
                text.append(empty.describe("none", 1));
            } catch (Panic panic) {
                text.append("panic");
            }
            try {
                text.append(particles.describe(null, 1));
            } catch (NullPointerException missing) {
                text.append(" null");
            }
            text.append(' ').append(particles.count()).append('\n');
        }
        text.chars().forEach(unit -> System.out.print(unit < 128 ? String.valueOf((char) unit) : "\\" + Integer.toHexString(unit)));
    }

    private static String guard(Particles particles, long index) {
        try {
            return String.valueOf(particles.at(index));
        } catch (Panic panic) {
            return "panic";
        }
    }
}
