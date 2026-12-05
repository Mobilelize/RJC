import dev.rjc.runtime.RjcOwnedBuffer;

public final class UseAfterClose {
    public static void main(String[] args) {
        try (RjcOwnedBuffer owner = new RjcOwnedBuffer(4)) {
            owner.close();
            owner.readInt(0);
        }
    }
}
