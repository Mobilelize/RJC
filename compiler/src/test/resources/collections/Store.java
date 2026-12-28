package shapes;

import dev.rjc.runtime.NativeObject;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.TreeMap;

/** Collections as the fields of a native object. */
public final class Store implements NativeObject {
    enum Kind { ORE, WOOD, STONE }

    record Order(int at, int rank) {}

    private final Map<Kind, Integer> stock = new HashMap<>();
    private final Map<String, Integer> names = new TreeMap<>();
    private final Set<Integer> seen = new LinkedHashSet<>();
    private final Deque<Integer> last = new ArrayDeque<>();
    private final List<String> log = new ArrayList<>();
    private final PriorityQueue<Order> open = new PriorityQueue<>(Comparator.comparingInt(Order::rank).thenComparingInt(Order::at));
    private int moves;

    public Store(int size) {
        for (int i = 0; i < size; i++) add(i, i * 7 % 5);
    }

    public int add(int kind, int count) {
        Kind of = Kind.values()[kind % 3];
        stock.merge(of, count, Integer::sum);
        seen.add(kind);
        last.push(kind);
        if (last.size() > 4) last.removeLast();
        names.put("k" + kind % 4, names.getOrDefault("k" + kind % 4, 0) + count);
        log.add(of.name() + count);
        open.add(new Order(moves++, count));
        return stock.get(of);
    }

    public int count(int kind) {
        Integer count = stock.get(Kind.values()[kind % 3]);
        return count == null ? -1 : count;
    }

    private int next() {
        Order order = open.poll();
        if (order == null) return -1;
        return order.at() * 100 + order.rank();
    }

    public int turn(int x) {
        int first = next();
        if (first < 0) return x;
        // Java evaluates from left to right.
        int sum = last.size() * 100 + (last.isEmpty() ? 7 : last.pop()) * 10 + last.size();
        stock.put(Kind.ORE, stock.size() + sum);
        seen.removeIf(v -> v == x);
        return first + sum;
    }

    public String text() {
        String text = "";
        for (Map.Entry<String, Integer> entry : names.entrySet()) text += entry.getKey() + entry.getValue() + " ";
        for (int value : seen) text += value + ",";
        for (int value : last) text += value + ";";
        for (String line : log) text += line;
        for (Kind kind : Kind.values()) text += stock.containsKey(kind) ? "+" : "-";
        return text + open.size();
    }

    public void clear() {
        stock.clear();
        log.clear();
        names.keySet().retainAll(Set.of("k1"));
        moves = 0;
    }
}
