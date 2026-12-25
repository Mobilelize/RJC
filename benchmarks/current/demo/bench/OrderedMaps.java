package demo.bench;

import dev.rjc.rust.alloc.collections.btree_map.BTreeMapI32;
import dev.rjc.rust.alloc.collections.btree_set.BTreeSetI32;
import dev.rjc.rust.core.ops.Bound;
import dev.rjc.rust.primitive.Tuple2;
import java.util.Locale;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.IntToLongFunction;

/**
 * Single operations of RJC's ordered maps with integer keys on the JVM ({@code rjc}) and of java.util's ({@code java}): kernel, count, ns per key
 * (the median of 7 rounds after a warm-up), result.
 * Keys for "build-other-keys", which also looks each key up, differ in each call. {@code memory} as second argument: bytes for each key instead.
 */
public final class OrderedMaps {
    private static final String VALUE = "value";

    private OrderedMaps() {}

    private static int key(int index) {
        return index * 0x9E3779B1 >>> 4;
    }

    /** Other keys in each call: with the same ones a processor learns the way through a small tree. */
    private static int start;

    private static void time(String name, int count, IntToLongFunction work) {
        int calls = Math.max(1, 100_000 / count);
        long result = 0, end = System.nanoTime() + 250_000_000L;
        while (System.nanoTime() < end) result = work.applyAsLong(count);
        double[] rounds = new double[7];
        start = 0;
        for (int round = 0; round < rounds.length; round++) {
            long start = System.nanoTime();
            for (int call = 0; call < calls; call++) result = work.applyAsLong(count);
            rounds[round] = (double) (System.nanoTime() - start) / calls / count;
        }
        java.util.Arrays.sort(rounds);
        System.out.printf(Locale.ROOT, "%s %d %.2f %d%n", name, count, rounds[3], result);
    }

    private static long used() {
        for (int time = 0; time < 4; time++) System.gc();
        return Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory();
    }

    private static void memory(boolean rjc) {
        for (boolean ascending : new boolean[] {false, true}) {
            int count = 1_000_000;
            long before = used();
            var ours = new BTreeMapI32<String>();
            var java = new TreeMap<Integer, String>();
            for (int index = 0; index < count; index++) {
                int key = ascending ? index : key(index);
                if (rjc) ours.insert(key, VALUE);
                else java.put(key, VALUE);
            }
            System.out.printf(Locale.ROOT, "memory-%s %d %.1f %d%n", ascending ? "ascending" : "random", count, (double) (used() - before) / count, ours.len() + java.size());
        }
    }

    public static void main(String[] args) {
        boolean rjc = args[0].equals("rjc");
        if (args.length > 1) {
            memory(rjc);
            return;
        }
        for (int count : new int[] {100, 10_000, 1_000_000}) {
            var ours = new BTreeMapI32<String>();
            var set = new BTreeSetI32();
            var java = new TreeMap<Integer, String>();
            var javaSet = new TreeSet<Integer>();
            for (int index = 0; index < count; index++) {
                if (rjc) {
                    ours.insert(key(index), VALUE);
                    set.insert(key(index));
                } else {
                    java.put(key(index), VALUE);
                    javaSet.add(key(index));
                }
            }
            time("build", count, rjc ? n -> {
                var map = new BTreeMapI32<String>();
                for (int index = 0; index < n; index++) map.insert(key(index), VALUE);
                return map.len();
            } : n -> {
                var map = new TreeMap<Integer, String>();
                for (int index = 0; index < n; index++) map.put(key(index), VALUE);
                return map.size();
            });
            time("build-other-keys", count, rjc ? n -> {
                var map = new BTreeMapI32<String>();
                start += n;
                for (int index = start; index < start + n; index++) map.insert(key(index), VALUE);
                long found = 0;
                for (int index = start; index < start + n; index++) if (map.get(key(index)).isSome()) found++;
                return found;
            } : n -> {
                var map = new TreeMap<Integer, String>();
                start += n;
                for (int index = start; index < start + n; index++) map.put(key(index), VALUE);
                long found = 0;
                for (int index = start; index < start + n; index++) if (map.get(key(index)) != null) found++;
                return found;
            });
            time("build-ascending", count, rjc ? n -> {
                var map = new BTreeMapI32<String>();
                for (int index = 0; index < n; index++) map.insert(index, VALUE);
                return map.len();
            } : n -> {
                var map = new TreeMap<Integer, String>();
                for (int index = 0; index < n; index++) map.put(index, VALUE);
                return map.size();
            });
            time("get", count, rjc ? n -> {
                long found = 0;
                for (int index = 0; index < n; index++) if (ours.get(key(index)).isSome()) found++;
                return found;
            } : n -> {
                long found = 0;
                for (int index = 0; index < n; index++) if (java.get(key(index)) != null) found++;
                return found;
            });
            time("miss", count, rjc ? n -> {
                long found = 0;
                for (int index = 0; index < n; index++) if (set.contains(key(index) ^ 1 << 30)) found++;
                return found;
            } : n -> {
                long found = 0;
                for (int index = 0; index < n; index++) if (javaSet.contains(key(index) ^ 1 << 30)) found++;
                return found;
            });
            time("replace", count, rjc ? n -> {
                for (int index = 0; index < n; index++) {
                    set.remove(key(index));
                    set.insert(key(index));
                }
                return set.len();
            } : n -> {
                for (int index = 0; index < n; index++) {
                    javaSet.remove(key(index));
                    javaSet.add(key(index));
                }
                return javaSet.size();
            });
            // The smallest out, a larger one in: a queue of times.
            time("queue", count, rjc ? n -> {
                var queue = set.clone();
                long sum = 0;
                for (int index = 0; index < n; index++) {
                    int first = queue.popFirst().unwrap();
                    sum += first;
                    queue.insert(first + (key(index) >>> 4) + 1);
                }
                return sum;
            } : n -> {
                var queue = new TreeSet<Integer>(javaSet);
                long sum = 0;
                for (int index = 0; index < n; index++) {
                    int first = queue.pollFirst();
                    sum += first;
                    queue.add(first + (key(index) >>> 4) + 1);
                }
                return sum;
            });
            time("keys", count, rjc ? n -> ours.keys().fold(0L, (sum, key) -> sum + key) : n -> {
                long sum = 0;
                for (int key : java.keySet()) sum += key;
                return sum;
            });
            time("entries", count, rjc ? n -> ours.iter().fold(0L, (sum, entry) -> sum + entry._0() + entry._1().length()) : n -> {
                long sum = 0;
                for (var entry : java.entrySet()) sum += entry.getKey() + entry.getValue().length();
                return sum;
            });
            // The first ten entries from a key on, for each tenth key.
            time("range", count, rjc ? n -> {
                long sum = 0;
                for (int index = 0; index < n; index += 10) {
                    var range = ours.range(new Tuple2<Bound<Integer>, Bound<Integer>>(new Bound.Included<>(key(index)), new Bound.Unbounded<>()));
                    for (int item = 0; item < 10; item++) sum += range.next().map(entry -> entry._0()).unwrapOr(0);
                }
                return sum;
            } : n -> {
                long sum = 0;
                for (int index = 0; index < n; index += 10) {
                    var range = java.tailMap(key(index), true).entrySet().iterator();
                    for (int item = 0; item < 10; item++) sum += range.hasNext() ? range.next().getKey() : 0;
                }
                return sum;
            });
        }
    }
}
