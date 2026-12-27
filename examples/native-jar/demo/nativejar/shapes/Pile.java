package demo.nativejar.shapes;

import dev.rjc.runtime.NativeObject;

/** A native object whose own methods take shapes, with a generic method and a try beside them. */
public final class Pile implements NativeObject {
    private double sum;
    private int count;
    public Pile(double start) { sum = start; }
    public void addCircle(double r) { add(new Circle(r)); }
    public void addBox(double w, double h, int tag) { add(new Box(w, h, tag)); }
    private void add(Shape s) {
        sum += s.area();
        count = larger(count, s.corners());
        if (s instanceof Box b) sum += b.tag();
    }
    private static <T extends Comparable<T>> T larger(T a, T b) { return a.compareTo(b) > 0 ? a : b; }
    public double sum() { return sum; }
    public int most() { return larger(count, -5); }
    public int tried(int n) {
        Shape s = n > 5 ? new Box(n, n, n) : new Dot(n);
        try {
            if (s instanceof Dot d) return 10 / d.id();
            return larger(s.corners(), 100 / (n - 6));
        } catch (ArithmeticException e) {
            return s.corners() - 1000;
        }
    }
}
