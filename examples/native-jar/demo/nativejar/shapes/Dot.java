package demo.nativejar.shapes;

public record Dot(int id) implements Shape {
    public double area() {
        return 0;
    }

    public int corners() {
        return -id;
    }

    public Shape grown(double by) {
        return by > 1 ? new Circle(by) : this;
    }
}
