package dev.rjc.runtime.support.tree;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.rjc.runtime.support.KeyKind;
import java.util.ArrayList;
import java.util.ConcurrentModificationException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.NoSuchElementException;
import java.util.Random;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;

/** OrderedMap and OrderedSet against java.util.TreeMap, with the tree's own rules checked: order, links between leaves, separators and sizes. */
class OrderedTreeTest {
    private static long key(Random random, int kind) {
        return switch (kind) {
            case 0 -> random.nextInt(40) - 20;
            case 1 -> random.nextInt(3000) - 1500;
            case 2 -> random.nextInt(8) - 4 + (random.nextBoolean() ? Long.MIN_VALUE : 0);
            default -> random.nextLong();
        };
    }

    private static TreeMap<Long, Integer> tree(boolean unsigned) {
        return new TreeMap<>(unsigned ? Long::compareUnsigned : Long::compare);
    }

    private static <T> List<T> all(Iterable<T> items) {
        var list = new ArrayList<T>();
        for (T item : items) list.add(item);
        return list;
    }

    private static KeyTree tree(Object owner) {
        try {
            var field = owner.getClass().getDeclaredField("tree");
            field.setAccessible(true);
            return (KeyTree) field.get(owner);
        } catch (ReflectiveOperationException impossible) {
            throw new AssertionError(impossible);
        }
    }

    /** The rules of the tree; the number of nodes on the way to a leaf. */
    private static int check(KeyTree tree) {
        try {
            var field = KeyTree.class.getDeclaredField("root");
            field.setAccessible(true);
            var leaves = new ArrayList<KeyTree.Node>();
            int depth = check((KeyTree.Node) field.get(tree), Long.MIN_VALUE, Long.MAX_VALUE, true, leaves);
            KeyTree.Node before = null;
            int size = 0;
            for (var leaf : leaves) {
                assertTrue(leaf.previous == before);
                if (before == null) assertTrue(tree.first == leaf);
                else assertTrue(before.next == leaf);
                before = leaf;
                size += leaf.size;
            }
            assertTrue(tree.last == before && before.next == null);
            assertEquals(tree.size, size);
            return depth;
        } catch (ReflectiveOperationException impossible) {
            throw new AssertionError(impossible);
        }
    }

    private static int check(KeyTree.Node node, long low, long high, boolean root, List<KeyTree.Node> leaves) {
        assertTrue(node.size <= KeyTree.FULL && (node.size > 0 || root && node.leaf));
        for (int place = node.leaf ? 0 : 1; place < node.size; place++) {
            assertTrue(node.keys[place] >= low && node.keys[place] <= high);
            if (place > (node.leaf ? 0 : 1)) assertTrue(node.keys[place - 1] < node.keys[place]);
        }
        if (node.items != null) for (int place = node.size; place < node.items.length; place++) assertNull(node.items[place]);
        if (node.leaf) {
            leaves.add(node);
            return 1;
        }
        int depth = 0;
        for (int place = 0; place < node.size; place++) {
            int below = check((KeyTree.Node) node.items[place], place == 0 ? low : node.keys[place],
                    place + 1 < node.size ? node.keys[place + 1] - 1 : high, false, leaves);
            assertTrue(depth == 0 || depth == below);
            depth = below;
        }
        return depth + 1;
    }

    private static void same(TreeMap<Long, Integer> expected, OrderedMap<Long, Integer> map, OrderedSet<Long> set) {
        check(tree(map));
        check(tree(set));
        assertEquals(all(expected.entrySet()), all(map.entrySet()));
        assertEquals(all(expected.descendingMap().entrySet()), all(map.descendingMap().entrySet()));
        assertEquals(all(expected.entrySet()), all(() -> map.pairs(Map::entry)));
        assertEquals(all(expected.keySet()), all(map.keySet()));
        assertEquals(all(expected.descendingKeySet()), all(map.descendingKeySet()));
        assertEquals(all(expected.values()), all(map.values()));
        assertEquals(all(expected.keySet()), all(set));
        assertEquals(all(expected.descendingKeySet()), all(set::descendingIterator));
        assertEquals(expected.firstEntry(), map.firstEntry());
        assertEquals(expected.lastEntry(), map.lastEntry());
        assertEquals(expected.size(), set.size());
    }

    @Test void theSameAsJavasForRandomSteps() {
        var random = new Random(21);
        for (int round = 0; round < 600; round++) {
            boolean unsigned = (round & 1) == 1;
            var map = new OrderedMap<Long, Integer>(unsigned, KeyKind.LONG);
            var set = new OrderedSet<Long>(unsigned, KeyKind.LONG);
            var expected = tree(unsigned);
            int kind = round / 2 % 4, steps = 1 + random.nextInt(round % 23 == 0 ? 5000 : 600);
            for (int step = 0; step < steps; step++) {
                // Mostly inserts in the first half and removals in the second: the tree grows and shrinks again.
                boolean removing = random.nextInt(8) < (step < steps / 2 ? 1 : 6);
                long key = key(random, kind);
                if (removing) {
                    if (kind == 3 && !expected.isEmpty()) {
                        Long near = expected.ceilingKey(key);
                        key = near == null ? expected.firstKey() : near;
                    }
                    assertEquals(expected.containsKey(key), set.remove(key));
                    assertEquals(expected.remove(key), map.remove(key));
                } else {
                    assertEquals(!expected.containsKey(key), set.add(key));
                    assertEquals(expected.put(key, step), map.put(key, (Integer) step));
                }
                key = key(random, kind);
                assertEquals(expected.get(key), map.get(key));
                assertEquals(expected.containsKey(key), set.contains(key));
                assertEquals(expected.size(), map.size());
                if (random.nextInt(100) == 0) parts(random, kind, expected, map, set);
                if (random.nextInt(40) == 0) {
                    assertEquals(expected.isEmpty() ? null : expected.firstKey(), set.pollFirst());
                    assertEquals(expected.pollFirstEntry(), map.pollFirstEntry());
                    assertEquals(expected.isEmpty() ? null : expected.lastKey(), set.pollLast());
                    assertEquals(expected.pollLastEntry(), map.pollLastEntry());
                }
                if (random.nextInt(2000) == 0) {
                    map.clear();
                    set.clear();
                    expected.clear();
                }
                if (step % 500 == 0) check(tree(map));
            }
            same(expected, map, set);
            var copy = map.fresh();
            copy.putAll(map);
            var other = set.fresh();
            other.addAll(set);
            assertTrue(other.containsAll(set) && set.containsAll(other));
            same(expected, copy, other);
        }
    }

    /** A part between two keys: gone through in both orders, with removals and new values on the way. */
    private static void parts(Random random, int kind, TreeMap<Long, Integer> expected, OrderedMap<Long, Integer> map, OrderedSet<Long> set) {
        long a = key(random, kind), b = key(random, kind);
        if (expected.comparator().compare(a, b) > 0) {
            long swapped = a;
            a = b;
            b = swapped;
        }
        boolean from = random.nextBoolean(), to = random.nextBoolean();
        NavigableMap<Long, Integer> wanted;
        OrderedMap<Long, Integer>.Part part;
        OrderedSet<Long>.Part elements;
        switch (random.nextInt(4)) {
            case 0:
                wanted = expected.headMap(b, to);
                part = map.headMap(b, to);
                elements = set.headSet(b, to);
                break;
            case 1:
                wanted = expected.tailMap(a, from);
                part = map.tailMap(a, from);
                elements = set.tailSet(a, from);
                break;
            case 2:
                wanted = expected;
                part = map.whole();
                elements = set.whole();
                break;
            default:
                wanted = expected.subMap(a, from, b, to);
                part = map.subMap(a, from, b, to);
                elements = set.subSet(a, from, b, to);
        }
        assertEquals(wanted.size(), part.size());
        assertEquals(wanted.isEmpty(), part.isEmpty());
        assertEquals(wanted.size(), elements.size());
        assertEquals(all(wanted.descendingMap().values()), all(part.descendingMap().values()));
        assertEquals(all(wanted.descendingKeySet()), all(elements::descendingIterator));
        int one = 1 + random.nextInt(4);
        boolean descending = random.nextBoolean();
        var wantedEntries = (descending ? wanted.descendingMap() : wanted).entrySet().iterator();
        var entries = (descending ? part.descendingMap() : part).entrySet().iterator();
        var keys = descending ? elements.descendingIterator() : elements.iterator();
        while (wantedEntries.hasNext()) {
            var wantedEntry = wantedEntries.next();
            var entry = entries.next();
            assertEquals(wantedEntry, entry);
            assertEquals(wantedEntry.getKey(), keys.next());
            if (random.nextInt(4) < one) {
                Long key = wantedEntry.getKey();
                Integer value = wantedEntry.getValue();
                wantedEntries.remove();
                entries.remove();
                keys.remove();
                assertEquals(key, entry.getKey());
                assertEquals(value, entry.getValue());
            } else {
                assertEquals(wantedEntry.setValue(-7), entry.setValue(-7));
            }
        }
        assertTrue(!entries.hasNext() && !keys.hasNext());
        same(expected, map, set);
    }

    /** Three levels or more, and back to one: inner nodes are divided, joined and taken out. */
    @Test void aDeepTreeGrowsAndShrinks() {
        var random = new Random(4);
        for (int way = 0; way < 3; way++) {
            var map = new OrderedMap<Long, Integer>(false, KeyKind.LONG);
            var expected = tree(false);
            for (int index = 0; index < 250_000; index++) {
                long key = random.nextLong();
                assertEquals(expected.put(key, index), map.put(key, (Integer) index));
            }
            assertTrue(check(tree(map)) >= 3);
            same(expected, map);
            var keys = new ArrayList<Long>(expected.keySet());
            if (way == 1) java.util.Collections.reverse(keys);
            if (way == 2) java.util.Collections.shuffle(keys, random);
            int removed = 0;
            for (long key : keys) {
                assertEquals(expected.remove(key), map.remove(key));
                if (++removed % 25_000 == 0) same(expected, map);
            }
            assertEquals(1, check(tree(map)));
        }
    }

    private static void same(TreeMap<Long, Integer> expected, OrderedMap<Long, Integer> map) {
        check(tree(map));
        assertEquals(all(expected.entrySet()), all(map.entrySet()));
        assertEquals(all(expected.descendingKeySet()), all(map.descendingKeySet()));
    }

    @Test void ascendingKeysFillTheLeaves() {
        for (boolean backwards : new boolean[] {false, true}) {
            var set = new OrderedSet<Integer>(false, KeyKind.INT);
            for (int key = 0; key < 300_000; key++) assertTrue(set.add(backwards ? -key : key));
            check(tree(set));
            int leaves = 0;
            for (var leaf = tree(set).first; leaf != null; leaf = leaf.next) leaves++;
            if (!backwards) assertTrue(leaves < 300_000 / (KeyTree.FULL - 2), "leaves: " + leaves);
            for (int key = 0; key < 300_000; key++) assertEquals(backwards ? key - 299_999 : key, set.pollFirst());
            assertNull(set.pollFirst());
            assertEquals(1, check(tree(set)));
        }
    }

    @Test void anEntryStaysWithItsKey() {
        var map = new OrderedMap<Integer, String>(false, KeyKind.INT);
        for (int key = 0; key < 1000; key += 10) map.put(key, "old");
        var held = new HashMap<Integer, Map.Entry<Integer, String>>();
        for (var entry : map.entrySet()) held.put(entry.getKey(), entry);
        for (int key = 0; key < 1000; key++) if (key % 10 != 0) map.put(key, "more");
        for (var entry : held.values()) entry.setValue("new " + entry.getKey());
        for (int key = 0; key < 1000; key += 10) assertEquals("new " + key, map.get(key));
        for (int key = 0; key < 1000; key++) if (key != 500) map.remove(key);
        held.get(500).setValue("last");
        assertEquals(Map.of(500, "last"), map);
        assertEquals("new 490", held.get(490).getValue());
        held.get(490).setValue("gone");
        assertEquals(1, map.size());
        map.clear();
        assertEquals("last", held.get(500).getValue());
        held.get(500).setValue("gone");
        assertTrue(map.isEmpty());
    }

    @Test void charsAndBytesInTheirOrder() {
        var chars = new OrderedMap<Character, String>(true, KeyKind.CHAR);
        chars.put((char) 65535, "last");
        chars.put(Character.valueOf('a'), "a");
        assertEquals("{a=a, \uffff=last}", chars.toString());
        assertEquals("a", chars.get(Character.valueOf('a')));
        var bytes = new OrderedSet<Byte>(true, KeyKind.BYTE);
        for (int value = -128; value < 128; value++) bytes.add((byte) value);
        assertEquals((byte) 0, bytes.first());
        assertEquals((byte) -1, bytes.last());
        assertEquals(List.of((byte) 127, (byte) -128, (byte) -127), all(bytes.subSet((byte) 126, false, (byte) -126, false)));
        var ints = new OrderedSet<Integer>(true, KeyKind.INT);
        for (int value : new int[] {-1, 0, Integer.MIN_VALUE, Integer.MAX_VALUE}) ints.add(value);
        assertEquals(List.of(0, Integer.MAX_VALUE, Integer.MIN_VALUE, -1), all(ints));
    }

    @Test void aChangeWhileGoingThroughIsFound() {
        var set = new OrderedSet<Integer>(false, KeyKind.INT);
        assertThrows(NoSuchElementException.class, () -> set.iterator().next());
        assertThrows(NoSuchElementException.class, set::first);
        set.add(1);
        set.add(2);
        var walk = set.iterator();
        walk.next();
        set.add(3);
        assertThrows(ConcurrentModificationException.class, walk::next);
        assertThrows(IllegalStateException.class, () -> set.iterator().remove());
    }
}
