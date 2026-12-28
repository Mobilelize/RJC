package shapes;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Queue;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/** Java's maps, sets and queues, with the order in which each gives its elements. */
public final class Maps {
    record Spot(int x, int y) {}

    private static Map<Integer, Integer> made(int kind) {
        if (kind == 0) return new HashMap<>();
        if (kind == 1) return new LinkedHashMap<>();
        if (kind == 2) return new TreeMap<>();
        return new TreeMap<>((a, b) -> b - a);
    }

    private static long sum(Map<Integer, Integer> map) {
        long sum = map.size();
        for (Map.Entry<Integer, Integer> entry : map.entrySet()) sum = sum * 31 + entry.getKey() * 7L + entry.getValue();
        return sum * 31 + map.hashCode();
    }

    public static long basics(int kind, int n) {
        Map<Integer, Integer> map = made(kind);
        long result = 0;
        for (int i = 0; i < n; i++) {
            Integer old = map.put(i * 7919 % 1009, i);
            if (old != null) result += old;
        }
        result = result * 31 + sum(map) + map.getOrDefault(5, -1) + (map.containsKey(7) ? 3 : 4) + (map.containsValue(2) ? 5 : 6);
        for (int i = 0; i < n; i += 3) {
            Integer gone = map.remove(i);
            result = result * 3 + (gone == null ? 1 : gone);
        }
        result = result * 31 + sum(map);
        for (int i = 0; i < n; i++) map.merge(i % 13, 1, Integer::sum);
        for (int i = 0; i < 9; i++) map.merge(i, 1, (a, b) -> a > 3 ? null : a + b);
        result = result * 31 + sum(map);
        for (int i = 0; i < 40; i++) map.computeIfAbsent(i * 11, k -> k % 4 == 0 ? null : k + 1);
        for (int i = 0; i < 40; i++) map.computeIfPresent(i * 3, (k, v) -> v % 2 == 0 ? null : v + k);
        for (int i = 0; i < 40; i++) map.compute(i * 5, (k, v) -> v == null ? k : v > 20 ? null : v * 2);
        result = result * 31 + sum(map);
        map.putIfAbsent(3, 100);
        map.putIfAbsent(100003, 100);
        map.replace(3, 9);
        map.replace(3, 9, 10);
        map.remove(3, 11);
        map.replaceAll((k, v) -> v * 3 - k);
        Map<Integer, Integer> copy = new HashMap<>(map);
        result = result * 31 + sum(map) + sum(copy) + (copy.equals(map) ? 1 : 0);
        copy.putAll(Map.of(1, 2, 3, 4));
        result = result * 31 + sum(copy) + (copy.equals(map) ? 1 : 0);
        long[] total = {0};
        map.forEach((k, v) -> total[0] = total[0] * 3 + k - v);
        copy.clear();
        return result * 31 + total[0] + copy.size() + (copy.isEmpty() ? 1 : 0);
    }

    public static long views(int kind, int n) {
        Map<Integer, Integer> map = made(kind);
        for (int i = 0; i < n; i++) map.put(i * 37 % 101, i % 10);
        long result = 0;
        for (int key : map.keySet()) result = result * 31 + key;
        for (int value : map.values()) result = result * 31 + value;
        for (var entry : map.entrySet()) entry.setValue(entry.getValue() + 1);
        map.keySet().removeIf(k -> k % 5 == 0);
        map.values().removeIf(v -> v == 3);
        map.values().remove(4);
        map.keySet().removeAll(List.of(1, 2, 3));
        map.values().retainAll(Set.of(1, 2, 5, 6, 7, 8, 9));
        result = result * 31 + sum(map) + (map.keySet().contains(7) ? 1 : 0) + (map.values().contains(7) ? 1 : 0) + map.values().size();
        List<Integer> keys = new ArrayList<>(map.keySet());
        keys.addAll(map.values());
        for (int key : keys) result = result * 31 + key;
        Iterator<Integer> walk = map.keySet().iterator();
        while (walk.hasNext()) if (walk.next() % 2 == 0) walk.remove();
        return result * 31 + sum(map);
    }

    public static long sorted(int n, int at) {
        TreeMap<Integer, Integer> map = new TreeMap<>();
        for (int i = 0; i < n; i++) map.put(i * 7919 % 5003, i);
        long result = map.isEmpty() ? 0 : map.firstKey() * 31L + map.lastKey();
        Integer floor = map.floorKey(at), lower = map.lowerKey(at), ceiling = map.ceilingKey(at), higher = map.higherKey(at);
        result = result * 31 + (floor == null ? -1 : floor);
        result = result * 31 + (lower == null ? -1 : lower);
        result = result * 31 + (ceiling == null ? -1 : ceiling);
        result = result * 31 + (higher == null ? -1 : higher);
        Map.Entry<Integer, Integer> entry = map.floorEntry(at);
        if (entry != null) result = result * 31 + entry.getKey() + entry.getValue() + entry.hashCode();
        for (int i = 0; i < n / 2; i++) {
            var first = map.pollFirstEntry();
            var last = map.pollLastEntry();
            result = result * 31 + (first == null ? 0 : first.getKey()) + (last == null ? 0 : last.getValue());
            if (i % 3 == 0) map.put(i, i);
        }
        return result * 31 + sum(map);
    }

    public static long sets(int n) {
        Set<Integer> hash = new HashSet<>(), linked = new LinkedHashSet<>();
        TreeSet<Integer> tree = new TreeSet<>(Comparator.reverseOrder());
        long result = 0;
        for (int i = 0; i < n; i++) {
            int value = i * 31337 % 4099;
            result = result * 3 + (hash.add(value) ? 1 : 0) + (linked.add(value) ? 1 : 0) + (tree.add(value) ? 1 : 0);
        }
        for (int value : hash) result = result * 31 + value;
        for (int value : linked) result = result * 31 + value;
        for (int value : tree) result = result * 31 + value;
        Set<Integer> some = new HashSet<>(List.of(1, 2, 3, 31337 % 4099));
        hash.retainAll(some);
        linked.removeAll(some);
        tree.addAll(some);
        Integer above = tree.higher(2), first = tree.pollFirst();
        result = result * 31 + (above == null ? 0 : above) + (first == null ? 0 : first) + (tree.containsAll(some) ? 1 : 0) + (hash.equals(some) ? 1 : 0) + linked.hashCode();
        for (int value : new HashSet<>(linked)) result = result * 31 + value;
        for (int value : new TreeSet<>(hash)) result = result * 31 + value;
        return result * 31 + (hash.remove(2) ? 1 : 0) + hash.size() + tree.first() + tree.last();
    }

    /** The order of a copy shows the size of its table. */
    public static long copies(int n) {
        List<Integer> list = new ArrayList<>();
        for (int i = 0; i < n; i++) list.add(i * 7919 % 4096);
        Map<Integer, Integer> map = new HashMap<>(n);
        for (int value : list) map.put(value, 1);
        long result = 0;
        for (int value : new HashSet<>(list)) result = result * 31 + value;
        for (int value : map.keySet()) result = result * 31 + value;
        for (int value : new HashMap<>(map).keySet()) result = result * 31 + value;
        return result;
    }

    public static long queues(int n) {
        Deque<Integer> deque = new ArrayDeque<>();
        Queue<Integer> heap = new PriorityQueue<>();
        PriorityQueue<Spot> spots = new PriorityQueue<>((a, b) -> a.x() - b.x());
        LinkedList<Integer> linked = new LinkedList<>();
        long result = 0;
        for (int i = 0; i < n; i++) {
            int value = i * 7919 % 97;
            if (i % 3 == 0) deque.push(value); else deque.add(value);
            heap.add(value);
            spots.offer(new Spot(value % 7, i));
            linked.addFirst(value);
            if (i % 5 == 4) result = result * 31 + deque.pollLast() + heap.poll() + spots.poll().y() + linked.removeLast();
        }
        for (int value : deque) result = result * 31 + value;
        for (int value : heap) result = result * 31 + value;
        for (Spot spot : spots) result = result * 31 + spot.y();
        for (int value : linked) result = result * 31 + value;
        heap.remove(3);
        heap.removeIf(v -> v % 4 == 1);
        Iterator<Integer> walk = heap.iterator();
        while (walk.hasNext()) {
            int value = walk.next();
            result = result * 31 + value;
            if (value % 3 == 0) walk.remove();
        }
        Iterator<Integer> back = deque.descendingIterator();
        while (back.hasNext()) result = result * 31 + back.next();
        Integer next;
        while ((next = heap.poll()) != null) result = result * 31 + next;
        while (!spots.isEmpty()) result = result * 31 + spots.remove().y();
        Integer peek = deque.peekFirst();
        result = result * 31 + (peek == null ? -1 : peek) + (deque.contains(5) ? 1 : 0);
        if (linked.size() > 3) result = result * 31 + linked.get(2) + linked.set(1, 8) + linked.remove(0) + linked.indexOf(8);
        return result * 31 + linked.hashCode() + deque.size();
    }

    public static String texts(String given, int n) {
        Map<String, Integer> counts = new HashMap<>();
        for (int i = 0; i < n; i++) counts.merge(given + i % 11, 1, Integer::sum);
        counts.put("Aa", 1);
        counts.put("BB", 2);
        String text = "";
        for (Map.Entry<String, Integer> entry : counts.entrySet()) text += entry.getKey() + "=" + entry.getValue() + ",";
        TreeMap<String, String> names = new TreeMap<>();
        names.put("b", given);
        names.put("a", "x" + n);
        names.put("é", "y");
        String found = names.get("b"), none = names.get("c");
        if (found != null) text += found;
        if (none == null) text += "/none " + none;
        for (String key : names.keySet()) text += key + names.get(key);
        List<String> list = new ArrayList<>(names.values());
        list.add(0, given);
        list.sort(Comparator.naturalOrder());
        for (String one : list) text += " " + one + one.length();
        Set<String> set = new LinkedHashSet<>(list);
        set.remove("y");
        return text + set.contains(given) + list.indexOf("y") + counts.get("Aa") + counts.get("zz") + set.hashCode();
    }

    public static long records(int n) {
        Set<Spot> seen = new HashSet<>();
        Deque<Spot> open = new ArrayDeque<>();
        Map<Spot, Integer> steps = new HashMap<>();
        open.add(new Spot(0, 0));
        steps.put(new Spot(0, 0), 0);
        long result = 0;
        while (!open.isEmpty()) {
            Spot spot = open.poll();
            if (!seen.add(spot)) continue;
            int step = steps.get(spot);
            result = result * 31 + spot.x() + spot.y() * 5 + step;
            for (int i = 0; i < 4; i++) {
                Spot next = new Spot(spot.x() + (i - 1) % 2, spot.y() + (i - 2) % 2);
                if (next.x() < 0 || next.y() < 0 || next.x() + next.y() > n || seen.contains(next)) continue;
                steps.putIfAbsent(next, step + 1);
                open.add(next);
            }
        }
        List<Spot> all = new ArrayList<>(steps.keySet());
        all.sort(Comparator.comparingInt(Spot::y).thenComparing(Spot::x, Comparator.reverseOrder()).reversed());
        for (Spot spot : all) result = result * 31 + spot.x() * 3 + spot.y();
        return result;
    }

    public static long wrong(int which, int x) {
        Map<Integer, Integer> map = new HashMap<>(Map.of(1, 2, 3, 4));
        Map<Integer, Integer> fixed = Map.of(1, 2);
        TreeSet<Integer> none = new TreeSet<>();
        Deque<Integer> deque = new ArrayDeque<>();
        LinkedList<Integer> linked = new LinkedList<>(List.of(1, 2, 3));
        Queue<Integer> heap = new PriorityQueue<>(List.of(3, 1, 2));
        switch (which) {
            case 0: return map.get(x);
            case 1: fixed.put(1, x); break;
            case 2: return none.first();
            case 3: return deque.pop();
            case 4: return deque.getLast();
            case 5: return linked.get(x);
            case 6: return heap.remove() + heap.remove() + heap.remove() + heap.remove();
            case 7: for (int key : map.keySet()) map.put(key + 10 + x, 1); break;
            case 8: for (int key : map.keySet()) if (key == 3) map.remove(1); break;
            case 9: for (int value : linked) linked.add(value); break;
            case 10: for (int value : heap) heap.remove(value); break;
            case 11: return new HashMap<Integer, Integer>(x - 10).size();
            case 12: return Map.of(x, 1, 3, 1, 5, 2).size();
            case 13: return Set.of(x, 1, 3).size();
            case 14: return new PriorityQueue<Integer>(x - 2).size();
            case 15: int seen = 0; for (int value : deque) seen += value; deque.add(1); deque.add(2); for (int value : deque) { seen += value; if (deque.size() < 20) deque.add(value); } return seen;
            case 16: deque.offer(map.get(x)); break;
            case 17: Iterator<Integer> walk = none.iterator(); return walk.next();
            case 18: Iterator<Integer> again = map.values().iterator(); again.remove(); break;
            case 19: new TreeMap<Integer, Integer>().firstKey(); break;
            case 20: return new HashMap<Integer, Integer>(16, x - 2f).size();
            default: return linked.set(x, 1) + linked.remove(x);
        }
        return map.size() + linked.size();
    }
}
