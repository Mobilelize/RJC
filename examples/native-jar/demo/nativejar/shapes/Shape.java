package demo.nativejar.shapes;

/** A closed set of records: native code has a value of any of them, and a call is a choice between their methods. */
public sealed interface Shape permits Circle, Box, Dot {
    double LIMIT = 1e6;

    double area();

    /** What a default method calls is the method of the record. */
    default double cost(double price) {
        double area = area();
        return area > LIMIT ? LIMIT * price : base(price, area) + corners();
    }

    private double base(double price, double area) {
        return area * price + this.corners();
    }

    int corners();

    Shape grown(double by);
}
