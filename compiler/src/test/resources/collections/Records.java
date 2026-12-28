package shapes;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;

/** Types written inside the class of native code, and lists of them. */
public final class Records {
    private record Step(int at, double cost, boolean last) {
        int twice() { return at * 2; }
    }

    private record Way(Step from, long length) {}

    sealed interface Shape permits Circle, Square {
        double area();
    }

    record Circle(double radius) implements Shape {
        public double area() { return 3 * radius * radius; }
    }

    record Square(double side) implements Shape {
        public double area() { return side * side; }
    }

    private static List<Step> steps(int count) {
        List<Step> steps = new ArrayList<>();
        for (int i = 0; i < count; i++) steps.add(new Step(i * 7 % 5, i == 3 ? -0.0 : i / 2.0, i % 3 == 0));
        return steps;
    }

    private static long sum(List<Step> steps) {
        long sum = steps.size();
        for (Step step : steps) sum = sum * 31 + step.at() + (long) (step.cost() * 2) + (step.last() ? 5 : 0);
        return sum;
    }

    public static long lists(int x) {
        List<Step> steps = steps(x);
        Step first = steps.get(0);
        long result = first.at() + steps.get(1).twice() + steps.getLast().at();
        result = result * 31 + steps.indexOf(new Step(1, -0.0, true)) + steps.indexOf(new Step(1, 0.0, true)) * 10;
        result += steps.contains(first) ? 100 : 200;
        steps.sort((a, b) -> a.at() - b.at());
        result = result * 31 + sum(steps);
        steps.removeIf(step -> step.at() == 2);
        steps.replaceAll(step -> new Step(step.at() + 1, step.cost(), !step.last()));
        Collections.reverse(steps);
        Step most = Collections.max(steps, (a, b) -> Double.compare(a.cost(), b.cost()));
        result = result * 31 + sum(steps) + (long) most.cost();
        Iterator<Step> each = steps.iterator();
        while (each.hasNext()) {
            Step step = each.next();
            if (step.last()) each.remove();
        }
        return result * 31 + sum(steps) + (steps.equals(steps(x)) ? 1 : 0);
    }

    public static long nested(int x) {
        List<Way> ways = List.of(new Way(new Step(x, 1.5, true), 3L), new Way(new Step(2, 0, false), x));
        long result = 0;
        for (Way way : ways) result = result * 31 + way.from().at() + way.length();
        return result + ways.indexOf(new Way(new Records.Step(2, 0, false), x));
    }

    public static double shapes(int x) {
        Shape shape = x % 2 == 0 ? new Circle(x) : new Square(x);
        double half = switch (shape) {
            case Circle(double radius) -> radius / 2;
            case Square square -> square.side() / 4;
        };
        return shape.area() + half;
    }

    public static long wrong(int x) {
        return steps(2).get(x).twice();
    }
}
