package dev.rjc.runtime;

import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

final class RjcOwnedBufferTest {
    @Test void moveInvalidatesEveryAliasAndPreservesPayload() {
        try (var original = new RjcOwnedBuffer(4)) {
            var alias = original;
            original.writeInt(0, 42);
            try (var moved = original.move()) {
                assertThrows(IllegalStateException.class, () -> alias.readInt(0));
                assertThrows(IllegalStateException.class, alias::move);
                assertEquals(42, moved.readInt(0));
            }
        }
    }

    @Test void liveViewsBlockMoveAndCleanupUntilClosed() {
        try (var owner = new RjcOwnedBuffer(4)) {
            try (var first = owner.borrow(false); var second = owner.borrow(false)) {
                assertThrows(IllegalStateException.class, owner::move);
                assertThrows(IllegalStateException.class, owner::close);
                assertThrows(IllegalStateException.class, () -> owner.borrow(true));
                assertThrows(IllegalStateException.class, () -> first.writeInt(0, 1));
            }
            try (var exclusive = owner.borrow(true)) { exclusive.writeInt(0, 9); }
            try (var moved = owner.move()) { assertEquals(9, moved.readInt(0)); }
        }
    }

    @Test void exceptionalExitClosesViewBeforeOwner() {
        var owner = new RjcOwnedBuffer(4);
        assertThrows(IndexOutOfBoundsException.class, () -> {
            try (owner; var view = owner.borrow(true)) { view.writeInt(4, 1); }
        });
        assertThrows(IllegalStateException.class, () -> owner.readInt(0));
        assertDoesNotThrow(owner::close);
    }

    @Test void wrongThreadCannotMoveBorrowOrCloseAndOwnerCanRecover() throws Exception {
        try (var owner = new RjcOwnedBuffer(4); var view = owner.borrow(false)) {
            var failure = new AtomicReference<Throwable>();
            Thread thread = new Thread(() -> {
                try { owner.move(); failure.set(new AssertionError("move succeeded")); }
                catch (WrongThreadException expected) {
                    try { view.close(); failure.set(new AssertionError("close succeeded")); }
                    catch (WrongThreadException alsoExpected) { }
                } catch (Throwable other) { failure.set(other); }
            });
            thread.start();
            thread.join();
            assertNull(failure.get());
            assertEquals(0, view.readInt(0));
        }
    }
}
