package shapes;

/** Constant arrays of a class, which all calls read. */
public final class Tables {
    enum Dir { UP, RIGHT, DOWN, LEFT;
        private static final Dir[] ALL = {UP, RIGHT, DOWN, LEFT};
        Dir turned() { return ALL[(ordinal() + 1) % ALL.length]; }
    }
    static final class Shared { static final int[] PRIMES = {374761393, 668265263, 1274126177}; public static final double[] HALVES = new double[] {1, 0.5, .25f}; }

    static final int SIZE = 3;
    private static final int[] DX = {1, 0, -1, 0}, DY = {0, 1, 0, -SIZE + 2};
    static final long[] LONGS = {1, Long.MIN_VALUE, 0xFFL << 40, 'a'};
    public static final byte[] BYTES = {-1, 2, (byte) 200};
    static final char[] LETTERS = {'a', 'b', 98};
    static final boolean[] FLAGS = {true, !true, 3 > 2};
    static final float[] FLOATS = {1f, 1.5f, 3, Float.NaN};
    static final int[][] SIDES = {{0, 1}, {1, 0, 5}, {}, {-1, SIZE * 2}};
    static final Dir[] ORDER = {Dir.LEFT, null, Dir.UP};

    static int sum(int[] values) { int sum = 0; for (int value : values) sum = sum * 31 + value; return sum; }

    public static int hash(int x, int y) { return (x * Shared.PRIMES[0]) ^ (y * Shared.PRIMES[1]) * Shared.PRIMES[2]; }
    public static int walk(int n) {
        int x = 0, y = 0, seen = 0;
        for (int i = 0; i < n; i++) { x += DX[i & 3] * i; y += DY[i % DY.length]; for (int d = 0; d < DX.length; d++) seen += (x + DX[d]) * (y + DY[d]); }
        return seen * 7 + x - y;
    }
    public static long numbers(int at) { return LONGS[at] + BYTES[at] + LETTERS[at] + (FLAGS[at] ? 1000 : 0); }
    public static double real(int at) { return FLOATS[at] * 2 + Shared.HALVES[at]; }
    public static int rows(int row, int column) {
        int all = 0;
        for (int[] side : SIDES) for (int one : side) all += one;
        return all * 100 + SIDES[row][column] + SIDES[row].length + sum(SIDES[row]);
    }
    public static int passed() { return sum(DX) + sum(Shared.PRIMES) + sum(DY.clone()); }
    public static String dirs(int n) { return ORDER[n] + " " + Dir.values()[n].turned() + " " + LETTERS.length + LETTERS[n]; }
}
