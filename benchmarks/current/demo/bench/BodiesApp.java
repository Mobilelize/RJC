package demo.bench;

import java.util.Arrays;
import java.util.Locale;
import java.util.function.LongSupplier;

/**
 * Times a Bodies object against the same class written with Java arrays. Run on a plain JVM,
 * Bodies is the library's JVM bodies; from the native JAR it is a Rust struct behind a handle.
 */
public final class BodiesApp {
    private BodiesApp() {}

    /** The baseline: what a Java programmer would write. */
    private static final class JavaBodies {
        private final double[] positions;
        private final double[] velocities;

        JavaBodies(int count) {
            positions = new double[count];
            velocities = new double[count];
            for (int index = 0; index < count; index++) {
                positions[index] = index * 0.5;
                velocities[index] = (index % 7) * 0.25 - 0.75;
            }
        }

        void step(double dt) {
            for (int index = 0; index < positions.length; index++) positions[index] = positions[index] + velocities[index] * dt;
        }

        double energy() {
            double sum = 0.0;
            for (double velocity : velocities) sum = sum + velocity * velocity;
            return sum * 0.5;
        }

        double first() {
            return positions.length == 0 ? 0.0 : positions[0];
        }

        double sum() {
            double sum = 0.0;
            for (double position : positions) sum = sum + position;
            return sum;
        }
    }

    private static final class JavaCell {
        private long value;
        private long calls;

        JavaCell(long first) { value = first; }

        void mix(long input) {
            value = (value ^ input) * 31 + (value >>> 7);
            calls = calls + 1;
        }

        long value() { return value + calls; }
    }

    private static long held(JavaCell cell, int count) {
        for (int index = 0; index < count; index++) cell.mix(index);
        return cell.value();
    }

    public static void main(String[] args) {
        for (int count : new int[] {16, 1000, 100_000}) {
            int calls = 20_000_000 / count;
            long units = (long) calls * count;
            var java = new JavaBodies(count);
            try (var bodies = new Bodies(count)) {
                report("step java " + count, units, () -> { for (int call = 0; call < calls; call++) java.step(1e-9); return Double.doubleToLongBits(java.sum()); }, false);
                report("step rjc " + count, units, () -> { for (int call = 0; call < calls; call++) bodies.step(1e-9); return Double.doubleToLongBits(bodies.sum()); }, false);
                report("energy java " + count, units, () -> { double total = 0; for (int call = 0; call < calls; call++) total += java.energy(); return Double.doubleToLongBits(total); }, true);
                report("energy rjc " + count, units, () -> { double total = 0; for (int call = 0; call < calls; call++) total += bodies.energy(); return Double.doubleToLongBits(total); }, true);
            }
        }
        // Calls on a native object from native code, against the same calls on a Java object.
        for (int count : new int[] {16, 100_000}) {
            int rounds = 20_000_000 / count;
            long units = (long) rounds * count;
            var javaCell = new JavaCell(count);
            try (var bodies = new Bodies(4); var cell = new Cell(count)) {
                report("held java " + count, units, () -> { long total = 0; for (int round = 0; round < rounds; round++) total += held(javaCell, count); return total; }, false);
                report("held rjc " + count, units, () -> { long total = 0; for (int round = 0; round < rounds; round++) total += bodies.held(count); return total; }, false);
                report("lent rjc " + count, units, () -> { long total = 0; for (int round = 0; round < rounds; round++) total += bodies.lent(cell, count); return total; }, false);
                // One boundary call per element: the shape to avoid.
                report("each rjc " + count, units, () -> { for (int round = 0; round < rounds; round++) for (int index = 0; index < count; index++) cell.mix(index); return cell.value(); }, false);
            }
        }
        int calls = 5_000_000;
        var java = new JavaBodies(4);
        try (var bodies = new Bodies(4)) {
            report("call java", calls, () -> { double total = 0; for (int call = 0; call < calls; call++) total += java.first(); return Double.doubleToLongBits(total); }, true);
            report("call rjc", calls, () -> { double total = 0; for (int call = 0; call < calls; call++) total += bodies.first(); return Double.doubleToLongBits(total); }, true);
        }
    }

    /** Six warm-up runs, then the best and the median of nine. A stateful body is not compared between runs. */
    private static void report(String name, long units, LongSupplier body, boolean repeatable) {
        long checksum = 0;
        for (int warm = 0; warm < 6; warm++) checksum = body.getAsLong();
        long[] times = new long[9];
        for (int run = 0; run < times.length; run++) {
            long start = System.nanoTime();
            long result = body.getAsLong();
            times[run] = System.nanoTime() - start;
            if (repeatable && result != checksum) throw new AssertionError(name + " is not deterministic");
            checksum = result;
        }
        Arrays.sort(times);
        System.out.printf(Locale.ROOT, "%-20s best %8.3f  median %8.3f ns/unit  checksum %d%n",
                name, (double) times[0] / units, (double) times[times.length / 2] / units, checksum);
    }
}
