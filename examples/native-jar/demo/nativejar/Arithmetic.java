package demo.nativejar;

public final class Arithmetic {
    public static int add(int left, int right) {
        return left + right;
    }

    public static int combine(int left, int right) {
        return scale(add(left, right), right);
    }

    private static int scale(int value, int adjustment) {
        return value * 3 - adjustment;
    }

    public static int sum(int[] values) {
        return BatchMath.calculate(values);
    }

    public static int sumIndexed(int[] values) {
        int total = 0;
        for (int i = 0; i < values.length; i++) total += values[i];
        return total;
    }

    public static int sumWhile(int[] values) {
        int total = 0;
        int i = 0;
        while (i < values.length) total += values[i++];
        return total;
    }

    public static int process(int[] values) {
        int total = BatchMath.calculate(values);
        return BatchMath.normalize(total);
    }

    public static int calculate(int size) {
        int[] data = new int[size];
        for (int i = 0; i < size; i++) {
            data[i] = i * 2;
        }
        return BatchMath.calculate(data);
    }

    public static int zeroed(int size) {
        int[] data = new int[size];
        return BatchMath.calculate(data);
    }

    public static int pointValue(int x, int y) {
        Point point = new Point(x, y);
        return point.x() + point.y();
    }

    public static int recordBatch(int size) {
        Point[] points = new Point[size];
        for (int i = 0; i < size; i++) {
            points[i] = new Point(i, i * 2);
        }
        return BatchMath.sumPoints(points);
    }

    public static int nestedRecordBatch(int size) {
        TaggedPoint[] points = new TaggedPoint[size];
        for (int i = 0; i < size; i++) {
            points[i] = new TaggedPoint(new Point(i, i * 2), i);
        }
        return BatchMath.sumTaggedPoints(points);
    }
}
