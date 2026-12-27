package demo.nativejar.shapes;

import dev.rjc.rust.alloc.vec.VecI32;
import dev.rjc.rust.core.option.Option;

/** Sealed interfaces, methods of records and generic methods in native code. */
public final class Shapes {
    private Shapes() {}

    /** Java gives any Shape and gets one back. */
    public static Shape grow(Shape shape, double by, int times) {
        Shape now = shape;
        for (int i = 0; i < times; i++) now = now.grown(by);
        return now;
    }

    public static double measure(Shape shape) {
        return shape.area() * 1000 + shape.corners() + shape.cost(2) + kind(shape) + inside(shape);
    }

    private static int kind(Shape shape) {
        return switch (shape) {
            case Circle c -> (int) c.radius();
            case Box(double w, double h, int tag) -> tag * 100 + (w > h ? 1 : 2);
            case Dot d -> {
                int id = d.id();
                yield id + d.corners() * 3;
            }
        };
    }

    private static double inside(Shape shape) {
        if (shape instanceof Dot) return 0.5;
        if (shape instanceof Box b && b.wider(new Box(2, 1, 0))) return b.width();
        if (!(shape instanceof Circle circle)) return -1;
        return circle.area() + twice(circle);
    }

    private static double twice(Circle circle) {
        return circle.radius() * 2;
    }

    private static Shape pick(int n) {
        Shape made = n % 3 == 0 ? new Circle(n) : n % 3 == 1 ? new Box(n, n + 1, n) : new Dot(n);
        switch (made) {
            case Circle c:
                return c;
            case Box b:
                made = new Dot(b.tag());
                break;
            default:
                made = grow(new Circle(1), n, 2);
        }
        return made;
    }

    /** A loop over many: each call a choice. */
    public static double total(int n) {
        double sum = 0;
        for (int i = 0; i < n; i++) {
            Shape one = pick(i);
            sum += one.area() + one.corners() + measure(one);
        }
        return sum;
    }

    public static double array(int n) {
        Shape[] all = {new Circle(n), new Box(n, 2, 3), new Dot(n)};
        double sum = 0;
        for (Shape one : all) sum = sum * 2 + one.area() + one.corners();
        return sum;
    }

    // Generic methods: one copy for each type.

    private static <T extends Comparable<T>> T largest(T a, T b, T c) {
        T most = a;
        if (b.compareTo(most) > 0) most = b;
        return c.compareTo(most) > 0 ? c : most;
    }

    private static <T> T choose(boolean first, T a, T b) {
        return first ? a : b;
    }

    static <S extends Shape> double both(S a, S b) {
        return a.area() + b.cost(3) + choose(a.area() > b.area(), a, b).corners();
    }

    private static <T extends Number> double sum(T a, T b) {
        return a.doubleValue() + b.intValue();
    }

    private static <T> T orElse(Option<T> given, T other) {
        return given.isSome() ? given.unwrap() : other;
    }

    public static String generic(int n, long l, double d, char c) {
        String text = largest(n, 3, 7) + " " + largest(l, 5L, -l) + " " + largest(d, 0.0, -0.0) + " " + largest(c, 'k', 'b');
        text += " " + largest(new Circle(n), new Circle(2), new Circle(-9)).radius();
        text += " " + choose(n > 3, "more", "less") + choose(n > 3, 1.5f, 2.5f) + choose(d > 1, n > 2, false);
        text += " " + both(new Box(n, 1, 2), new Box(2, d, 1)) + " " + both(new Circle(n), new Circle(d));
        text += " " + Shapes.<Shape>choose(n > 2, new Circle(1), new Dot(n)).corners();
        text += " " + sum(n, 4) + " " + sum(d, d) + " " + same(n, 4) + same(d, d);
        VecI32 values = VecI32.withCapacity(4);
        values.push(n);
        text += " " + orElse(values.pop(), -1) + orElse(values.pop(), -1);
        return text;
    }

    private static <T extends Comparable<T>> boolean same(T a, T b) {
        return a.equals(b);
    }
}
