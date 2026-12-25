package demo.bench;
import dev.rjc.runtime.NativeObject;
/** Arrays held by a native object: two that take turns, and products of arrays of arrays. */
public final class ArrayFields implements NativeObject {
    private double[] now; private double[] next; private final double[][] a; private final double[][] b; private final double[][] c;
    public ArrayFields(int size, int n) {
        now = new double[size]; next = new double[size]; now[size / 2] = 1;
        a = new double[n][n]; b = new double[n][n]; c = new double[n][n];
        for (int i = 0; i < n; i++) for (int j = 0; j < n; j++) { a[i][j] = i * 0.5 + j; b[i][j] = i - j * 0.25; }
    }
    public double wave(int rounds) {
        for (int r = 0; r < rounds; r++) {
            for (int i = 1; i < now.length - 1; i++) next[i] = now[i] * 0.5 + (now[i - 1] + now[i + 1]) * 0.25;
            double[] kept = now; now = next; next = kept;
        }
        return now[now.length / 2];
    }
    public double multiply() {
        for (int i = 0; i < a.length; i++) for (int j = 0; j < a.length; j++) {
            double sum = 0;
            for (int k = 0; k < a.length; k++) sum += a[i][k] * b[k][j];
            c[i][j] = sum;
        }
        return c[a.length - 1][1];
    }
    public double rows() {
        for (int i = 0; i < a.length; i++) {
            double[] out = c[i];
            for (int j = 0; j < out.length; j++) out[j] = 0;
            for (int k = 0; k < b.length; k++) {
                double f = a[i][k];
                double[] from = b[k];
                for (int j = 0; j < out.length; j++) out[j] += f * from[j];
            }
        }
        return c[a.length - 1][1];
    }
}
