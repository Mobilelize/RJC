package demo.nativejar.arrays;

/** Arrays of arrays: every row is a Rust Vec of its own, as it is an object of its own in Java. */
public final class Grids {
    private Grids() {}

    private static int[][] table(int rows, int columns) {
        int[][] all = new int[rows][columns];
        for (int i = 0; i < rows; i++) {
            for (int j = 0; j < all[i].length; j++) all[i][j] = i * 31 + j;
        }
        return all;
    }

    private static long total(int[][] grid) {
        long sum = 0;
        for (int[] row : grid) {
            for (int value : row) sum = sum * 3 + value;
        }
        return sum;
    }

    private static long rowTotal(int[] row, int factor) {
        long sum = 0;
        for (int i = 0; i < row.length; i++) sum += (long) row[i] * factor;
        return sum;
    }

    public static long sums(int rows, int columns) {
        int[][] grid = table(rows, columns);
        long sum = total(grid);
        for (int i = 0; i < grid.length; i++) sum += rowTotal(grid[i], i + 1);
        return sum;
    }

    /** One element: a wrong row is found before a wrong column. */
    public static int at(int rows, int columns, int i, int j) {
        int[][] grid = table(rows, columns);
        return grid[i][j];
    }

    /** The row is checked before the divisor, and the divisor before the column. */
    public static int put(int rows, int columns, int i, int j, int divisor) {
        int[][] grid = new int[rows][columns];
        grid[i][j] = 1000 / divisor;
        grid[i][j] += 5;
        grid[i][j]++;
        return grid[i][j] * 10 + grid[0][0];
    }

    /** The number of shortest ways through a grid: each element from the row above and the one before it. */
    public static long ways(int size) {
        long[][] ways = new long[size][size];
        for (int i = 0; i < size; i++) {
            ways[i][0] = 1;
            ways[0][i] = 1;
        }
        for (int i = 1; i < size; i++) {
            for (int j = 1; j < size; j++) ways[i][j] = ways[i - 1][j] + ways[i][j - 1];
        }
        return size == 0 ? 0 : ways[size - 1][size - 1];
    }

    /** Pascal's triangle: rows of different lengths, written through a second name of each row. */
    public static long triangle(int size) {
        long[][] all = new long[size][];
        for (int i = 0; i < size; i++) all[i] = new long[i + 1];
        for (int i = 0; i < size; i++) {
            long[] row = all[i];
            row[0] = 1;
            row[i] = 1;
            for (int j = 1; j < i; j++) row[j] = j;
        }
        long sum = 0;
        for (long[] row : all) {
            row[0] += row.length;
            for (long value : row) sum += value;
        }
        return sum;
    }

    /** Rows given in the source, a row replaced by a new one, and a copy of a row. */
    public static long given(int x) {
        int[][] all = {{x, 2}, {}, {3, 4, 5}};
        all[1] = new int[] {x, x, x, x};
        int[] copy = all[2].clone();
        copy[0] = 100;
        all[0] = copy;
        long sum = 0;
        for (int[] row : all) sum = sum * 10 + row.length;
        return sum * 1000 + all[0][0] + all[2][0];
    }

    private static double weight(Step[][] paths) {
        double sum = 0;
        for (Step[] path : paths) {
            for (Step step : path) sum += step.weight() * step.at();
        }
        return sum;
    }

    /** Arrays of arrays of records. */
    public static double paths(int n) {
        Step[][] paths = {{new Step(n, 0.5), new Step(2, 1.5)}, {new Step(-3, 2)}};
        paths[1][0] = new Step(paths[0][0].at() + 1, 4);
        return weight(paths);
    }

    /** Two arrays that take turns: each name moves to the other array. */
    public static long turns(int size, int rounds) {
        long[] now = new long[size];
        long[] next = new long[size];
        now[0] = 1;
        for (int round = 0; round < rounds; round++) {
            for (int i = 0; i < now.length; i++) next[i] = now[i] + (i == 0 ? now[size - 1] : now[i - 1]);
            long[] kept = now;
            now = next;
            next = kept;
        }
        long sum = 0;
        for (int i = 0; i < size; i++) sum = sum * 7 + now[i];
        return sum;
    }
}
