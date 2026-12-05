import dev.rjc.runtime.RjcOwnedBuffer;

public final class UseAfterMove {
    public static void main(String[] args) {
        try (RjcOwnedBuffer owner = new RjcOwnedBuffer(4)) {
            try (RjcOwnedBuffer moved = owner.move()) {
                owner.readInt(0);
            }
        }
    }
}
