package demo.nativejar.arrays;

/** Runs {@link Grids} and {@link Waves} for edge sizes, the failures included. */
public final class GridsApp {
    private GridsApp() {}

    public static void main(String[] args) {
        int[] sizes = {-1, 0, 1, 2, 5, 40};
        for (int rows : sizes) {
            for (int columns : sizes) {
                System.out.println(rows + " " + columns + " " + shown(() -> Grids.sums(rows, columns)) + " " + shown(() -> Grids.at(rows, columns, 1, 1))
                        + " " + shown(() -> Grids.at(rows, columns, 9, -1)) + " " + shown(() -> Grids.at(rows, columns, 0, -1))
                        + " " + shown(() -> Grids.put(rows, columns, 1, 4, 0)) + " " + shown(() -> Grids.put(rows, columns, 0, 9, 0))
                        + " " + shown(() -> Grids.put(rows, columns, 1, 0, 7)) + " " + shown(() -> Grids.put(rows, columns, 0, 3, 7)));
            }
            System.out.println(shown(() -> Grids.ways(Math.min(rows, 30))) + " " + shown(() -> Grids.triangle(rows)) + " " + shown(() -> Grids.given(rows))
                    + " " + shown(() -> Grids.paths(rows)) + " " + shown(() -> Grids.turns(rows, 3)) + " " + shown(() -> Grids.turns(rows, 4)));
        }
        for (int size : new int[] {-1, 0, 1, 9, 1000}) {
            System.out.println(size + " " + shown(() -> {
                try (Waves waves = new Waves(size, 3)) {
                    StringBuilder text = new StringBuilder();
                    for (int round = 0; round < 7; round++) {
                        text.append(waves.advance(round)).append(' ');
                        waves.note(round * size);
                        text.append(waves.logged()).append(' ');
                    }
                    int[] counts = waves.counts();
                    counts[0] = 77;
                    text.append(java.util.Arrays.toString(counts)).append(java.util.Arrays.toString(waves.counts()));
                    text.append(shown(() -> waves.fill(2, 0, 5))).append(' ').append(shown(() -> waves.fill(0, 8, 6))).append(' ');
                    text.append(shown(() -> waves.fill(3, 99, 5))).append(' ').append(shown(() -> waves.at(size / 2))).append(' ').append(shown(() -> waves.at(size)));
                    text.append(' ').append(shown(() -> { waves.resize(-5); return 0; })).append(' ').append(waves.weighed());
                    waves.resize(4);
                    return text.append(' ').append(waves.weighed()).append(' ').append(waves.at(3)).toString();
                }
            }));
        }
    }

    private static String shown(java.util.function.Supplier<Object> call) {
        try {
            return String.valueOf(call.get());
        } catch (RuntimeException failure) {
            return failure.getClass().getSimpleName() + " " + failure.getMessage();
        }
    }
}
