package demo.bench;

import dev.rjc.rust.std.collections.hash_map.HashMapI32;
import dev.rjc.rust.std.collections.hash_map.HashMapI64;
import dev.rjc.rust.std.collections.hash_set.HashSetI32;
import java.util.HashMap;
import java.util.HashSet;
import java.util.function.IntToLongFunction;

/** Single operations of RJC's maps with integer keys on the JVM ({@code rjc}) and of java.util's ({@code java}): kernel, count, ns per key, result. */
public final class KeyMaps {
    private static final String VALUE = "value";

    private static int key(int index) {
        return index * 0x9E3779B1 >>> 4;
    }

    private static void time(String name, int count, IntToLongFunction work) {
        long result = 0, best = Long.MAX_VALUE;
        int calls = Math.max(1, 200_000 / count);
        long end = System.nanoTime() + 1_000_000_000L;
        while (System.nanoTime() < end) {
            long start = System.nanoTime();
            for (int call = 0; call < calls; call++) result = work.applyAsLong(count);
            best = Math.min(best, System.nanoTime() - start);
        }
        System.out.printf(java.util.Locale.ROOT, "%s %d %.2f %d%n", name, count, (double) best / calls / count, result);
    }

    public static void main(String[] args) {
        boolean rjc = args[0].equals("rjc");
        for (int count : new int[] {100, 10_000, 1_000_000}) {
            var ints = new HashMapI32<String>();
            var longs = new HashMapI64<String>();
            var set = new HashSetI32();
            var javaInts = new HashMap<Integer, String>();
            var javaLongs = new HashMap<Long, String>();
            var javaSet = new HashSet<Integer>();
            for (int index = 0; index < count; index++) {
                if (rjc) {
                    ints.insert(key(index), VALUE);
                    longs.insert(key(index) * 1_000_003L, VALUE);
                    set.insert(key(index));
                } else {
                    javaInts.put(key(index), VALUE);
                    javaLongs.put(key(index) * 1_000_003L, VALUE);
                    javaSet.add(key(index));
                }
            }
            time("build", count, rjc ? n -> {
                var map = new HashMapI32<String>();
                for (int index = 0; index < n; index++) map.insert(key(index), VALUE);
                return map.len();
            } : n -> {
                var map = new HashMap<Integer, String>();
                for (int index = 0; index < n; index++) map.put(key(index), VALUE);
                return map.size();
            });
            time("get", count, rjc ? n -> {
                long found = 0;
                for (int index = 0; index < n; index++) if (ints.get(key(index)).isSome()) found++;
                return found;
            } : n -> {
                long found = 0;
                for (int index = 0; index < n; index++) if (javaInts.get(key(index)) != null) found++;
                return found;
            });
            time("get-long", count, rjc ? n -> {
                long found = 0;
                for (int index = 0; index < n; index++) if (longs.get(key(index) * 1_000_003L).isSome()) found++;
                return found;
            } : n -> {
                long found = 0;
                for (int index = 0; index < n; index++) if (javaLongs.get(key(index) * 1_000_003L) != null) found++;
                return found;
            });
            time("miss", count, rjc ? n -> {
                long found = 0;
                for (int index = 0; index < n; index++) if (set.contains(-1 - key(index))) found++;
                return found;
            } : n -> {
                long found = 0;
                for (int index = 0; index < n; index++) if (javaSet.contains(-1 - key(index))) found++;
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
            time("keys", count, rjc ? n -> ints.keys().fold(0L, (sum, key) -> sum + key) : n -> {
                long sum = 0;
                for (int key : javaInts.keySet()) sum += key;
                return sum;
            });
            time("entries", count, rjc ? n -> ints.iter().fold(0L, (sum, entry) -> sum + entry._0() + entry._1().length()) : n -> {
                long sum = 0;
                for (var entry : javaInts.entrySet()) sum += entry.getKey() + entry.getValue().length();
                return sum;
            });
        }
    }
}
