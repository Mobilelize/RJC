package demo.nativejar.shapes;

public final class ShapesApp {
    private ShapesApp() {}

    public static void main(String[] arguments) {
        Shape[] all = {new Circle(2.5), new Box(3, 4, 5), new Box(1, 9, 0), new Dot(7), new Circle(1e4)};
        for (Shape shape : all) {
            System.out.println(shape + " " + shape.area() + " " + Shapes.measure(shape));
            for (int times = 0; times < 4; times++) System.out.println("  " + Shapes.grow(shape, 1.5, times) + " " + Shapes.grow(shape, -2, times));
        }
        for (int n = 0; n < 40; n += 7) System.out.println(Shapes.total(n) + " " + Shapes.array(n));
        System.out.println(Shapes.generic(1, 2, 0.5, 'a'));
        System.out.println(Shapes.generic(4, 9, Double.NaN, 'z'));
        try {
            Shapes.measure(null);
        } catch (NullPointerException e) {
            System.out.println("null is no shape");
        }
    }
}
