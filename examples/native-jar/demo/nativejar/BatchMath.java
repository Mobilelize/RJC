package demo.nativejar;

final class BatchMath {
    static int calculate(int[] values) {
        int total = 0;
        for (int value : values) {
            total += value;
        }
        return total;
    }

    static int normalize(int value) {
        return value / 2;
    }

    static int sumPoints(Point[] values) {
        int total = 0;
        for (Point value : values) {
            total += value.x() + value.y();
        }
        return total;
    }

    static int sumTaggedPoints(TaggedPoint[] values) {
        int total = 0;
        for (TaggedPoint value : values) {
            total += value.point().x() + value.point().y() + value.weight();
        }
        return total;
    }
}
