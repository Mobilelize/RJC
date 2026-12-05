import java.util.concurrent.atomic.AtomicBoolean;
import java.nio.charset.StandardCharsets;
import dev.rjc.runtime.RjcBuffer;

public final class RuntimeBehaviorProbe {
    public static void main(String[] args) throws Exception {
        RjcBuffer confined = new RjcBuffer(4);
        AtomicBoolean crossThreadRejected = new AtomicBoolean();
        Thread worker = new Thread(() -> {
            try {
                confined.readInt(0);
            } catch (WrongThreadException expected) {
                crossThreadRejected.set(true);
            }
        });
        try {
            worker.start();
            worker.join();
            if (!crossThreadRejected.get()) {
                throw new AssertionError("confined segment allowed access from another thread");
            }
        } finally {
            confined.close();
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

        byte[] classBytes;
        try (var input = RuntimeBehaviorProbe.class.getResourceAsStream("/" + args[0] + ".class")) {
            if (input == null) throw new AssertionError("generated class bytes not found");
            classBytes = input.readAllBytes();
        }
        byte[] original = (args[0] + ".java").getBytes(StandardCharsets.UTF_8);
        byte[] replacement = (args[0] + ".javA").getBytes(StandardCharsets.UTF_8);
        int replacements = 0;
        for (int i = 0; i <= classBytes.length - original.length; i++) {
            boolean matches = true;
            for (int j = 0; j < original.length; j++) {
                if (classBytes[i + j] != original[j]) { matches = false; break; }
            }
            if (matches) {
                System.arraycopy(replacement, 0, classBytes, i, replacement.length);
                replacements++;
                i += original.length - 1;
            }
        }
        if (replacements != 1) throw new AssertionError("expected one source-file entry");
        class TransformLoader extends ClassLoader {
            Class<?> defineTransformed(String name, byte[] bytes) {
                return defineClass(name, bytes, 0, bytes.length);
            }
        }
        Class<?> transformed = new TransformLoader().defineTransformed(args[0], classBytes);
        if (transformed == generated) throw new AssertionError("expected a separate class definition");
        transformed.getMethod("main", String[].class).invoke(null, (Object) new String[0]);
    }
}
