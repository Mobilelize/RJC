import dev.rjc.runtime.bridge.NativeIntKernel;
import dev.rjc.runtime.bridge.NativeIntKernel.OwnedInts;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicReference;

public final class NativeArrayInterop {
    public static void main(String[] args) throws InterruptedException {
        try (var kernel = new NativeIntKernel(Path.of(args[0]), "sum")) {
            for (int[] input : new int[][]{{}, {4, -9, 2}, {Integer.MAX_VALUE, 1}, {Integer.MIN_VALUE, -1}}) {
                int expected = NativeKernels.sum(input);
                if (kernel.invoke(input) != expected) throw new AssertionError("copied sum");
                if (kernel.invokeBulk(input) != expected) throw new AssertionError("bulk copied sum");
                try (var owned = new OwnedInts(input.length)) {
                    owned.copyFrom(input);
                    if (kernel.invoke(owned) != expected) throw new AssertionError("native-owned sum");
                    owned.copyElementsFrom(input);
                    if (kernel.invoke(owned) != expected) throw new AssertionError("ordered reusable copy");
                }
            }
            expect(NullPointerException.class, () -> kernel.invoke((int[]) null));
            expect(NullPointerException.class, () -> kernel.invokeBulk(null));
            try (var owned = new OwnedInts(1)) {
                if (kernel.invoke(owned) != 0) throw new AssertionError("initialization");
                expect(IllegalArgumentException.class, () -> owned.copyFrom(new int[2]));
                expect(IndexOutOfBoundsException.class, () -> owned.set(1, 7));
                owned.set(0, 11);
                var badThread = new AtomicReference<Throwable>();
                var thread = new Thread(() -> {
                    try { kernel.invoke(owned); }
                    catch (Throwable failure) { badThread.set(failure); }
                });
                thread.start();
                thread.join();
                if (!(badThread.get() instanceof WrongThreadException)) throw new AssertionError("confinement", badThread.get());
                if (kernel.invoke(owned) != 11) throw new AssertionError("owner still has access");
            }
            var closed = new OwnedInts(2);
            closed.close();
            expect(IllegalStateException.class, () -> kernel.invoke(closed));
            expect(IllegalStateException.class, () -> closed.copyElementsFrom(new int[2]));
            var bufferFailure = new AtomicReference<Throwable>();
            try (var ownerBufferKernel = new NativeIntKernel(Path.of(args[0]), "sum")) {
                var confined = new Thread(() -> {
                    try (var local = new OwnedInts(1)) { ownerBufferKernel.invoke(local); }
                    catch (Throwable failure) { bufferFailure.set(failure); }
                });
                confined.start();
                confined.join();
                if (!(bufferFailure.get() instanceof WrongThreadException)) {
                    throw new AssertionError("binding confinement", bufferFailure.get());
                }
            }
        }
        var closedKernel = new NativeIntKernel(Path.of(args[0]), "sum");
        closedKernel.close();
        expect(IllegalStateException.class, () -> closedKernel.invoke(new int[]{1}));
        expect(IllegalStateException.class, () -> closedKernel.invokeBulk(new int[]{1}));
        System.out.println("FFM element-copy, bulk-copy, and native-owned array checks passed");
    }

    private static void expect(Class<? extends RuntimeException> type, Runnable action) {
        try {
            action.run();
        } catch (RuntimeException failure) {
            if (type.isInstance(failure)) return;
            throw failure;
        }
        throw new AssertionError("expected " + type.getSimpleName());
    }
}
