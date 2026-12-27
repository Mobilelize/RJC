package demo.nativejar.shapes;

public record Box(double width, double height, int tag) implements Shape {
    public double area() {
        return width * height;
    }

    public int corners() {
        return 4 + tag;
    }

    public Shape grown(double by) {
        if (width + by < 0) return new Dot(tag);
        return new Box(width + by, height + by, tag);
    }

    public boolean wider(Box other) {
        return width > other.width;
    }
}
