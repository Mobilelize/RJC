package dev.rjc.runtime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

final class RjcBufferTest {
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
