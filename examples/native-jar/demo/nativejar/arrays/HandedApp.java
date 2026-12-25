package demo.nativejar.arrays;

import java.util.Arrays;

/** Runs {@link Handed} and {@link Maze} for edge sizes, the failures included. */
public final class HandedApp {
    private HandedApp() {}

    public static void main(String[] args) {
        for (int size : new int[] {-1, 0, 1, 2, 7, 20}) {
            System.out.println(size + " " + shown(() -> Arrays.deepToString(Handed.table(size, 3))) + shown(() -> Arrays.deepToString(Handed.table(2, size)))
                    + " " + shown(() -> Arrays.deepToString(Handed.triangle(size))) + " " + shown(() -> Arrays.deepToString(Handed.checks(size)))
                    + " " + shown(() -> Arrays.deepToString(Handed.bytes(size))) + " " + shown(() -> Handed.later(size)));
            System.out.println("  " + shown(() -> Arrays.toString(Handed.steps(size))) + " " + shown(() -> Arrays.toString(Handed.marks(size)))
                    + " " + shown(() -> Arrays.deepToString(Handed.paths(size))));
            System.out.println("  " + shown(() -> {
                try (Maze maze = new Maze(size)) {
                    int walked = maze.walk(size / 2) * 100 + maze.walk(0);
                    int[][] copy = maze.cells();
                    copy[0][0] = 99;
                    return walked + Arrays.deepToString(copy) + Arrays.deepToString(maze.cells()) + Arrays.toString(maze.steps());
                }
            }));
        }
        int[][] large = Handed.table(700, 900);
        System.out.println(large.length + " " + Arrays.deepHashCode(large));
    }

    private static String shown(java.util.function.Supplier<Object> call) {
        try {
            return String.valueOf(call.get());
        } catch (RuntimeException failure) {
            return failure.getClass().getSimpleName();
        }
    }
}
