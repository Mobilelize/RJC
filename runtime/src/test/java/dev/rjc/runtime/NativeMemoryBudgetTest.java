package dev.rjc.runtime;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class NativeMemoryBudgetTest {
    @Test void accountsForConcurrentAdmissionAndTracksPeak() throws Exception {
        var budget = new NativeMemoryBudget(1024);
        var reserved = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var task = new FutureTask<>(() -> {
            assertTrue(budget.reserve(800));
            reserved.countDown();
            try { release.await(); }
            finally { budget.release(800); }
            return null;
        });
        Thread worker = Thread.ofVirtual().start(task);
        try {
            assertTrue(reserved.await(5, java.util.concurrent.TimeUnit.SECONDS));
            assertFalse(budget.reserve(400));
            assertTrue(budget.reserve(224));
            budget.release(224);
        } finally {
            release.countDown();
            worker.join();
        }
        task.get();
        assertEquals(new NativeMemoryBudget.Snapshot(1024, 0, 1024, 2, 1), budget.read());
    }

    @Test void releasesAdmissionWhenTheDowncallThrows() throws Exception {
        var target = MethodHandles.lookup().findStatic(NativeMemoryBudgetTest.class, "fail",
                MethodType.methodType(long.class, int.class));
        assertThrows(IllegalStateException.class, () -> PackagedNative.invokeOwnedArray(target, 137, 8));
        assertEquals(0, NativeMemoryBudget.snapshot().inUseBytes());
    }

    private static long fail(int size) {
        throw new IllegalStateException("forced failure");
    }
}
