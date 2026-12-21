package demo.bench;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedList;
import java.util.PriorityQueue;
import java.util.TreeMap;
import java.util.function.IntToLongFunction;

/** Times CollectionKernels ({@code rjc}) or the same work on Java's collections ({@code java}): kernel, count, ns per number, result. */
public final class CollectionKernelsApp {
    private CollectionKernelsApp() {}

    static long vec(int count) {
        ArrayList<Integer> values = new ArrayList<>();
        int next = 1;
        for (int index = 0; index < count; index++) {
            next = next * 1103515245 + 12345;
            values.add(next >>> 8);
        }
        long sum = 0;
        for (int index = 0; index < count; index++) sum += values.get(index);
        return sum;
    }

    static long deque(int count) {
        ArrayDeque<Integer> queue = new ArrayDeque<>();
        int next = 1;
        long sum = 0;
        for (int index = 0; index < count; index++) {
            next = next * 1103515245 + 12345;
            queue.addLast(next >>> 8);
            if (queue.size() > 1000) sum = sum * 31 + queue.removeFirst();
        }
        return sum + queue.size();
    }

    static long linked(int count) {
        LinkedList<Integer> queue = new LinkedList<>();
        int next = 1;
        long sum = 0;
        for (int index = 0; index < count; index++) {
            next = next * 1103515245 + 12345;
            queue.addLast(next >>> 8);
            if (queue.size() > 1000) sum = sum * 31 + queue.removeFirst();
        }
        return sum + queue.size();
    }

    static long heap(int count) {
        PriorityQueue<Integer> heap = new PriorityQueue<>(Collections.reverseOrder());
        int next = 1;
        for (int index = 0; index < count; index++) {
            next = next * 1103515245 + 12345;
            heap.add(next >>> 8);
        }
        long sum = 0;
        for (int index = 0; index < count; index++) sum = sum * 31 + heap.remove();
        return sum;
    }

    static long hashMap(int count) {
        HashMap<Integer, Long> map = new HashMap<>();
        int next = 1;
        for (int index = 0; index < count; index++) {
            next = next * 1103515245 + 12345;
            map.put(next >>> 8, (long) index);
        }
        next = 1;
        long sum = 0;
        for (int index = 0; index < count; index++) {
            next = next * 1103515245 + 12345;
            Long value = map.get((index & 1) == 0 ? next >>> 8 : -1 - (next >>> 8));
            sum = sum * 31 + (value == null ? -1L : value);
        }
        return sum + map.size();
    }

    static long treeMap(int count) {
        TreeMap<Integer, Long> map = new TreeMap<>();
        int next = 1;
        for (int index = 0; index < count; index++) {
            next = next * 1103515245 + 12345;
            map.put(next >>> 8, (long) index);
        }
        next = 1;
        long sum = 0;
        for (int index = 0; index < count; index++) {
            next = next * 1103515245 + 12345;
            Long value = map.get((index & 1) == 0 ? next >>> 8 : -1 - (next >>> 8));
            sum = sum * 31 + (value == null ? -1L : value);
        }
        return sum + map.size();
    }

    /** Only the kernels whose name contains this: the second argument. */
    private static String only = "";

    /** The median round after the warm-up; a round of a small count makes many calls. */
    private static void time(String name, int count, IntToLongFunction work) {
        if (!name.contains(only)) return;
        int calls = Math.max(1, 200_000 / count);
        long result = 0;
        long warm = System.nanoTime() + 400_000_000L;
        for (int round = 0; round < 3 || System.nanoTime() < warm; round++) {
            for (int call = 0; call < calls; call++) result = work.applyAsLong(count);
        }
        ArrayList<Double> rounds = new ArrayList<>();
        long until = System.nanoTime() + 400_000_000L;
        while (rounds.size() < 5 || System.nanoTime() < until) {
            long start = System.nanoTime();
            for (int call = 0; call < calls; call++) result = work.applyAsLong(count);
            rounds.add((System.nanoTime() - start) / ((double) calls * count));
        }
        Collections.sort(rounds);
        System.out.println(name + " " + count + " " + String.format(java.util.Locale.ROOT, "%.2f", rounds.get(rounds.size() / 2)) + " " + result);
    }

    public static void main(String[] args) {
        boolean rjc = args[0].equals("rjc");
        if (args.length > 1) only = args[1];
        for (int count : new int[] {100, 10_000, 1_000_000}) {
            time("vec", count, rjc ? CollectionKernels::vec : CollectionKernelsApp::vec);
            time("deque", count, rjc ? CollectionKernels::deque : CollectionKernelsApp::deque);
            time("linked", count, rjc ? CollectionKernels::linked : CollectionKernelsApp::linked);
            time("heap", count, rjc ? CollectionKernels::heap : CollectionKernelsApp::heap);
            time("hashMap", count, rjc ? CollectionKernels::hashMap : CollectionKernelsApp::hashMap);
            time("fastMap", count, rjc ? CollectionKernels::fastMap : CollectionKernelsApp::hashMap);
            time("treeMap", count, rjc ? CollectionKernels::treeMap : CollectionKernelsApp::treeMap);
        }
    }
}
