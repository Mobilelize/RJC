package demo.bench.structs;

import dev.rjc.runtime.bridge.SharedArray;
import java.util.function.IntToDoubleFunction;

/** Nanoseconds of a call from Java into a Rust file, by what crosses: the best of 7 measurements of 60 ms. */
public final class StructCalls {
    private StructCalls() {}

    private static double sink;

    private static void time(String name, int elements, IntToDoubleFunction work) {
        double best = Double.MAX_VALUE;
        int rounds = 1;
        for (int measured = -4; measured < 7; ) {
            long start = System.nanoTime();
            for (int round = 0; round < rounds; round++) sink += work.applyAsDouble(round);
            long took = System.nanoTime() - start;
            if (took < 60_000_000) {
                rounds = Math.max(rounds + 1, (int) Math.min(1L << 30, rounds * 70_000_000L / Math.max(took, 1000)));
                continue;
            }
            if (measured++ >= 0) best = Math.min(best, (double) took / rounds);
        }
        System.out.printf(java.util.Locale.ROOT, "%-34s %10.1f ns a call %8.2f ns an element%n", name, best, best / elements);
    }

    public static void main(String[] args) {
        int count = 1000;
        Spot spot = new Spot(1, 2, 3);
        Spot[] spots = new Spot[count];
        java.util.Arrays.fill(spots, spot);
        Named named = new Named("a name", spot, new double[] {1, 2, 3, 4});
        Named[] all = new Named[count];
        java.util.Arrays.fill(all, named);
        Named large = new Named("a name", spot, new double[100_000]);
        time("number", 1, round -> Calls.number(round));
        time("struct in", 1, round -> Calls.length(spot));
        time("struct in and out", 1, round -> Calls.moved(spot, round).x());
        time("enum in and out", 1, round -> Calls.turned(Side.LEFT).ordinal());
        try (SharedArray<Spot> shared = SharedArray.of(Spot.class, count)) {
            for (int index = 0; index < count; index++) shared.set(index, spot);
            try (var view = shared.view()) {
                time("1000 structs, shared", count, round -> Calls.total(view));
            }
        }
        time("1000 structs, array", count, round -> Calls.total(spots));
        time("struct with text in", 1, round -> Calls.weight(named));
        time("struct with text in and out", 1, round -> Calls.renamed(named).name().length());
        time("1000 structs with text in", count, round -> Calls.weights(all));
        time("struct with 100000 numbers in", 100_000, round -> Calls.weight(large));
        time("method of a struct", 1, round -> spot.sum());
        time("method that changes a struct", 1, round -> spot.push(round).x());
        Shape circle = new Shape.Circle(2);
        Shape[] shapes = new Shape[count];
        java.util.Arrays.fill(shapes, circle);
        time("enum with a field in", 1, round -> circle.area());
        time("enum with a field in and out", 1, round -> ((Shape.Circle) Calls.grown(circle)).value());
        time("1000 enums with a field in", count, round -> Calls.areas(shapes));
        time("tuple out", 1, round -> Calls.bounds(round)._1());
        java.util.Map<Integer, Double> map = Calls.table(count);
        time("map of 1000 numbers in", count, round -> Calls.counts(map));
        time("map of 1000 numbers out", count, round -> Calls.table(count).size());
        try (Counter counter = Counter.of(1)) {
            time("object, method that reads", 1, round -> counter.count());
            time("object, method that changes it", 1, round -> { counter.add(round); return 0; });
        }
        time("object, made and closed", 1, round -> { try (Counter made = Counter.of(round)) { return 0; } });
        time("native loop, same crate", 10_000, round -> Inside.same(10_000));
        time("native loop, crate of its own", 10_000, round -> Inside.apart(10_000));
    }
}
