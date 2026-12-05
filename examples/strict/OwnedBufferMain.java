import dev.rjc.runtime.RjcConsole;
import dev.rjc.runtime.RjcOwnedBuffer;

public final class OwnedBufferMain {
    public static void main(String[] args) {
        try (RjcOwnedBuffer owner = new RjcOwnedBuffer(4)) {
            owner.writeInt(0, 42);
            try (RjcOwnedBuffer.View view = owner.borrow(false)) {
                int result = view.readInt(0);
                RjcConsole.printInt(result);
            }
        }
    }
}
