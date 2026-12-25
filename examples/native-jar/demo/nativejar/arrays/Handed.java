package demo.nativejar.arrays;

/** Arrays of records and arrays of arrays that Java receives, and variables that get their array after the declaration. */
public final class Handed {
    private Handed() {}

    public static int[][] table(int rows, int columns) {
        int[][] all = new int[rows][columns];
        for (int i = 0; i < rows; i++) for (int j = 0; j < columns; j++) all[i][j] = i * 100 - j;
        return all;
    }

    /** Rows of different lengths, one of them empty. */
    public static double[][] triangle(int size) {
        double[][] all;
        all = new double[size][];
        for (int i = 0; i < size; i++) all[i] = new double[i];
        for (double[] row : all) for (int j = 0; j < row.length; j++) row[j] = j / 4.0;
        return all;
    }

    public static boolean[][] checks(int size) {
        boolean[][] all = new boolean[size][2];
        for (int i = 0; i < size; i++) all[i][i % 2] = true;
        return all;
    }

    public static byte[][] bytes(int size) {
        return new byte[][] {{(byte) size, -1}, {}, {(byte) 200}};
    }

    public static Step[] steps(int size) {
        Step[] all;
        all = new Step[size];
        for (int i = 0; i < size; i++) all[i] = new Step(i * 3, i * 0.25);
        return all;
    }

    public static Mark[] marks(int size) {
        Mark[] all = new Mark[size];
        for (int i = 0; i < size; i++) all[i] = new Mark((byte) -i, -5000000000L * i, i % 3 == 0, (short) (i * 7), (char) ('a' + i), new Step(i, 0.5), i * 1.5f, ~i);
        return all;
    }

    public static Step[][] paths(int size) {
        return new Step[][] {{new Step(size, 1)}, {}, {new Step(1, 2), new Step(size / (size - 1), 3)}};
    }

    /** The array comes later, of a length known only when the code runs or of one of two constant lengths. */
    public static long later(int size) {
        int[] all;
        int[] one;
        int[] two = {1, 2};
        if (size > 3) {
            all = new int[size];
            one = new int[] {4, 5, 6};
        } else {
            all = new int[2];
            one = new int[] {7};
        }
        for (int i = 0; i < all.length; i++) all[i] = i + one.length;
        two[0] = 9;
        long sum = two[0] + one[0];
        two = all;
        for (int value : two) sum = sum * 3 + value;
        return sum * 10 + two.length;
    }
}
