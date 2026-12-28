package shapes;

import java.util.ArrayList;
import java.util.List;

/** Assignments, steps and compound assignments whose value is used, in Java's order. */
public final class Basics {
    static int twice(int value) { return value * 2; }
    static int three(int a, int b, int c) { return a * 100 + b * 10 + c; }

    public static int chain(int x) { int a, b, c = 0; a = b = c += x; return a * 100 + b * 10 + c; }
    public static int steps(int x) { int i = x; int r = i++ + ++i * i-- - --i; return r * 10 + i; }
    public static int order(int x) { int r = x + (x = 5) * x + (x += 2) + x; return r * 10 + x; }
    public static int arguments(int x) { return three(x++, x, x = 7) + x + twice(x++) * x; }
    public static int loop(int x) { int a, s = 0; while ((a = x - s) > 0) s += 1 + a / 2; do s--; while (s-- > 3); return s; }
    public static int fill(int n) {
        int[] all = new int[n];
        int count = 0;
        for (int i = 0; i < n * 2; i++) if (i % 2 == 0) all[count++] = i * 3;
        int sum = 0, at = 0;
        while (at < count) sum = sum * 7 + all[at++];
        return sum;
    }
    public static int elements(int n) {
        int[] all = {1, 2, 3, 4};
        int i = 0, a, b;
        a = all[i++] = all[i] + n;
        b = all[i] += all[i = 2]++;
        int c = all[3]-- + --all[3];
        return ((a * 31 + b) * 31 + c) * 31 + all[0] * 1000 + all[1] * 100 + all[2] * 10 + all[3] + i;
    }
    public static int outside(int n) {
        int[] all = new int[3];
        int i = n;
        try { all[i++] = i = 50; } catch (ArrayIndexOutOfBoundsException wrong) { return i * 10 + 1; }
        try { i = n; i = all[i + 1] += i++; } catch (ArrayIndexOutOfBoundsException wrong) { return i * 10 + 2; }
        return i + all[n];
    }
    public static long widths(int x) {
        byte b = (byte) x; short s = 1; char c = 'a'; long l = x; double d = 0.5; float f = 1;
        int all = b++ + (b += 200) + (s *= 1000) + (c += 1) + c--;
        l = (all <<= 1) + (l >>>= 1);
        d = (f /= 3) + (d -= 0.25);
        return l * 1000 + (long) (d * 1000) + b + s + c;
    }
    public static boolean shortened(int x) { int i = 0; boolean r = x > 3 && i++ < 1 || (i += 2) > 4 | i++ == 2; return r ^ i == 3; }
    public static int chosen(int x) { int i = 0; int r = x > 2 ? i++ : (i = 9); return r * 10 + i; }
    public static String text(int x) { String s = ""; int i = x; s += i++ + "," + i + "," + (i = 4) + i; s = s + i-- + "x" + i; return s; }
    public static String choices(int x) {
        int i = x;
        switch (i++ % 3) { case 0: i += 10; case 1: i++; break; default: i = -i; }
        String name = switch (i & 1) { case 0 -> { int k = i++; yield "even" + k++ + k; } default -> "odd"; };
        return name + i;
    }
    public static int lists(int n) {
        List<Integer> all = new ArrayList<>();
        int i = 0;
        while (i < n) all.add(i++ * 2);
        int sum = 0, at = 0;
        while (at < all.size()) sum += all.get(at++) * at;
        return sum;
    }
    public static int divided(int x) { int i = x; return 100 / (i = i - 2) + i / (i -= 1); }
}
