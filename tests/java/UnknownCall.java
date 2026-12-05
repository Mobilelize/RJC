import dev.rjc.runtime.RjcConsole;
import dev.rjc.runtime.RjcOwnedBuffer;

public final class UnknownCall {
    public static void main(String[] args) {
        try (RjcOwnedBuffer owner = new RjcOwnedBuffer(4)) {
            RjcConsole.printInt(System.identityHashCode(owner));
        }
    }
}
