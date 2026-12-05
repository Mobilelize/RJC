package dev.rjc.runtime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

final class RjcBufferTest {
    @Test
    void nestedViewsSuspendParentAndEnforceSharedExclusiveRules() {
        try (RjcBuffer buffer = new RjcBuffer(4); var parent = buffer.borrow(true)) {
            var first = parent.borrow(false);
            var second = parent.borrow(false);
            assertThrows(IllegalStateException.class, () -> parent.readInt(0));
            assertThrows(IllegalStateException.class, parent::close);
            assertThrows(IllegalStateException.class, () -> parent.borrow(true));
            assertThrows(IllegalStateException.class, () -> first.writeInt(0, 1));
            first.close();
            assertThrows(IllegalStateException.class, () -> parent.writeInt(0, 1));
            second.close();
            try (var child = parent.borrow(true)) {
                child.writeInt(0, 7);
                try (var grandchild = child.borrow(false)) {
                    assertEquals(7, grandchild.readInt(0));
                    assertThrows(IllegalStateException.class, () -> child.writeInt(0, 8));
                    assertThrows(IllegalStateException.class, child::close);
                }
                child.writeInt(0, 9);
            }
            assertEquals(9, parent.readInt(0));
        }
    }

    @Test
    void immutableViewCannotCreateMutableChild() {
        try (RjcBuffer buffer = new RjcBuffer(4); var parent = buffer.borrow(false)) {
            assertThrows(IllegalStateException.class, () -> parent.borrow(true));
            try (var child = parent.borrow(false)) {
                assertEquals(0, child.readInt(0));
            }
            assertEquals(0, parent.readInt(0));
        }
    }

    @Test
    void failedNestedAccessStillAllowsOrderedCleanup() {
        try (RjcBuffer buffer = new RjcBuffer(4); var parent = buffer.borrow(true)) {
            assertThrows(IndexOutOfBoundsException.class, () -> {
                try (var child = parent.borrow(true)) { child.writeInt(4, 1); }
            });
            parent.writeInt(0, 12);
            assertEquals(12, parent.readInt(0));
        }
    }

    @Test
    void nestedViewCannotBeCreatedOrClosedFromAnotherThread() throws Exception {
        try (RjcBuffer buffer = new RjcBuffer(4); var parent = buffer.borrow(true); var child = parent.borrow(false)) {
            var creationFailure = new java.util.concurrent.atomic.AtomicReference<Throwable>();
            var closeFailure = new java.util.concurrent.atomic.AtomicReference<Throwable>();
            Thread worker = new Thread(() -> {
                try { parent.borrow(false); } catch (Throwable error) { creationFailure.set(error); }
                try { child.close(); } catch (Throwable error) { closeFailure.set(error); }
            });
            worker.start();
            worker.join();
            assertTrue(creationFailure.get() instanceof WrongThreadException);
            assertTrue(closeFailure.get() instanceof WrongThreadException);
            assertEquals(0, child.readInt(0));
        }
    }
    @Test
    void exceptionalBorrowedAccessStillAllowsOwnerCleanup() {
        RjcBuffer buffer = new RjcBuffer(4);
        try {
            assertThrows(IndexOutOfBoundsException.class, () -> {
                try (RjcBuffer.View view = buffer.borrow(true)) {
                    view.writeInt(4, 7);
                }
            });
            buffer.writeInt(0, 9);
            assertEquals(9, buffer.readInt(0));
        } finally {
            buffer.close();
        }
        assertTrue(buffer.isClosed());
    }

    @Test
    void closedViewCannotAccessReborrowedBuffer() {
        try (RjcBuffer buffer = new RjcBuffer(4)) {
            RjcBuffer.View oldView = buffer.borrow(true);
            oldView.close();
            try (RjcBuffer.View replacement = buffer.borrow(true)) {
                replacement.writeInt(0, 11);
                assertThrows(IllegalStateException.class, () -> oldView.readInt(0));
                assertThrows(IllegalStateException.class, () -> oldView.writeInt(0, 12));
                assertEquals(11, replacement.readInt(0));
            }
        }
    }
    @Test
    void wrongThreadCannotCreateOrCloseBorrow() throws Exception {
        try (RjcBuffer buffer = new RjcBuffer(4); RjcBuffer.View view = buffer.borrow(false)) {
            var borrowFailure = new java.util.concurrent.atomic.AtomicReference<Throwable>();
            var closeFailure = new java.util.concurrent.atomic.AtomicReference<Throwable>();
            Thread worker = new Thread(() -> {
                try { buffer.borrow(false); } catch (Throwable error) { borrowFailure.set(error); }
                try { view.close(); } catch (Throwable error) { closeFailure.set(error); }
            });
            worker.start();
            worker.join();
            assertTrue(borrowFailure.get() instanceof WrongThreadException);
            assertTrue(closeFailure.get() instanceof WrongThreadException);
            assertEquals(0, view.readInt(0));
        }
    }
    @Test
    void wrongThreadCloseDoesNotPreventOwnerCleanup() throws Exception {
        RjcBuffer buffer = new RjcBuffer(4);
        var failure = new java.util.concurrent.atomic.AtomicReference<Throwable>();
        Thread worker = new Thread(() -> {
            try { buffer.close(); } catch (Throwable error) { failure.set(error); }
        });
        try {
            worker.start();
            worker.join();
            assertTrue(failure.get() instanceof WrongThreadException);
            assertFalse(buffer.isClosed());
            buffer.writeInt(0, 42);
            assertEquals(42, buffer.readInt(0));
        } finally {
            buffer.close();
        }
        assertTrue(buffer.isClosed());
        buffer.close();
    }
    @Test
    void readsAndWritesWithinBounds() {
        try (RjcBuffer buffer = new RjcBuffer(8)) {
            buffer.writeInt(4, 71);
            assertEquals(71, buffer.readInt(4));
        }
    }

    @Test
    void rejectsOutOfBoundsAccess() {
        try (RjcBuffer buffer = new RjcBuffer(4)) {
            assertThrows(IndexOutOfBoundsException.class, () -> buffer.readInt(4));
        }
    }

    @Test
    void ownerCannotCloseWhileViewIsActive() {
        RjcBuffer buffer = new RjcBuffer(4);
        RjcBuffer.View view = buffer.borrow(false);
        assertThrows(IllegalStateException.class, buffer::close);
        assertFalse(buffer.isClosed());
        view.close();
        buffer.close();
        assertThrows(IllegalStateException.class, () -> view.readInt(0));
        view.close();
    }
    @Test
    void runtimeEnforcesSharedAndExclusiveBorrowRules() {
        try (RjcBuffer buffer = new RjcBuffer(4)) {
            var a = buffer.borrow(false);
            var b = buffer.borrow(false);
            assertThrows(IllegalStateException.class, () -> buffer.borrow(true));
            assertThrows(IllegalStateException.class, () -> buffer.writeInt(0, 7));
            assertThrows(IllegalStateException.class, () -> a.writeInt(0, 7));
            a.close();
            a.close();
            assertThrows(IllegalStateException.class, () -> buffer.borrow(true));
            b.close();
            try (var exclusive = buffer.borrow(true)) {
                exclusive.writeInt(0, 7);
                assertEquals(7, exclusive.readInt(0));
                assertThrows(IllegalStateException.class, () -> buffer.borrow(false));
                assertThrows(IllegalStateException.class, () -> buffer.readInt(0));
            }
            assertEquals(7, buffer.readInt(0));
        }
    }
}
