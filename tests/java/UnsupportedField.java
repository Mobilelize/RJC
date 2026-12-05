import dev.rjc.runtime.RjcOwnedBuffer;

public final class UnsupportedField {
    static final int SIZE = 4;
    public static void main(String[] args) {
        try (RjcOwnedBuffer owner = new RjcOwnedBuffer(SIZE)) {
            owner.readInt(0);
        }
    }
}
