package dev.rjc.runtime.support.hash;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.rjc.runtime.support.KeyKind;
import java.util.ConcurrentModificationException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Random;
import org.junit.jupiter.api.Test;

/** IntegerMap and IntegerSet against java.util's, with keys that collide, removals while going through them and entries that outlive a move. */
class IntegerTableTest {
    private static long key(Random random, int kind) {
        return switch (kind) {
            case 0 -> random.nextInt(12) - 4;
            case 1 -> random.nextInt(300) - 150;
            case 2 -> (long) random.nextInt(200) << 56;
            case 3 -> (long) random.nextInt(200) << 32;
            case 4 -> random.nextInt(200) * 1024L;
            default -> random.nextLong();
        };
    }

    @Test void theSameAsJavasForRandomSteps() {
        var random = new Random(18);
        for (int round = 0; round < 1500; round++) {
            var map = new IntegerMap<Long, Integer>(KeyKind.LONG);
            var set = new IntegerSet<Long>(KeyKind.LONG);
            var expected = new HashMap<Long, Integer>();
            int kind = round % 6, steps = 1 + random.nextInt(400), removing = 1 + random.nextInt(6);
            for (int step = 0; step < steps; step++) {
                long key = key(random, kind);
                if (random.nextInt(8) < removing) {
                    assertEquals(expected.containsKey(key), set.remove(key));
                    assertEquals(expected.remove(key), map.remove(key));
                } else {
                    assertEquals(!expected.containsKey(key), set.add(key));
                    assertEquals(expected.put(key, step), map.put(key, (Integer) step));
                }
                key = key(random, kind);
                assertEquals(expected.get(key), map.get(key));
                assertEquals(expected.containsKey(key), set.contains(key));
                if (random.nextInt(60) == 0) {
                    long part = random.nextInt(4);
                    var visited = new HashMap<Long, Integer>();
                    for (var entries = map.entrySet().iterator(); entries.hasNext();) {
                        var entry = entries.next();
                        assertEquals(null, visited.put(entry.getKey(), entry.getValue()));
                        if ((entry.getKey() >>> 3 & 3) == part) entries.remove();
                        else entry.setValue(entry.getValue() + 1);
                    }
                    assertEquals(expected, visited);
                    expected.keySet().removeIf(held -> (held >>> 3 & 3) == part);
                    expected.replaceAll((held, value) -> value + 1);
                    set.removeIf(held -> (held >>> 3 & 3) == part);
                }
                if (random.nextInt(200) == 0) {
                    map.clear();
                    set.clear();
                    expected.clear();
                }
                assertEquals(expected.size(), map.size());
            }
            assertEquals(expected, map);
            assertEquals(expected.keySet(), set);
            assertEquals(expected.keySet(), new HashSet<>(map.keySet()));
            assertEquals(expected.values().stream().mapToLong(value -> value).sum(), map.values().stream().mapToLong(value -> value).sum());
            var copy = map.copy(value -> value + 1);
            var other = set.copy();
            copy.put(77_777L, (Integer) 1);
            other.add(77_777L);
            assertEquals(expected, map);
            assertEquals(expected.keySet(), set);
            expected.replaceAll((held, value) -> value + 1);
            expected.put(77_777L, 1);
            assertEquals(expected, copy);
            assertEquals(expected.keySet(), other);
        }
    }

    @Test void anEntryStaysWithItsKey() {
        var map = new IntegerMap<Integer, String>(KeyKind.INT);
        map.put(0, "zero");
        map.put(5, "five");
        var held = new HashMap<Integer, Map.Entry<Integer, String>>();
        for (var entry : map.entrySet()) held.put(entry.getKey(), entry);
        for (int key = 10; key < 5000; key++) map.put(key, "more");
        held.get(5).setValue("V");
        held.get(0).setValue("Z");
        assertEquals("V", map.get(5));
        assertEquals("Z", map.get(0));
        map.remove(5);
        assertEquals("V", held.get(5).getValue());
        held.get(5).setValue("gone");
        assertEquals(false, map.containsKey(5));
    }

    @Test void aCharIsAKeyToo() {
        var map = new IntegerMap<Character, String>(KeyKind.CHAR);
        var set = new IntegerSet<Character>(KeyKind.CHAR);
        map.put((char) 65535, "last");
        map.put(Character.valueOf('a'), "a");
        set.add(Character.valueOf('a'));
        assertEquals(Map.of('a', "a", (char) 65535, "last"), map);
        assertEquals("a", map.get(Character.valueOf('a')));
        assertEquals("a", map.remove(Character.valueOf('a')));
        assertTrue(set.contains(Character.valueOf('a')) && set.remove(Character.valueOf('a')) && set.isEmpty());
    }

    @Test void aChangeWhileGoingThroughIsFound() {
        var set = new IntegerSet<Integer>(KeyKind.INT);
        assertThrows(NoSuchElementException.class, () -> set.iterator().next());
        set.add(1);
        set.add(2);
        var walk = set.iterator();
        walk.next();
        set.add(3);
        assertThrows(ConcurrentModificationException.class, walk::next);
        assertThrows(IllegalStateException.class, () -> set.iterator().remove());
    }

    /** 100,000 keys whose product has the same low bits: without a new multiplier 5,000,000,000 steps. */
    @Test void keysChosenToCollideDoNotStopIt() {
        long inverse = 0x9E3779B97F4A7C15L;
        for (int round = 0; round < 6; round++) inverse *= 2 - 0x9E3779B97F4A7C15L * inverse;
        var set = new IntegerSet<Long>(KeyKind.LONG);
        assertTimeout(set, inverse);
        assertEquals(100_000, set.size());
    }

    private static void assertTimeout(IntegerSet<Long> set, long inverse) {
        org.junit.jupiter.api.Assertions.assertTimeout(java.time.Duration.ofSeconds(5), () -> {
            for (long index = 1; index <= 100_000; index++) {
                // mixed = index << 32 | index has low half ^ high half = 0; undo the product and the first shift.
                long mixed = (index << 32 | index) * inverse, key = mixed ^ mixed >>> 32;
                assertTrue(set.add(key));
                assertTrue(set.contains(key));
            }
        });
    }
}
