package demo.bench;

import dev.rjc.rust.alloc.collections.binary_heap.BinaryHeapI32;
import dev.rjc.rust.alloc.collections.btree_map.BTreeMapI32;
import dev.rjc.rust.alloc.collections.btree_set.BTreeSetI32;
import dev.rjc.rust.alloc.collections.linked_list.LinkedListI32;
import dev.rjc.rust.alloc.collections.vec_deque.VecDequeI32;
import dev.rjc.rust.std.collections.hash_map.HashMapI32;
import dev.rjc.rust.std.collections.hash_set.HashSetI32;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.LongSupplier;

/**
 * Going through RJC's collections on the JVM ({@code rjc}) and java.util's ({@code java}): kernel, count, ns for each item (the median of 9 rounds,
 * after each kernel has run in turn), result.
 */
public final class WalkKernels {
    private static final String VALUE = "value";

    private WalkKernels() {}

    private static int key(int index) {
        return index * 0x9E3779B1 >>> 4;
    }

    private static LinkedHashMap<String, LongSupplier> ours(int count) {
        var hashMap = new HashMapI32<String>();
        var treeMap = new BTreeMapI32<String>();
        var hashSet = new HashSetI32();
        var treeSet = new BTreeSetI32();
        var deque = new VecDequeI32();
        var list = new LinkedListI32();
        var heap = new BinaryHeapI32();
        for (int index = 0; index < count; index++) {
            int key = key(index);
            hashMap.insert(key, VALUE);
            treeMap.insert(key, VALUE);
            hashSet.insert(key);
            treeSet.insert(key);
            deque.pushBack(key);
            list.pushBack(key);
            heap.push(key);
        }
        var works = new LinkedHashMap<String, LongSupplier>();
        works.put("hash-keys", () -> hashMap.keys().fold(0L, (sum, key) -> sum + key));
        works.put("hash-values", () -> hashMap.values().fold(0L, (sum, value) -> sum + value.length()));
        works.put("hash-entries", () -> hashMap.iter().fold(0L, (sum, entry) -> sum + entry._0() + entry._1().length()));
        works.put("tree-keys", () -> treeMap.keys().fold(0L, (sum, key) -> sum + key));
        works.put("tree-values", () -> treeMap.values().fold(0L, (sum, value) -> sum + value.length()));
        works.put("tree-entries", () -> treeMap.iter().fold(0L, (sum, entry) -> sum + entry._0() + entry._1().length()));
        works.put("hash-set", () -> hashSet.iter().fold(0L, (sum, key) -> sum + key));
        works.put("tree-set", () -> treeSet.iter().fold(0L, (sum, key) -> sum + key));
        works.put("deque", () -> deque.iter().fold(0L, (sum, key) -> sum + key));
        works.put("list", () -> list.iter().fold(0L, (sum, key) -> sum + key));
        works.put("heap", () -> heap.iter().fold(0L, (sum, key) -> sum + key));
        works.put("filtered", () -> treeMap.iter().filter(entry -> (entry._0() & 1) == 0).map(entry -> entry._0() ^ 5).fold(0L, (sum, key) -> sum + key));
        works.put("for-each", () -> {
            long[] sum = new long[1];
            hashSet.iter().forEach(key -> sum[0] += key);
            return sum[0];
        });
        works.put("next", () -> {
            long sum = 0;
            var keys = treeSet.iter();
            for (var key = keys.next(); key.isSome(); key = keys.next()) sum += key.unwrap();
            return sum;
        });
        return works;
    }

    private static LinkedHashMap<String, LongSupplier> java(int count) {
        var hashMap = new HashMap<Integer, String>();
        var treeMap = new TreeMap<Integer, String>();
        var hashSet = new HashSet<Integer>();
        var treeSet = new TreeSet<Integer>();
        var deque = new ArrayDeque<Integer>();
        var list = new java.util.LinkedList<Integer>();
        var heap = new java.util.PriorityQueue<Integer>(java.util.Comparator.reverseOrder());
        for (int index = 0; index < count; index++) {
            int key = key(index);
            hashMap.put(key, VALUE);
            treeMap.put(key, VALUE);
            hashSet.add(key);
            treeSet.add(key);
            deque.add(key);
            list.add(key);
            heap.add(key);
        }
        var works = new LinkedHashMap<String, LongSupplier>();
        works.put("hash-keys", () -> sum(hashMap.keySet()));
        works.put("hash-values", () -> {
            long sum = 0;
            for (String value : hashMap.values()) sum += value.length();
            return sum;
        });
        works.put("hash-entries", () -> {
            long sum = 0;
            for (var entry : hashMap.entrySet()) sum += entry.getKey() + entry.getValue().length();
            return sum;
        });
        works.put("tree-keys", () -> sum(treeMap.keySet()));
        works.put("tree-values", () -> {
            long sum = 0;
            for (String value : treeMap.values()) sum += value.length();
            return sum;
        });
        works.put("tree-entries", () -> {
            long sum = 0;
            for (var entry : treeMap.entrySet()) sum += entry.getKey() + entry.getValue().length();
            return sum;
        });
        works.put("hash-set", () -> sum(hashSet));
        works.put("tree-set", () -> sum(treeSet));
        works.put("deque", () -> sum(deque));
        works.put("list", () -> sum(list));
        works.put("heap", () -> sum(heap));
        works.put("filtered", () -> {
            long sum = 0;
            for (var entry : treeMap.entrySet()) if ((entry.getKey() & 1) == 0) sum += entry.getKey() ^ 5;
            return sum;
        });
        works.put("for-each", () -> {
            long[] sum = new long[1];
            hashSet.forEach(key -> sum[0] += key);
            return sum[0];
        });
        works.put("next", () -> sum(treeSet));
        return works;
    }

    private static long sum(Iterable<Integer> items) {
        long sum = 0;
        for (int item : items) sum += item;
        return sum;
    }

    public static void main(String[] args) {
        for (int count : new int[] {100, 10_000, 1_000_000}) {
            var works = args[0].equals("rjc") ? ours(count) : java(count);
            for (var work : works.values()) {
                long end = System.nanoTime() + 150_000_000L;
                while (System.nanoTime() < end) work.getAsLong();
            }
            int calls = Math.max(1, 200_000 / count);
            for (var work : works.entrySet()) {
                long result = 0, end = System.nanoTime() + 50_000_000L;
                while (System.nanoTime() < end) result = work.getValue().getAsLong();
                double[] rounds = new double[9];
                for (int round = 0; round < rounds.length; round++) {
                    long start = System.nanoTime();
                    for (int call = 0; call < calls; call++) result = work.getValue().getAsLong();
                    rounds[round] = (double) (System.nanoTime() - start) / calls / count;
                }
                java.util.Arrays.sort(rounds);
                System.out.printf(Locale.ROOT, "%s %d %.2f %d%n", work.getKey(), count, rounds[4], result);
            }
        }
    }
}
