package demo.rustfile;

import dev.rjc.rust.Panic;
import dev.rjc.rust.RustException;
import dev.rjc.runtime.bridge.SharedArray;
import java.util.Arrays;

/** Calls the functions of shapes.rs. Point and Shape are records that RJC made of its structs. */
public final class ShapesApp {
    private ShapesApp() {}

    public static void main(String[] args) {
        Shape red = Shapes.shape('r', new Point(1, 2), 0xff0000ff);
        System.out.println(red + " " + Integer.toUnsignedString(red.color()));
        System.out.println(Shapes.describe(red));
        System.out.println(Shapes.describe(new Shape(false, new Point(-1, 0.5f), 0x1f331, 2, 7, 1)));

        Point[] points = Shapes.corners(3);
        System.out.println(Shapes.centre(points) + " " + Shapes.centre(new Point[0]));
        Shapes.shift(points, new Point(1, 1));
        System.out.println(Arrays.toString(points));
        try {
            Shapes.shift(points, new Point(998, 0));
        } catch (Panic panic) {
            // As in Rust, the elements before the panic are changed.
            System.out.println(panic.getMessage() + " " + points[0].x() + " " + points[1].x() + " " + points[2].x());
        }
        try (SharedArray<Point> kept = SharedArray.of(Point.class, 1000)) {
            for (int step = 0; step < 10; step++) Shapes.shift(kept, new Point(1, 2));
            try (var view = kept.view()) {
                System.out.println(Shapes.centre(view));
            }
        }

        Shape blue = Shapes.shape(0x1f331, new Point(0, 0), 1);
        System.out.println(Shapes.covered(new Shape[] {red, blue, red}) + " " + Shapes.marks(new Shape[] {red, blue}));
        try {
            Shapes.marks(new Shape[0]);
        } catch (RustException error) {
            System.out.println(error.getMessage());
        }
        try {
            Shapes.describe(new Shape(true, new Point(0, 0), 0xd800, 0, 0, 0));
        } catch (Panic panic) {
            System.out.println(panic.getMessage());
        }

        byte[] bytes = {1, (byte) 200, 100};
        System.out.println(Byte.toUnsignedInt(Shapes.largest(bytes).unwrap()));
        Shapes.invert(bytes);
        System.out.println(Arrays.toString(bytes));
        System.out.println(Integer.toUnsignedString(Shapes.halves(new int[] {-2, 7})[0]) + " " + Shapes.half(-1) + " " + Shapes.less(0));
        System.out.println(Shapes.next('a') + " " + Shapes.next(0xd7ff) + " " + (int) Shapes.port("65535"));
        try (SharedArray<Point> kept = SharedArray.of(Point.class, 3); SharedArray<Shape> shapes = SharedArray.of(Shape.class, 2)) {
            Meadow.shiftAll(kept, 2, 5);
            shapes.set(1, red);
            try (var view = shapes.view()) {
                System.out.println(kept.get(2) + " " + Meadow.covered(view));
            }
        }
        System.out.println(Meadow.sum(4) + " " + Meadow.bytes(3) + " " + Meadow.moved(2.5f));
    }
}
