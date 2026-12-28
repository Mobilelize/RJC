package shapes;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Queue;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/** Values that may be null, enums and records in maps, and collections in helper methods. */
public final class Nulls {
    enum Kind { ORE, WOOD, STONE }

    record Step(int cost, int name) implements Comparable<Step> {
        @Override public int compareTo(Step other) { return cost != other.cost ? Integer.compare(cost, other.cost) : Integer.compare(name, other.name); }
    }

    private static Integer find(Map<String, Integer> map, String key) {
        if (key.isEmpty()) return null;
        return map.get(key);
    }

    private static String named(Map<Integer, String> map, int key) {
        String name = map.get(key);
        return name == null ? "none" : name;
    }

    private static int or(Integer value, int other) { return value != null ? value : other; }

    private static Step cheapest(List<Step> steps, int least) {
        Step best = null;
        for (Step step : steps) {
            if (step.cost() < least) continue;
            if (best == null || step.compareTo(best) < 0) best = step;
        }
        return best;
    }

    private static int total(Map<String, Integer> counts) {
        int total = 0;
        for (int count : counts.values()) total += count;
        return total;
    }

    private static void fill(Set<Integer> into, Queue<Integer> from) {
        while (from.peek() != null) into.add(from.poll());
    }

    public static String nulls(int n) {
        Map<String, Integer> map = new HashMap<>();
        map.put("a", n);
        map.put("b", 2);
        Integer a = find(map, "a"), none = find(map, ""), other = find(map, "zz");
        String text = a + "," + none + "," + other + "," + or(a, 7) + or(none, 8);
        if (map.get("a") > 3) text += " big";
        if (a != null && a == n) text += " same";
        none = a;
        text += none;
        none = null;
        text += none + " " + total(map);
        Integer both = n > 2 ? a : null;
        text += " " + both;
        Map<Integer, String> names = new TreeMap<>(Map.of(1, "one", 2, "two"));
        text += named(names, 1) + named(names, 5) + names.get(9);
        String was = names.put(1, "uno"), first = names.remove(7);
        text += was + first + names.get(1).length();
        String kept = names.get(2);
        if (kept != null && kept.equals("two")) text += kept.length() + kept;
        return text + map.getOrDefault("q", -1) + names.getOrDefault(3, "drei");
    }

    public static int unboxes(int which) {
        Map<String, Integer> map = new HashMap<>();
        Integer none = map.get("x");
        String word = which > 5 ? null : "w";
        switch (which) {
            case 0: return none;
            case 1: return none + 1;
            case 2: return or(map.get("x"), 4);
            case 3: int value = map.remove("x"); return value;
            case 4: map.merge("x", 1, Integer::sum); map.merge("x", 1, Integer::sum); return map.get("x");
            case 5: return map.put("x", 5) == null ? 1 : 2;
            default: return word.length();
        }
    }

    public static int unset(int x) {
        Integer one = null;
        if (x % 3 > 0) one = x;
        return one;
    }

    public static String kinds(int n) {
        Map<Kind, Integer> counts = new HashMap<>();
        Map<Kind, Integer> sorted = new TreeMap<>();
        Kind[] all = Kind.values();
        for (int i = 0; i < n; i++) sorted.merge(all[i * i % 3], i, Integer::sum);
        for (Kind kind : all) counts.put(kind, kind.ordinal() + n);
        counts.merge(Kind.ORE, 5, Integer::sum);
        String text = "" + counts.get(Kind.ORE) + counts.get(Kind.STONE);
        for (Map.Entry<Kind, Integer> entry : sorted.entrySet()) text += entry.getKey().name() + entry.getValue();
        List<Kind> list = new ArrayList<>(sorted.keySet());
        for (Kind kind : list) text += kind.ordinal();
        return text;
    }

    public static String steps(int n) {
        PriorityQueue<Step> open = new PriorityQueue<>();
        TreeSet<Step> tree = new TreeSet<>();
        List<Step> list = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            Step step = new Step(i * 7 % 5, i % 4);
            open.add(step);
            tree.add(step);
            list.add(step);
        }
        String text = "";
        while (!open.isEmpty()) {
            Step step = open.poll();
            text += step.cost() + step.name() + " ";
        }
        for (Step step : tree) text += step.name();
        Collections.sort(list);
        for (Step step : list) text += step.cost();
        list.sort(Comparator.comparing(Step::name).thenComparing(Step::cost, Comparator.reverseOrder()));
        for (Step step : list) text += step.name() + step.cost();
        Step best = cheapest(list, 2), nothing = cheapest(list, 9);
        text += best == null ? -1 : best.name();
        text += nothing == null ? -1 : nothing.name();
        Map<Integer, Step> named = new LinkedHashMap<>();
        for (Step step : list) named.putIfAbsent(step.name(), step);
        for (Step step : named.values()) text += step.cost();
        Step found = named.get(1);
        if (found != null) text += found.name() + found.cost();
        return text;
    }

    public static String tested(int n) {
        Map<Integer, String> names = new HashMap<>();
        for (int i = 0; i < n; i += 2) names.put(i, "n" + i);
        String text = names.get(n - 1);
        String first = names.get(0), other = names.get(1);
        if (other == null) other = "none";
        if (first == null || first.isEmpty()) return "empty" + other;
        return (text == null ? first : text) + (text != null && text.length() > 2 ? text : "short") + chosen(names, n) + other;
    }

    private static String chosen(Map<Integer, String> names, int n) {
        String found = names.get(n / 2);
        if (found != null) {
            return found;
        }
        String last = names.get(n - 2);
        if (last == null) throw new IllegalStateException("no " + n);
        return last;
    }

    public static long moves(int n) {
        Deque<Integer> from = new ArrayDeque<>();
        Set<Integer> into = new TreeSet<>();
        for (int i = 0; i < n; i++) from.addFirst(i * 13 % 11);
        fill(into, from);
        long sum = from.size();
        for (int value : into) sum = sum * 31 + value;
        Iterator<Integer> walk = into.iterator();
        while (walk.hasNext()) if (walk.next() > 5) walk.remove();
        Map<Long, Double> wide = new HashMap<>();
        for (long i = 0; i < n; i++) wide.merge(i % 3, i * 0.5, Double::sum);
        double all = 0;
        for (var entry : wide.entrySet()) all += entry.getKey() * entry.getValue();
        Map<Character, Boolean> flags = new HashMap<>();
        for (char c = 'a'; c < 'a' + n; c++) flags.put(c, c % 2 == 0);
        for (char c : flags.keySet()) if (flags.get(c)) sum += c;
        outer:
        for (int one : into) {
            for (int two : into) {
                if (two > one) continue outer;
                if (one * two > 12) break outer;
                sum += one * two;
            }
        }
        return sum * 31 + into.size() + (long) (all * 8);
    }
}
