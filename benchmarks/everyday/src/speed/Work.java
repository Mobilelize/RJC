package speed;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntUnaryOperator;

/** Ordinary Java, measured as plain Java and as native code. Each method gives a number that both must agree on. */
public final class Work {
    private Work() {}

    abstract static class Shape {
        int size;
        Shape(int size) { this.size = size; }
        abstract int area();
        void grow() { size = size % 50 + 1; }
    }

    static class Square extends Shape {
        Square(int size) { super(size); }
        @Override int area() { return size * size; }
    }

    static class Bar extends Shape {
        Bar(int size) { super(size); }
        @Override int area() { return size * 3; }
    }

    /** Objects in a list, with a method of their own class. */
    public static long objects(int n) {
        List<Shape> all = new ArrayList<>();
        for (int i = 0; i < 1000; i++) all.add(i % 2 == 0 ? new Square(i % 50) : new Bar(i % 50));
        long sum = 0;
        for (int round = 0; round < n; round++) {
            for (Shape one : all) { one.grow(); sum += one.area(); }
        }
        return sum;
    }

    static class Node {
        final int value;
        Node left, right;
        Node(int value) { this.value = value; }
    }

    /** A search tree of small objects. */
    public static long tree(int n) {
        Node root = new Node(n / 2);
        int key = 17;
        for (int i = 0; i < n; i++) {
            key = (key * 1103515245 + 12345) & 0x7fffffff;
            int value = key % (n * 4);
            Node at = root;
            while (true) {
                if (value < at.value) {
                    if (at.left == null) { at.left = new Node(value); break; }
                    at = at.left;
                } else {
                    if (at.right == null) { at.right = new Node(value); break; }
                    at = at.right;
                }
            }
        }
        long steps = 0;
        for (int i = 0; i < n; i++) {
            Node at = root;
            while (at != null) { steps++; at = i < at.value ? at.left : at.right; }
        }
        return steps;
    }

    /** Functions kept in a list. */
    public static long functions(int n) {
        List<IntUnaryOperator> all = new ArrayList<>();
        for (int i = 0; i < 8; i++) { int by = i; all.add(i % 2 == 0 ? v -> v + by : v -> v ^ by); }
        int value = 1;
        for (int round = 0; round < n; round++) for (IntUnaryOperator one : all) value = one.applyAsInt(value);
        return value;
    }

    /** Counts in a map. */
    public static long counts(int n) {
        Map<Integer, Integer> counts = new HashMap<>();
        for (int i = 0; i < n; i++) counts.merge((i * 7919) % 5003, 1, Integer::sum);
        long sum = 0;
        for (var one : counts.entrySet()) sum += (long) one.getKey() * one.getValue();
        return sum;
    }

    /** A map of lists. */
    public static long groups(int n) {
        Map<Integer, List<Integer>> groups = new HashMap<>();
        for (int i = 0; i < n; i++) groups.computeIfAbsent(i % 257, key -> new ArrayList<>()).add(i);
        long sum = 0;
        for (var one : groups.values()) sum += one.size() * (long) one.get(one.size() - 1);
        return sum;
    }

    /** A stream over a list. */
    public static long stream(int n) {
        List<Integer> all = new ArrayList<>();
        for (int i = 0; i < n; i++) all.add(i);
        return all.stream().filter(v -> v % 3 != 0).mapToLong(v -> v * 2L).sum();
    }

    record Item(int weight, int id) {}

    /** Records, sorted. */
    public static long sorted(int n) {
        List<Item> all = new ArrayList<>();
        int key = 5;
        for (int i = 0; i < n; i++) { key = key * 1103515245 + 12345; all.add(new Item((key >>> 16) % 1000, i)); }
        all.sort(Comparator.comparingInt(Item::weight));
        long sum = 0;
        for (int i = 0; i < all.size(); i++) sum += (long) i * all.get(i).id() % 1000;
        return sum;
    }

    /** Text from parts. */
    public static long text(int n) {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < n; i++) text.append(i).append(',').append("ab");
        String all = text.toString();
        long sum = all.length();
        for (int i = 0; i < all.length(); i++) sum += all.charAt(i);
        return sum;
    }

    /** A plain loop over an array, as a comparison. */
    public static long array(int n) {
        int[] all = new int[n];
        for (int i = 0; i < n; i++) all[i] = i * 31;
        long sum = 0;
        for (int round = 0; round < 10; round++) for (int i = 0; i < n; i++) sum += all[i] ^ round;
        return sum;
    }

    /** A list that goes to Java. */
    public static List<Integer> listToJava(int n) {
        List<Integer> all = new ArrayList<>();
        for (int i = 0; i < n; i++) all.add(i);
        return all;
    }

    /** A list that comes from Java. */
    public static long listFromJava(List<Integer> all) {
        long sum = 0;
        for (int one : all) sum += one;
        return sum;
    }
}
