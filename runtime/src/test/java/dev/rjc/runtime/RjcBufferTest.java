package dev.rjc.runtime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

final class RjcBufferTest {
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
    void arenaCloseInvalidatesBorrowedSegment() {
        RjcBuffer buffer = new RjcBuffer(4);
        RjcBuffer.View view = buffer.borrow(false);
        buffer.close();
        assertThrows(IllegalStateException.class, () -> view.readInt(0));
        view.close();
    }
}
