package dev.rjc.runtime;

import java.util.NoSuchElementException;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RjcIntVectorTest {
    @Test void insertRemoveAndTruncatePreserveOrder() {
        try (var vector = new RjcIntVector()) {
            vector.insert(0, 2);
            vector.insert(0, 1);
            vector.insert(2, 4);
            vector.insert(2, 3);
            int[] values = new int[4];
            vector.copyInto(values, 0);
            assertArrayEquals(new int[]{1, 2, 3, 4}, values);
            assertEquals(2, vector.remove(1));
            assertEquals(4, vector.remove(2));
            assertEquals(1, vector.get(0));
            assertEquals(3, vector.get(1));
            assertThrows(IndexOutOfBoundsException.class, () -> vector.insert(3, 9));
            assertThrows(IndexOutOfBoundsException.class, () -> vector.remove(-1));
            vector.truncate(10);
            assertEquals(2, vector.size());
            vector.truncate(1);
            assertEquals(1, vector.size());
            assertThrows(IllegalArgumentException.class, () -> vector.truncate(-1));
            assertEquals(1, vector.pop());
        }
    }

    @Test void structuralChangesAreRejectedDuringASliceBorrow() {
        try (var vector = new RjcIntVector()) {
            vector.push(1);
            try (var slice = vector.borrow(0, 1, false)) {
                assertThrows(IllegalStateException.class, () -> vector.insert(0, 2));
                assertThrows(IllegalStateException.class, () -> vector.remove(0));
                assertThrows(IllegalStateException.class, () -> vector.truncate(0));
                assertEquals(1, slice.get(0));
            }
            assertEquals(1, vector.size());
        }
    }
    @Test void bulkArrayTransferHonorsOffsetsGrowthAndLogicalLength() {
        try (var vector = new RjcIntVector()) {
            vector.push(-1);
            int[] source = { 10, 20, 30, 40 };
            vector.extendFrom(source, 1, 2);
            source[1] = 99;
            assertEquals(3, vector.size());
            assertEquals(20, vector.get(1));
            int[] destination = { 7, 7, 7, 7, 7 };
            vector.copyInto(destination, 1);
            assertArrayEquals(new int[]{ 7, -1, 20, 30, 7 }, destination);
            vector.extendFrom(source, source.length, 0);
            assertEquals(3, vector.size());
        }
    }

    @Test void invalidBulkTransfersAndActiveBorrowsLeaveVectorUnchanged() {
        try (var vector = new RjcIntVector()) {
            vector.push(7);
            assertThrows(NullPointerException.class, () -> vector.extendFrom(null, 0, 0));
            assertThrows(IndexOutOfBoundsException.class, () -> vector.extendFrom(new int[2], 1, 2));
            assertThrows(IndexOutOfBoundsException.class, () -> vector.copyInto(new int[1], 1));
            assertEquals(1, vector.size());
            assertEquals(7, vector.get(0));
            try (var slice = vector.borrow(0, 1, false)) {
                assertThrows(IllegalStateException.class, () -> vector.extendFrom(new int[1], 0, 1));
                assertThrows(IllegalStateException.class, () -> vector.copyInto(new int[1], 0));
            }
            assertEquals(7, vector.get(0));
        }
    }

    @Test void largeBulkTransferRoundTripsAllIntegerBitPatterns() {
        var random = new java.util.Random(731);
        int[] source = new int[1024];
        for (int i = 0; i < source.length; i++) source[i] = random.nextInt();
        try (var vector = new RjcIntVector()) {
            vector.extendFrom(source, 0, source.length);
            int[] destination = new int[source.length];
            vector.copyInto(destination, 0);
            assertArrayEquals(source, destination);
        }
    }
    @Test void nestedSlicesSuspendTheirParentAndEnforceMutability() {
        try (var vector = new RjcIntVector()) {
            for (int i = 0; i < 4; i++) vector.push(i);
            try (var parent = vector.borrow(0, 4, true)) {
                var a = parent.borrow(1, 3, false);
                var b = parent.borrow(0, 1, false);
                assertEquals(1, a.get(0));
                assertEquals(0, b.get(0));
                assertThrows(IllegalStateException.class, () -> parent.get(0));
                assertThrows(IllegalStateException.class, parent::close);
                assertThrows(IllegalStateException.class, () -> parent.borrow(0, 1, true));
                assertThrows(IllegalStateException.class, () -> a.set(0, 10));
                assertThrows(IllegalStateException.class, () -> a.borrow(0, 1, true));
                a.close(); b.close();
                try (var child = parent.borrow(1, 3, true)) {
                    child.set(1, 19);
                    assertThrows(IndexOutOfBoundsException.class, () -> child.get(2));
                }
                assertEquals(19, parent.get(2));
            }
            assertEquals(19, vector.get(2));
        }
    }

    @Test void splitChildrenRemainDisjointAndFailedCleanupCanBeRetried() {
        try (var vector = new RjcIntVector()) {
            vector.push(1); vector.push(2);
            var split = vector.splitAtMutable(1);
            var left = split.left().borrow(0, 1, true);
            var right = split.right().borrow(0, 1, true);
            left.set(0, 7); right.set(0, 8);
            var failure = assertThrows(IllegalStateException.class, split::close);
            assertEquals(1, failure.getSuppressed().length);
            assertThrows(IllegalStateException.class, vector::close);
            right.close(); left.close();
            split.close();
            assertEquals(7, vector.get(0));
            assertEquals(8, vector.get(1));
        }
    }

    @Test void nestedSliceClosesOnExceptionalExit() {
        try (var vector = new RjcIntVector()) {
            vector.push(1);
            try (var parent = vector.borrow(0, 1, true)) {
                assertThrows(IndexOutOfBoundsException.class, () -> {
                    try (var child = parent.borrow(0, 1, true)) { child.set(1, 2); }
                });
                parent.set(0, 3);
            }
            assertEquals(3, vector.get(0));
        }
    }

    @Test void nestedSliceRejectsWrongThreadWithoutReleasingTheParent() throws Exception {
        try (var vector = new RjcIntVector()) {
            vector.push(1);
            try (var parent = vector.borrow(0, 1, true); var child = parent.borrow(0, 1, false)) {
                var access = new AtomicReference<Throwable>();
                var close = new AtomicReference<Throwable>();
                Thread worker = new Thread(() -> {
                    try { child.get(0); } catch (Throwable e) { access.set(e); }
                    try { child.close(); } catch (Throwable e) { close.set(e); }
                });
                worker.start(); worker.join();
                assertInstanceOf(WrongThreadException.class, access.get());
                assertInstanceOf(WrongThreadException.class, close.get());
                assertThrows(IllegalStateException.class, () -> parent.get(0));
                assertEquals(1, child.get(0));
            }
            assertEquals(1, vector.get(0));
        }
    }
    @Test void sharedSlicesCoexistAndBlockMutationAndGrowth() {
        try (var vector = new RjcIntVector()) {
            for (int i = 0; i < 4; i++) vector.push(i + 10);
            try (var a = vector.borrow(0, 2, false); var b = vector.borrow(1, 4, false)) {
                assertEquals(10, a.get(0));
                assertEquals(11, b.get(0));
                assertThrows(IllegalStateException.class, () -> a.set(0, 7));
                assertThrows(IndexOutOfBoundsException.class, () -> a.get(2));
                assertThrows(IllegalStateException.class, () -> vector.push(4));
                assertThrows(IllegalStateException.class, () -> vector.borrow(0, 1, true));
                assertThrows(IllegalStateException.class, vector::close);
            }
            vector.push(14);
            assertEquals(5, vector.size());
        }
    }

    @Test void mutableSliceAndSplitKeepDisjointRangesAndBlockOwner() {
        try (var vector = new RjcIntVector()) {
            for (int i = 0; i < 4; i++) vector.push(i);
            try (var view = vector.borrow(1, 3, true)) {
                view.set(0, 9);
                assertEquals(9, view.get(0));
                assertThrows(IllegalStateException.class, () -> vector.borrow(0, 1, false));
                assertThrows(IllegalStateException.class, () -> vector.get(1));
            }
            try (var split = vector.splitAtMutable(2)) {
                var left = split.left();
                var right = split.right();
                left.set(1, 11);
                right.set(0, 12);
                assertEquals(11, left.get(1));
                assertEquals(12, right.get(0));
                assertThrows(IndexOutOfBoundsException.class, () -> left.set(2, 100));
                left.close();
                assertThrows(IllegalStateException.class, () -> vector.reserve(1));
                assertThrows(IllegalStateException.class, () -> left.get(0));
            }
            assertEquals(11, vector.get(1));
            assertEquals(12, vector.get(2));
        }
    }

    @Test void emptySlicesAndInvalidRangesAreSafe() {
        try (var vector = new RjcIntVector()) {
            assertThrows(IndexOutOfBoundsException.class, () -> vector.borrow(-1, 0, false));
            assertThrows(IndexOutOfBoundsException.class, () -> vector.borrow(0, 1, false));
            assertThrows(IndexOutOfBoundsException.class, () -> vector.splitAtMutable(1));
            try (var split = vector.splitAtMutable(0)) {
                assertEquals(0, split.left().size());
                assertEquals(0, split.right().size());
                assertThrows(IndexOutOfBoundsException.class, () -> split.left().get(0));
            }
            vector.push(1);
            assertThrows(IndexOutOfBoundsException.class, () -> vector.borrow(1, 0, false));
        }
    }

    @Test void independentlyClosedSplitViewsReleaseTheVectorOnlyAfterBothClose() {
        var vector = new RjcIntVector();
        vector.push(1);
        var split = vector.splitAtMutable(0);
        split.right().close();
        assertThrows(IllegalStateException.class, vector::close);
        split.left().close();
        vector.close();
        split.close();
        split.close();
    }

    @Test void sliceCleanupSurvivesExceptionsAndWrongThreadAccess() throws Exception {
        try (var vector = new RjcIntVector()) {
            vector.push(1);
            assertThrows(IndexOutOfBoundsException.class, () -> {
                try (var slice = vector.borrow(0, 1, true)) { slice.set(1, 3); }
            });
            var slice = vector.borrow(0, 1, false);
            var failure = new AtomicReference<Throwable>();
            Thread worker = new Thread(() -> { try { slice.close(); } catch (Throwable e) { failure.set(e); } });
            worker.start(); worker.join();
            assertInstanceOf(WrongThreadException.class, failure.get());
            assertThrows(IllegalStateException.class, () -> vector.push(2));
            slice.close();
            slice.close();
            vector.push(2);
            assertEquals(2, vector.size());
        }
    }
    @Test void randomizedOperationsMatchJavaList() {
        var expected = new java.util.ArrayList<Integer>();
        var random = new java.util.Random(0x524a43);
        try (var vector = new RjcIntVector()) {
            for (int step = 0; step < 5000; step++) {
                int operation = random.nextInt(8);
                if (operation <= 1 || expected.isEmpty()) {
                    int value = random.nextInt();
                    expected.add(value);
                    vector.push(value);
                } else if (operation == 2) {
                    assertEquals(expected.remove(expected.size() - 1).intValue(), vector.pop());
                } else if (operation == 3) {
                    int index = random.nextInt(expected.size());
                    int value = random.nextInt();
                    expected.set(index, value);
                    vector.set(index, value);
                } else if (operation == 4) {
                    vector.reserve(random.nextInt(8));
                } else if (operation == 5) {
                    int index = random.nextInt(expected.size() + 1);
                    int value = random.nextInt();
                    expected.add(index, value);
                    vector.insert(index, value);
                } else if (operation == 6) {
                    int index = random.nextInt(expected.size());
                    assertEquals(expected.remove(index).intValue(), vector.remove(index));
                } else {
                    int length = random.nextInt(expected.size() + 1);
                    expected.subList(length, expected.size()).clear();
                    vector.truncate(length);
                }
                assertEquals(expected.size(), vector.size());
                if (!expected.isEmpty()) {
                    int index = random.nextInt(expected.size());
                    assertEquals(expected.get(index).intValue(), vector.get(index));
                }
            }
        }
    }

    @Test void exceptionalExitClosesStorage() {
        var vector = new RjcIntVector();
        assertThrows(IllegalStateException.class, () -> {
            try (vector) {
                vector.push(1);
                throw new IllegalStateException("body");
            }
        });
        assertThrows(IllegalStateException.class, vector::size);
    }
    @Test void benchmarkWorkloadProducesExpectedChecksum() {
        try (var vector = new RjcIntVector(256)) {
            for (int i = 0; i < 256; i++) vector.push(i);
            int sum = 0;
            for (int i = 0; i < 256; i++) sum += vector.get(i);
            assertEquals(32640, sum);
        }
    }
    @Test void growsPreservesValuesAndSupportsMutation() {
        try (var vector = new RjcIntVector()) {
            assertEquals(0, vector.size());
            assertEquals(0, vector.capacity());
            for (int i = 0; i < 1000; i++) vector.push(i * 3);
            assertEquals(1000, vector.size());
            assertTrue(vector.capacity() >= vector.size());
            for (int i = 0; i < 1000; i++) assertEquals(i * 3, vector.get(i));
            vector.set(999, -7);
            assertEquals(-7, vector.pop());
            assertEquals(999, vector.size());
        }
    }

    @Test void growthUsesMinimumFourAndDoubles() {
        try (var vector = new RjcIntVector()) {
            vector.push(0);
            assertEquals(4, vector.capacity());
            for (int i = 1; i < 5; i++) vector.push(i);
            assertEquals(8, vector.capacity());
            vector.reserve(10);
            assertEquals(16, vector.capacity());
            for (int i = 0; i < 5; i++) assertEquals(i, vector.get(i));
        }
    }

    @Test void reserveClearAndBoundsRespectLogicalLength() {
        try (var vector = new RjcIntVector(2)) {
            vector.push(3);
            vector.push(5);
            vector.reserve(10);
            assertTrue(vector.capacity() >= 12);
            assertEquals(3, vector.get(0));
            assertEquals(5, vector.get(1));
            assertThrows(IndexOutOfBoundsException.class, () -> vector.get(-1));
            assertThrows(IndexOutOfBoundsException.class, () -> vector.set(2, 1));
            assertThrows(IllegalArgumentException.class, () -> vector.reserve(-1));
            assertThrows(IllegalArgumentException.class, () -> vector.reserve(Integer.MAX_VALUE));
            assertEquals(3, vector.get(0));
            assertEquals(5, vector.get(1));
            vector.clear();
            assertThrows(IndexOutOfBoundsException.class, () -> vector.get(0));
            assertThrows(NoSuchElementException.class, vector::pop);
            vector.push(9);
            assertEquals(9, vector.pop());
        }
        assertThrows(IllegalArgumentException.class, () -> new RjcIntVector(-1));
    }

    @Test void wrongThreadCannotUseOrCloseAndOwnerCanStillClose() throws Exception {
        var vector = new RjcIntVector();
        var access = new AtomicReference<Throwable>();
        var close = new AtomicReference<Throwable>();
        try {
            vector.push(7);
            Thread worker = new Thread(() -> {
                try { vector.get(0); } catch (Throwable e) { access.set(e); }
                try { vector.close(); } catch (Throwable e) { close.set(e); }
            });
            worker.start();
            worker.join();
            assertInstanceOf(WrongThreadException.class, access.get());
            assertInstanceOf(WrongThreadException.class, close.get());
            assertEquals(7, vector.get(0));
        } finally {
            vector.close();
        }
        vector.close();
        assertThrows(IllegalStateException.class, vector::size);
        assertThrows(IllegalStateException.class, () -> vector.push(1));
    }
}
