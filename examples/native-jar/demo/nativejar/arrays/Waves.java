package demo.nativejar.arrays;

import dev.rjc.runtime.NativeObject;

/** A native object that holds arrays: they live in native memory as long as the object. */
public final class Waves implements NativeObject {
    private double[] now;
    private double[] next;
    private final int[] counts;
    private int[] log;
    private final long[][] cells;
    private final Step[] steps;
    private int used;

    public Waves(int size, int rows) {
        now = new double[size];
        this.next = new double[size];
        counts = new int[] {1, 2, 3};
        log = new int[2];
        cells = new long[rows][size];
        Step[] made = new Step[size];
        for (int i = 0; i < size; i++) made[i] = new Step(i, i * 0.5);
        steps = made;
        if (size > 0) now[size / 2] = 1;
        note(size);
    }

    /** One step of a wave: the two arrays change places at its end. */
    public double advance(int rounds) {
        for (int round = 0; round < rounds; round++) {
            for (int i = 0; i < now.length; i++) {
                double left = i == 0 ? 0 : now[i - 1];
                double right = i == now.length - 1 ? 0 : now[i + 1];
                next[i] = now[i] * 0.5 + (left + right) * 0.25;
            }
            double[] kept = now;
            now = next;
            next = kept;
            counts[round % counts.length] += round;
        }
        return total(now);
    }

    private static double total(double[] values) {
        double sum = 0;
        for (double value : values) sum += value;
        return sum;
    }

    /** Appends to an array that grows: the old one is freed when the field gets the new one. */
    public void note(int value) {
        if (used == log.length) {
            int[] larger = new int[log.length * 2];
            for (int i = 0; i < log.length; i++) larger[i] = log[i];
            log = larger;
        }
        log[used] = value;
        used++;
    }

    public long logged() {
        long sum = 0;
        for (int i = 0; i < used; i++) sum = sum * 5 + this.log[i];
        return sum * 100 + log.length;
    }

    public long fill(int row, int column, long value) {
        cells[row][column] = value;
        cells[row][column] += cells[0][0];
        long[] whole = cells[row];
        whole[0]++;
        long sum = 0;
        for (long[] each : cells) {
            for (long cell : each) sum += cell;
        }
        return sum;
    }

    /** A new length for the arrays; when it is negative, the object keeps the ones it has. */
    public void resize(int size) {
        now = new double[size];
        next = new double[size];
    }

    public double weighed() {
        double sum = 0;
        for (Step step : steps) sum += step.at() * step.weight();
        return sum + now.length;
    }

    /** Java gets a copy: the array itself stays native. */
    public int[] counts() {
        return counts.clone();
    }

    public double at(int index) {
        return now[index];
    }
}
