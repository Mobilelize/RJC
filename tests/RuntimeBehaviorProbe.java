import java.util.concurrent.atomic.AtomicBoolean;
import dev.rjc.runtime.RjcBuffer;

public final class RuntimeBehaviorProbe {
    public static void main(String[] args) throws Exception {
        RjcBuffer confined = new RjcBuffer(4);
        AtomicBoolean crossThreadRejected = new AtomicBoolean();
        Thread worker = new Thread(() -> {
            try {
                confined.readInt(0);
            } catch (RuntimeException expected) {
                crossThreadRejected.set(true);
            }
        });
        worker.start();
        worker.join();
        if (!crossThreadRejected.get()) {
            throw new AssertionError("confined segment allowed access from another thread");
        }

        RjcBuffer bounds = new RjcBuffer(4);
        try {
            bounds.readInt(4);
            throw new AssertionError("out-of-bounds access was accepted");
        } catch (IndexOutOfBoundsException expected) {
            bounds.closeIfOpen();
        }

        RjcBuffer exceptional = new RjcBuffer(4);
        try {
            try {
                throw new IllegalArgumentException("exceptional exit");
            } finally {
                exceptional.closeIfOpen();
            }
        } catch (IllegalArgumentException expected) {
            if (!exceptional.isClosed()) {
                throw new AssertionError("finally did not close native payload");
            }
        }

        Class<?> generated = Class.forName(args[0]);
        generated.getMethod("main", String[].class).invoke(null, (Object) new String[0]);
    }
}
