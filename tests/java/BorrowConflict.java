import dev.rjc.runtime.RjcOwnedBuffer;

public final class BorrowConflict {
    public static void main(String[] args) {
        try (RjcOwnedBuffer owner = new RjcOwnedBuffer(4)) {
            try (RjcOwnedBuffer.View view = owner.borrow(false)) {
                owner.writeInt(0, 9);
            }
        }
    }
}
