package demo.rustfile;

import dev.rjc.runtime.bridge.SharedArray;
import dev.rjc.runtime.bridge.SharedView;

/** A native Java class that shares the structs of shapes.rs: one call after another without the boundary. */
public final class Meadow {
    private Meadow() {}

    public static float sum(int count) {
        float sum = 0;
        for (int index = 0; index < count; index++) {
            Shape shape = Shapes.shape('a' + index, new Point(index, 1), index);
            sum += shape.centre().x() + shape.parts();
        }
        return sum;
    }

    /** Java's byte[] is lent as Rust's {@code &mut [u8]}. */
    public static int bytes(int count) {
        byte[] bytes = new byte[count];
        for (int index = 0; index < count; index++) bytes[index] = (byte) index;
        Shapes.invert(bytes);
        return Byte.toUnsignedInt(bytes[0]) + Byte.toUnsignedInt(Shapes.largest(bytes).unwrapOr((byte) 0)) + bytes[1];
    }

    /** An array of records that Rust makes, moves on. */
    public static float moved(float size) {
        Point[] corners = Shapes.corners(size);
        float sum = 0;
        for (Point corner : corners) sum += corner.x() + corner.y();
        return sum;
    }

    /** Shared arrays go on as they are. */
    public static void shiftAll(SharedArray<Point> points, float by, int rounds) {
        for (int round = 0; round < rounds; round++) Shapes.shift(points, new Point(by, by));
    }

    public static double covered(SharedView<Shape> shapes) {
        return Shapes.covered(shapes) * 2;
    }
}
