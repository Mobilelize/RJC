package dev.rjc.runtime;

import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

final class RjcOwnedBufferTest {
    @Test void consumingReadClosesOnSuccessAndBoundsFailure() {
        try (var owner = new RjcOwnedBuffer(4)) {
            owner.writeInt(0, 9);
            assertEquals(9, RjcOwnedBuffer.readIntAndClose(owner, 0));
            assertThrows(IllegalStateException.class, () -> owner.readInt(0));
        }
        try (var owner = new RjcOwnedBuffer(4)) {
            assertThrows(IndexOutOfBoundsException.class, () -> RjcOwnedBuffer.readIntAndClose(owner, 4));
            assertThrows(IllegalStateException.class, () -> owner.readInt(0));
        }
    }

    @Test void consumingReadPreservesOwnerWhenEntryPreconditionsFail() throws Exception {
        try (var owner = new RjcOwnedBuffer(4)) {
            try (var view = owner.borrow(false)) {
                assertThrows(IllegalStateException.class, () -> RjcOwnedBuffer.readIntAndClose(owner, 0));
                assertEquals(0, view.readInt(0));
            }
            var failure = new AtomicReference<Throwable>();
            Thread worker = new Thread(() -> {
                try { RjcOwnedBuffer.readIntAndClose(owner, 0); }
                catch (Throwable error) { failure.set(error); }
            });
            worker.start();
            worker.join();
            assertInstanceOf(WrongThreadException.class, failure.get());
            assertEquals(0, RjcOwnedBuffer.readIntAndClose(owner, 0));
        }
    }
    @Test void nestedViewsSuspendParentAndBlockMoveUntilAllClose() {
        try (var owner = new RjcOwnedBuffer(4); var parent = owner.borrow(true)) {
            try (var first = parent.borrow(false); var second = parent.borrow(false)) {
                assertEquals(0, first.readInt(0));
                assertThrows(IllegalStateException.class, () -> parent.writeInt(0, 1));
                assertThrows(IllegalStateException.class, parent::close);
                assertThrows(IllegalStateException.class, owner::move);
                assertThrows(IllegalStateException.class, () -> first.borrow(true));
                assertThrows(IllegalStateException.class, () -> parent.borrow(true));
            }
            try (var child = parent.borrow(true)) { child.writeInt(0, 17); }
            assertEquals(17, parent.readInt(0));
        }
    }

    @Test void nestedExceptionCleanupReleasesAllViewsBeforeMove() {
        try (var owner = new RjcOwnedBuffer(4)) {
            assertThrows(IndexOutOfBoundsException.class, () -> {
                try (var parent = owner.borrow(true); var child = parent.borrow(true)) {
                    child.writeInt(4, 1);
                }
            });
            try (var moved = owner.move()) { assertEquals(0, moved.readInt(0)); }
        }
    }

    @Test void wrongThreadReborrowDoesNotDamageOwnerState() throws Exception {
        try (var owner = new RjcOwnedBuffer(4); var parent = owner.borrow(true)) {
            var failure = new AtomicReference<Throwable>();
            Thread thread = new Thread(() -> {
                try { parent.borrow(false); failure.set(new AssertionError("reborrow succeeded")); }
                catch (WrongThreadException expected) { }
                catch (Throwable other) { failure.set(other); }
            });
            thread.start();
            thread.join();
            assertNull(failure.get());
            try (var child = parent.borrow(false)) { assertEquals(0, child.readInt(0)); }
        }
    }
    @Test void explicitMoveCanReinitializeAClosedJavaBinding() {
        var target = new RjcOwnedBuffer(4);
        target.close();
        try (var source = new RjcOwnedBuffer(4)) {
            source.writeInt(0, 31);
            target = source.move();
            try (var owned = target) {
                assertEquals(31, owned.readInt(0));
                assertThrows(IllegalStateException.class, () -> source.readInt(0));
            }
        }
    }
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
