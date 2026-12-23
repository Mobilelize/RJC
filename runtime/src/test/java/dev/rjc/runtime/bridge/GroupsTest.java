package dev.rjc.runtime.bridge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Groups by key on Java objects; the SparkGroups example does the same natively. */
class GroupsTest {
    record Thing(int number) {}

    private static SharedStore<Thing, SharedArray<Thing>> store(int count) {
        var store = SharedStore.rows(Thing.class, 3000);
        for (int index = 0; index < count; index++) store.spawn(new Thing(index));
        return store;
    }

    /** Keys from the numbers: number % 3, written by hand as a native method would. */
    private static SharedArray<Integer> keys(SharedStore<Thing, SharedArray<Thing>> store) {
        SharedArray<Integer> keys = SharedArray.of(int.class, store.capacity());
        for (int row = 0; row < store.size(); row++) keys.set(row, store.get(store.idAt(row)).number() % 3);
        return keys;
    }

    private static List<Integer> rowsOf(Groups<?> groups, int key) {
        var rows = new ArrayList<Integer>();
        groups.forEachRow(key, rows::add);
        return rows;
    }

    @Test
    void rowsAreGroupedAndAscendInEachGroup() {
        try (var store = store(2500); var keys = keys(store); var all = Selection.all(store); var groups = Groups.byKey(all, keys, 4)) {
            assertEquals(2500, groups.count());
            assertEquals(List.of(834, 833, 833, 0), List.of(groups.size(0), groups.size(1), groups.size(2), groups.size(3)));
            for (int key = 0; key < 3; key++) {
                List<Integer> rows = rowsOf(groups, key);
                for (int index = 0; index < rows.size(); index++) {
                    assertEquals(key, rows.get(index) % 3);
                    if (index > 0) assertTrue(rows.get(index) > rows.get(index - 1));
                }
            }
            // The views a native method reads: rows group after group, starts with keyCount + 1 elements.
            assertEquals(5, groups.starts().length());
            assertEquals(List.of(0, 834, 1667, 2500, 2500),
                    List.of(groups.starts().get(0), groups.starts().get(1), groups.starts().get(2), groups.starts().get(3), groups.starts().get(4)));
            assertEquals(1, groups.rows().get(834));
            assertThrows(IndexOutOfBoundsException.class, () -> groups.size(4));
        }
    }

    @Test
    void onlyTheSelectedRowsInTheirOrder() {
        try (var store = store(100); var keys = keys(store);
             var some = Selection.matching(store, thing -> thing.number() % 10 == 0);
             var bits = some.toBits();
             var groups = Groups.byKey(some, keys, 3);
             var fromBits = Groups.byKey(bits, keys, 3)) {
            assertEquals(List.of(0, 30, 60, 90), rowsOf(groups, 0));
            assertEquals(List.of(10, 40, 70), rowsOf(groups, 1));
            assertEquals(List.of(20, 50, 80), rowsOf(groups, 2));
            for (int key = 0; key < 3; key++) assertEquals(rowsOf(groups, key), rowsOf(fromBits, key));
        }
    }

    @Test
    void wrongKeysAndStaleGroupsAreRefused() {
        try (var store = store(10); var keys = keys(store); var all = Selection.all(store)) {
            assertThrows(IllegalArgumentException.class, () -> Groups.byKey(all, keys, 2));
            keys.set(4, -1);
            assertThrows(IllegalArgumentException.class, () -> Groups.byKey(all, keys, 3));
            assertThrows(IllegalArgumentException.class, () -> Groups.byKey(all, keys, 0));
            try (SharedArray<Integer> few = SharedArray.of(int.class, 5)) {
                assertThrows(IllegalArgumentException.class, () -> Groups.byKey(all, few, 3));
            }
            keys.set(4, 1);
            var groups = Groups.byKey(all, keys, 3);
            store.set(store.idAt(0), new Thing(77));
            assertTrue(groups.isCurrent());
            store.destroy(store.idAt(0));
            assertFalse(groups.isCurrent());
            assertThrows(IllegalStateException.class, groups::rows);
            assertThrows(IllegalStateException.class, () -> Groups.byKey(all, keys, 3));
            groups.close();
        }
    }
}
