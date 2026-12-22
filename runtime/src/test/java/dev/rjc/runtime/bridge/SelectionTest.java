package dev.rjc.runtime.bridge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Selections of rows on Java objects; the SparkSelections example does the same natively. */
class SelectionTest {
    record Thing(int number) {}

    private static SharedStore<Thing, SharedArray<Thing>> store(int count) {
        var store = SharedStore.rows(Thing.class, 200);
        for (int index = 0; index < count; index++) store.spawn(new Thing(index));
        return store;
    }

    private static List<Integer> rowsOf(Selection<?> selection) {
        var rows = new ArrayList<Integer>();
        selection.forEachRow(rows::add);
        return rows;
    }

    @Test
    void theThreeKindsSelectTheSameRows() {
        try (var store = store(130)) {
            var expected = new ArrayList<Integer>();
            for (int row = 0; row < 130; row += 7) expected.add(row);
            try (var found = Selection.matching(store, thing -> thing.number() % 7 == 0);
                 var bits = found.toBits();
                 var rows = bits.toRows()) {
                assertEquals(Selection.Kind.ROWS, found.kind());
                assertEquals(Selection.Kind.BITS, bits.kind());
                assertEquals(expected, rowsOf(found));
                assertEquals(expected, rowsOf(bits));
                assertEquals(expected, rowsOf(rows));
                assertEquals(expected.size(), bits.count());
                assertEquals(found.ids(), bits.ids());
                // Bit 63 of the first word, and the last word, which has only two rows.
                assertEquals(3, bits.bits().length());
                assertThrows(IllegalStateException.class, bits::rows);
                assertThrows(IllegalStateException.class, found::bits);
            }
            try (var range = Selection.range(store, 60, 70); var all = Selection.all(store)) {
                assertEquals(List.of(60, 61, 62, 63, 64, 65, 66, 67, 68, 69), rowsOf(range));
                assertEquals(130, all.count());
                assertEquals(rowsOf(all), rowsOf(all.toBits()));
            }
            assertThrows(IndexOutOfBoundsException.class, () -> Selection.range(store, 5, 131));
        }
    }

    @Test
    void rowsAndBitsAreCheckedWhenMade() {
        try (var store = store(70); SharedArray<Integer> rows = SharedArray.of(int.class, 4); SharedArray<Long> bits = SharedArray.of(long.class, 2)) {
            rows.set(0, 1);
            rows.set(1, 5);
            rows.set(2, 5);
            rows.set(3, 70);
            // Two rows are fine; a row twice and a row past the end are not, and the array is held again.
            try (var two = Selection.rows(store, rows, 2)) {
                assertEquals(List.of(1, 5), rowsOf(two));
                // Read through a view: nobody writes the rows meanwhile.
                assertThrows(RuntimeException.class, () -> rows.set(0, 2));
            }
            rows.set(0, 1);
            assertThrows(IllegalArgumentException.class, () -> Selection.rows(store, rows, 3));
            rows.set(2, 6);
            assertThrows(IndexOutOfBoundsException.class, () -> Selection.rows(store, rows, 4));
            assertThrows(IllegalArgumentException.class, () -> Selection.rows(store, rows, 5));
            rows.set(3, 69);
            try (var four = Selection.rows(store, rows, 4)) {
                assertEquals(4, four.count());
            }
            // Bit 70 is past the 70 rows.
            bits.set(0, 1L | 1L << 63);
            bits.set(1, 1L << 6);
            assertThrows(IllegalArgumentException.class, () -> Selection.bits(store, bits));
            bits.set(1, 1L << 5);
            try (var three = Selection.bits(store, bits)) {
                assertEquals(List.of(0, 63, 69), rowsOf(three));
            }
            try (SharedArray<Long> short_ = SharedArray.of(long.class, 1)) {
                assertThrows(IllegalArgumentException.class, () -> Selection.bits(store, short_));
            }
        }
    }

    @Test
    void madeAndUsedWhileTheStoreIsViewed() {
        try (var store = store(10); SharedArray<Integer> rows = SharedArray.of(int.class, 10)) {
            try (var view = store.view()) {
                rows.set(0, 2);
                rows.set(1, 9);
                try (var two = Selection.rows(store, rows, 2); var all = Selection.all(store)) {
                    assertEquals(List.of(2, 9), rowsOf(two));
                    assertEquals(10, all.count());
                    assertEquals(new Thing(9), view.rows().get(two.rows().get(1)));
                }
            }
        }
    }

    @Test
    void addingOrRemovingMakesItStaleButChangingDoesNot() {
        try (var store = store(20)) {
            var selection = Selection.matching(store, thing -> thing.number() < 5);
            store.set(store.idAt(2), new Thing(100));
            store.scan(all -> all.set(3, new Thing(200)));
            // What was found, not asked again.
            assertEquals(List.of(0, 1, 2, 3, 4), rowsOf(selection));
            assertTrue(selection.isCurrent());
            store.spawn(new Thing(21));
            assertFalse(selection.isCurrent());
            assertThrows(IllegalStateException.class, selection::count);
            assertThrows(IllegalStateException.class, selection::rows);
            assertThrows(IllegalStateException.class, () -> selection.forEachRow(row -> {}));
            selection.close();

            var again = Selection.all(store);
            store.destroy(store.idAt(0));
            assertThrows(IllegalStateException.class, again::count);
            again.close();

            SharedArray<Integer> rows = SharedArray.of(int.class, 1);
            var later = Selection.all(store);
            rows.set(0, 3);
            store.destroyRows(rows, 1);
            assertThrows(IllegalStateException.class, later::from);
            // No rows destroyed: no change.
            var kept = Selection.all(store);
            store.destroyRows(rows, 0);
            assertEquals(19, kept.count());
            rows.close();
            assertThrows(IllegalStateException.class, () -> {
                store.close();
                kept.count();
            });
        }
    }
}
