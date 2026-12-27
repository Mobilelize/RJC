package demo.nativejar.shapes;

public record Circle(double radius) implements Shape, Comparable<Circle> {
    private static final double PI = 3.0;

    @Override public double area() {
        return square(radius) * PI;
    }

    @Override public int corners() {
        return 0;
    }

    @Override public Circle grown(double by) {
        return new Circle(radius + by);
    }

    /** Its own, instead of that of the interface. */
    @Override public double cost(double price) {
        return this.radius() * price + Shape.super.cost(price) / 2;
    }

    static double square(double x) {
        return x * x;
    }

    @Override public int compareTo(Circle other) {
        return Double.compare(area(), other.area());
    }
}
