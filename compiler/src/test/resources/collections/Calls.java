package shapes;

/** Methods with one name, with any number of arguments, and that call themselves. */
public final class Calls {
    enum Op { ADD, MUL, LEAF }

    static int area(int side) { return side * side; }
    static int area(int width, int height) { return width * height; }
    static double area(double radius) { return radius * 3; }
    static long area(long side) { return -side; }
    static String area(String name) { return "no " + name; }

    public static String all(int n) { return area(n) + "," + area(n, 2) + "," + area(n / 2.0) + "," + area((long) n) + "," + area("x"); }
    public static int pick(int a) { return a + 1; }
    public static int pick(int a, int b) { return pick(a) * b; }
    public static double pick(double a) { return pick((int) a, 3) + a; }
    public static int pick(Op op, int... more) { return more.length * 10 + op.ordinal(); }

    static int sum(int... values) { int sum = 0; for (int value : values) sum = sum * 3 + value; return sum; }
    static int first(int start, double... rest) { return start + rest.length * 100 + (rest.length > 1 ? (int) rest[1] : 0); }
    public static int many(int n) {
        int[] all = {n, n + 1};
        return sum() + sum(n) * 2 + sum(n, 2, 3) + sum(all) + sum(new int[] {4, n}) + first(1) + first(2, n) + first(3, n, n * 2.5f);
    }
    public static int total(int... values) { return sum(values) + values.length; }

    public static int fib(int n) { return n < 2 ? n : fib(n - 1) + fib(n - 2); }
    public static long gcd(long a, long b) { return b == 0 ? a : gcd(b, a % b); }
    static boolean even(int n) { if (n == 0) return true; return odd(n - 1); }
    static boolean odd(int n) { if (n == 0) return false; return even(n - 1); }
    public static boolean isEven(int n) { return even(n); }
    static int ackermann(int m, int n) { return m == 0 ? n + 1 : n == 0 ? ackermann(m - 1, 1) : ackermann(m - 1, ackermann(m, n - 1)); }
    public static int grow(int m, int n) { return ackermann(m, n); }
    static void hanoi(int n, int from, int to, int[] moves) {
        if (n == 0) return;
        hanoi(n - 1, from, 6 - from - to, moves);
        moves[0]++;
        moves[from] += to;
        hanoi(n - 1, 6 - from - to, to, moves);
    }
    public static String towers(int n) { int[] moves = new int[4]; hanoi(n, 1, 3, moves); return moves[0] + " " + moves[1] + " " + moves[2] + " " + moves[3]; }
    static void sort(int[] all, int low, int high) {
        if (low >= high) return;
        int pivot = all[(low + high) >>> 1], i = low, j = high;
        while (i <= j) {
            while (all[i] < pivot) i++;
            while (all[j] > pivot) j--;
            if (i <= j) { int t = all[i]; all[i++] = all[j]; all[j--] = t; }
        }
        sort(all, low, j);
        sort(all, i, high);
    }
    public static long sorted(int n) {
        int[] all = new int[n];
        for (int i = 0, x = 7; i < n; i++) all[i] = x = x * 1103515245 + 12345;
        sort(all, 0, n - 1);
        long hash = 0;
        for (int value : all) hash = hash * 31 + value;
        return hash;
    }
    static int endless(int n) { return endless(n + 1) + 1; }
    public static int deep(int n) { return endless(n); }
    public static int caught(int n) { try { return endless(n); } catch (StackOverflowError deep) { return -1; } }
}
